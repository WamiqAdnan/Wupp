package com.wa.beastclient.domain.lists

import android.content.Context
import android.content.SharedPreferences
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A list of chats you made yourself, shown as a filter chip on Home (#279). */
data class ChatList(
    val id: String,
    val name: String,
    val chatJids: List<String>
)

/**
 * Your own chat lists (#279): make one, rename it, change which chats are in it, or delete it.
 *
 * Kept per account on this phone only. Nothing is sent to WhatsApp, so lists don't show up in
 * the official app and making one never talks to the server.
 */
object ChatListStore {
    private const val PREFS_BASE = "wupp_chat_lists"
    private const val KEY_LISTS = "lists_v1"
    const val MAX_LISTS = 20
    const val MAX_NAME_LENGTH = 30
    const val MAX_CHATS_PER_LIST = 500

    private val lists = MutableStateFlow<List<ChatList>>(emptyList())
    @Volatile private var loadedFor: String? = null

    private fun prefs(context: Context): SharedPreferences =
        AccountManager.getScopedPreferences(context.applicationContext, PREFS_BASE)

    internal fun cleanName(raw: String): String =
        raw.trim().filter { !it.isISOControl() }.take(MAX_NAME_LENGTH)

    internal fun encode(items: List<ChatList>): String {
        val arr = JSONArray()
        items.forEach { list ->
            arr.put(
                JSONObject()
                    .put("id", list.id)
                    .put("name", list.name)
                    .put("chats", JSONArray(list.chatJids))
            )
        }
        return arr.toString()
    }

    /** Bad or partly written data drops only the broken entries, never the whole set. */
    internal fun decode(raw: String?): List<ChatList> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ChatList>(arr.length())
        val seenIds = HashSet<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = cleanName(obj.optString("name"))
            if (id.isEmpty() || name.isEmpty() || !seenIds.add(id)) continue
            val chatsArr = obj.optJSONArray("chats")
            val jids = LinkedHashSet<String>()
            if (chatsArr != null) {
                for (j in 0 until chatsArr.length()) {
                    chatsArr.optString(j).trim().takeIf { it.isNotEmpty() }?.let { jids.add(it) }
                }
            }
            out.add(ChatList(id, name, jids.take(MAX_CHATS_PER_LIST)))
            if (out.size >= MAX_LISTS) break
        }
        return out
    }

    private fun ensureLoaded(context: Context) {
        AccountManager.init(context.applicationContext)
        val account = AccountManager.activeAccountId.value
        if (loadedFor == account) return
        synchronized(this) {
            if (loadedFor == account) return
            lists.value = decode(prefs(context).getString(KEY_LISTS, null))
            loadedFor = account
        }
    }

    private fun save(context: Context, next: List<ChatList>) {
        synchronized(this) {
            lists.value = next
            prefs(context).edit().putString(KEY_LISTS, encode(next)).apply()
        }
    }

    /** The lists for whichever account is active, updated live. */
    fun observe(context: Context): Flow<List<ChatList>> =
        combine(AccountManager.activeAccountId, lists) { _, _ ->
            ensureLoaded(context)
            lists.value
        }

    fun current(context: Context): List<ChatList> {
        ensureLoaded(context)
        return lists.value
    }

    /** Returns the new list, or null when the name is blank or the list limit is reached. */
    fun create(context: Context, name: String, chatJids: Collection<String>): ChatList? {
        ensureLoaded(context)
        val clean = cleanName(name)
        if (clean.isEmpty() || lists.value.size >= MAX_LISTS) return null
        val created = ChatList(
            id = UUID.randomUUID().toString(),
            name = clean,
            chatJids = chatJids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CHATS_PER_LIST)
        )
        save(context, lists.value + created)
        return created
    }

    /** Renames and/or replaces the chats of one list. A blank name keeps the old one. */
    fun update(context: Context, id: String, name: String, chatJids: Collection<String>) {
        ensureLoaded(context)
        val clean = cleanName(name)
        val next = lists.value.map { list ->
            if (list.id != id) list
            else list.copy(
                name = clean.ifEmpty { list.name },
                chatJids = chatJids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CHATS_PER_LIST)
            )
        }
        save(context, next)
    }

    fun delete(context: Context, id: String) {
        ensureLoaded(context)
        save(context, lists.value.filterNot { it.id == id })
    }
}
