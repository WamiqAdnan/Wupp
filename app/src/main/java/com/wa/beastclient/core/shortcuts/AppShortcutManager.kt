package com.wa.beastclient.core.shortcuts

import com.wa.beastclient.core.i18n.appString

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.wa.beastclient.WuppActivity
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import java.io.File
import kotlin.math.abs

/**
 * Manages Wupp's Android App Shortcuts (static action routing, dynamic top-chat shortcuts,
 * pinned Home-screen chat shortcuts, and usage reporting) using [ShortcutManagerCompat].
 *
 * Privacy rules:
 * - Locked chats, archived chats, channels, broadcasts, and community containers are never
 *   published as dynamic shortcuts.
 * - When App Lock is enabled or no account is logged in, all dynamic shortcuts are cleared so
 *   private names/avatars are never leaked to the launcher.
 * - Locking or deleting a chat immediately disables any pinned shortcut and drops it from
 *   dynamic shortcuts.
 */
object AppShortcutManager {

    private const val TAG = "AppShortcutManager"

    const val SHORTCUT_ID_NEW_CHAT = "shortcut_new_chat"
    const val SHORTCUT_ID_SETTINGS = "shortcut_settings"
    const val SHORTCUT_ID_CAMERA = "shortcut_camera"

    const val ACTION_SHORTCUT_NEW_CHAT = "com.wupp.app.action.SHORTCUT_NEW_CHAT"
    const val ACTION_SHORTCUT_SETTINGS = "com.wupp.app.action.SHORTCUT_SETTINGS"
    const val ACTION_SHORTCUT_CAMERA = "com.wupp.app.action.SHORTCUT_CAMERA"
    const val ACTION_SHORTCUT_OPEN_CHAT = "com.wupp.app.action.SHORTCUT_OPEN_CHAT"

    const val EXTRA_SHORTCUT_ACCOUNT_ID = "shortcut_account_id"

    /**
     * Static shortcuts declared in `res/xml/shortcuts.xml` (Camera, New chat, Settings) occupy
     * 3 slots; dynamic chat shortcuts are capped at 2 so the launcher popup stays short.
     */
    private const val STATIC_SHORTCUT_COUNT = 3
    private const val MAX_DYNAMIC_CHAT_SHORTCUTS = 2
    private const val SHORT_LABEL_MAX_CHARS = 10
    private const val LONG_LABEL_MAX_CHARS = 25
    private const val ICON_SIZE_PX = 192

    enum class StaticShortcutAction {
        NEW_CHAT,
        SETTINGS,
        CAMERA
    }

    @Volatile
    private var lastPublishedFingerprint: String = ""

    internal fun parseStaticShortcutAction(intent: Intent?): StaticShortcutAction? {
        return when (intent?.action) {
            ACTION_SHORTCUT_NEW_CHAT -> StaticShortcutAction.NEW_CHAT
            ACTION_SHORTCUT_SETTINGS -> StaticShortcutAction.SETTINGS
            ACTION_SHORTCUT_CAMERA -> StaticShortcutAction.CAMERA
            else -> null
        }
    }

    internal fun buildChatShortcutId(accountId: String, chatJid: String): String {
        val cleanAccount = accountId.trim().ifEmpty { "default" }
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(24)
        val cleanJid = chatJid.trim()
            .replace(Regex("[^a-zA-Z0-9._@-]"), "_")
            .take(64)
        return "chat_${cleanAccount}_${cleanJid}"
    }

    internal fun formatShortLabel(rawName: String, fallback: String = "Chat"): String {
        val clean = rawName.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return fallback.take(SHORT_LABEL_MAX_CHARS)
        if (clean.length <= SHORT_LABEL_MAX_CHARS) return clean
        val firstToken = clean.substringBefore(' ')
        if (firstToken.length in 2..SHORT_LABEL_MAX_CHARS) return firstToken
        return clean.take(SHORT_LABEL_MAX_CHARS - 1).trimEnd() + "…"
    }

    internal fun formatLongLabel(rawName: String, fallback: String = appString(R.string.ui_full_screen_status_viewer_open_chat)): String {
        val clean = rawName.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return fallback.take(LONG_LABEL_MAX_CHARS)
        if (clean.length <= LONG_LABEL_MAX_CHARS) return clean
        return clean.take(LONG_LABEL_MAX_CHARS - 1).trimEnd() + "…"
    }

    internal fun isEligibleForDynamicShortcut(chat: ChatEntity): Boolean {
        if (chat.jid.isBlank()) return false
        if (chat.isLocked || chat.isArchived || chat.isCommunityParent) return false
        if (chat.jid.endsWith("@newsletter") || chat.jid.endsWith("@broadcast") || chat.jid == "status@broadcast") {
            return false
        }
        if (chat.isPhantomEmptyDm()) return false
        if (chat.name.isBlank()) return false
        if (chat.name.startsWith("@") && chat.lastMessagePreview.isBlank()) return false
        return true
    }

    internal fun selectDynamicShortcutChats(
        chats: List<ChatEntity>,
        maxCount: Int = MAX_DYNAMIC_CHAT_SHORTCUTS
    ): List<ChatEntity> {
        if (maxCount <= 0) return emptyList()
        return chats
            .asSequence()
            .filter(::isEligibleForDynamicShortcut)
            .sortedWith(
                compareByDescending<ChatEntity> { it.isPinned }
                    .thenByDescending { if (it.isPinned) it.pinOrder else 0L }
                    .thenByDescending { it.lastMessageTimestamp }
            )
            .take(maxCount)
            .toList()
    }

    /**
     * Publishes or clears dynamic shortcuts for the active account. Safe to call repeatedly:
     * skips redundant IPC updates when the selected chats/avatars haven't changed and the
     * system still holds our published shortcuts (also self-heals after backup/restore).
     */
    fun syncDynamicShortcuts(
        context: Context,
        accountId: String,
        chats: List<ChatEntity>,
        isLoggedIn: Boolean,
        appLockEnabled: Boolean
    ) {
        val appCtx = context.applicationContext
        runCatching {
            if (!isLoggedIn || appLockEnabled) {
                clearDynamicShortcuts(appCtx)
                return
            }

            val launcherLimit = ShortcutManagerCompat.getMaxShortcutCountPerActivity(appCtx)
            val availableSlots = (launcherLimit - STATIC_SHORTCUT_COUNT)
                .coerceAtLeast(0)
                .coerceAtMost(MAX_DYNAMIC_CHAT_SHORTCUTS)
            if (availableSlots == 0) {
                clearDynamicShortcuts(appCtx)
                return
            }

            val selected = selectDynamicShortcutChats(chats, availableSlots)
            if (selected.isEmpty()) {
                clearDynamicShortcuts(appCtx)
                return
            }

            val fingerprint = buildString {
                append(accountId)
                selected.forEach { c ->
                    append('|').append(c.jid).append(':')
                        .append(c.name).append(':')
                        .append(c.avatarPath.orEmpty())
                }
            }
            val currentDynamic = ShortcutManagerCompat.getDynamicShortcuts(appCtx)
            if (fingerprint == lastPublishedFingerprint && currentDynamic.size == selected.size) {
                return
            }

            val shortcuts = selected.mapIndexed { idx, chat ->
                buildChatShortcutInfo(
                    context = appCtx,
                    accountId = accountId,
                    chat = chat,
                    rank = idx
                )
            }
            ShortcutManagerCompat.setDynamicShortcuts(appCtx, shortcuts)
            lastPublishedFingerprint = fingerprint
        }.onFailure { err ->
            Log.w(TAG, "syncDynamicShortcuts failed: ${err.message}")
        }
    }

    fun clearDynamicShortcuts(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            if (ShortcutManagerCompat.getDynamicShortcuts(appCtx).isNotEmpty()) {
                ShortcutManagerCompat.removeAllDynamicShortcuts(appCtx)
            }
            lastPublishedFingerprint = ""
        }.onFailure { err ->
            Log.w(TAG, "clearDynamicShortcuts failed: ${err.message}")
        }
    }

    fun isPinShortcutSupported(context: Context): Boolean {
        return runCatching {
            ShortcutManagerCompat.isRequestPinShortcutSupported(context.applicationContext)
        }.getOrDefault(false)
    }

    /**
     * Prompts the launcher to pin a direct Home-screen shortcut for an unlocked chat.
     */
    fun requestPinChatShortcut(
        context: Context,
        accountId: String,
        chat: ChatEntity
    ): Boolean {
        if (chat.isLocked) return false
        val appCtx = context.applicationContext
        if (!isPinShortcutSupported(appCtx)) return false
        return runCatching {
            val shortcut = buildChatShortcutInfo(
                context = appCtx,
                accountId = accountId,
                chat = chat,
                rank = 0
            )
            ShortcutManagerCompat.requestPinShortcut(appCtx, shortcut, null)
        }.onFailure { err ->
            Log.w(TAG, "requestPinChatShortcut failed for ${chat.jid}: ${err.message}")
        }.getOrDefault(false)
    }

    /**
     * Removes dynamic shortcuts and disables any pinned shortcuts for chats that were
     * locked or deleted so launcher icons cannot point to stale or private conversations.
     */
    fun disableChatShortcuts(
        context: Context,
        accountId: String,
        chatJids: Collection<String>,
        disabledMessage: String? = null
    ) {
        if (chatJids.isEmpty()) return
        val appCtx = context.applicationContext
        val ids = chatJids.map { buildChatShortcutId(accountId, it) }
        val message = disabledMessage ?: appCtx.getString(R.string.shortcut_unavailable)
        runCatching {
            ShortcutManagerCompat.removeDynamicShortcuts(appCtx, ids)
            ShortcutManagerCompat.disableShortcuts(appCtx, ids, message)
            lastPublishedFingerprint = ""
        }.onFailure { err ->
            Log.w(TAG, "disableChatShortcuts failed: ${err.message}")
        }
    }

    /**
     * Ties chat shortcuts to [launcher], the launcher entry that is about to be the only one
     * left (#675). Android turns shortcuts off when their entry goes away, and chats pinned by
     * older versions still open the old entry by name.
     */
    fun moveShortcutsTo(context: Context, launcher: ComponentName) {
        val appCtx = context.applicationContext
        runCatching {
            val manager = appCtx.getSystemService(ShortcutManager::class.java) ?: return
            val existing = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager.getShortcuts(
                    ShortcutManager.FLAG_MATCH_DYNAMIC or
                        ShortcutManager.FLAG_MATCH_PINNED or
                        ShortcutManager.FLAG_MATCH_CACHED
                )
            } else {
                manager.dynamicShortcuts + manager.pinnedShortcuts
            }
            // Only the entry and the target change; Android keeps each name and picture as it is.
            // Camera, New chat and Settings come from the manifest and move by themselves.
            val moved = existing
                .distinctBy { it.id }
                .filter { it.isEnabled && !it.isImmutable }
                .mapNotNull { shortcut ->
                    val intents = shortcut.intents?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    ShortcutInfo.Builder(appCtx, shortcut.id)
                        .setActivity(launcher)
                        .setIntents(
                            Array(intents.size) { Intent(intents[it]).setClass(appCtx, WuppActivity::class.java) }
                        )
                        .build()
                }
            if (moved.isNotEmpty()) manager.updateShortcuts(moved)
        }.onFailure { err ->
            Log.w(TAG, "moveShortcutsTo failed: ${err.message}")
        }
    }

    fun reportChatOpened(context: Context, accountId: String, chatJid: String) {
        if (chatJid.isBlank()) return
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(
                context.applicationContext,
                buildChatShortcutId(accountId, chatJid)
            )
        }
    }

    fun reportNewChatUsed(context: Context) {
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(context.applicationContext, SHORTCUT_ID_NEW_CHAT)
        }
    }

    fun reportCameraUsed(context: Context) {
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(context.applicationContext, SHORTCUT_ID_CAMERA)
        }
    }

    fun reportSettingsUsed(context: Context) {
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(context.applicationContext, SHORTCUT_ID_SETTINGS)
        }
    }

    data class ConversationShortcutHandle(
        val shortcutId: String,
        val person: Person,
        val icon: IconCompat
    )

    internal fun shouldPublishConversationNotification(
        showPreview: Boolean,
        isPrivateConversation: Boolean,
        isAppLockEnabled: Boolean,
        chatJid: String
    ): Boolean {
        if (!showPreview || isPrivateConversation || isAppLockEnabled) return false
        val cleanJid = chatJid.trim()
        if (cleanJid.isEmpty()) return false
        if (cleanJid.endsWith("@newsletter") || cleanJid.endsWith("@broadcast") || cleanJid == "status@broadcast") {
            return false
        }
        return true
    }

    /**
     * Pushes a long-lived conversation shortcut for [chatJid] via [ShortcutManagerCompat.pushDynamicShortcut]
     * so Android 11+ promotes the notification into the Conversations section and supports Bubbles.
     */
    fun pushConversationShortcut(
        context: Context,
        accountId: String,
        chatJid: String,
        chatTitle: String,
        avatarPath: String?
    ): ConversationShortcutHandle? {
        val cleanJid = chatJid.trim()
        if (cleanJid.isEmpty()) return null
        val appCtx = context.applicationContext
        return runCatching {
            val shortcutId = buildChatShortcutId(accountId, cleanJid)
            val displayName = chatTitle.trim().ifBlank { cleanJid.substringBefore("@").ifBlank { "Chat" } }
            val icon = buildChatShortcutIcon(displayName, cleanJid, avatarPath)
            val person = Person.Builder()
                .setName(displayName)
                .setKey(cleanJid)
                .setIcon(icon)
                .setImportant(true)
                .build()
            val launchIntent = Intent(appCtx, WuppActivity::class.java).apply {
                action = ACTION_SHORTCUT_OPEN_CHAT
                putExtra("open_chat_jid", cleanJid)
                putExtra(EXTRA_SHORTCUT_ACCOUNT_ID, accountId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val shortcut = ShortcutInfoCompat.Builder(appCtx, shortcutId)
                .setShortLabel(formatShortLabel(displayName))
                .setLongLabel(formatLongLabel(displayName))
                .setIcon(icon)
                .setPerson(person)
                .setLocusId(LocusIdCompat(shortcutId))
                .setIntent(launchIntent)
                .setLongLived(true)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(appCtx, shortcut)
            ConversationShortcutHandle(shortcutId = shortcutId, person = person, icon = icon)
        }.onFailure { err ->
            Log.w(TAG, "Failed to push conversation shortcut for $cleanJid: ${err.message}")
        }.getOrNull()
    }

    private fun buildChatShortcutInfo(
        context: Context,
        accountId: String,
        chat: ChatEntity,
        rank: Int
    ): ShortcutInfoCompat {
        val shortcutId = buildChatShortcutId(accountId, chat.jid)
        val launchIntent = Intent(context, WuppActivity::class.java).apply {
            action = ACTION_SHORTCUT_OPEN_CHAT
            putExtra("open_chat_jid", chat.jid)
            putExtra(EXTRA_SHORTCUT_ACCOUNT_ID, accountId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val shortLabel = formatShortLabel(chat.name)
        val longLabel = formatLongLabel(chat.name)
        val icon = buildChatShortcutIcon(chat.name, chat.jid, chat.avatarPath)
        val person = Person.Builder()
            .setName(chat.name.trim().ifBlank { shortLabel })
            .setKey(chat.jid)
            .setIcon(icon)
            .setImportant(true)
            .build()

        return ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(icon)
            .setPerson(person)
            .setLocusId(LocusIdCompat(shortcutId))
            .setIntent(launchIntent)
            .setRank(rank)
            .setLongLived(true)
            .build()
    }

    private fun buildChatShortcutIcon(name: String, jid: String, avatarPath: String?): IconCompat {
        val loaded = decodeCircularAvatarBitmap(avatarPath)
        val bitmap = loaded ?: createMonogramBitmap(name, jid)
        return IconCompat.createWithBitmap(bitmap)
    }

    private fun decodeCircularAvatarBitmap(avatarPath: String?): Bitmap? {
        if (avatarPath.isNullOrBlank()) return null
        val file = File(avatarPath)
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            val minDim = minOf(bounds.outWidth, bounds.outHeight)
            while (minDim / (sample * 2) >= ICON_SIZE_PX) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            try {
                val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val clip = Path().apply {
                    addOval(RectF(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat()), Path.Direction.CW)
                }
                canvas.clipPath(clip)

                val cropSize = minOf(decoded.width, decoded.height)
                val left = (decoded.width - cropSize) / 2
                val top = (decoded.height - cropSize) / 2
                val src = Rect(left, top, left + cropSize, top + cropSize)
                val dst = Rect(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(decoded, src, dst, paint)
                out
            } finally {
                decoded.recycle()
            }
        }.getOrNull()
    }

    private fun createMonogramBitmap(name: String, seed: String): Bitmap {
        val palette = intArrayOf(
            0xFF22A464.toInt(),
            0xFF1E88E5.toInt(),
            0xFF5E35B1.toInt(),
            0xFF00897B.toInt(),
            0xFF3949AB.toInt(),
            0xFFD81B60.toInt(),
            0xFFF4511E.toInt()
        )
        val color = palette[abs(seed.hashCode()) % palette.size]
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawCircle(ICON_SIZE_PX / 2f, ICON_SIZE_PX / 2f, ICON_SIZE_PX / 2f, bgPaint)

        val initial = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "W"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFFFFFFFF.toInt()
            textSize = ICON_SIZE_PX * 0.46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fm = textPaint.fontMetrics
        val baseline = ICON_SIZE_PX / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(initial, ICON_SIZE_PX / 2f, baseline, textPaint)
        return out
    }
}
