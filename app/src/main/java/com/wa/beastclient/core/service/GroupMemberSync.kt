package com.wa.beastclient.core.service

import android.content.Context
import android.util.Log
import com.wa.beastclient.data.db.GroupMemberEntity
import com.wa.beastclient.data.db.GroupMemberSyncEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps each group's member list in Room (Part A3.11). Screens read Room; this object is the only
 * place that asks WhatsApp for a group's members, and it only does so when the saved list is
 * missing, marked stale by a member-change notification, or older than [MAX_AGE_MS].
 *
 * Before this, every group chat open asked the server for the full member list, and the group
 * info screen asked two more times (plus an invite-link request), with nothing saved in between.
 */
object GroupMemberSync {
    private const val TAG = "GroupMemberSync"

    /** A saved list is trusted this long when no change notification arrived. */
    internal const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    /** Smallest gap between two asks for one group whose list is only old or missing. */
    internal const val MIN_GAP_MS = 10L * 60 * 1000

    /** Smallest gap after a member change, so a burst of joins becomes one ask while the chat is open. */
    internal const val MIN_GAP_AFTER_CHANGE_MS = 30L * 1000

    private val lastAskedAt = ConcurrentHashMap<String, Long>()

    internal data class ParsedMembers(
        val members: List<GroupMemberEntity>,
        /** LID to phone JID pairs the server shared, for the name resolver. */
        val aliases: List<Pair<String, String>>
    )

    /** Why a refresh is needed, or null when the saved list is still good. */
    internal enum class Reason { MISSING, STALE, OLD }

    internal fun refreshReason(sync: GroupMemberSyncEntity?, savedCount: Int, nowMs: Long): Reason? = when {
        sync == null || savedCount == 0 -> Reason.MISSING
        sync.isStale -> Reason.STALE
        nowMs - sync.refreshedAt >= MAX_AGE_MS -> Reason.OLD
        else -> null
    }

    /** Reads the bridge's group-info JSON. Null when it has no members, so a failed call never wipes a saved list. */
    internal fun parseGroupInfo(groupJid: String, raw: String): ParsedMembers? {
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val arr = obj.optJSONArray("participants") ?: return null
        val seen = HashSet<String>()
        val members = ArrayList<GroupMemberEntity>(arr.length())
        val aliases = ArrayList<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val jid = p.optString("jid").trim()
            if (jid.isBlank() || !seen.add(jid)) continue
            val phone = p.optString("phoneJid").trim()
            members += GroupMemberEntity(
                groupJid = groupJid,
                memberJid = jid,
                phoneJid = phone,
                isAdmin = p.optBoolean("isAdmin", false) || p.optBoolean("isSuperAdmin", false),
                isSuperAdmin = p.optBoolean("isSuperAdmin", false)
            )
            if (jid.endsWith("@lid") && phone.endsWith("@s.whatsapp.net")) {
                aliases += jid to phone
            } else if (phone.endsWith("@lid") && jid.endsWith("@s.whatsapp.net")) {
                aliases += phone to jid
            }
        }
        if (members.isEmpty()) return null
        return ParsedMembers(members, aliases)
    }

    /**
     * Asks WhatsApp for [groupJid]'s members only if Room's copy needs it, then saves them.
     * Never runs in Offline mode or while disconnected. Returns true when Room was updated.
     */
    suspend fun refreshIfNeeded(context: Context, groupJid: String): Boolean = withContext(Dispatchers.IO) {
        if (!groupJid.endsWith("@g.us")) return@withContext false
        val appCtx = context.applicationContext
        val dao = WaUiDatabase.getInstance(appCtx).waDao()
        val now = System.currentTimeMillis()
        val reason = refreshReason(dao.getGroupMemberSync(groupJid), dao.countGroupMembers(groupJid), now)
            ?: return@withContext false
        if (StealthMatrixManager.config.value.offlineMode) return@withContext false
        if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) return@withContext false

        val gap = if (reason == Reason.STALE) MIN_GAP_AFTER_CHANGE_MS else MIN_GAP_MS
        val previous = lastAskedAt[groupJid]
        if (previous != null && now - previous < gap) return@withContext false
        lastAskedAt[groupJid] = now

        val raw = runCatching { Whatsbridge.getGroupInfoJson(groupJid) }
            .onFailure { Log.w(TAG, "group info failed for $groupJid: ${it.message}") }
            .getOrNull() ?: return@withContext false
        val parsed = parseGroupInfo(groupJid, raw) ?: return@withContext false
        WaRealtimeService.rememberAndPersistAliases(appCtx, parsed.aliases)
        dao.replaceGroupMembers(groupJid, parsed.members, refreshedAt = now)
        true
    }

    /** Forgets the per-group gaps, e.g. after switching accounts. */
    fun reset() {
        lastAskedAt.clear()
    }
}
