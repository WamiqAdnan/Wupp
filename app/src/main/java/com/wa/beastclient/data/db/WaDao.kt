package com.wa.beastclient.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class UnreadMessageSenderTuple(
    val id: String,
    @ColumnInfo(name = "sender_jid") val senderJid: String
)

/** Who sent a group's last message, for the "~ " before people you haven't saved. */
data class GroupLastSenderRow(
    @ColumnInfo(name = "chat_jid") val chatJid: String,
    @ColumnInfo(name = "sender_jid") val senderJid: String
)

data class ChatReactionCountRow(
    @ColumnInfo(name = "message_id") val messageId: String,
    val emoji: String,
    val count: Int
)

/** A message's downloaded file, for "delete downloaded media" (#464). */
data class MessageMediaRef(
    val id: String,
    @ColumnInfo(name = "chat_jid") val chatJid: String,
    @ColumnInfo(name = "local_media_path") val localMediaPath: String,
    @ColumnInfo(name = "is_view_once") val isViewOnce: Boolean,
    /** The sender deleted it for everyone: the file here is the only copy left. */
    @ColumnInfo(name = "is_deleted_by_sender") val isDeletedBySender: Boolean = false
)

data class MessageLinkThumbRef(
    val id: String,
    @ColumnInfo(name = "link_thumb_path") val linkThumbPath: String
)

data class StatusMediaRef(
    val id: String,
    @ColumnInfo(name = "local_media_path") val localMediaPath: String
)

data class JidAvatarRef(
    val jid: String,
    @ColumnInfo(name = "avatar_path") val avatarPath: String
)

data class ProfileAvatarRef(
    val id: Long,
    @ColumnInfo(name = "avatar_path") val avatarPath: String
)

data class MessageIdQuotedRef(
    val id: String,
    @ColumnInfo(name = "quoted_id") val quotedId: String?
)

data class OutboxMediaRef(
    @ColumnInfo(name = "message_id") val messageId: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String
)

/** Maximum characters read per message body inside one CursorWindow row (Part A3.1, #645). */
internal const val CURSOR_WINDOW_SAFE_BODY_CHARS: Int = 65_536

/** Most ids to name in one query. Older Android versions stop at 999 values. */
private const val IDS_PER_QUERY = 900

/**
 * Contact projection that bounds `name` and `about_text` inside SQLite so oversized bios never
 * blow up Android's 2 MB `CursorWindow` (#645).
 */
internal const val SAFE_CONTACT_COLUMNS: String =
    "jid, " +
        "CASE WHEN length(name) > 256 THEN substr(name, 1, 256) ELSE name END AS name, " +
        "CASE WHEN length(about_text) > 512 THEN substr(about_text, 1, 512) ELSE about_text END AS about_text, " +
        "avatar_path, is_saved, updated_at"

/**
 * Full [MessageEntity] projection with `body`, `audio_transcript`, `quoted_body`, and
 * `interactive_json` capped inside SQLite before crossing Android's 2 MB `CursorWindow` (Part A3.1).
 * Table-qualified with `messages.` so it works identically on plain `FROM messages` and FTS joins.
 */
internal const val SAFE_MESSAGE_COLUMNS: String =
    "messages.id, messages.chat_jid, messages.sender_jid, messages.sender_name, " +
        "messages.is_from_me, messages.timestamp, " +
        "CASE WHEN length(messages.body) > 65536 THEN substr(messages.body, 1, 65536) ELSE messages.body END AS body, " +
        "messages.msg_type, messages.mime_type, messages.local_media_path, messages.media_sha256, " +
        "messages.file_size, messages.duration_sec, messages.waveform_csv, " +
        "CASE WHEN length(messages.audio_transcript) > 65536 THEN substr(messages.audio_transcript, 1, 65536) ELSE messages.audio_transcript END AS audio_transcript, " +
        "messages.delivery_status, messages.is_deleted_by_sender, messages.deleted_at, " +
        "messages.is_edited, messages.edited_at, messages.is_view_once, messages.view_once_state, " +
        "messages.is_ephemeral, messages.ephemeral_duration, messages.ephemeral_start, " +
        "messages.quoted_id, messages.quoted_sender, " +
        "CASE WHEN length(messages.quoted_body) > 2048 THEN substr(messages.quoted_body, 1, 2048) ELSE messages.quoted_body END AS quoted_body, " +
        "messages.mentions_csv, messages.reaction_summary, messages.is_pinned, " +
        "messages.pinned_until, messages.pinned_at, messages.delivered_at, messages.read_at, " +
        "messages.played_at, messages.link_url, messages.link_title, messages.link_description, " +
        "messages.link_thumb_path, messages.media_width, messages.media_height, " +
        "messages.has_hd_copy, messages.quoted_type, " +
        "CASE WHEN length(messages.interactive_json) > 65536 THEN substr(messages.interactive_json, 1, 65536) ELSE messages.interactive_json END AS interactive_json, " +
        "messages.is_forwarded, messages.forwarding_score, messages.album_parent_id, " +
        "messages.is_broadcast"

@Dao
interface WaDao {

    // --- Group members, owned by Room (Part A3.11) ---

    /** A group's saved members, admins first. Screens read this; they never ask the engine. */
    @Query(
        "SELECT * FROM group_members WHERE group_jid = :groupJid " +
            "ORDER BY is_super_admin DESC, is_admin DESC, member_jid ASC LIMIT 5000"
    )
    fun observeGroupMembers(groupJid: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE group_jid = :groupJid LIMIT 5000")
    suspend fun getGroupMembersOnce(groupJid: String): List<GroupMemberEntity>

    @Query("SELECT COUNT(*) FROM group_members WHERE group_jid = :groupJid")
    suspend fun countGroupMembers(groupJid: String): Int

    @Query("SELECT * FROM group_member_sync WHERE group_jid = :groupJid")
    suspend fun getGroupMemberSync(groupJid: String): GroupMemberSyncEntity?

    @Query("DELETE FROM group_members WHERE group_jid = :groupJid")
    suspend fun deleteGroupMembers(groupJid: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroupMembers(rows: List<GroupMemberEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroupMemberSync(row: GroupMemberSyncEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGroupMemberSyncIgnore(row: GroupMemberSyncEntity)

    @Query("UPDATE group_member_sync SET is_stale = 1 WHERE group_jid = :groupJid")
    suspend fun flagGroupMembersStale(groupJid: String): Int

    /** Swaps in a freshly fetched member list and marks it fresh, in one transaction. */
    @Transaction
    suspend fun replaceGroupMembers(groupJid: String, members: List<GroupMemberEntity>, refreshedAt: Long) {
        deleteGroupMembers(groupJid)
        if (members.isNotEmpty()) insertGroupMembers(members)
        upsertGroupMemberSync(GroupMemberSyncEntity(groupJid = groupJid, refreshedAt = refreshedAt, isStale = false))
    }

    /**
     * A member joined, left or changed role: the saved list is out of date. The list itself stays
     * on screen until the next refresh replaces it. Plain UPDATE + INSERT OR IGNORE, because
     * SQLite's UPSERT needs Android 9 and Wupp still runs on Android 8.
     */
    @Transaction
    suspend fun markGroupMembersStale(groupJid: String) {
        if (flagGroupMembersStale(groupJid) == 0) {
            insertGroupMemberSyncIgnore(GroupMemberSyncEntity(groupJid = groupJid, refreshedAt = 0L, isStale = true))
        }
    }

    // --- Cached account data: own profile, privacy, blocklist (Part A3.11) ---

    @Query("SELECT * FROM account_cache WHERE `key` = :key")
    suspend fun getAccountCache(key: String): AccountCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccountCache(row: AccountCacheEntity)

    @Query("DELETE FROM account_cache WHERE `key` = :key")
    suspend fun deleteAccountCache(key: String)
    /** Paged reader for downloaded media refs so storage cleanup never loads an unbounded cursor (Part A3.3). */
    @Query(
        "SELECT id, chat_jid, local_media_path, is_view_once, is_deleted_by_sender " +
            "FROM messages WHERE local_media_path IS NOT NULL AND local_media_path != '' " +
            "ORDER BY id ASC LIMIT :limit OFFSET :offset"
    )
    suspend fun getMessageMediaRefsPage(limit: Int = 500, offset: Int = 0): List<MessageMediaRef>

    /** Every message that has a downloaded file on this phone (#464), read in 500-row pages. */
    suspend fun getMessageMediaRefs(): List<MessageMediaRef> {
        val all = ArrayList<MessageMediaRef>()
        var offset = 0
        val pageSize = 500
        while (true) {
            val page = getMessageMediaRefsPage(limit = pageSize, offset = offset)
            if (page.isEmpty()) break
            all.addAll(page)
            if (page.size < pageSize) break
            offset += page.size
        }
        return all
    }

    /** Forgets the downloaded file of these messages; they show "tap to download" again (#464). */
    @Query("UPDATE messages SET local_media_path = NULL WHERE id IN (:ids)")
    suspend fun clearLocalMediaPaths(ids: List<String>)

    // --- Weekly database & media maintenance helpers (Part A3.9) ---

    @Query(
        "SELECT id, chat_jid, local_media_path, is_view_once, is_deleted_by_sender " +
            "FROM messages WHERE id > :afterId AND local_media_path IS NOT NULL AND local_media_path != '' " +
            "ORDER BY id ASC LIMIT :limit"
    )
    suspend fun getMessageMediaRefsAfter(afterId: String = "", limit: Int = 500): List<MessageMediaRef>

    @Query(
        "SELECT id, link_thumb_path FROM messages " +
            "WHERE id > :afterId AND link_thumb_path != '' ORDER BY id ASC LIMIT :limit"
    )
    suspend fun getMessageLinkThumbsAfter(afterId: String = "", limit: Int = 500): List<MessageLinkThumbRef>

    @Query("UPDATE messages SET link_thumb_path = '' WHERE id IN (:ids)")
    suspend fun clearLinkThumbPaths(ids: List<String>)

    /** Message ids with the id each one quotes, keyset-paged on the primary key (Part A3.9). */
    @Query("SELECT id, quoted_id FROM messages WHERE id > :afterId ORDER BY id ASC LIMIT :limit")
    suspend fun getMessageIdAndQuotedIdAfter(afterId: String = "", limit: Int = 500): List<MessageIdQuotedRef>

    @Query(
        "SELECT id, local_media_path FROM statuses " +
            "WHERE id > :afterId AND local_media_path IS NOT NULL AND local_media_path != '' " +
            "ORDER BY id ASC LIMIT :limit"
    )
    suspend fun getStatusMediaRefsAfter(afterId: String = "", limit: Int = 500): List<StatusMediaRef>

    @Query("UPDATE statuses SET local_media_path = NULL WHERE id IN (:ids)")
    suspend fun clearStatusLocalMediaPaths(ids: List<String>)

    @Query("SELECT id FROM statuses WHERE id > :afterId ORDER BY id ASC LIMIT :limit")
    suspend fun getStatusIdsAfter(afterId: String = "", limit: Int = 500): List<String>

    @Query(
        "SELECT jid, avatar_path FROM chats " +
            "WHERE jid > :afterJid AND avatar_path IS NOT NULL AND avatar_path != '' " +
            "ORDER BY jid ASC LIMIT :limit"
    )
    suspend fun getChatAvatarRefsAfter(afterJid: String = "", limit: Int = 500): List<JidAvatarRef>

    @Query("UPDATE chats SET avatar_path = NULL WHERE jid IN (:jids)")
    suspend fun clearChatAvatarPaths(jids: List<String>)

    @Query(
        "SELECT jid, avatar_path FROM contacts " +
            "WHERE jid > :afterJid AND avatar_path IS NOT NULL AND avatar_path != '' " +
            "ORDER BY jid ASC LIMIT :limit"
    )
    suspend fun getContactAvatarRefsAfter(afterJid: String = "", limit: Int = 500): List<JidAvatarRef>

    @Query("UPDATE contacts SET avatar_path = NULL WHERE jid IN (:jids)")
    suspend fun clearContactAvatarPaths(jids: List<String>)

    @Query(
        "SELECT id, avatar_path FROM profile_history " +
            "WHERE id > :afterId AND avatar_path IS NOT NULL AND avatar_path != '' " +
            "ORDER BY id ASC LIMIT :limit"
    )
    suspend fun getProfileHistoryAvatarRefsAfter(afterId: Long = -1L, limit: Int = 500): List<ProfileAvatarRef>

    @Query(
        "SELECT message_id, payload_json FROM outbox " +
            "WHERE message_id > :afterMessageId ORDER BY message_id ASC LIMIT :limit"
    )
    suspend fun getOutboxMediaRefsAfter(afterMessageId: String = "", limit: Int = 500): List<OutboxMediaRef>

    @Query("DELETE FROM message_reactions WHERE message_id NOT IN (SELECT id FROM messages)")
    suspend fun pruneOrphanReactions(): Int

    @Query("DELETE FROM message_edits WHERE message_id NOT IN (SELECT id FROM messages)")
    suspend fun pruneOrphanMessageEdits(): Int

    @Query(
        "DELETE FROM group_receipts " +
            "WHERE message_id NOT IN (SELECT id FROM messages) " +
            "AND message_id NOT IN (SELECT id FROM statuses)"
    )
    suspend fun pruneOrphanGroupReceipts(): Int

    @Query("DELETE FROM polls WHERE message_id NOT IN (SELECT id FROM messages)")
    suspend fun pruneOrphanPolls(): Int

    /** Votes whose poll is gone and that are older than [cutoffMs]; newer ones may still get their poll. */
    @Query(
        "DELETE FROM poll_votes WHERE updated_at < :cutoffMs " +
            "AND poll_id NOT IN (SELECT message_id FROM polls)"
    )
    suspend fun pruneOrphanPollVotesBefore(cutoffMs: Long): Int

    @Query("DELETE FROM orphan_events WHERE created_at > 0 AND created_at < :cutoffMs")
    suspend fun pruneOrphanEventsBeforeCounted(cutoffMs: Long): Int


    /**
     * Every chat for the chat list, archived ones too, pinned first (Part A3.6). One query feeds
     * the main list, the archived list and the filters, with the last-message line capped.
     */
    @Query(
        """
        SELECT $CHAT_LIST_COLUMNS FROM chats
        ORDER BY is_pinned DESC, (CASE WHEN is_pinned = 1 THEN pin_order ELSE 0 END) DESC, last_message_timestamp DESC
        """
    )
    fun observeChatList(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE jid = :jid LIMIT 1")
    fun observeChat(jid: String): Flow<ChatEntity?>

    @Query("SELECT * FROM chats WHERE jid = :jid LIMIT 1")
    suspend fun getChat(jid: String): ChatEntity?

    @Query("SELECT * FROM chats ORDER BY last_message_timestamp DESC")
    suspend fun getAllChatsOnce(): List<ChatEntity>

    /** Slim 1-column query for unsaved-chat checks instead of the full chat list (#645). */
    @Query("SELECT jid FROM chats WHERE is_group = 0")
    fun observePersonChatJids(): Flow<List<String>>

    @Query("SELECT $SAFE_CONTACT_COLUMNS FROM contacts ORDER BY is_saved DESC, LOWER(name) ASC")
    fun observeContacts(): Flow<List<ContactEntity>>

    /** Slim 1-column query for saved-contact checks instead of duplicate full `observeContacts()` (#645). */
    @Query("SELECT jid FROM contacts WHERE is_saved = 1")
    fun observeSavedContactJids(): Flow<List<String>>

    /** Sender of each group's last incoming message. Local only. */
    @Query(
        """
        SELECT c.jid AS chat_jid, m.sender_jid AS sender_jid
        FROM chats c INNER JOIN messages m ON m.id = c.last_message_id
        WHERE c.is_group = 1 AND c.last_message_from_me = 0 AND m.sender_jid != ''
        """
    )
    fun observeGroupLastSenders(): Flow<List<GroupLastSenderRow>>

    @Query("SELECT $SAFE_CONTACT_COLUMNS FROM contacts WHERE jid = :jid LIMIT 1")
    suspend fun getContact(jid: String): ContactEntity?

    @Query("SELECT $SAFE_CONTACT_COLUMNS FROM contacts WHERE jid = :jid LIMIT 1")
    fun observeContact(jid: String): Flow<ContactEntity?>

    @Query("SELECT $SAFE_CONTACT_COLUMNS FROM contacts")
    suspend fun getAllContactsOnce(): List<ContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContactRow(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE jid = :jid")
    suspend fun deleteContactRow(jid: String)

    @Query("UPDATE contacts SET avatar_path = :avatarPath WHERE jid = :jid")
    suspend fun updateContactAvatar(jid: String, avatarPath: String)

    @Query("UPDATE contacts SET about_text = :aboutText WHERE jid = :jid")
    suspend fun updateContactAbout(jid: String, aboutText: String)

    suspend fun upsertContacts(incoming: List<ContactEntity>) {
        if (incoming.isEmpty()) return
        runChunkedBulkWrites(incoming, BULK_DB_TX_BATCH_SIZE) { chunk ->
            upsertContactsChunk(chunk)
        }
    }

    @Transaction
    suspend fun upsertContactsChunk(incoming: List<ContactEntity>) {
        if (incoming.isEmpty()) return
        for (c in incoming) {
            val cleanJid = c.jid.trim()
            if (cleanJid.isBlank() ||
                cleanJid == "status@broadcast" ||
                cleanJid.endsWith("@broadcast") ||
                cleanJid.endsWith("@g.us") ||
                cleanJid.endsWith("@newsletter")
            ) continue
            val bare = cleanJid.substringBefore("@")
            val existing = getContact(cleanJid)
            if (existing == null) {
                val safeName = c.name.trim().ifBlank { bare }
                upsertContactRow(c.copy(jid = cleanJid, name = safeName))
            } else {
                val existingReal = existing.name.isNotBlank() &&
                    existing.name != cleanJid &&
                    existing.name != bare &&
                    !existing.name.startsWith("+")
                val incomingReal = c.name.isNotBlank() &&
                    c.name != cleanJid &&
                    c.name != bare &&
                    !c.name.startsWith("+")
                val resolvedName = when {
                    c.isSaved && incomingReal -> c.name.trim()
                    existing.isSaved && existingReal -> existing.name
                    incomingReal -> c.name.trim()
                    existingReal -> existing.name
                    else -> c.name.trim().ifBlank { existing.name.ifBlank { bare } }
                }
                val merged = existing.copy(
                    name = resolvedName,
                    aboutText = c.aboutText.ifBlank { existing.aboutText },
                    avatarPath = c.avatarPath?.takeIf { it.isNotBlank() } ?: existing.avatarPath,
                    isSaved = existing.isSaved || c.isSaved,
                    updatedAt = maxOf(existing.updatedAt, c.updatedAt)
                )
                // Every incoming DM passes its sender's name through here. Nothing reads
                // updated_at, so a row that would only get a newer timestamp isn't rewritten,
                // which spares a delete + insert and a contacts refresh per message (Part A3.8).
                if (merged.copy(updatedAt = existing.updatedAt) == existing) continue
                upsertContactRow(merged)
            }
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChat(chat: ChatEntity)

    /**
     * Zeroes a chat's unread count. Only a chat that has one is written, so a chat already at 0
     * doesn't wake the chat list (Part A3.7). Returns the number of rows changed.
     */
    @Query("UPDATE chats SET unread_count = 0 WHERE jid = :chatJid AND unread_count != 0")
    suspend fun clearLocalUnread(chatJid: String): Int

    @Query(
        """
        UPDATE messages
        SET delivery_status = 'READ',
            read_at = CASE WHEN read_at = 0 THEN :readTs ELSE read_at END
        WHERE chat_jid = :chatJid
          AND is_from_me = 0
          AND delivery_status != 'PLAYED'
          AND delivery_status != 'READ'
          AND timestamp <= :upToTs
        """
    )
    suspend fun markIncomingReadUpTo(chatJid: String, upToTs: Long, readTs: Long): Int

    /**
     * Unread messages from others newer than [afterTs], counted up to [atMost]. Seeks the
     * (chat_jid, timestamp, id) index from [afterTs], so it costs no more than [atMost] rows.
     * Leaves out what the chat never shows (info lines, empty placeholders).
     */
    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT 1 FROM messages
            WHERE chat_jid = :chatJid
              AND timestamp > :afterTs
              AND is_from_me = 0
              AND delivery_status != 'READ'
              AND delivery_status != 'PLAYED'
              AND msg_type != 'SYSTEM'
              AND NOT (
                  msg_type = 'UNKNOWN'
                  AND body = ''
                  AND (local_media_path IS NULL OR local_media_path = '')
                  AND is_view_once = 0
                  AND is_deleted_by_sender = 0
              )
            LIMIT :atMost
        )
        """
    )
    suspend fun countUnreadIncomingAfter(chatJid: String, afterTs: Long, atMost: Int): Int

    @Query("SELECT unread_count FROM chats WHERE jid = :chatJid LIMIT 1")
    suspend fun getUnreadCount(chatJid: String): Int?

    /**
     * You read the whole chat (here, or on your phone): every unread message from others is
     * marked read and the count goes to 0, in one transaction (Part A3.7). A message that lands
     * at the same moment is either counted and marked, or neither, never half.
     * Already-read messages aren't rewritten. Returns how many messages were marked.
     */
    @Transaction
    suspend fun markChatRead(chatJid: String): Int {
        val marked = markIncomingLocallyRead(chatJid)
        clearLocalUnread(chatJid)
        return marked
    }

    /**
     * Messages up to [upToTs] were read (a read receipt from your phone, which can cover only
     * part of the chat). Those are marked read, and the count keeps the unread messages newer
     * than [upToTs]: never more than it was, since the count can include messages WhatsApp
     * counted that aren't stored here. All in one transaction (Part A3.7).
     * Returns the unread count left.
     */
    @Transaction
    suspend fun markChatReadUpTo(chatJid: String, upToTs: Long, readTs: Long): Int {
        markIncomingReadUpTo(chatJid, upToTs, readTs)
        val current = getUnreadCount(chatJid) ?: return 0
        if (current <= 0) return 0
        val left = minOf(current, countUnreadIncomingAfter(chatJid, upToTs, current))
        updateUnreadCount(chatJid, left)
        return left
    }

    @Query("UPDATE chats SET unread_count = 0 WHERE jid LIKE '%@newsletter' AND unread_count > 0")
    suspend fun resetInflatedNewsletterUnread()

    @Query("UPDATE chats SET is_pinned = :pinned, pin_order = :pinOrder WHERE jid = :chatJid")
    suspend fun updatePinned(chatJid: String, pinned: Boolean, pinOrder: Long)

    @Query(
        """
        SELECT COUNT(*) FROM chats
        WHERE is_pinned = 1
          AND is_community_parent = 0
          AND jid NOT LIKE '%@newsletter'
          AND jid != 'status@broadcast'
          AND jid NOT LIKE '%@broadcast'
        """
    )
    suspend fun countPinnedChats(): Int

    /** Messages in a chat that quote another one (used for community announcement threads). */
    @Query("SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = :chatJid AND quoted_id IS NOT NULL AND quoted_id != '' ORDER BY timestamp ASC LIMIT 2000")
    fun observeQuotedReplies(chatJid: String): kotlinx.coroutines.flow.Flow<List<MessageRow>>

    @Query("UPDATE chats SET pin_order = 0 WHERE is_pinned = 0 AND pin_order != 0")
    suspend fun clearStaleUnpinnedPinOrders()

    @Query("SELECT * FROM chats WHERE last_message_preview LIKE '% reacted %'")
    suspend fun getChatsWithReactionPreview(): List<ChatEntity>

    @Query("UPDATE chats SET is_muted = :muted, mute_end_time = :muteEnd WHERE jid = :chatJid")
    suspend fun updateMuted(chatJid: String, muted: Boolean, muteEnd: Long)

    @Query(
        """
        UPDATE chats
        SET is_archived = :archived,
            local_archive_override = CASE WHEN :archived = 1 THEN 1 ELSE -1 END
        WHERE jid = :chatJid
        """
    )
    suspend fun updateArchived(chatJid: String, archived: Boolean)

    @Query("UPDATE chats SET is_archived = :archived WHERE jid = :chatJid AND local_archive_override = 0")
    suspend fun updateArchivedFromSync(chatJid: String, archived: Boolean)

    @Query("UPDATE chats SET is_favorite = :favorite WHERE jid = :chatJid")
    suspend fun updateFavorite(chatJid: String, favorite: Boolean)

    @Query("UPDATE chats SET is_locked = :locked WHERE jid = :chatJid")
    suspend fun updateChatLock(chatJid: String, locked: Boolean)

    /** JIDs of locked chats, so a locked chat can't be opened from outside the Locked list (#649). */
    @Query("SELECT jid FROM chats WHERE is_locked = 1")
    fun observeLockedChatJids(): Flow<List<String>>

    @Query("UPDATE chats SET unread_count = :unreadCount WHERE jid = :chatJid AND unread_count != :unreadCount")
    suspend fun updateUnreadCount(chatJid: String, unreadCount: Int): Int

    /**
     * "Mark as unread": a read chat gets the unread dot (a count of 1). A chat that already has
     * unread messages keeps its real count instead of dropping to 1 (Part A3.7).
     */
    @Query("UPDATE chats SET unread_count = 1 WHERE jid = :chatJid AND unread_count <= 0")
    suspend fun markChatUnreadLocally(chatJid: String): Int

    @Query("DELETE FROM messages WHERE chat_jid = :chatJid")
    suspend fun deleteMessagesForChat(chatJid: String)

    /**
     * Deletes what a delete on the phone covers: everything up to [upTo], calls and notices up to
     * [noticesUpTo]. Your own messages carry this phone's clock, so they go up to [ownUpTo] too.
     */
    @Query(
        "DELETE FROM messages WHERE chat_jid = :chatJid AND id NOT IN (:keepIds) AND (timestamp <= :upTo " +
            "OR (is_from_me = 1 AND timestamp <= :ownUpTo) " +
            "OR (msg_type IN ('CALL', 'SYSTEM') AND timestamp <= :noticesUpTo))"
    )
    suspend fun deleteMessagesUpTo(chatJid: String, upTo: Long, ownUpTo: Long, noticesUpTo: Long, keepIds: List<String>)

    @Query("SELECT id FROM messages WHERE chat_jid = :chatJid AND id IN (:ids) LIMIT $IDS_PER_QUERY")
    suspend fun getMessageIdsAmong(chatJid: String, ids: List<String>): List<String>

    @Query("SELECT MAX(timestamp) FROM messages WHERE chat_jid = :chatJid AND is_from_me = 1 AND id IN (:ids)")
    suspend fun getNewestOwnTimestampAmong(chatJid: String, ids: List<String>): Long?

    @Query("DELETE FROM messages WHERE chat_jid = :chatJid AND id IN (:ids)")
    suspend fun deleteMessagesByIds(chatJid: String, ids: List<String>)

    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE chat_jid = :chatJid AND msg_type != 'SYSTEM')")
    suspend fun hasAnyRealMessage(chatJid: String): Boolean

    @Query("SELECT COUNT(*) FROM messages WHERE chat_jid = :chatJid AND is_from_me = 0 AND msg_type NOT IN ('CALL', 'SYSTEM')")
    suspend fun countIncomingMessages(chatJid: String): Int

    /**
     * Applies "Delete chat" ([removeChat]) or "Clear chat" done in WhatsApp. It covers messages up
     * to [upTo] plus the ones named in [messageIds]; anything newer stays, and so does the chat.
     * Returns how many unread messages are left.
     */
    @Transaction
    suspend fun applyDeleteFromPhone(
        chatJid: String,
        upTo: Long,
        noticesUpTo: Long,
        messageIds: List<String>,
        keepIds: Set<String>,
        removeChat: Boolean
    ): Int {
        val chat = getChat(chatJid)
        val newestBefore = getLatestMessageForChat(chatJid)
        // The chat moved on after the delete, but its messages haven't loaded yet.
        if (newestBefore == null && chat != null && chat.lastMessageTimestamp > upTo) return chat.unreadCount

        val ownUpTo = messageIds.chunked(IDS_PER_QUERY)
            .mapNotNull { getNewestOwnTimestampAmong(chatJid, it) }
            .maxOrNull() ?: 0L
        val keepHere = keepIds.chunked(IDS_PER_QUERY).flatMap { getMessageIdsAmong(chatJid, it) }
        deleteMessagesUpTo(chatJid, upTo, ownUpTo, noticesUpTo, keepHere)
        (messageIds - keepIds).chunked(IDS_PER_QUERY).forEach { deleteMessagesByIds(chatJid, it) }

        if (removeChat && !hasAnyRealMessage(chatJid)) {
            deleteMessagesForChat(chatJid)
            deleteChatRow(chatJid)
            return 0
        }
        if (chat == null) return 0
        val unreadLeft = minOf(chat.unreadCount, countIncomingMessages(chatJid))
        val newestLeft = getLatestMessageForChat(chatJid)
        if (newestLeft != null && newestLeft.id == newestBefore?.id) {
            updateUnreadCount(chatJid, unreadLeft)
        } else {
            updateChatPreviewAfterClear(
                chatJid = chatJid,
                preview = newestLeft?.let { it.body.ifBlank { it.msgType } }.orEmpty(),
                type = newestLeft?.msgType ?: "UNKNOWN",
                // An emptied chat keeps its place in the list, like WhatsApp.
                timestamp = newestLeft?.timestamp ?: newestBefore?.timestamp ?: chat.lastMessageTimestamp,
                unreadCount = unreadLeft
            )
        }
        if (chat.hasDeletedMessages || chat.hasEditedMessages) refreshChatHistoryFlags()
        return unreadLeft
    }

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM message_edits WHERE message_id = :messageId")
    suspend fun deleteEditsForMessage(messageId: String)

    @Query("UPDATE messages SET is_edited = 0, edited_at = 0 WHERE id = :messageId")
    suspend fun clearEditedFlagForMessage(messageId: String)

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE is_deleted_by_sender = 1 ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getAllDeletedMessagesOnce(limit: Int = 2000): List<MessageEntity>

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE is_deleted_by_sender = 1 AND chat_jid = :chatJid ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getDeletedMessagesForChatOnce(chatJid: String, limit: Int = 2000): List<MessageEntity>

    @Query("DELETE FROM messages WHERE is_deleted_by_sender = 1")
    suspend fun deleteAllSenderDeletedMessages()

    @Query("DELETE FROM messages WHERE is_deleted_by_sender = 1 AND chat_jid = :chatJid")
    suspend fun deleteSenderDeletedMessagesForChat(chatJid: String)

    @Query("DELETE FROM message_edits")
    suspend fun deleteAllMessageEdits()

    // Polls (#443).
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPoll(poll: PollEntity)

    @Query("SELECT * FROM polls WHERE message_id = :messageId LIMIT 1")
    fun observePoll(messageId: String): Flow<PollEntity?>

    @Query("SELECT * FROM polls WHERE message_id = :messageId LIMIT 1")
    suspend fun getPoll(messageId: String): PollEntity?

    @Query("SELECT * FROM poll_votes WHERE poll_id = :pollId")
    fun observePollVotes(pollId: String): Flow<List<PollVoteEntity>>

    @Query("SELECT * FROM poll_votes WHERE poll_id = :pollId AND voter = :voter LIMIT 1")
    suspend fun getPollVote(pollId: String, voter: String): PollVoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPollVote(vote: PollVoteEntity)

    /** Keeps only each voter's latest vote, whatever order votes arrive in. */
    @Transaction
    suspend fun applyPollVote(vote: PollVoteEntity) {
        val existing = getPollVote(vote.pollId, vote.voter)
        if (existing == null || existing.updatedAt <= vote.updatedAt) {
            insertPollVote(vote)
        }
    }

    // Contact usernames (#98).
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContactUsernames(rows: List<ContactUsernameEntity>)

    suspend fun upsertContactUsernamesBatched(rows: List<ContactUsernameEntity>) {
        runChunkedBulkWrites(rows, BULK_DB_TX_BATCH_SIZE) { chunk ->
            upsertContactUsernames(chunk)
        }
    }

    @Query("DELETE FROM contact_usernames WHERE jid IN (:jids)")
    suspend fun deleteContactUsernames(jids: List<String>)

    suspend fun deleteContactUsernamesBatched(jids: List<String>) {
        runChunkedBulkWrites(jids, BULK_DB_TX_BATCH_SIZE) { chunk ->
            deleteContactUsernames(chunk)
        }
    }

    @Query("SELECT username FROM contact_usernames WHERE jid IN (:jids) AND username != '' ORDER BY updated_at DESC LIMIT 1")
    fun observeUsernameFor(jids: List<String>): Flow<String?>

    // "Clear history when I close Wupp" (#272): only entries logged at or before the cutoff.
    @Query(
        "SELECT id FROM messages WHERE is_deleted_by_sender = 1 " +
            "AND (CASE WHEN deleted_at > 0 THEN deleted_at ELSE timestamp END) <= :cutoffMs " +
            "LIMIT :limit"
    )
    suspend fun getSenderDeletedMessageIdsBefore(cutoffMs: Long, limit: Int = 500): List<String>

    @Query(
        "DELETE FROM message_edits WHERE message_id IN (SELECT id FROM messages WHERE is_edited = 1 " +
            "AND (CASE WHEN edited_at > 0 THEN edited_at ELSE timestamp END) <= :cutoffMs)"
    )
    suspend fun deleteMessageEditsBefore(cutoffMs: Long)

    @Query(
        "UPDATE messages SET is_edited = 0, edited_at = 0 WHERE is_edited = 1 " +
            "AND (CASE WHEN edited_at > 0 THEN edited_at ELSE timestamp END) <= :cutoffMs"
    )
    suspend fun clearEditedFlagsBefore(cutoffMs: Long): Int

    @Query(
        "UPDATE chats SET " +
            "has_deleted_messages = EXISTS(SELECT 1 FROM messages m WHERE m.chat_jid = chats.jid AND m.is_deleted_by_sender = 1), " +
            "has_edited_messages = EXISTS(SELECT 1 FROM messages m WHERE m.chat_jid = chats.jid AND m.is_edited = 1) " +
            "WHERE has_deleted_messages = 1 OR has_edited_messages = 1"
    )
    suspend fun refreshChatHistoryFlags()

    @Query("DELETE FROM message_edits WHERE message_id IN (SELECT id FROM messages WHERE chat_jid = :chatJid)")
    suspend fun deleteMessageEditsForChat(chatJid: String)

    @Query("UPDATE messages SET is_edited = 0, edited_at = 0 WHERE is_edited = 1")
    suspend fun clearAllEditedFlags()

    @Query("UPDATE messages SET is_edited = 0, edited_at = 0 WHERE is_edited = 1 AND chat_jid = :chatJid")
    suspend fun clearEditedFlagsForChat(chatJid: String)

    @Query("UPDATE chats SET has_deleted_messages = 0 WHERE has_deleted_messages = 1")
    suspend fun clearAllChatDeletedFlags()

    @Query("UPDATE chats SET has_edited_messages = 0 WHERE has_edited_messages = 1")
    suspend fun clearAllChatEditedFlags()

    @Query("UPDATE chats SET has_deleted_messages = 0, has_edited_messages = 0 WHERE jid = :chatJid")
    suspend fun clearChatHistoryFlags(chatJid: String)

    @Query("DELETE FROM group_receipts WHERE message_id = :messageId")
    suspend fun deleteReceiptsForMessage(messageId: String)

    @Query("SELECT COUNT(*) FROM messages WHERE local_media_path = :mediaPath")
    suspend fun countMediaPathReferences(mediaPath: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE chat_jid = :chatJid AND is_deleted_by_sender = 1)")
    suspend fun hasAnyDeletedMessage(chatJid: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE chat_jid = :chatJid AND is_edited = 1)")
    suspend fun hasAnyEditedMessage(chatJid: String): Boolean

    @Query("DELETE FROM chats WHERE jid = :chatJid")
    suspend fun deleteChatRow(chatJid: String)

    @Query(
        "UPDATE chats SET last_message_preview = substr(:preview, 1, $CHAT_PREVIEW_MAX_CHARS), last_message_type = :type, last_message_timestamp = :timestamp, unread_count = :unreadCount, last_message_sender_name = '' WHERE jid = :chatJid"
    )
    suspend fun updateChatPreviewAfterClear(
        chatJid: String,
        preview: String,
        type: String,
        timestamp: Long,
        unreadCount: Int
    )

    @Query(
        """
        UPDATE chats SET name = :name
        WHERE jid = :jid
          AND (
            name = ''
            OR name IN ('.', '..', '...', '-', '_', '~')
            OR name = jid
            OR (instr(jid, '@') > 1 AND (name = substr(jid, 1, instr(jid, '@') - 1) OR name = '+' || substr(jid, 1, instr(jid, '@') - 1)))
            OR (name LIKE '+%' AND :name NOT LIKE '+%')
            OR :overwrite = 1
          )
        """
    )
    suspend fun updateChatName(jid: String, name: String, overwrite: Boolean = false)

    @Query(
        """
        SELECT * FROM messages
        WHERE chat_jid = :chatJid
          AND msg_type = 'CALL'
          AND body LIKE '%|Incoming call'
          AND ABS(timestamp - :targetTs) <= :windowMs
        ORDER BY ABS(timestamp - :targetTs) ASC
        LIMIT 1
        """
    )
    suspend fun findPlaceholderCallMessage(
        chatJid: String,
        targetTs: Long,
        windowMs: Long = 120_000L
    ): MessageEntity?

    @Query(
        """
        UPDATE messages
        SET body = :body,
            duration_sec = :durationSec,
            is_from_me = :isFromMe
        WHERE id = :messageId
        """
    )
    suspend fun updateCallMessageDetails(
        messageId: String,
        body: String,
        durationSec: Int,
        isFromMe: Boolean
    )

    /** Saves a last seen time unless a newer one is already saved. */
    @Query("UPDATE chats SET last_seen = :lastSeen WHERE jid = :jid AND last_seen < :lastSeen")
    suspend fun raiseLastSeen(jid: String, lastSeen: Long)

    /**
     * Saves queued last seen times in one transaction, so the chat list reloads once for the
     * whole batch (Part A3.6). Online and typing aren't saved at all; see ChatLiveState.
     */
    @Transaction
    suspend fun saveLastSeenTimes(times: Map<String, Long>) {
        for ((jid, lastSeen) in times) raiseLastSeen(jid, lastSeen)
    }

    /** Clears online flags saved by builds before Part A3.6. Nothing reads them anymore. */
    @Query("UPDATE chats SET is_online = 0 WHERE is_online = 1")
    suspend fun clearAllOnline()

    /** Clears typing states saved by builds before Part A3.6. Nothing reads them anymore. */
    @Query("UPDATE chats SET chat_presence = '' WHERE chat_presence != ''")
    suspend fun clearAllChatPresence()

    @Query("UPDATE messages SET audio_transcript = NULL WHERE audio_transcript LIKE '[Offline Acoustic Engine%' OR audio_transcript LIKE '[Whisper.cpp Local%'")
    suspend fun clearFakeTranscripts()

    @Query("DELETE FROM chats WHERE jid IN ('15550192834@s.whatsapp.net', '15550198811@s.whatsapp.net', '120363044556677889@g.us', '15550000463@s.whatsapp.net')")
    suspend fun deleteShowcaseChats()

    @Query("DELETE FROM messages WHERE chat_jid IN ('15550192834@s.whatsapp.net', '15550198811@s.whatsapp.net', '120363044556677889@g.us', '15550000463@s.whatsapp.net')")
    suspend fun deleteShowcaseMessages()

    @Query("DELETE FROM statuses WHERE sender_jid IN ('15550192834@s.whatsapp.net', '15550198811@s.whatsapp.net') OR id IN ('st_elena_1', 'st_marcus_1')")
    suspend fun deleteShowcaseStatuses()

    @Query(
        """
        DELETE FROM chats
        WHERE is_group = 0
          AND is_community_parent = 0
          AND jid NOT LIKE '%@newsletter'
          AND (
            jid = 'status@broadcast'
            OR jid LIKE '%@broadcast'
            OR name LIKE '@%'
            OR jid LIKE 'hanzalaramzan%'
            OR (
                last_message_preview = ''
                AND (last_message_id IS NULL OR last_message_id = '')
                AND NOT EXISTS (
                    SELECT 1 FROM messages m WHERE m.chat_jid = chats.jid
                )
            )
          )
        """
    )
    suspend fun cleanupEmptyProtocolChats()

    @Query("DELETE FROM messages WHERE msg_type = 'UNKNOWN' AND body = '' AND is_view_once = 0 AND (local_media_path IS NULL OR local_media_path = '')")
    suspend fun deleteEmptyUnknownMessages()

    @Query(
        """
        UPDATE messages
        SET sender_name = CASE
                WHEN sender_name LIKE '%@g.us' OR sender_name = chat_jid OR (instr(chat_jid, '@') > 1 AND sender_name = substr(chat_jid, 1, instr(chat_jid, '@') - 1)) THEN ''
                ELSE sender_name
            END,
            sender_jid = ''
        WHERE sender_jid LIKE '%@g.us'
        """
    )
    suspend fun clearGroupJidSendersOnMessages()

    @Query(
        """
        UPDATE messages
        SET sender_jid = CASE
                WHEN (sender_jid = '' OR sender_jid LIKE '%@g.us') AND :senderJid != '' AND :senderJid NOT LIKE '%@g.us' THEN :senderJid
                ELSE sender_jid
            END,
            sender_name = CASE
                WHEN (:senderName != '' AND :senderName != 'Participant') AND (
                    sender_name = '' OR sender_name = 'Participant' OR sender_name LIKE '%@g.us'
                    OR (:chatJidUser != '' AND sender_name = :chatJidUser)
                    OR (sender_jid != '' AND sender_name = sender_jid)
                ) THEN :senderName
                ELSE sender_name
            END
        WHERE id = :messageId
        """
    )
    suspend fun backfillMessageSenderIfMissing(
        messageId: String,
        chatJidUser: String,
        senderJid: String,
        senderName: String
    )

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_from_me = 0
          AND msg_type != 'SYSTEM'
          AND msg_type != 'CALL'
          AND timestamp >= :minTimestamp
          AND (sender_jid = '' OR sender_jid LIKE '%@g.us')
          AND (sender_name = '' OR sender_name = 'Participant')
        ORDER BY timestamp DESC, id DESC
        LIMIT 1
        """
    )
    suspend fun getLatestBlankSenderGroupMessage(chatJid: String, minTimestamp: Long): MessageEntity?

    @Query(
        """
        UPDATE chats
        SET last_message_sender_name = ''
        WHERE last_message_sender_name != ''
          AND (
            last_message_sender_name = jid
            OR last_message_sender_name LIKE '%@g.us'
            OR (instr(jid, '@') > 1 AND last_message_sender_name = substr(jid, 1, instr(jid, '@') - 1))
            OR (last_message_sender_name GLOB '[0-9]*-[0-9]*' AND length(last_message_sender_name) >= 16)
          )
        """
    )
    suspend fun clearGroupJidChatSenderPreviews()

    // Skips a row that already has the name: a messages write also rewrites its search entry (Part A3.8).
    @Query("UPDATE messages SET sender_name = :senderName WHERE id = :messageId AND sender_name != :senderName")
    suspend fun updateMessageSenderName(messageId: String, senderName: String)

    @Query("UPDATE chats SET last_message_sender_name = :senderName WHERE jid = :chatJid AND last_message_sender_name != :senderName")
    suspend fun updateChatLastSenderName(chatJid: String, senderName: String)

    @Query("UPDATE chats SET last_message_preview = 'Photo', last_message_type = 'VIEW_ONCE_IMAGE' WHERE last_message_preview LIKE 'View once media%' OR last_message_preview LIKE 'View once image%' OR last_message_preview LIKE 'View once text%' OR last_message_preview = 'View once photo'")
    suspend fun normalizeViewOncePreviews()

    suspend fun upsertSyncedNewsletters(channels: List<ChatEntity>) {
        runChunkedBulkWrites(channels, BULK_DB_TX_BATCH_SIZE) { chunk ->
            upsertSyncedNewslettersChunk(chunk)
        }
    }

    @Transaction
    suspend fun upsertSyncedNewslettersChunk(channels: List<ChatEntity>) {
        for (ch in channels) {
            val existing = getChat(ch.jid)
            if (existing == null) {
                upsertChat(ch)
            } else {
                val jidUser = ch.jid.substringBefore("@")
                val resolvedName = if (ch.name.isNotBlank() && ch.name != ch.jid && ch.name != jidUser) {
                    ch.name
                } else {
                    existing.name
                }
                upsertChat(
                    existing.copy(
                        name = resolvedName,
                        aboutText = ch.aboutText.ifBlank { existing.aboutText },
                        avatarPath = ch.avatarPath?.takeIf { it.isNotBlank() } ?: existing.avatarPath,
                        isMuted = ch.isMuted || existing.isMuted,
                        lastMessagePreview = existing.lastMessagePreview.ifBlank { ch.aboutText }
                    )
                )
            }
        }
    }

    suspend fun upsertSyncedGroups(groups: List<ChatEntity>) {
        runChunkedBulkWrites(groups, BULK_DB_TX_BATCH_SIZE) { chunk ->
            upsertSyncedGroupsChunk(chunk)
        }
    }

    @Transaction
    suspend fun upsertSyncedGroupsChunk(groups: List<ChatEntity>) {
        for (group in groups) {
            val existing = getChat(group.jid)
            if (existing == null) {
                upsertChat(group)
            } else {
                val jidUser = group.jid.substringBefore("@")
                val resolvedName = if (group.name.isNotBlank() && group.name != group.jid && group.name != jidUser) {
                    group.name
                } else {
                    existing.name
                }
                upsertChat(
                    existing.copy(
                        name = resolvedName,
                        aboutText = group.aboutText.ifBlank { existing.aboutText },
                        isGroup = true,
                        isCommunityParent = group.isCommunityParent || existing.isCommunityParent,
                        parentGroupJid = group.parentGroupJid.ifBlank { existing.parentGroupJid },
                        isDefaultSubgroup = group.isDefaultSubgroup || existing.isDefaultSubgroup,
                        ephemeralDuration = if (group.ephemeralDuration > 0) group.ephemeralDuration else existing.ephemeralDuration
                    )
                )
            }
        }
    }

    @Query("SELECT * FROM chats WHERE last_message_preview = '' OR last_message_type IN ('UNKNOWN', '')")
    suspend fun getChatsWithBlankPreview(): List<ChatEntity>

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp DESC, id DESC LIMIT 1")
    suspend fun getLatestMessageForChat(chatJid: String): MessageEntity?

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getMessagesForChat(chatJid: String, limit: Int = 500): List<MessageEntity>

    /** Paged ascending reader for chat export so large chats never load all rows into RAM (#645). */
    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp ASC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun getMessagesForChatPageAsc(chatJid: String, limit: Int, offset: Int): List<MessageEntity>

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = :chatJid AND timestamp > :afterTimestamp ORDER BY timestamp ASC LIMIT 1")
    suspend fun getNextNewerMessage(chatJid: String, afterTimestamp: Long): MessageEntity?

    /** Oldest message in a chat that WhatsApp knows about (skips call logs and local-only rows). */
    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid AND msg_type NOT IN ('CALL', 'SYSTEM')
          AND id NOT LIKE 'LOCAL!_%' ESCAPE '!' AND id NOT LIKE 'MEDIA!_%' ESCAPE '!'
        ORDER BY timestamp ASC, id ASC LIMIT 1
        """
    )
    suspend fun getOldestServerMessage(chatJid: String): MessageEntity?

    @Query("SELECT MIN(timestamp) FROM messages WHERE chat_jid = :chatJid")
    fun observeOldestTimestamp(chatJid: String): Flow<Long?>

    @Query("SELECT * FROM messages WHERE msg_type = 'CALL' ORDER BY timestamp DESC LIMIT :limit")
    fun observeCallLogs(limit: Int = 200): Flow<List<MessageEntity>>

    @Query("UPDATE chats SET avatar_path = :avatarPath WHERE jid = :jid")
    suspend fun updateChatAvatar(jid: String, avatarPath: String)

    @Query(
        """
        SELECT sender_name FROM messages
        WHERE chat_jid = :chatJid
          AND is_from_me = 0
          AND sender_name != ''
          AND sender_name != :chatJid
          AND sender_name != CASE
              WHEN instr(:chatJid, '@') > 1 THEN substr(:chatJid, 1, instr(:chatJid, '@') - 1)
              ELSE :chatJid
          END
        ORDER BY timestamp DESC, id DESC LIMIT 1
        """
    )
    suspend fun getLatestIncomingSenderName(chatJid: String): String?

    @Query(
        """
        UPDATE messages SET sender_name = :name
        WHERE sender_jid = :jid
          AND (sender_name = '' OR sender_name = :jid OR sender_name = :jidUser)
        """
    )
    suspend fun updateSenderNameForJid(jid: String, jidUser: String, name: String)

    @Query("UPDATE chats SET about_text = :aboutText WHERE jid = :jid")
    suspend fun updateChatAbout(jid: String, aboutText: String)

    @Query("UPDATE chats SET ephemeral_duration = :ephemeralSec WHERE jid = :jid")
    suspend fun updateChatEphemeralDuration(jid: String, ephemeralSec: Int)

    @Query(
        """
        SELECT id FROM messages
        WHERE is_ephemeral = 1
          AND ephemeral_duration > 0
          AND (CASE WHEN ephemeral_start > 0 THEN ephemeral_start ELSE timestamp END) + (CAST(ephemeral_duration AS INTEGER) * 1000) <= :nowMs
        LIMIT :limit
        """
    )
    suspend fun getExpiredEphemeralMessageIds(nowMs: Long, limit: Int = 500): List<String>

    @Query(
        """
        SELECT MIN((CASE WHEN ephemeral_start > 0 THEN ephemeral_start ELSE timestamp END) + (CAST(ephemeral_duration AS INTEGER) * 1000))
        FROM messages
        WHERE is_ephemeral = 1
          AND ephemeral_duration > 0
        """
    )
    suspend fun getNextEphemeralExpiryMs(): Long?

    // Chat timeline pages (Part A3.5), read by [MessageKeysetPagingSource]. Each page starts right
    // after a known message, by (timestamp, id), so pages never overlap or skip, however many
    // messages land meanwhile. `timestamp <= :t` lets SQLite seek the (chat_jid, timestamp, id)
    // index; the OR only settles ties on the same timestamp. Rows are slim (Part A3.4).

    /** The newest [limit] messages of a chat, newest first. */
    @Query("SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun newestMessageRows(chatJid: String, limit: Int): List<MessageRow>

    /** Up to [limit] messages strictly older than ([timestamp], [id]), newest first. */
    @Query(
        "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = :chatJid " +
            "AND timestamp <= :timestamp AND (timestamp < :timestamp OR id < :id) " +
            "ORDER BY timestamp DESC, id DESC LIMIT :limit"
    )
    suspend fun olderMessageRows(chatJid: String, timestamp: Long, id: String, limit: Int): List<MessageRow>

    /** Up to [limit] messages at or older than ([timestamp], [id]), newest first. */
    @Query(
        "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = :chatJid " +
            "AND timestamp <= :timestamp AND (timestamp < :timestamp OR id <= :id) " +
            "ORDER BY timestamp DESC, id DESC LIMIT :limit"
    )
    suspend fun messageRowsAtOrOlder(chatJid: String, timestamp: Long, id: String, limit: Int): List<MessageRow>

    /** Up to [limit] messages strictly newer than ([timestamp], [id]), OLDEST first. */
    @Query(
        "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = :chatJid " +
            "AND timestamp >= :timestamp AND (timestamp > :timestamp OR id > :id) " +
            "ORDER BY timestamp ASC, id ASC LIMIT :limit"
    )
    suspend fun newerMessageRows(chatJid: String, timestamp: Long, id: String, limit: Int): List<MessageRow>

    /** Where a message sits in its chat's timeline, or null if it isn't stored in that chat. */
    @Query("SELECT timestamp, id FROM messages WHERE id = :messageId AND chat_jid = :chatJid LIMIT 1")
    suspend fun getMessageKeyInChat(chatJid: String, messageId: String): MessageKey?

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecentMessages(chatJid: String, limit: Int = 200): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_pinned = 1
          AND (pinned_until = 0 OR pinned_until > :now)
        ORDER BY pinned_at DESC
        LIMIT 3
        """
    )
    fun observePinnedMessages(chatJid: String, now: Long = System.currentTimeMillis()): Flow<List<MessageEntity>>

    @Query("UPDATE messages SET is_pinned = :isPinned, pinned_at = :pinnedAt, pinned_until = :pinnedUntil WHERE id = :messageId")
    suspend fun updateMessagePinnedStatus(messageId: String, isPinned: Boolean, pinnedAt: Long, pinnedUntil: Long)

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_view_once = 0
          AND msg_type IN ('IMAGE', 'VIDEO', 'GIF')
          AND local_media_path IS NOT NULL
          AND local_media_path != ''
        ORDER BY timestamp ASC, id ASC
        LIMIT :limit
        """
    )
    fun observeChatGalleryMedia(chatJid: String, limit: Int = 500): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_view_once = 0
          AND is_deleted_by_sender = 0
          AND msg_type IN ('IMAGE', 'VIDEO', 'GIF')
        ORDER BY timestamp DESC, id DESC
        LIMIT 400
        """
    )
    fun observeChatMediaWallItems(chatJid: String): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_view_once = 0
          AND is_deleted_by_sender = 0
          AND (
              msg_type = 'DOCUMENT'
              OR LOWER(mime_type) LIKE 'application/%'
              OR (file_size > 0 AND msg_type = 'TEXT')
          )
        ORDER BY timestamp DESC, id DESC
        LIMIT 300
        """
    )
    fun observeChatDocumentMessages(chatJid: String): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_view_once = 0
          AND is_deleted_by_sender = 0
          AND (
              LOWER(body) LIKE '%http://%'
              OR LOWER(body) LIKE '%https://%'
              OR LOWER(body) LIKE '%www.%'
          )
        ORDER BY timestamp DESC, id DESC
        LIMIT 300
        """
    )
    fun observeChatLinkMessages(chatJid: String): Flow<List<MessageEntity>>

    /** One message with its big text columns capped (see [SAFE_MESSAGE_COLUMNS]). Use [getMessage]. */
    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageCapped(messageId: String): MessageEntity?

    @Query(
        "SELECT length(body) AS body, length(audio_transcript) AS audio_transcript, " +
            "length(quoted_body) AS quoted_body, length(interactive_json) AS interactive_json " +
            "FROM messages WHERE id = :messageId LIMIT 1"
    )
    suspend fun getMessageTextLengths(messageId: String): MessageTextLengths?

    @Query("SELECT substr(audio_transcript, :startPos, :length) FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageTranscriptChunk(messageId: String, startPos: Int, length: Int): String?

    @Query("SELECT substr(quoted_body, :startPos, :length) FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageQuotedBodyChunk(messageId: String, startPos: Int, length: Int): String?

    @Query("SELECT substr(interactive_json, :startPos, :length) FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageInteractiveChunk(messageId: String, startPos: Int, length: Int): String?

    /** True if a message with this id is stored, without reading any of it. */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE id = :messageId)")
    suspend fun messageExists(messageId: String): Boolean

    /**
     * The whole stored message, with every text column complete (Part A3.4).
     *
     * Small rows come back in one read. A column longer than the CursorWindow-safe cap is read
     * again in chunks, so even a multi-MB text never crosses the 2 MB CursorWindow in one piece.
     * Every read-modify-write must start here: saving a capped copy would cut the stored text.
     */
    suspend fun getMessage(messageId: String): MessageEntity? {
        val capped = getMessageCapped(messageId) ?: return null
        // A Kotlin string is never shorter than its SQLite character count, so anything under a cap
        // here wasn't cut. Most messages stop here with a single read (history sync calls this a lot).
        val maybeCut = capped.body.length >= CURSOR_WINDOW_SAFE_BODY_CHARS ||
            (capped.audioTranscript?.length ?: 0) >= CURSOR_WINDOW_SAFE_BODY_CHARS ||
            (capped.quotedBody?.length ?: 0) >= SAFE_QUOTED_BODY_CHARS ||
            capped.interactiveJson.length >= CURSOR_WINDOW_SAFE_BODY_CHARS
        if (!maybeCut) return capped
        val lengths = getMessageTextLengths(messageId) ?: return capped
        var full = capped
        if (lengths.body > CURSOR_WINDOW_SAFE_BODY_CHARS) {
            full = full.copy(body = readTextInChunks(lengths.body) { pos, n -> getMessageBodyChunk(messageId, pos, n) })
        }
        if ((lengths.audioTranscript ?: 0) > CURSOR_WINDOW_SAFE_BODY_CHARS) {
            full = full.copy(
                audioTranscript = readTextInChunks(lengths.audioTranscript ?: 0) { pos, n ->
                    getMessageTranscriptChunk(messageId, pos, n)
                }
            )
        }
        if ((lengths.quotedBody ?: 0) > SAFE_QUOTED_BODY_CHARS) {
            full = full.copy(
                quotedBody = readTextInChunks(lengths.quotedBody ?: 0) { pos, n ->
                    getMessageQuotedBodyChunk(messageId, pos, n)
                }
            )
        }
        if (lengths.interactiveJson > CURSOR_WINDOW_SAFE_BODY_CHARS) {
            full = full.copy(
                interactiveJson = readTextInChunks(lengths.interactiveJson) { pos, n ->
                    getMessageInteractiveChunk(messageId, pos, n)
                }
            )
        }
        return full
    }

    /** Exact character length of a message's stored body without loading it into CursorWindow. */
    @Query("SELECT length(body) FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageBodyLength(messageId: String): Int?

    /** 1-based SQLite `substr` chunk reader so even multi-MB bodies can be read safely in chunks. */
    @Query("SELECT substr(body, :startPos, :length) FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageBodyChunk(messageId: String, startPos: Int, length: Int): String?

    @Query("SELECT DISTINCT sender_jid FROM messages WHERE chat_jid = :chatJid AND sender_jid != '' LIMIT :limit")
    suspend fun getDistinctSenders(chatJid: String, limit: Int = 1024): List<String>

    @Query("SELECT COUNT(*) FROM messages WHERE chat_jid = :chatJid")
    suspend fun countMessagesInChat(chatJid: String): Int

    @Query(
        """
        SELECT id FROM messages
        WHERE chat_jid = :chatJid AND is_from_me = 0 AND delivery_status != 'READ' AND delivery_status != 'PLAYED'
        ORDER BY timestamp DESC, id DESC
        LIMIT 25
        """
    )
    suspend fun getUnreadIncomingIds(chatJid: String): List<String>

    @Query(
        """
        SELECT id, sender_jid FROM messages
        WHERE chat_jid = :chatJid AND is_from_me = 0 AND delivery_status != 'READ' AND delivery_status != 'PLAYED'
        ORDER BY timestamp DESC, id DESC
        LIMIT 25
        """
    )
    suspend fun getUnreadIncomingTuples(chatJid: String): List<UnreadMessageSenderTuple>

    @Query(
        """
        SELECT id, sender_jid FROM messages
        WHERE chat_jid = :chatJid AND is_from_me = 0
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentIncomingTuplesForRead(chatJid: String, limit: Int = 15): List<UnreadMessageSenderTuple>

    /** Unread messages from others at or before [upToTs], newest first, for "Mark read up to here" (#768). */
    @Query(
        """
        SELECT id, sender_jid FROM messages
        WHERE chat_jid = :chatJid AND is_from_me = 0 AND msg_type != 'SYSTEM'
          AND delivery_status != 'READ' AND delivery_status != 'PLAYED'
          AND timestamp <= :upToTs
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getUnreadIncomingTuplesUpTo(chatJid: String, upToTs: Long, limit: Int): List<UnreadMessageSenderTuple>

    /**
     * The newest messages from others at or before [upToTs], read or not. Ghost mode marks
     * messages read here without telling the sender, so these still need a receipt.
     */
    @Query(
        """
        SELECT id, sender_jid FROM messages
        WHERE chat_jid = :chatJid AND is_from_me = 0 AND msg_type != 'SYSTEM'
          AND timestamp <= :upToTs
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentIncomingTuplesUpTo(chatJid: String, upToTs: Long, limit: Int): List<UnreadMessageSenderTuple>

    @Query(
        """
        SELECT id FROM messages
        WHERE chat_jid = :chatJid
          AND is_from_me = 0
          AND msg_type != 'SYSTEM'
          AND NOT (
              msg_type = 'UNKNOWN'
              AND body = ''
              AND (local_media_path IS NULL OR local_media_path = '')
              AND is_view_once = 0
              AND is_deleted_by_sender = 0
          )
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentVisibleIncomingIds(chatJid: String, limit: Int): List<String>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid
          AND is_view_once = 0
          AND view_once_state != 'STRIPPED'
          AND (local_media_path IS NULL OR local_media_path = '')
          AND (
              msg_type IN ('IMAGE', 'STICKER', 'PTT', 'AUDIO', 'VIDEO', 'DOCUMENT')
              OR LOWER(mime_type) LIKE 'image/%'
              OR LOWER(mime_type) LIKE 'video/%'
              OR LOWER(mime_type) LIKE 'audio/%'
              OR LOWER(mime_type) LIKE 'application/%'
          )
        ORDER BY timestamp DESC
        LIMIT :limit
        """
    )
    suspend fun getUndownloadedMediaMessages(chatJid: String, limit: Int = 30): List<MessageEntity>

    @Query(
        """
        SELECT * FROM messages
        WHERE msg_type = 'STICKER'
          AND is_from_me = 1
          AND local_media_path IS NOT NULL
          AND local_media_path != ''
        GROUP BY COALESCE(NULLIF(media_sha256, ''), local_media_path)
        ORDER BY timestamp DESC
        LIMIT 120
        """
    )
    fun observeRecentStickers(): Flow<List<MessageEntity>>

    /** GIFs on the phone, for the GIF tab. Those in locked chats stay out of it. */
    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE msg_type = 'GIF'
          AND is_view_once = 0
          AND is_deleted_by_sender = 0
          AND local_media_path IS NOT NULL
          AND local_media_path != ''
          AND chat_jid NOT IN (SELECT jid FROM chats WHERE is_locked = 1)
        GROUP BY COALESCE(NULLIF(media_sha256, ''), local_media_path)
        ORDER BY timestamp DESC
        LIMIT 90
        """
    )
    fun observeRecentGifs(): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE msg_type = 'STICKER'
          AND local_media_path IS NOT NULL
          AND local_media_path != ''
        GROUP BY COALESCE(NULLIF(media_sha256, ''), local_media_path)
        ORDER BY timestamp DESC
        LIMIT :limit
        """
    )
    fun observeAllLocalStickers(limit: Int = 300): Flow<List<MessageEntity>>

    /**
     * Marks the chat's unread messages from others as read. Only unread ones are written: every
     * written message also rewrites its search index entry, and this used to rewrite every
     * message you ever got in the chat each time you opened it (Part A3.7).
     */
    @Query(
        """
        UPDATE messages SET delivery_status = 'READ'
        WHERE chat_jid = :chatJid AND is_from_me = 0
          AND delivery_status != 'PLAYED' AND delivery_status != 'READ'
        """
    )
    suspend fun markIncomingLocallyRead(chatJid: String): Int

    /** Of [ids], the messages from others not read yet (Part A5 read receipts). */
    @Query(
        """
        SELECT id FROM messages
        WHERE id IN (:ids) AND is_from_me = 0
          AND delivery_status != 'READ' AND delivery_status != 'PLAYED'
        LIMIT 1000
        """
    )
    suspend fun filterUnreadIncomingIds(ids: List<String>): List<String>

    /** Marks these messages from others read once their read receipt went out (Part A5). */
    @Query(
        """
        UPDATE messages
        SET delivery_status = 'READ',
            read_at = CASE WHEN read_at = 0 THEN :readTs ELSE read_at END
        WHERE id IN (:ids) AND is_from_me = 0
          AND delivery_status != 'READ' AND delivery_status != 'PLAYED'
        """
    )
    suspend fun markIncomingReadByIds(ids: List<String>, readTs: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessagesIgnore(messages: List<MessageEntity>)

    /** WhatsApp also sent an HD copy of these photos/videos; the copy itself is hidden (#412). */
    @Query("UPDATE messages SET has_hd_copy = 1 WHERE id IN (:messageIds) AND has_hd_copy = 0")
    suspend fun markHasHdCopy(messageIds: List<String>)

    /** Writes [message] as given, status included. Use [upsertMessage]. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplaceMessage(message: MessageEntity)

    @Query("SELECT delivery_status, delivered_at, read_at, played_at FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getDeliveryState(messageId: String): MessageDeliveryState?

    /**
     * Saves [message] whole, except that its ticks never go backwards (Part A4.7): a message
     * saved again (an echo of your own, a history sync, an edit, a copy read before a receipt
     * landed) keeps the furthest status it reached and the first time it was delivered, read and
     * played. That holds for incoming ones too, so a message you read never turns unread again.
     * Moving between waiting and not sent goes through [markUnsent].
     */
    @Transaction
    suspend fun upsertMessage(message: MessageEntity) {
        val stored = getDeliveryState(message.id)
        insertOrReplaceMessage(if (stored == null) message else message.keepingDeliveryProgress(stored))
    }

    @Query(
        """
        UPDATE messages
        SET local_media_path = :localPath,
            media_sha256 = :sha256,
            file_size = CASE WHEN :fileSize > 0 THEN :fileSize ELSE file_size END,
            waveform_csv = CASE WHEN :waveformCsv != '' THEN :waveformCsv ELSE waveform_csv END,
            view_once_state = CASE WHEN is_view_once = 1 AND view_once_state != 'STRIPPED' THEN 'AVAILABLE' ELSE view_once_state END
        WHERE id = :messageId
        """
    )
    suspend fun updateMessageMedia(
        messageId: String,
        localPath: String,
        sha256: String,
        fileSize: Long,
        waveformCsv: String
    )

    @Query("UPDATE messages SET waveform_csv = :waveformCsv WHERE id = :messageId")
    suspend fun updateWaveform(messageId: String, waveformCsv: String)

    @Query("UPDATE messages SET audio_transcript = :transcript WHERE id = :messageId")
    suspend fun updateAudioTranscript(messageId: String, transcript: String)

    @Query(
        """
        UPDATE messages
        SET delivery_status = CASE
                WHEN (CASE delivery_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) < :newRank
                THEN :status
                ELSE delivery_status
            END,
            delivered_at = CASE WHEN :newRank >= 2 AND delivered_at = 0 THEN :receiptTs ELSE delivered_at END,
            read_at = CASE WHEN :newRank >= 3 AND read_at = 0 THEN :receiptTs ELSE read_at END,
            played_at = CASE WHEN :newRank >= 4 AND played_at = 0 THEN :receiptTs ELSE played_at END
        WHERE id = :messageId
          AND (
            (CASE delivery_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) < :newRank
            OR (:newRank >= 2 AND delivered_at = 0)
            OR (:newRank >= 3 AND read_at = 0)
            OR (:newRank >= 4 AND played_at = 0)
          )
        """
    )
    suspend fun updateMessageDeliveryStatusIfHigher(
        messageId: String,
        status: String,
        newRank: Int,
        receiptTs: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE chats SET last_message_status = :status
        WHERE last_message_id = :messageId
          AND (CASE last_message_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) < :newRank
        """
    )
    suspend fun updateChatLastMessageStatusIfHigher(messageId: String, status: String, newRank: Int)

    /**
     * A message of ours that was delivered/read means the ones we sent before it in that chat
     * were too. Lifts older own messages still on one tick (never touches pending or failed ones).
     */
    @Query(
        """
        UPDATE messages SET delivery_status = :status
        WHERE chat_jid = :chatJid AND is_from_me = 1 AND timestamp <= :upToTs
          AND (CASE delivery_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) BETWEEN 1 AND :newRank - 1
        """
    )
    suspend fun promoteOlderOwnStatuses(chatJid: String, upToTs: Long, status: String, newRank: Int)

    @Query(
        """
        UPDATE chats SET last_message_status = :status
        WHERE jid = :chatJid AND last_message_from_me = 1 AND last_message_timestamp <= :upToTs
          AND (CASE last_message_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) BETWEEN 1 AND :newRank - 1
        """
    )
    suspend fun promoteChatLastOwnStatus(chatJid: String, upToTs: Long, status: String, newRank: Int)

    @Query(
        """
        UPDATE messages
        SET delivery_status = :status,
            delivered_at = CASE WHEN :newRank >= 2 AND delivered_at = 0 THEN :receiptTs ELSE delivered_at END,
            read_at = CASE WHEN :newRank >= 3 AND read_at = 0 THEN :receiptTs ELSE read_at END,
            played_at = CASE WHEN :newRank >= 4 AND played_at = 0 THEN :receiptTs ELSE played_at END
        WHERE chat_jid = :chatJid
          AND is_from_me = 1
          AND timestamp <= :maxTs
          AND delivery_status NOT IN ('PENDING', 'FAILED')
          AND (CASE delivery_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) < :newRank
        """
    )
    suspend fun markDmOutgoingStatusUpTo(
        chatJid: String,
        maxTs: Long,
        status: String,
        newRank: Int,
        receiptTs: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE chats SET last_message_status = :status
        WHERE jid = :chatJid
          AND last_message_from_me = 1
          AND last_message_timestamp <= :maxTs
          AND last_message_status NOT IN ('PENDING', 'FAILED')
          AND (CASE last_message_status WHEN 'PLAYED' THEN 4 WHEN 'READ' THEN 3 WHEN 'DELIVERED' THEN 2 WHEN 'SENT' THEN 1 ELSE 0 END) < :newRank
        """
    )
    suspend fun markDmChatLastStatusIfHigher(chatJid: String, maxTs: Long, status: String, newRank: Int)

    // ---- Outbox: messages sent while offline (see MessageOutbox) ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutbox(row: OutboxEntity)

    @Query("SELECT * FROM outbox ORDER BY created_at ASC, rowid ASC")
    suspend fun getOutbox(): List<OutboxEntity>

    /** Chats with messages waiting to go out (Part A4.2: one send lane each). */
    @Query("SELECT DISTINCT chat_jid FROM outbox LIMIT 5000")
    suspend fun getOutboxChats(): List<String>

    /**
     * [chatJid]'s waiting messages in the order they were written, as the chat shows them. A
     * photo whose file took a while to prepare was queued late but still goes before the text
     * written after it.
     */
    @Query(
        "SELECT o.* FROM outbox o LEFT JOIN messages m ON m.id = o.message_id " +
            "WHERE o.chat_jid = :chatJid " +
            "ORDER BY COALESCE(m.timestamp, o.created_at) ASC, o.created_at ASC, o.rowid ASC LIMIT 1000"
    )
    suspend fun getOutboxForChat(chatJid: String): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE message_id = :messageId")
    suspend fun getOutboxRow(messageId: String): OutboxEntity?

    @Query("DELETE FROM outbox WHERE message_id = :messageId")
    suspend fun deleteOutboxRow(messageId: String)

    @Query("UPDATE outbox SET attempts = :attempts, last_error = :lastError WHERE message_id = :messageId")
    suspend fun updateOutboxAttempt(messageId: String, attempts: Int, lastError: String)

    /** The message went out to WhatsApp; keeps the first time. */
    @Query("UPDATE outbox SET sent_at = :sentAt WHERE message_id = :messageId AND sent_at = 0")
    suspend fun markOutboxWritten(messageId: String, sentAt: Long)

    @Query("UPDATE outbox SET payload_json = :payloadJson WHERE message_id = :messageId")
    suspend fun updateOutboxPayload(messageId: String, payloadJson: String)

    // Durable orphan table for edits, deletes, reactions, and pins arriving before their message (Part A2.8).
    @Insert
    suspend fun insertOrphanEvent(event: OrphanEventEntity): Long

    @Query("SELECT * FROM orphan_events WHERE target_message_id = :targetMessageId ORDER BY id ASC")
    suspend fun getOrphanEventsForMessage(targetMessageId: String): List<OrphanEventEntity>

    @Query("SELECT DISTINCT target_message_id FROM orphan_events WHERE target_message_id IN (:targetMessageIds)")
    suspend fun getOrphanTargetMessageIds(targetMessageIds: List<String>): List<String>

    @Query("DELETE FROM orphan_events WHERE target_message_id = :targetMessageId")
    suspend fun deleteOrphanEventsForMessage(targetMessageId: String)

    @Query("SELECT COUNT(*) FROM orphan_events")
    suspend fun countOrphanEvents(): Int

    @Query("DELETE FROM orphan_events WHERE created_at < :cutoffMs")
    suspend fun pruneOrphanEventsBefore(cutoffMs: Long)

    @Query(
        "DELETE FROM orphan_events WHERE id NOT IN (" +
            "SELECT id FROM orphan_events ORDER BY id DESC LIMIT :maxRows" +
            ")"
    )
    suspend fun trimOldestOrphanEvents(maxRows: Int)

    @Transaction
    suspend fun enqueueOrphanEventBounded(
        event: OrphanEventEntity,
        maxRows: Int = 2000,
        retentionMs: Long = 7L * 24 * 60 * 60 * 1000
    ) {
        insertOrphanEvent(event)
        val count = countOrphanEvents()
        if (count > maxRows) {
            val cutoff = event.createdAt - retentionMs
            if (cutoff > 0L) {
                pruneOrphanEventsBefore(cutoff)
            }
            if (countOrphanEvents() > maxRows) {
                trimOldestOrphanEvents(maxRows)
            }
        }
    }

    @Transaction
    suspend fun takeOrphanEventsForMessage(targetMessageId: String): List<OrphanEventEntity> {
        val pending = getOrphanEventsForMessage(targetMessageId)
        if (pending.isNotEmpty()) {
            deleteOrphanEventsForMessage(targetMessageId)
        }
        return pending
    }

    /** Between waiting (clock) and not sent (retry): both rank 0, so the rank-based updates can't do it. */
    @Query(
        "UPDATE messages SET delivery_status = :status " +
            "WHERE id = :messageId AND is_from_me = 1 AND delivery_status IN ('PENDING', 'FAILED')"
    )
    suspend fun setUnsentMessageStatus(messageId: String, status: String)

    @Query(
        "UPDATE chats SET last_message_status = :status " +
            "WHERE last_message_id = :messageId AND last_message_status IN ('PENDING', 'FAILED')"
    )
    suspend fun setUnsentChatLastStatus(messageId: String, status: String)

    /** Shows the message at once with a clock, and keeps what's needed to send it later. */
    @Transaction
    suspend fun enqueueOutgoingMessage(message: MessageEntity, row: OutboxEntity) {
        upsertIncomingMessageAndRefreshChat(
            message = message,
            chatNameHint = "",
            isGroup = message.chatJid.endsWith("@g.us"),
            incrementUnread = false
        )
        upsertOutbox(row)
    }

    /**
     * Part A4.1: [message] takes the place of the bubble shown while its file was prepared, at the
     * same time in the chat, and is queued to send. The bubble is overwritten as a whole, since
     * its type and album can change once the file is ready. False when the user deleted the
     * bubble in the meantime: then nothing is saved or queued.
     */
    @Transaction
    suspend fun enqueueReservedOutgoingMessage(message: MessageEntity, row: OutboxEntity): Boolean {
        val placeholder = getMessage(message.id) ?: return false
        val pending = message.copy(timestamp = placeholder.timestamp)
        upsertMessage(pending)
        upsertIncomingMessageAndRefreshChat(
            message = pending,
            chatNameHint = "",
            isGroup = pending.chatJid.endsWith("@g.us"),
            incrementUnread = false
        )
        upsertOutbox(row)
        return true
    }

    /** WhatsApp confirmed it has the message: one tick, and nothing left to send. */
    @Transaction
    suspend fun markOutboxSent(messageId: String) {
        deleteOutboxRow(messageId)
        updateDeliveryStatus(messageId, "SENT")
    }

    @Transaction
    suspend fun markUnsent(messageId: String, status: String) {
        setUnsentMessageStatus(messageId, status)
        setUnsentChatLastStatus(messageId, status)
    }

    @Transaction
    suspend fun updateDeliveryStatus(
        messageId: String,
        status: String,
        receiptTs: Long = System.currentTimeMillis()
    ) {
        val rank = deliveryRank(status)
        updateMessageDeliveryStatusIfHigher(messageId, status, rank, receiptTs)
        updateChatLastMessageStatusIfHigher(messageId, status, rank)
    }

    @Query("UPDATE messages SET reaction_summary = :summary WHERE id = :messageId")
    suspend fun updateReactionSummary(messageId: String, summary: String)

    @Query("SELECT * FROM message_reactions WHERE message_id = :messageId ORDER BY updated_at ASC, actor ASC")
    suspend fun getReactionsFor(messageId: String): List<MessageReactionEntity>

    @Query("SELECT * FROM message_reactions WHERE message_id = :messageId ORDER BY updated_at DESC, actor ASC")
    fun observeReactionsFor(messageId: String): Flow<List<MessageReactionEntity>>

    @Query(
        """
        SELECT mr.message_id AS message_id, mr.emoji AS emoji, COUNT(*) AS count
        FROM message_reactions mr
        INNER JOIN messages m ON m.id = mr.message_id
        WHERE m.chat_jid = :chatJid
        GROUP BY mr.message_id, mr.emoji
        ORDER BY MIN(mr.updated_at) ASC, mr.emoji ASC
        """
    )
    fun observeChatReactionCounts(chatJid: String): Flow<List<ChatReactionCountRow>>

    @Query("SELECT emoji FROM message_reactions WHERE message_id = :messageId AND actor = 'me' LIMIT 1")
    suspend fun getMyReaction(messageId: String): String?

    @Query("SELECT emoji FROM message_reactions WHERE message_id = :messageId AND actor = 'me' LIMIT 1")
    fun observeMyReaction(messageId: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReaction(reaction: MessageReactionEntity)

    @Query("DELETE FROM message_reactions WHERE message_id = :messageId AND actor = :actor")
    suspend fun deleteReaction(messageId: String, actor: String)

    @Query("SELECT reaction_summary FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getReactionSummary(messageId: String): String?

    @Query("DELETE FROM message_reactions WHERE message_id NOT IN (SELECT id FROM messages)")
    suspend fun deleteOrphanReactions()

    /**
     * Applies one actor's reaction (blank [emoji] removes it) and rebuilds the message's
     * `reaction_summary` from the per-actor rows. A pre-existing summary that has no per-actor
     * rows yet is preserved as `legacy:` rows so older reactions are never lost.
     */
    @Transaction
    suspend fun applyReaction(messageId: String, actor: String, emoji: String, timestamp: Long) {
        if (getReactionsFor(messageId).isEmpty()) {
            getReactionSummary(messageId).orEmpty()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { token ->
                    upsertReaction(
                        MessageReactionEntity(
                            messageId = messageId,
                            actor = MessageReactionEntity.LEGACY_PREFIX + token,
                            emoji = token,
                            updatedAt = 0L
                        )
                    )
                }
        }
        val clean = emoji.trim()
        if (clean.isEmpty()) {
            deleteReaction(messageId, actor)
        } else {
            // A legacy token with the same emoji is assumed to be this reaction's earlier copy.
            if (actor == MessageReactionEntity.ME_ACTOR) {
                deleteReaction(messageId, MessageReactionEntity.LEGACY_PREFIX + clean)
            }
            upsertReaction(
                MessageReactionEntity(
                    messageId = messageId,
                    actor = actor,
                    emoji = clean,
                    updatedAt = timestamp
                )
            )
        }
        val summary = getReactionsFor(messageId)
            .map { it.emoji }
            .distinct()
            .joinToString(" ")
        updateReactionSummary(messageId, summary)
    }

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        JOIN messages_fts ON messages.rowid = messages_fts.rowid
        WHERE messages_fts MATCH :ftsQuery
        ORDER BY messages.timestamp DESC
        LIMIT 80
        """
    )
    suspend fun searchMessagesFts(ftsQuery: String): List<MessageEntity>

    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid = :chatJid AND (body LIKE '%' || :query || '%' OR audio_transcript LIKE '%' || :query || '%')
        ORDER BY timestamp DESC
        LIMIT 5000
        """
    )
    suspend fun searchInChat(chatJid: String, query: String): List<MessageEntity>

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE is_view_once = 1 ORDER BY timestamp DESC LIMIT :limit")
    fun observeViewOnceVault(limit: Int = 300): Flow<List<MessageEntity>>

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE is_deleted_by_sender = 1 ORDER BY CASE WHEN deleted_at > 0 THEN deleted_at ELSE timestamp END DESC LIMIT 300")
    fun observeDeletedMessages(): Flow<List<MessageEntity>>

    @Query("SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE is_edited = 1 ORDER BY CASE WHEN edited_at > 0 THEN edited_at ELSE timestamp END DESC LIMIT 300")
    fun observeEditedMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM message_edits ORDER BY edited_at DESC")
    fun observeAllMessageEdits(): Flow<List<MessageEditEntity>>

    @Query("SELECT * FROM message_edits WHERE message_id = :messageId ORDER BY edited_at DESC")
    fun observeMessageEdits(messageId: String): Flow<List<MessageEditEntity>>

    @Query("SELECT * FROM message_edits WHERE message_id = :messageId ORDER BY edited_at DESC")
    suspend fun getMessageEditsOnce(messageId: String): List<MessageEditEntity>

    @Insert
    suspend fun insertMessageEdit(edit: MessageEditEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatus(status: StatusEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatuses(statuses: List<StatusEntity>)

    @Query("SELECT * FROM statuses WHERE id IN (:statusIds)")
    suspend fun getStatusesByIds(statusIds: List<String>): List<StatusEntity>

    @Query("SELECT * FROM statuses ORDER BY timestamp DESC")
    fun observeStatuses(): Flow<List<StatusEntity>>

    @Query("SELECT * FROM statuses ORDER BY timestamp DESC")
    suspend fun getAllStatusesOnce(): List<StatusEntity>

    @Query("SELECT * FROM statuses WHERE timestamp < :cutoffTimestamp")
    suspend fun getExpiredStatuses(cutoffTimestamp: Long): List<StatusEntity>

    @Query("DELETE FROM statuses WHERE timestamp < :cutoffTimestamp")
    suspend fun purgeExpiredStatuses(cutoffTimestamp: Long): Int

    @Query("DELETE FROM group_receipts WHERE message_id IN (SELECT id FROM statuses WHERE timestamp < :cutoffTimestamp)")
    suspend fun deleteReceiptsForExpiredStatuses(cutoffTimestamp: Long)

    /** Removes expired statuses together with their saved viewer receipts. */
    @Transaction
    suspend fun purgeExpiredStatusesWithReceipts(cutoffTimestamp: Long): Int {
        deleteReceiptsForExpiredStatuses(cutoffTimestamp)
        return purgeExpiredStatuses(cutoffTimestamp)
    }

    @Query("SELECT * FROM statuses WHERE id = :statusId LIMIT 1")
    suspend fun getStatusById(statusId: String): StatusEntity?

    @Query("UPDATE statuses SET local_media_path = :localPath WHERE id = :statusId")
    suspend fun updateStatusMedia(statusId: String, localPath: String)

    @Query("UPDATE statuses SET is_viewed = 1 WHERE id = :statusId")
    suspend fun markStatusViewed(statusId: String)

    @Query("UPDATE statuses SET is_revoked = 1, revoked_at = :revokedAt WHERE id = :statusId")
    suspend fun markStatusRevoked(statusId: String, revokedAt: Long)

    @Query("UPDATE statuses SET sender_jid = :canonicalJid WHERE sender_jid = :duplicateJid")
    suspend fun reassignStatusSenderJid(canonicalJid: String, duplicateJid: String)

    @Query(
        """
        UPDATE statuses SET sender_name = :name
        WHERE (
            sender_jid = :jid
            OR (:jidUser != '' AND (sender_jid LIKE :jidUser || '@%' OR sender_jid LIKE :jidUser || ':%@%'))
          )
          AND (
            sender_name = ''
            OR sender_name IN ('.', '..', '...', '-', '_', '~')
            OR sender_name = 'Status'
            OR sender_name = sender_jid
            OR (:jidUser != '' AND (sender_name = :jidUser OR sender_name = '+' || :jidUser))
            OR (sender_name LIKE '+%' AND :name NOT LIKE '+%')
            OR :overwrite = 1
          )
        """
    )
    suspend fun updateStatusSenderNameForJid(
        jid: String,
        jidUser: String,
        name: String,
        overwrite: Boolean = false
    )

    @Insert
    suspend fun insertPresenceLog(log: PresenceLogEntity)

    @Query("SELECT * FROM presence_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeAllPresenceLogs(): Flow<List<PresenceLogEntity>>

    @Insert
    suspend fun insertProfileHistory(entry: ProfileHistoryEntity)

    @Query("SELECT * FROM profile_history ORDER BY captured_at DESC LIMIT 150")
    fun observeAllProfileHistory(): Flow<List<ProfileHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrivacyRule(rule: PrivacyRuleEntity)

    @Query("SELECT * FROM privacy_rules WHERE jid = :jid LIMIT 1")
    fun observePrivacyRule(jid: String): Flow<PrivacyRuleEntity?>

    @Query("SELECT * FROM privacy_rules WHERE jid = :jid LIMIT 1")
    suspend fun getPrivacyRuleOnce(jid: String): PrivacyRuleEntity?

    @Query("SELECT * FROM privacy_rules")
    suspend fun getAllPrivacyRules(): List<PrivacyRuleEntity>

    @Query("DELETE FROM privacy_rules WHERE jid = :jid")
    suspend fun deletePrivacyRule(jid: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroupReceipt(receipt: GroupReceiptEntity)

    @Query("SELECT * FROM group_receipts WHERE message_id = :messageId AND participant_jid = :participantJid LIMIT 1")
    suspend fun getGroupReceipt(messageId: String, participantJid: String): GroupReceiptEntity?

    @Query("SELECT * FROM group_receipts WHERE participant_jid = :participantJid")
    suspend fun getGroupReceiptsForParticipant(participantJid: String): List<GroupReceiptEntity>

    @Query("DELETE FROM group_receipts WHERE message_id = :messageId AND participant_jid = :participantJid")
    suspend fun deleteGroupReceipt(messageId: String, participantJid: String)

    @Transaction
    suspend fun upsertGroupReceiptMonotonic(receipt: GroupReceiptEntity) {
        val existing = getGroupReceipt(receipt.messageId, receipt.participantJid)
        if (existing == null) {
            upsertGroupReceipt(receipt)
            return
        }
        val oldRank = deliveryRank(existing.status)
        val newRank = deliveryRank(receipt.status)
        val bestStatus = if (newRank > oldRank) receipt.status else existing.status
        val bestTs = when {
            newRank > oldRank -> receipt.timestamp
            newRank == oldRank -> maxOf(existing.timestamp, receipt.timestamp)
            else -> existing.timestamp
        }
        val incomingGood = com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
            .isUsableDisplayName(receipt.participantName, receipt.participantJid)
        val existingGood = com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
            .isUsableDisplayName(existing.participantName, existing.participantJid)
        val bestName = when {
            incomingGood -> receipt.participantName.trim()
            existingGood -> existing.participantName.trim()
            receipt.participantName.isNotBlank() -> receipt.participantName.trim()
            else -> existing.participantName.trim()
        }
        upsertGroupReceipt(
            existing.copy(
                participantName = bestName,
                status = bestStatus,
                timestamp = bestTs
            )
        )
    }

    @Query(
        """
        UPDATE group_receipts SET participant_name = :name
        WHERE participant_jid = :jid
          AND (participant_name = '' OR participant_name = :jid OR participant_name = :jidUser OR participant_name LIKE '+%')
        """
    )
    suspend fun updateGroupReceiptParticipantName(jid: String, jidUser: String, name: String)

    @Query("SELECT * FROM group_receipts WHERE message_id = :messageId ORDER BY timestamp DESC")
    fun observeGroupReceipts(messageId: String): Flow<List<GroupReceiptEntity>>

    @Query("SELECT * FROM group_receipts WHERE message_id = :messageId")
    suspend fun getGroupReceipts(messageId: String): List<GroupReceiptEntity>

    @Query("SELECT DISTINCT participant_jid FROM group_receipts WHERE participant_jid LIKE '%@lid' LIMIT :limit")
    suspend fun getDistinctLidGroupReceiptParticipants(limit: Int = 200): List<String>

    @Query("SELECT DISTINCT sender_jid FROM messages WHERE sender_jid LIKE '%@lid' LIMIT :limit")
    suspend fun getDistinctLidMessageSenders(limit: Int = 200): List<String>

    @Query("SELECT DISTINCT quoted_sender FROM messages WHERE quoted_sender LIKE '%@lid' LIMIT :limit")
    suspend fun getDistinctLidQuotedSenders(limit: Int = 5000): List<String>

    @Query("SELECT jid FROM chats WHERE jid LIKE '%@lid'")
    suspend fun getAllLidChatJids(): List<String>

    @Query("SELECT jid FROM contacts WHERE jid LIKE '%@lid'")
    suspend fun getAllLidContactJids(): List<String>

    @Query("SELECT DISTINCT jid FROM presence_logs WHERE jid LIKE '%@lid'")
    suspend fun getAllLidPresenceJids(): List<String>

    @Query("SELECT DISTINCT jid FROM profile_history WHERE jid LIKE '%@lid'")
    suspend fun getAllLidProfileJids(): List<String>

    @Query("SELECT DISTINCT jid FROM privacy_rules WHERE jid LIKE '%@lid'")
    suspend fun getAllLidPrivacyJids(): List<String>

    @Query("SELECT DISTINCT actor FROM message_reactions WHERE actor LIKE '%@lid' LIMIT :limit")
    suspend fun getDistinctLidReactionActors(limit: Int = 200): List<String>

    @Query("SELECT DISTINCT sender_jid FROM statuses WHERE sender_jid LIKE '%@lid' LIMIT :limit")
    suspend fun getDistinctLidStatusSenders(limit: Int = 200): List<String>

    /** Collects every `@lid` JID currently referenced in Room so bulk alias healing skips absent pairs. */
    suspend fun collectLocalLidJids(): HashSet<String> {
        val result = HashSet<String>()
        result.addAll(getAllLidChatJids())
        result.addAll(getAllLidContactJids())
        result.addAll(getDistinctLidMessageSenders(100_000))
        result.addAll(getDistinctLidQuotedSenders(100_000))
        result.addAll(getDistinctLidGroupReceiptParticipants(100_000))
        result.addAll(getDistinctLidReactionActors(100_000))
        result.addAll(getDistinctLidStatusSenders(100_000))
        result.addAll(getAllLidPresenceJids())
        result.addAll(getAllLidProfileJids())
        result.addAll(getAllLidPrivacyJids())
        return result
    }

    @Query(
        """
        SELECT (
            EXISTS(SELECT 1 FROM chats WHERE jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM contacts WHERE jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM messages WHERE chat_jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM messages WHERE sender_jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM messages WHERE quoted_sender = :duplicateJid)
            OR EXISTS(SELECT 1 FROM statuses WHERE sender_jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM presence_logs WHERE jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM profile_history WHERE jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM group_receipts WHERE participant_jid = :duplicateJid)
            OR EXISTS(SELECT 1 FROM message_reactions WHERE actor = :duplicateJid)
            OR EXISTS(SELECT 1 FROM privacy_rules WHERE jid = :duplicateJid)
        )
        """
    )
    suspend fun hasAnyDuplicateAliasData(duplicateJid: String): Boolean

    @Query("SELECT * FROM message_reactions WHERE actor = :actor")
    suspend fun getReactionsForActor(actor: String): List<MessageReactionEntity>

    @Query("SELECT * FROM message_reactions WHERE message_id = :messageId AND actor = :actor LIMIT 1")
    suspend fun getReaction(messageId: String, actor: String): MessageReactionEntity?

    @Query("UPDATE messages SET reaction_summary = :summary WHERE id = :messageId AND reaction_summary = ''")
    suspend fun fillReactionSummaryIfBlank(messageId: String, summary: String)

    @Query("UPDATE messages SET chat_jid = :canonicalJid WHERE chat_jid = :duplicateJid")
    suspend fun reassignMessagesChatJid(canonicalJid: String, duplicateJid: String): Int

    @Query("UPDATE messages SET sender_jid = :canonicalJid WHERE sender_jid = :duplicateJid")
    suspend fun reassignMessagesSenderJid(canonicalJid: String, duplicateJid: String): Int

    @Query("UPDATE messages SET quoted_sender = :canonicalJid WHERE quoted_sender = :duplicateJid")
    suspend fun reassignMessagesQuotedSender(canonicalJid: String, duplicateJid: String): Int

    @Query("UPDATE presence_logs SET jid = :canonicalJid WHERE jid = :duplicateJid")
    suspend fun reassignPresenceLogsJid(canonicalJid: String, duplicateJid: String)

    @Query(
        """
        UPDATE presence_logs SET contact_name = :name
        WHERE jid = :jid
          AND (contact_name = '' OR contact_name = :jid OR contact_name = :jidUser OR contact_name LIKE '+%')
        """
    )
    suspend fun updatePresenceLogContactName(jid: String, jidUser: String, name: String)

    @Query("UPDATE profile_history SET jid = :canonicalJid WHERE jid = :duplicateJid")
    suspend fun reassignProfileHistoryJid(canonicalJid: String, duplicateJid: String)

    @Query(
        """
        UPDATE profile_history SET contact_name = :name
        WHERE jid = :jid
          AND (contact_name = '' OR contact_name = :jid OR contact_name = :jidUser OR contact_name LIKE '+%')
        """
    )
    suspend fun updateProfileHistoryContactName(jid: String, jidUser: String, name: String)

    suspend fun mergeDuplicateChatAlias(canonicalJid: String, duplicateJid: String) {
        if (canonicalJid.isBlank() || duplicateJid.isBlank() || canonicalJid == duplicateJid) return
        if (canonicalJid.endsWith("@g.us") || canonicalJid.endsWith("@newsletter") || canonicalJid == "status@broadcast") return
        if (duplicateJid.endsWith("@g.us") || duplicateJid.endsWith("@newsletter") || duplicateJid == "status@broadcast") return
        if (!hasAnyDuplicateAliasData(duplicateJid)) return
        mergeDuplicateChatAliasInternal(canonicalJid, duplicateJid)
    }

    @Transaction
    suspend fun mergeDuplicateChatAliasInternal(canonicalJid: String, duplicateJid: String) {

        val duplicate = getChat(duplicateJid)
        val canonical = getChat(canonicalJid)
        val dupContact = getContact(duplicateJid)
        val canonContact = getContact(canonicalJid)
        if (dupContact != null) {
            val shouldKeepCanon = canonContact != null &&
                com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
                    .isUsableDisplayName(canonContact.name, canonicalJid, duplicateJid)
            if (!shouldKeepCanon) {
                upsertContacts(listOf(dupContact.copy(jid = canonicalJid)))
            }
            deleteContactRow(duplicateJid)
        }

        // Always migrate participant-scoped tables even when no 1:1 DM chat exists for this member.
        reassignMessagesSenderJid(canonicalJid, duplicateJid)
        reassignMessagesQuotedSender(canonicalJid, duplicateJid)
        reassignStatusSenderJid(canonicalJid, duplicateJid)
        reassignPresenceLogsJid(canonicalJid, duplicateJid)
        reassignProfileHistoryJid(canonicalJid, duplicateJid)

        val dupReceipts = getGroupReceiptsForParticipant(duplicateJid)
        for (r in dupReceipts) {
            upsertGroupReceiptMonotonic(r.copy(participantJid = canonicalJid))
            deleteGroupReceipt(r.messageId, duplicateJid)
        }

        val dupReactions = getReactionsForActor(duplicateJid)
        if (dupReactions.isNotEmpty()) {
            val touchedMsgIds = HashSet<String>(dupReactions.size)
            for (rx in dupReactions) {
                val existingCanon = getReaction(rx.messageId, canonicalJid)
                if (existingCanon == null || rx.updatedAt >= existingCanon.updatedAt) {
                    upsertReaction(rx.copy(actor = canonicalJid))
                }
                deleteReaction(rx.messageId, duplicateJid)
                touchedMsgIds.add(rx.messageId)
            }
            for (mid in touchedMsgIds) {
                val summary = getReactionsFor(mid)
                    .map { it.emoji }
                    .distinct()
                    .joinToString(" ")
                updateReactionSummary(mid, summary)
            }
        }

        // Propagate any known good name on canonicalJid into migrated group receipts, senders, and logs.
        val knownGoodName = sequenceOf(
            canonContact?.name,
            canonical?.name,
            dupContact?.name,
            duplicate?.name
        ).firstOrNull {
            com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
                .isUsableDisplayName(it, canonicalJid, duplicateJid)
        }?.trim().orEmpty()
        if (knownGoodName.isNotBlank()) {
            val canonUser = canonicalJid.substringBefore("@")
            val dupUser = duplicateJid.substringBefore("@")
            updateSenderNameForJid(canonicalJid, canonUser, knownGoodName)
            updateSenderNameForJid(canonicalJid, dupUser, knownGoodName)
            updateGroupReceiptParticipantName(canonicalJid, canonUser, knownGoodName)
            updateGroupReceiptParticipantName(canonicalJid, dupUser, knownGoodName)
            updateStatusSenderNameForJid(canonicalJid, canonUser, knownGoodName, overwrite = false)
            updatePresenceLogContactName(canonicalJid, canonUser, knownGoodName)
            updateProfileHistoryContactName(canonicalJid, canonUser, knownGoodName)
        }

        if (duplicate == null && canonical == null) return

        reassignMessagesChatJid(canonicalJid, duplicateJid)

        val dupPrivacy = getPrivacyRuleOnce(duplicateJid)
        if (dupPrivacy != null) {
            if (getPrivacyRuleOnce(canonicalJid) == null) {
                upsertPrivacyRule(dupPrivacy.copy(jid = canonicalJid))
            }
            deletePrivacyRule(duplicateJid)
        }

        if (duplicate == null) return

        fun isRealName(name: String, jid: String): Boolean {
            val bare = jid.substringBefore("@")
            return name.isNotBlank() && name != jid && name != bare && !name.startsWith("+")
        }

        if (canonical == null) {
            upsertChat(duplicate.copy(jid = canonicalJid))
            deleteChatRow(duplicateJid)
            return
        }

        val resolvedName = when {
            isRealName(canonical.name, canonicalJid) -> canonical.name
            isRealName(duplicate.name, duplicateJid) -> duplicate.name
            canonical.name.isNotBlank() -> canonical.name
            else -> duplicate.name
        }
        val resolvedAvatar = canonical.avatarPath?.takeIf { it.isNotBlank() }
            ?: duplicate.avatarPath?.takeIf { it.isNotBlank() }
        val resolvedAbout = canonical.aboutText.ifBlank { duplicate.aboutText }
        val dupIsNewer = duplicate.lastMessageTimestamp >= canonical.lastMessageTimestamp &&
            duplicate.lastMessagePreview.isNotBlank()
        val latestMsg = getLatestMessageForChat(canonicalJid)
        val mergedLastId = latestMsg?.id
            ?: if (dupIsNewer) duplicate.lastMessageId else canonical.lastMessageId
        val mergedPreview = latestMsg?.let { previewTextFor(it) }
            ?: if (dupIsNewer) duplicate.lastMessagePreview else canonical.lastMessagePreview
        val mergedType = latestMsg?.let { if (it.isViewOnce) "VIEW_ONCE_${it.msgType}" else it.msgType }
            ?: if (dupIsNewer) duplicate.lastMessageType else canonical.lastMessageType
        val mergedFromMe = latestMsg?.isFromMe
            ?: if (dupIsNewer) duplicate.lastMessageFromMe else canonical.lastMessageFromMe
        val mergedStatus = latestMsg?.deliveryStatus
            ?: if (dupIsNewer) duplicate.lastMessageStatus else canonical.lastMessageStatus
        val mergedIsDeleted = latestMsg?.isDeletedBySender
            ?: (canonical.lastMessageIsDeleted || duplicate.lastMessageIsDeleted)
        val mergedSenderName = latestMsg?.let { msg ->
            safeSenderLabelForChatPreview(msg)
        } ?: if (dupIsNewer) duplicate.lastMessageSenderName else canonical.lastMessageSenderName
        val mergedTs = maxOf(
            canonical.lastMessageTimestamp,
            duplicate.lastMessageTimestamp,
            latestMsg?.timestamp ?: 0L
        )
        val isOpen = com.wa.beastclient.core.service.WaRealtimeService.isChatActivelyVisible(canonicalJid)
        val mergedOverride = when {
            canonical.localArchiveOverride != 0 -> canonical.localArchiveOverride
            else -> duplicate.localArchiveOverride
        }
        val mergedArchived = when (mergedOverride) {
            1 -> true
            -1 -> false
            else -> canonical.isArchived && duplicate.isArchived
        }
        val mergedPinned = canonical.isPinned || duplicate.isPinned
        val mergedPinOrder = if (mergedPinned) {
            maxOf(
                if (canonical.isPinned) canonical.pinOrder else 0L,
                if (duplicate.isPinned) duplicate.pinOrder else 0L
            )
        } else {
            0L
        }
        upsertChat(
            canonical.copy(
                name = resolvedName,
                avatarPath = resolvedAvatar,
                aboutText = resolvedAbout,
                unreadCount = if (isOpen) 0 else (canonical.unreadCount + duplicate.unreadCount),
                isArchived = mergedArchived,
                isLocked = canonical.isLocked || duplicate.isLocked,
                localArchiveOverride = mergedOverride,
                isPinned = mergedPinned,
                pinOrder = mergedPinOrder,
                isMuted = canonical.isMuted || duplicate.isMuted,
                muteEndTime = maxOf(canonical.muteEndTime, duplicate.muteEndTime),
                isFavorite = canonical.isFavorite || duplicate.isFavorite,
                lastMessageId = mergedLastId,
                lastMessagePreview = mergedPreview,
                lastMessageType = mergedType,
                lastMessageFromMe = mergedFromMe,
                lastMessageStatus = mergedStatus,
                lastMessageIsDeleted = mergedIsDeleted,
                lastMessageSenderName = mergedSenderName,
                lastMessageTimestamp = mergedTs,
                hasDeletedMessages = canonical.hasDeletedMessages || duplicate.hasDeletedMessages,
                hasEditedMessages = canonical.hasEditedMessages || duplicate.hasEditedMessages,
                ephemeralDuration = maxOf(canonical.ephemeralDuration, duplicate.ephemeralDuration)
            )
        )
        deleteChatRow(duplicateJid)
    }

    /**
     * Persists a history sync batch in ~200-row Room transactions (Part A2.6), yielding between
     * chunks so live Critical single-row writes can acquire SQLite's write lock without waiting
     * for a multi-thousand-row sync to finish.
     */
    suspend fun insertHistorySyncBatch(chats: List<ChatEntity>, messages: List<MessageEntity>) {
        val chatJidsWithMessages = messages.asSequence().map { it.chatJid }.toHashSet()
        runChunkedBulkWrites(chats, BULK_DB_TX_BATCH_SIZE) { chunk ->
            upsertHistorySyncChatsChunk(chunk, chatJidsWithMessages)
        }
        runChunkedBulkWrites(messages, BULK_DB_TX_BATCH_SIZE) { chunk ->
            insertHistorySyncMessagesChunk(chunk)
        }
        if (messages.isNotEmpty()) {
            val summaries = messages.groupBy { it.chatJid }.mapNotNull { (jid, list) ->
                val latest = list.maxByOrNull { it.timestamp } ?: return@mapNotNull null
                val newestAcked = list.asSequence()
                    .filter { it.isFromMe && deliveryRank(it.deliveryStatus) >= 2 }
                    .maxByOrNull { it.timestamp }
                HistorySyncChatSummary(
                    chatJid = jid,
                    newestAckedOwn = newestAcked,
                    latestMessage = latest
                )
            }
            runChunkedBulkWrites(summaries, BULK_DB_TX_BATCH_SIZE) { chunk ->
                applyHistorySyncChatSummariesChunk(chunk)
            }
        }
    }

    @Transaction
    suspend fun upsertHistorySyncChatsChunk(
        chats: List<ChatEntity>,
        chatJidsWithMessages: Set<String>
    ) {
        val isCurrentlyOpenForBatch: (String) -> Boolean = { jid ->
            com.wa.beastclient.core.service.WaRealtimeService.isChatActivelyVisible(jid)
        }
        for (chat in chats) {
            if (chat.jid == "status@broadcast" || chat.jid.endsWith("@broadcast")) continue
            val isCurrentlyOpen = isCurrentlyOpenForBatch(chat.jid)
            val existing = getChat(chat.jid)
            if (existing == null) {
                val isGroupOrChannel = chat.isGroup || chat.isCommunityParent || chat.jid.endsWith("@newsletter")
                if (!isGroupOrChannel && !chatJidsWithMessages.contains(chat.jid)) {
                    continue
                }
                upsertChat(if (isCurrentlyOpen || chat.unreadCount < 0) chat.copy(unreadCount = 0) else chat)
            } else {
                val jidUser = chat.jid.substringBefore("@")
                val incomingIsCustom = chat.name.isNotBlank() &&
                    chat.name != jidUser &&
                    chat.name != chat.jid &&
                    !chat.name.startsWith("+")
                val existingHasCustom = existing.name.isNotBlank() &&
                    existing.name != jidUser &&
                    existing.name != chat.jid &&
                    !existing.name.startsWith("+")
                val resolvedName = when {
                    incomingIsCustom -> chat.name
                    existingHasCustom -> existing.name
                    chat.name.isNotBlank() -> chat.name
                    else -> existing.name
                }
                val resolvedArchived = when (existing.localArchiveOverride) {
                    1 -> true
                    -1 -> false
                    else -> chat.isArchived
                }
                // History sync is an old snapshot: it may add a pin but never clears one.
                // Unpins come from live pin updates (see WaRealtimeService PIN handling).
                val mergedPinned = chat.isPinned || existing.isPinned
                val mergedPinOrder = if (mergedPinned) {
                    maxOf(if (chat.isPinned) chat.pinOrder else 0L, if (existing.isPinned) existing.pinOrder else 0L)
                } else {
                    0L
                }
                upsertChat(
                    existing.copy(
                        name = resolvedName,
                        isPinned = mergedPinned,
                        pinOrder = mergedPinOrder,
                        isMuted = chat.isMuted || existing.isMuted,
                        isArchived = resolvedArchived,
                        isLocked = chat.isLocked || existing.isLocked,
                        localArchiveOverride = existing.localArchiveOverride,
                        unreadCount = resolveHistorySyncUnreadCount(
                            isCurrentlyOpen = isCurrentlyOpen,
                            incomingUnreadCount = chat.unreadCount,
                            incomingLastTimestamp = chat.lastMessageTimestamp,
                            existingUnreadCount = existing.unreadCount,
                            existingLastFromMe = existing.lastMessageFromMe,
                            existingLastTimestamp = existing.lastMessageTimestamp
                        ),
                        lastMessageTimestamp = maxOf(existing.lastMessageTimestamp, chat.lastMessageTimestamp),
                        isCommunityParent = chat.isCommunityParent || existing.isCommunityParent,
                        parentGroupJid = chat.parentGroupJid.ifBlank { existing.parentGroupJid },
                        isDefaultSubgroup = chat.isDefaultSubgroup || existing.isDefaultSubgroup
                    )
                )
            }
        }
    }

    @Transaction
    suspend fun insertHistorySyncMessagesChunk(messages: List<MessageEntity>) {
        // Preserve existing rows that may already have local Anti-Delete or Edit flags
        insertMessagesIgnore(messages)
        // Heal / upgrade existing outgoing delivery statuses, backfill missing group senders, and sync reactions
        messages.forEach { m ->
            if (!m.isFromMe && m.chatJid.endsWith("@g.us")) {
                val cleanSJid = m.senderJid.trim().takeUnless {
                    it.isBlank() || it.endsWith("@g.us", ignoreCase = true)
                }.orEmpty()
                val cleanSName = m.senderName.trim().takeUnless {
                    it.isBlank() || it == "Participant" || it.endsWith("@g.us", ignoreCase = true)
                }.orEmpty()
                if (cleanSJid.isNotEmpty() || cleanSName.isNotEmpty()) {
                    backfillMessageSenderIfMissing(
                        messageId = m.id,
                        chatJidUser = m.chatJid.substringBefore("@"),
                        senderJid = cleanSJid,
                        senderName = cleanSName
                    )
                }
            }
            if (m.isFromMe) {
                val r = deliveryRank(m.deliveryStatus)
                if (r >= 2) {
                    updateMessageDeliveryStatusIfHigher(m.id, m.deliveryStatus, r)
                    updateChatLastMessageStatusIfHigher(m.id, m.deliveryStatus, r)
                }
            }
            if (m.reactionSummary.isNotBlank()) {
                fillReactionSummaryIfBlank(m.id, m.reactionSummary)
            }
        }
    }

    @Transaction
    suspend fun applyHistorySyncChatSummariesChunk(summaries: List<HistorySyncChatSummary>) {
        // Old synced messages often carry no tick state; the newest delivered/read one covers them.
        for (summary in summaries) {
            val newestAcked = summary.newestAckedOwn ?: continue
            // Played only applies to that voice note; earlier messages count as read.
            val rank = deliveryRank(newestAcked.deliveryStatus).coerceAtMost(3)
            val status = if (rank >= 3) "READ" else "DELIVERED"
            promoteOlderOwnStatuses(summary.chatJid, newestAcked.timestamp, status, rank)
            promoteChatLastOwnStatus(summary.chatJid, newestAcked.timestamp, status, rank)
        }
        // Ensure chat last message previews are refreshed for any newly inserted latest message
        for (summary in summaries) {
            val latest = summary.latestMessage
            val chat = getChat(summary.chatJid)
            if (chat != null && (latest.timestamp >= chat.lastMessageTimestamp || chat.lastMessagePreview.isBlank())) {
                val upgradedStatus = if (deliveryRank(latest.deliveryStatus) >= deliveryRank(chat.lastMessageStatus)) {
                    latest.deliveryStatus
                } else {
                    chat.lastMessageStatus
                }
                val latestSenderName = safeSenderLabelForChatPreview(latest)
                val resolvedBatchUnread = if (latest.isFromMe) 0 else chat.unreadCount
                upsertChat(
                    chat.copy(
                        unreadCount = resolvedBatchUnread,
                        lastMessageId = latest.id,
                        lastMessagePreview = previewTextFor(latest),
                        lastMessageType = if (latest.isViewOnce) "VIEW_ONCE_${latest.msgType}" else latest.msgType,
                        lastMessageFromMe = latest.isFromMe,
                        lastMessageStatus = upgradedStatus,
                        lastMessageSenderName = latestSenderName,
                        lastMessageTimestamp = maxOf(chat.lastMessageTimestamp, latest.timestamp)
                    )
                )
            }
        }
    }

    @Transaction
    suspend fun upsertIncomingMessageAndRefreshChat(
        message: MessageEntity,
        chatNameHint: String,
        isGroup: Boolean,
        incrementUnread: Boolean
    ): Boolean {
        val existing = getMessage(message.id)
        val isNewMessage = existing == null
        var effectiveMessage = message
        if (isNewMessage && message.timestamp > 0L) {
            val latestInChat = getLatestMessageForChat(message.chatJid)
            if (latestInChat != null &&
                message.timestamp <= latestInChat.timestamp &&
                message.timestamp / 1000L == latestInChat.timestamp / 1000L
            ) {
                effectiveMessage = message.copy(timestamp = latestInChat.timestamp + 1L)
            }
        }
        if (existing != null) {
            // Part A4.7: the bubble and the chat list show what was actually stored.
            effectiveMessage = effectiveMessage.copy(
                deliveryStatus = furthestDeliveryStatus(existing.deliveryStatus, effectiveMessage.deliveryStatus)
            )
            val existingHasFile = !existing.localMediaPath.isNullOrBlank() &&
                java.io.File(existing.localMediaPath).let { it.exists() && it.length() > 0L }
            val resolvedVo = effectiveMessage.isViewOnce || existing.isViewOnce
            val resolvedVoState = when {
                existing.viewOnceState == "STRIPPED" -> "STRIPPED"
                existingHasFile && resolvedVo -> "AVAILABLE"
                effectiveMessage.viewOnceState != "NONE" -> effectiveMessage.viewOnceState
                else -> existing.viewOnceState
            }
            val resolvedSenderJid = effectiveMessage.senderJid.takeIf {
                it.isNotBlank() && !it.endsWith("@g.us", ignoreCase = true)
            } ?: existing.senderJid.takeIf {
                it.isNotBlank() && !it.endsWith("@g.us", ignoreCase = true)
            }.orEmpty()
            val resolvedSenderName = effectiveMessage.senderName.takeIf {
                it.isNotBlank() && it != "Participant" && !it.endsWith("@g.us", ignoreCase = true)
            } ?: existing.senderName.takeIf {
                it.isNotBlank() && it != "Participant" && !it.endsWith("@g.us", ignoreCase = true)
            }.orEmpty()
            // Preserve Anti-Delete, Edit History, Local Media, View-Once state, Sender metadata, and Transcripts
            upsertMessage(
                effectiveMessage.copy(
                    senderJid = resolvedSenderJid,
                    senderName = resolvedSenderName,
                    timestamp = maxOf(existing.timestamp, effectiveMessage.timestamp),
                    isDeletedBySender = existing.isDeletedBySender,
                    deletedAt = existing.deletedAt,
                    isEdited = existing.isEdited,
                    editedAt = existing.editedAt,
                    isViewOnce = resolvedVo,
                    viewOnceState = resolvedVoState,
                    localMediaPath = effectiveMessage.localMediaPath ?: existing.localMediaPath,
                    waveformCsv = effectiveMessage.waveformCsv.ifBlank { existing.waveformCsv },
                    audioTranscript = effectiveMessage.audioTranscript ?: existing.audioTranscript,
                    reactionSummary = effectiveMessage.reactionSummary.ifBlank { existing.reactionSummary },
                    linkUrl = effectiveMessage.linkUrl.ifBlank { existing.linkUrl },
                    linkTitle = effectiveMessage.linkTitle.ifBlank { existing.linkTitle },
                    linkDescription = effectiveMessage.linkDescription.ifBlank { existing.linkDescription },
                    linkThumbPath = effectiveMessage.linkThumbPath.ifBlank { existing.linkThumbPath },
                    mediaWidth = effectiveMessage.mediaWidth.takeIf { it > 0 } ?: existing.mediaWidth,
                    mediaHeight = effectiveMessage.mediaHeight.takeIf { it > 0 } ?: existing.mediaHeight,
                    hasHdCopy = effectiveMessage.hasHdCopy || existing.hasHdCopy,
                    isForwarded = effectiveMessage.isForwarded || existing.isForwarded,
                    forwardingScore = maxOf(effectiveMessage.forwardingScore, existing.forwardingScore),
                    albumParentId = effectiveMessage.albumParentId.ifBlank { existing.albumParentId },
                    isBroadcast = effectiveMessage.isBroadcast || existing.isBroadcast
                )
            )
        } else {
            upsertMessage(effectiveMessage)
        }

        val existingChat = getChat(effectiveMessage.chatJid)
        if (effectiveMessage.chatJid == "status@broadcast" || effectiveMessage.chatJid.endsWith("@broadcast")) {
            return isNewMessage
        }
        val preview = previewTextFor(effectiveMessage)
        val incomingSenderName = safeSenderLabelForChatPreview(effectiveMessage)
        val effectiveType = if (effectiveMessage.isViewOnce) "VIEW_ONCE_${effectiveMessage.msgType}" else effectiveMessage.msgType
        val shouldBumpUnread = incrementUnread && isNewMessage && !effectiveMessage.isFromMe
        if (existingChat == null) {
            upsertChat(
                ChatEntity(
                    jid = effectiveMessage.chatJid,
                    name = chatNameHint.ifBlank { effectiveMessage.chatJid.substringBefore("@") },
                    isGroup = isGroup,
                    unreadCount = if (shouldBumpUnread) 1 else 0,
                    lastMessageId = effectiveMessage.id,
                    lastMessagePreview = preview,
                    lastMessageType = effectiveType,
                    lastMessageFromMe = effectiveMessage.isFromMe,
                    lastMessageStatus = effectiveMessage.deliveryStatus,
                    lastMessageIsDeleted = effectiveMessage.isDeletedBySender,
                    lastMessageTimestamp = effectiveMessage.timestamp,
                    lastMessageSenderName = incomingSenderName,
                    hasDeletedMessages = effectiveMessage.isDeletedBySender,
                    hasEditedMessages = effectiveMessage.isEdited,
                    ephemeralDuration = effectiveMessage.ephemeralDuration
                )
            )
        } else {
            val shouldAdvancePreview = shouldAdvanceChatPreview(
                incomingTs = effectiveMessage.timestamp,
                incomingFromMe = effectiveMessage.isFromMe,
                isNewMessage = isNewMessage,
                sameMessage = existingChat.lastMessageId == effectiveMessage.id,
                lastTs = existingChat.lastMessageTimestamp,
                lastFromMe = existingChat.lastMessageFromMe
            )
            val resolvedUnread = when {
                effectiveMessage.isFromMe && shouldAdvancePreview -> 0
                shouldBumpUnread -> existingChat.unreadCount + 1
                else -> existingChat.unreadCount
            }
            upsertChat(
                existingChat.copy(
                    name = if (existingChat.name.isBlank() || existingChat.name == existingChat.jid.substringBefore("@")) {
                        chatNameHint.ifBlank { existingChat.name }
                    } else existingChat.name,
                    unreadCount = resolvedUnread,
                    lastMessageId = if (shouldAdvancePreview) effectiveMessage.id else existingChat.lastMessageId,
                    lastMessagePreview = if (shouldAdvancePreview) preview else existingChat.lastMessagePreview,
                    lastMessageType = if (shouldAdvancePreview) effectiveType else existingChat.lastMessageType,
                    lastMessageFromMe = if (shouldAdvancePreview) effectiveMessage.isFromMe else existingChat.lastMessageFromMe,
                    lastMessageStatus = when {
                        !shouldAdvancePreview -> existingChat.lastMessageStatus
                        // The same message again: its preview's ticks don't go backwards either.
                        existingChat.lastMessageId == effectiveMessage.id ->
                            furthestDeliveryStatus(existingChat.lastMessageStatus, effectiveMessage.deliveryStatus)
                        else -> effectiveMessage.deliveryStatus
                    },
                    lastMessageIsDeleted = if (shouldAdvancePreview) effectiveMessage.isDeletedBySender else existingChat.lastMessageIsDeleted,
                    lastMessageTimestamp = maxOf(existingChat.lastMessageTimestamp, effectiveMessage.timestamp),
                    lastMessageSenderName = if (shouldAdvancePreview) incomingSenderName else existingChat.lastMessageSenderName,
                    ephemeralDuration = if (effectiveMessage.ephemeralDuration > 0) effectiveMessage.ephemeralDuration else existingChat.ephemeralDuration
                )
            )
        }
        return isNewMessage
    }

    /** Messages people sent you through their broadcast list that were saved under the hidden list chat. */
    @Query(
        """
        SELECT $SAFE_MESSAGE_COLUMNS FROM messages
        WHERE chat_jid LIKE '%@broadcast'
          AND chat_jid != 'status@broadcast'
          AND is_from_me = 0
          AND sender_jid != ''
          AND sender_jid NOT LIKE '%@broadcast'
          AND sender_jid NOT LIKE '%@g.us'
        ORDER BY timestamp ASC
        LIMIT :limit
        """
    )
    suspend fun getStrandedBroadcastListMessages(limit: Int = 200): List<MessageEntity>

    /**
     * Moves broadcast list messages saved under the hidden list chat into the sender's own chat,
     * where WhatsApp shows them, and marks them as broadcasts. Returns how many moved.
     */
    @Transaction
    suspend fun moveBroadcastListMessagesToSenders(): Int {
        var totalMoved = 0
        while (true) {
            val stranded = getStrandedBroadcastListMessages(limit = 200)
            if (stranded.isEmpty()) break
            for (message in stranded) {
                val moved = message.copy(chatJid = message.senderJid, isBroadcast = true)
                upsertMessage(moved)
                upsertIncomingMessageAndRefreshChat(
                    message = moved,
                    chatNameHint = moved.senderName,
                    isGroup = false,
                    incrementUnread = false
                )
            }
            totalMoved += stranded.size
            if (stranded.size < 200) break
        }
        return totalMoved
    }

    @Transaction
    suspend fun markMessageRevoked(targetId: String, deletedAt: Long) {
        val msg = getMessage(targetId) ?: return
        if (!msg.isDeletedBySender) {
            upsertMessage(
                msg.copy(
                    isDeletedBySender = true,
                    deletedAt = deletedAt
                )
            )
        }
        val chat = getChat(msg.chatJid)
        if (chat != null) {
            upsertChat(
                chat.copy(
                    hasDeletedMessages = true,
                    lastMessageIsDeleted = if (chat.lastMessageId == targetId) true else chat.lastMessageIsDeleted
                )
            )
        }
    }

    /**
     * Permanently removes a single message and its metadata from the local database,
     * recalculates the parent chat preview/flags, and returns any now-unreferenced local media path.
     */
    @Transaction
    suspend fun deleteMessagePermanentlyFromDb(messageId: String): String? {
        // A message deleted before it went out must not go out later.
        deleteOutboxRow(messageId)
        val existing = getMessage(messageId) ?: return null
        deleteMessageById(messageId)
        deleteEditsForMessage(messageId)
        deleteReceiptsForMessage(messageId)

        val chat = getChat(existing.chatJid)
        if (chat != null) {
            val latest = getLatestMessageForChat(existing.chatJid)
            val hasDeleted = hasAnyDeletedMessage(existing.chatJid)
            val hasEdited = hasAnyEditedMessage(existing.chatJid)
            val shouldRefreshPreview = chat.lastMessageId == messageId || chat.lastMessageId.isNullOrBlank()
            val latestSenderName = latest?.let { msg ->
                safeSenderLabelForChatPreview(msg)
            }.orEmpty()
            upsertChat(
                chat.copy(
                    hasDeletedMessages = hasDeleted,
                    hasEditedMessages = hasEdited,
                    lastMessageId = if (shouldRefreshPreview) latest?.id.orEmpty() else chat.lastMessageId,
                    lastMessagePreview = if (shouldRefreshPreview) latest?.let { previewTextFor(it) }.orEmpty() else chat.lastMessagePreview,
                    lastMessageType = if (shouldRefreshPreview) latest?.msgType ?: "TEXT" else chat.lastMessageType,
                    lastMessageFromMe = if (shouldRefreshPreview) latest?.isFromMe ?: false else chat.lastMessageFromMe,
                    lastMessageStatus = if (shouldRefreshPreview) latest?.deliveryStatus.orEmpty() else chat.lastMessageStatus,
                    lastMessageIsDeleted = if (shouldRefreshPreview) latest?.isDeletedBySender ?: false else chat.lastMessageIsDeleted,
                    lastMessageTimestamp = if (shouldRefreshPreview && latest != null) latest.timestamp else chat.lastMessageTimestamp,
                    lastMessageSenderName = if (shouldRefreshPreview) latestSenderName else chat.lastMessageSenderName
                )
            )
        }

        val mediaPath = existing.localMediaPath?.takeIf { it.isNotBlank() } ?: return null
        return if (countMediaPathReferences(mediaPath) == 0) mediaPath else null
    }

    @Query("SELECT id FROM messages WHERE body LIKE 'Decryption retry cap (%' LIMIT :limit")
    suspend fun getLegacyDecryptStubMessageIds(limit: Int = 500): List<String>

    @Transaction
    suspend fun purgeLegacyDecryptStubMessages() {
        while (true) {
            val ids = getLegacyDecryptStubMessageIds(limit = 500)
            if (ids.isEmpty()) break
            for (id in ids) {
                deleteMessagePermanentlyFromDb(id)
            }
            if (ids.size < 500) break
        }
    }

    @Transaction
    suspend fun deleteUndecryptableStubAndRefreshChat(messageId: String) {
        val existing = getMessage(messageId) ?: return
        if (existing.msgType != "UNDECRYPTABLE" && !existing.body.startsWith("Decryption retry cap (")) return
        deleteMessagePermanentlyFromDb(messageId)
    }

    @Query("UPDATE messages SET body = :text WHERE id = :messageId AND body != :text")
    suspend fun setStreamedBody(messageId: String, text: String): Int

    @Query("UPDATE chats SET last_message_preview = substr(:text, 1, $CHAT_PREVIEW_MAX_CHARS) WHERE jid = :chatJid AND last_message_id = :messageId")
    suspend fun setStreamedPreview(chatJid: String, messageId: String, text: String)

    /**
     * Meta AI typing its answer: the text grows a step at a time. This is one answer being
     * written, not a person editing a message, so there is no "Edited" mark and no edit history.
     * A plain update, so the row isn't deleted and inserted again for every step.
     */
    @Transaction
    suspend fun applyBotStreamText(messageId: String, text: String) {
        if (setStreamedBody(messageId, text) == 0) return
        val chatJid = getMessage(messageId)?.chatJid ?: return
        setStreamedPreview(chatJid, messageId, text)
    }

    @Transaction
    suspend fun applyMessageEdit(targetId: String, newText: String, editedAt: Long, keepHistory: Boolean = true) {
        val msg = getMessage(targetId) ?: return
        if (msg.body == newText && msg.isEdited) return
        if (keepHistory) insertMessageEdit(
            MessageEditEntity(
                messageId = targetId,
                oldText = msg.body,
                editedAt = editedAt
            )
        )
        upsertMessage(
            msg.copy(
                body = newText,
                isEdited = true,
                editedAt = editedAt
            )
        )
        val chat = getChat(msg.chatJid)
        if (chat != null) {
            upsertChat(
                chat.copy(
                    hasEditedMessages = chat.hasEditedMessages || keepHistory,
                    lastMessagePreview = if (chat.lastMessageId == targetId) capChatPreview(newText) else chat.lastMessagePreview
                )
            )
        }
    }

    @Transaction
    suspend fun markViewOnceStrippedIfUndownloaded(messageId: String, mediaTypeHint: String = "") {
        val existing = getMessage(messageId) ?: return
        val hasLocalFile = !existing.localMediaPath.isNullOrBlank() &&
            java.io.File(existing.localMediaPath).let { it.exists() && it.length() > 0L }
        if (hasLocalFile) {
            if (!existing.isViewOnce || existing.viewOnceState == "NONE" || existing.viewOnceState == "PENDING") {
                upsertMessage(existing.copy(isViewOnce = true, viewOnceState = "AVAILABLE"))
            }
            return
        }
        val resolvedType = when {
            existing.msgType in setOf("IMAGE", "VIDEO", "PTT", "AUDIO") -> existing.msgType
            mediaTypeHint in setOf("IMAGE", "VIDEO", "PTT", "AUDIO") -> mediaTypeHint
            else -> "VIEW_ONCE_STRIPPED"
        }
        val updated = existing.copy(
            msgType = resolvedType,
            isViewOnce = true,
            viewOnceState = "STRIPPED"
        )
        upsertMessage(updated)
        val chat = getChat(existing.chatJid)
        if (chat != null && chat.lastMessageId == messageId) {
            upsertChat(
                chat.copy(
                    lastMessagePreview = previewTextFor(updated),
                    lastMessageType = "VIEW_ONCE_$resolvedType"
                )
            )
        }
    }

    @Transaction
    suspend fun markViewOnceOpened(messageId: String) {
        val existing = getMessage(messageId) ?: return
        if (!existing.isViewOnce) return
        val updated = existing.copy(
            viewOnceState = "STRIPPED",
            deliveryStatus = if (existing.isFromMe) existing.deliveryStatus else "PLAYED",
            playedAt = if (!existing.isFromMe && existing.playedAt == 0L) System.currentTimeMillis() else existing.playedAt
        )
        upsertMessage(updated)
        val chat = getChat(existing.chatJid)
        if (chat != null && chat.lastMessageId == messageId) {
            upsertChat(
                chat.copy(
                    lastMessagePreview = previewTextFor(updated),
                    lastMessageType = "VIEW_ONCE_${updated.msgType}"
                )
            )
        }
    }

    companion object {
        fun deliveryRank(status: String): Int = when (status.uppercase()) {
            "PLAYED" -> 4
            "READ" -> 3
            "DELIVERED" -> 2
            "SENT", "LOCAL_SENT" -> 1
            else -> 0
        }

        fun safeSenderLabelForChatPreview(msg: ChatMessage): String {
            if (msg.isFromMe) return ""
            val cleanName = msg.senderName.trim()
            if (cleanName.isNotBlank() &&
                !com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver.isGroupJidLikeIdentifier(cleanName, msg.chatJid) &&
                com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver.isUsableDisplayName(cleanName, msg.senderJid)
            ) {
                return cleanName
            }
            val sJid = msg.senderJid.trim()
            if (sJid.isBlank() ||
                sJid == msg.chatJid ||
                com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver.isGroupJidLikeIdentifier(sJid, msg.chatJid)
            ) {
                return ""
            }
            if (sJid.endsWith("@s.whatsapp.net", ignoreCase = true)) {
                val formatted = com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
                    .formatIntlPhoneCompact(sJid.substringBefore("@").substringBefore(":"))
                if (formatted.isNotBlank()) return formatted
            }
            return ""
        }

        /** The chat list's last-message line for [msg], capped at [CHAT_PREVIEW_MAX_CHARS]. */
        fun previewTextFor(msg: ChatMessage): String = capChatPreview(fullPreviewTextFor(msg))

        private fun fullPreviewTextFor(msg: ChatMessage): String {
            val voStripped = (msg.isViewOnce && msg.viewOnceState == "STRIPPED") ||
                msg.msgType == "VIEW_ONCE_STRIPPED"
            return when {
                msg.isDeletedBySender -> "🚫 ${msg.body.ifBlank { "Deleted message" }}"
                voStripped -> when (msg.msgType) {
                    "VIDEO" -> "Opened · Video"
                    "AUDIO", "PTT" -> "Opened · Voice message"
                    "IMAGE" -> "Opened · Photo"
                    else -> "Opened"
                }
                msg.isViewOnce -> when (msg.msgType) {
                    "VIDEO" -> "Video"
                    "AUDIO", "PTT" -> "Voice message"
                    else -> "Photo"
                }
                msg.msgType == "PTT" -> "🎤 Voice message (${formatDurationShort(msg.durationSec)})"
                msg.msgType == "AUDIO" -> "🎵 Audio (${formatDurationShort(msg.durationSec)})"
                msg.msgType == "CALL" -> "📞 ${msg.body.replace("|", " · ").ifBlank { "Voice call" }}"
                msg.msgType == "IMAGE" -> msg.body.ifBlank { "📷 Photo" }
                msg.msgType == "VIDEO" -> msg.body.ifBlank { "🎥 Video" }
                msg.msgType == "GIF" -> msg.body.ifBlank { "GIF" }
                msg.msgType == "DOCUMENT" -> msg.body.ifBlank { "📄 Document" }
                msg.msgType == "LOCATION" -> {
                    val label = msg.body.substringAfter("(", "").substringBeforeLast(")").trim()
                    if (label.isNotBlank()) "📍 $label" else "📍 Location"
                }
                msg.msgType == "STICKER" -> "💟 Sticker"
                msg.msgType == "POLL" -> "📊 ${msg.body.ifBlank { "Poll" }}"
                msg.msgType == "INTERACTIVE" -> msg.body.ifBlank {
                    com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.interactive_message_label)
                }
                msg.msgType == "UNDECRYPTABLE" -> if (msg.body.startsWith("Couldn't open")) msg.body else "⏳ Waiting for this message"
                else -> msg.body
            }
        }

        /**
         * Whether a message should become the chat's last-message line in the list.
         * Messages you send carry this phone's exact time; replies carry the server's time cut to
         * whole seconds. So a quick reply (Meta AI answers within a second) can look up to a
         * second older than your question. A brand-new reply that close behind your own last
         * message still takes over the line, like WhatsApp.
         */
        fun shouldAdvanceChatPreview(
            incomingTs: Long,
            incomingFromMe: Boolean,
            isNewMessage: Boolean,
            sameMessage: Boolean,
            lastTs: Long,
            lastFromMe: Boolean
        ): Boolean = incomingTs >= lastTs ||
            sameMessage ||
            (incomingFromMe && incomingTs / 1000L == lastTs / 1000L) ||
            (!incomingFromMe && isNewMessage && lastFromMe && lastTs - incomingTs < QUICK_REPLY_SKEW_MS)

        private const val QUICK_REPLY_SKEW_MS = 2_000L

        private fun formatDurationShort(sec: Int): String {
            val s = sec.coerceAtLeast(0)
            return "%d:%02d".format(s / 60, s % 60)
        }

        /**
         * Resolves the unread count when merging a HistorySync chat snapshot with an existing chat row.
         * - Open chat always stays at 0.
         * - Negative incoming unread count means the server omitted unread_count in this sync batch;
         *   preserve existingUnreadCount instead of wiping it to 0.
         * - Stale sync batches (timestamp <= existingLastTimestamp) must not re-inflate unreadCount
         *   from 0 when the latest message in the chat is already from us.
         */
        fun resolveHistorySyncUnreadCount(
            isCurrentlyOpen: Boolean,
            incomingUnreadCount: Int,
            incomingLastTimestamp: Long,
            existingUnreadCount: Int,
            existingLastFromMe: Boolean,
            existingLastTimestamp: Long
        ): Int = when {
            isCurrentlyOpen -> 0
            incomingUnreadCount < 0 -> existingUnreadCount.coerceAtLeast(0)
            // An older history chunk can't clear a count that newer messages set.
            incomingUnreadCount == 0 &&
                existingUnreadCount > 0 &&
                incomingLastTimestamp in 1 until existingLastTimestamp -> existingUnreadCount
            incomingUnreadCount > 0 &&
                existingLastFromMe &&
                existingUnreadCount == 0 &&
                incomingLastTimestamp <= existingLastTimestamp -> 0
            else -> incomingUnreadCount.coerceAtLeast(0)
        }
    }
}
