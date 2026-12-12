package com.wa.beastclient.core.perf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Debug-only Room database seeder for performance and stress testing (A1.2).
 *
 * Writes directly to Room's SQLite database using compiled statements inside batched
 * transactions so 100k messages seed in a few seconds and 1M stress messages stay well
 * under 60 s with a flat heap. Never touches WhatsApp servers or the Rust bridge.
 *
 * Every seeded row uses a `seed_` prefix so [clearSeededData] can remove test data
 * without touching any real chats or messages.
 */
object DebugDatabaseSeeder {

    const val SEED_PREFIX = "seed_"
    private const val PREFS_NAME = "wupp_debug_seed_prefs"
    private const val KEY_BYPASS_LINK_SCREEN = "debug_seed_bypass_link_screen"
    private const val THUMBS_DIR = "debug_seed_thumbs"
    private const val THUMB_POOL_SIZE = 24
    private const val TX_BATCH_SIZE = 10_000
    private const val OWN_SEED_JID = "seed_self@s.whatsapp.net"

    enum class Preset(
        val label: String,
        val subtitle: String,
        val chatCount: Int,
        val messageCount: Int,
        val largeGroupCount: Int,
        val largeGroupMembers: Int,
        val mediaRowCount: Int,
        val statusCount: Int
    ) {
        QUICK(
            label = "Quick (10k messages)",
            subtitle = "100 chats, 10,000 messages, 1 large group (1k members), 500 media",
            chatCount = 100,
            messageCount = 10_000,
            largeGroupCount = 1,
            largeGroupMembers = 1_000,
            mediaRowCount = 500,
            statusCount = 10
        ),
        STANDARD(
            label = "Standard (100k messages)",
            subtitle = "1,000 chats, 100,000 messages, 3 groups of 1k members, 5,000 media",
            chatCount = 1_000,
            messageCount = 100_000,
            largeGroupCount = 3,
            largeGroupMembers = 1_000,
            mediaRowCount = 5_000,
            statusCount = 20
        ),
        STRESS(
            label = "Stress (1M messages)",
            subtitle = "1,000 chats, 1,000,000 messages, 3 groups of 1k members, 5,000 media",
            chatCount = 1_000,
            messageCount = 1_000_000,
            largeGroupCount = 3,
            largeGroupMembers = 1_000,
            mediaRowCount = 5_000,
            statusCount = 20
        )
    }

    data class Progress(
        val stage: String,
        val completed: Int,
        val total: Int
    ) {
        val fraction: Float
            get() = if (total <= 0) 0f else (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    data class SeedResult(
        val preset: Preset,
        val chatsInserted: Int,
        val messagesInserted: Int,
        val contactsInserted: Int,
        val mediaRowsInserted: Int,
        val statusesInserted: Int,
        val elapsedMs: Long
    )

    data class SeedSummary(
        val seededChats: Int,
        val seededMessages: Int
    )

    fun isBypassLinkScreenEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BYPASS_LINK_SCREEN, false)

    fun setBypassLinkScreenEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BYPASS_LINK_SCREEN, enabled)
            .apply()
    }

    suspend fun getSeedSummary(db: WaUiDatabase): SeedSummary = withContext(Dispatchers.IO) {
        val sqlDb = db.openHelper.readableDatabase
        val chats = queryCount(sqlDb, "SELECT COUNT(*) FROM chats WHERE jid LIKE 'seed_%'")
        val msgs = queryCount(sqlDb, "SELECT COUNT(*) FROM messages WHERE id LIKE 'seed_%'")
        SeedSummary(seededChats = chats, seededMessages = msgs)
    }

    suspend fun clearSeededData(
        context: Context,
        db: WaUiDatabase
    ): Long = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        val sqlDb = db.openHelper.writableDatabase
        sqlDb.beginTransactionNonExclusive()
        try {
            sqlDb.execSQL("DELETE FROM poll_votes WHERE poll_id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM polls WHERE message_id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM message_reactions WHERE message_id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM messages WHERE id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM chats WHERE jid LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM contacts WHERE jid LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM statuses WHERE id LIKE 'seed_%'")
            sqlDb.setTransactionSuccessful()
        } finally {
            sqlDb.endTransaction()
        }
        File(context.applicationContext.filesDir, THUMBS_DIR).deleteRecursively()
        setBypassLinkScreenEnabled(context, false)
        db.invalidationTracker.refreshVersionsAsync()
        SystemClock.elapsedRealtime() - start
    }

    suspend fun seed(
        context: Context,
        db: WaUiDatabase,
        preset: Preset,
        onProgress: (Progress) -> Unit = {}
    ): SeedResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val appContext = context.applicationContext

        onProgress(Progress("Generating fake thumbnails…", 0, preset.messageCount))
        val thumbFiles = ensureFakeThumbnails(appContext)
        val sqlDb = db.openHelper.writableDatabase

        // Remove any previous seed data first so repeated runs stay deterministic and clean.
        onProgress(Progress("Clearing previous seed rows…", 0, preset.messageCount))
        clearSeededRowsInternal(sqlDb)

        val nowMs = System.currentTimeMillis()
        val chatSpecs = buildChatSpecs(preset, nowMs, thumbFiles)

        // 1. Contacts (all DM contacts + 1,000 members for the large groups)
        onProgress(Progress("Seeding contacts…", 0, preset.messageCount))
        val contactsCount = insertContacts(sqlDb, chatSpecs, preset, nowMs, thumbFiles)

        // 2. Chats
        onProgress(Progress("Seeding ${preset.chatCount} chats…", 0, preset.messageCount))
        insertChats(sqlDb, chatSpecs)

        // 3. Messages (+ reactions + polls) in batched transactions
        val messageStats = insertMessages(
            sqlDb = sqlDb,
            chatSpecs = chatSpecs,
            preset = preset,
            nowMs = nowMs,
            thumbFiles = thumbFiles,
            onProgress = onProgress
        )

        // 4. Statuses (for Journey 14)
        onProgress(Progress("Seeding statuses…", preset.messageCount, preset.messageCount))
        insertStatuses(sqlDb, preset.statusCount, nowMs, thumbFiles)

        // Notify Room observers so HomeScreen / ChatScreen update immediately.
        db.invalidationTracker.refreshVersionsAsync()

        val elapsed = SystemClock.elapsedRealtime() - startMs
        SeedResult(
            preset = preset,
            chatsInserted = chatSpecs.size,
            messagesInserted = messageStats.messagesInserted,
            contactsInserted = contactsCount,
            mediaRowsInserted = messageStats.mediaInserted,
            statusesInserted = preset.statusCount,
            elapsedMs = elapsed
        )
    }

    private fun clearSeededRowsInternal(sqlDb: SupportSQLiteDatabase) {
        sqlDb.beginTransactionNonExclusive()
        try {
            sqlDb.execSQL("DELETE FROM poll_votes WHERE poll_id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM polls WHERE message_id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM message_reactions WHERE message_id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM messages WHERE id LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM chats WHERE jid LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM contacts WHERE jid LIKE 'seed_%'")
            sqlDb.execSQL("DELETE FROM statuses WHERE id LIKE 'seed_%'")
            sqlDb.setTransactionSuccessful()
        } finally {
            sqlDb.endTransaction()
        }
    }

    private data class ChatSpec(
        val index: Int,
        val jid: String,
        val name: String,
        val isGroup: Boolean,
        val isLargeGroup: Boolean,
        val isPinned: Boolean,
        val pinOrder: Long,
        val isMuted: Boolean,
        val isArchived: Boolean,
        val isLocked: Boolean,
        val isFavorite: Boolean,
        val isChannel: Boolean,
        val unreadCount: Int,
        val avatarPath: String?,
        val lastTimestamp: Long,
        val targetMessages: Int
    )

    private fun buildChatSpecs(
        preset: Preset,
        nowMs: Long,
        thumbFiles: List<File>
    ): List<ChatSpec> {
        val totalChats = preset.chatCount.coerceAtLeast(10)
        val largeGroups = preset.largeGroupCount.coerceAtMost(totalChats - 5)
        val regularGroups = (totalChats / 10).coerceAtLeast(3)
        val channels = 5.coerceAtMost(totalChats / 20)

        // Allocate messages carefully so benchmark journeys have exact targets:
        // - Chat 0 (Hero Mixed DM): 1,200+ mixed messages (Journey 6: scroll up 500 mixed)
        // - Chat 1 (Hero Unread DM): 500 messages with 300 unread (Journey 5: 300 unread)
        // - Chats 2..(2+largeGroups-1): 3 large groups, each with >= largeGroupMembers messages
        //   from distinct senders so dao.getDistinctSenders returns 1,000 members.
        val heroMixedTarget = 1_200.coerceAtMost(preset.messageCount / 5)
        val heroUnreadTarget = 500.coerceAtMost(preset.messageCount / 10)
        val largeGroupTarget = preset.largeGroupMembers.coerceAtLeast(1_000)

        val reservedMessages = heroMixedTarget + heroUnreadTarget + (largeGroups * largeGroupTarget)
        val remainingChats = (totalChats - 2 - largeGroups).coerceAtLeast(1)
        val remainingMessages = (preset.messageCount - reservedMessages).coerceAtLeast(remainingChats)
        val basePerChat = (remainingMessages / remainingChats).coerceAtLeast(1)
        var extraMessages = (remainingMessages - basePerChat * remainingChats).coerceAtLeast(0)

        val specs = ArrayList<ChatSpec>(totalChats)
        for (i in 0 until totalChats) {
            val isHeroMixed = i == 0
            val isHeroUnread = i == 1
            val isLargeGroup = i in 2 until (2 + largeGroups)
            val isChannel = !isHeroMixed && !isHeroUnread && !isLargeGroup && i in (totalChats - channels) until totalChats
            val isRegularGroup = !isHeroMixed && !isHeroUnread && !isLargeGroup && !isChannel &&
                i < (2 + largeGroups + regularGroups)
            val isGroup = isLargeGroup || isRegularGroup

            val jid = when {
                isChannel -> "${SEED_PREFIX}chan_${i.toString().padStart(4, '0')}@newsletter"
                isGroup -> "${SEED_PREFIX}grp_${i.toString().padStart(4, '0')}@g.us"
                else -> "${SEED_PREFIX}dm_${i.toString().padStart(4, '0')}@s.whatsapp.net"
            }

            val name = when {
                isHeroMixed -> "Seed Mixed Timeline"
                isHeroUnread -> "Seed 300 Unread"
                isLargeGroup -> "Seed Mega Group #${i - 1} (${preset.largeGroupMembers})"
                isChannel -> "Seed News Channel #${i - (totalChats - channels) + 1}"
                isRegularGroup -> "${GROUP_NAMES[i % GROUP_NAMES.size]} #${i}"
                else -> "${FIRST_NAMES[i % FIRST_NAMES.size]} ${LAST_NAMES[(i / FIRST_NAMES.size) % LAST_NAMES.size]}"
            }

            val target = when {
                isHeroMixed -> heroMixedTarget
                isHeroUnread -> heroUnreadTarget
                isLargeGroup -> largeGroupTarget
                else -> {
                    val bonus = if (extraMessages > 0) {
                        extraMessages -= 1
                        1
                    } else 0
                    basePerChat + bonus
                }
            }

            val isPinned = i < 3
            val isMuted = !isPinned && i in 10 until 20
            val isArchived = !isPinned && !isChannel && i in 20 until 40
            val isLocked = !isPinned && !isArchived && !isChannel && i in 40 until 45
            val isFavorite = i < 12
            val unreadCount = when {
                isHeroUnread -> 300
                i in 3..15 -> (i % 7) + 1
                else -> 0
            }

            val avatarPath = if (thumbFiles.isNotEmpty() && i % 3 != 2) {
                thumbFiles[i % thumbFiles.size].absolutePath
            } else null

            specs.add(
                ChatSpec(
                    index = i,
                    jid = jid,
                    name = name,
                    isGroup = isGroup,
                    isLargeGroup = isLargeGroup,
                    isPinned = isPinned,
                    pinOrder = if (isPinned) (3 - i).toLong() else 0L,
                    isMuted = isMuted,
                    isArchived = isArchived,
                    isLocked = isLocked,
                    isFavorite = isFavorite,
                    isChannel = isChannel,
                    unreadCount = unreadCount,
                    avatarPath = avatarPath,
                    lastTimestamp = nowMs - (i.toLong() * 60_000L),
                    targetMessages = target
                )
            )
        }
        return specs
    }

    private fun insertContacts(
        sqlDb: SupportSQLiteDatabase,
        chatSpecs: List<ChatSpec>,
        preset: Preset,
        nowMs: Long,
        thumbFiles: List<File>
    ): Int {
        val stmt = sqlDb.compileStatement(
            "INSERT OR REPLACE INTO contacts (jid, name, about_text, avatar_path, is_saved, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)"
        )
        var count = 0
        sqlDb.beginTransactionNonExclusive()
        try {
            // DM contacts
            for (chat in chatSpecs) {
                if (!chat.isGroup && !chat.isChannel) {
                    bindContact(stmt, chat.jid, chat.name, "Seed test contact", chat.avatarPath, 1L, nowMs)
                    stmt.executeInsert()
                    count += 1
                }
            }
            // Dedicated 1,000 group member contacts
            for (m in 0 until preset.largeGroupMembers) {
                val jid = memberJid(m)
                val name = "${FIRST_NAMES[m % FIRST_NAMES.size]} ${LAST_NAMES[(m / FIRST_NAMES.size) % LAST_NAMES.size]} $m"
                val avatar = if (thumbFiles.isNotEmpty() && m % 4 == 0) thumbFiles[m % thumbFiles.size].absolutePath else null
                bindContact(stmt, jid, name, "Group member #$m", avatar, if (m < 200) 1L else 0L, nowMs)
                stmt.executeInsert()
                count += 1
            }
            sqlDb.setTransactionSuccessful()
        } finally {
            stmt.close()
            sqlDb.endTransaction()
        }
        return count
    }

    private fun bindContact(
        stmt: SupportSQLiteStatement,
        jid: String,
        name: String,
        about: String,
        avatarPath: String?,
        isSaved: Long,
        updatedAt: Long
    ) {
        stmt.clearBindings()
        stmt.bindString(1, jid)
        stmt.bindString(2, name)
        stmt.bindString(3, about)
        if (avatarPath != null) stmt.bindString(4, avatarPath) else stmt.bindNull(4)
        stmt.bindLong(5, isSaved)
        stmt.bindLong(6, updatedAt)
    }

    private fun insertChats(
        sqlDb: SupportSQLiteDatabase,
        chatSpecs: List<ChatSpec>
    ) {
        val stmt = sqlDb.compileStatement(
            """
            INSERT OR REPLACE INTO chats (
                jid, name, avatar_path, about_text, is_group, is_favorite, is_pinned, pin_order,
                is_muted, mute_end_time, is_archived, unread_count, last_message_id,
                last_message_preview, last_message_type, last_message_from_me, last_message_status,
                last_message_is_deleted, last_message_timestamp, last_message_sender_name,
                has_deleted_messages, has_edited_messages, is_online, last_seen, chat_presence,
                ephemeral_duration, is_community_parent, parent_group_jid, is_default_subgroup,
                is_locked, local_archive_override
            ) VALUES (
                ?, ?, ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?,
                ?, ?, ?, ?,
                ?, ?, ?,
                ?, ?, ?, ?, ?,
                ?, ?, ?, ?,
                ?, ?
            )
            """.trimIndent()
        )
        sqlDb.beginTransactionNonExclusive()
        try {
            for (c in chatSpecs) {
                stmt.clearBindings()
                stmt.bindString(1, c.jid)
                stmt.bindString(2, c.name)
                if (c.avatarPath != null) stmt.bindString(3, c.avatarPath) else stmt.bindNull(3)
                stmt.bindString(4, if (c.isGroup) "Seeded group for performance testing" else "Hey there! Seed test user.")
                stmt.bindLong(5, if (c.isGroup) 1L else 0L)
                stmt.bindLong(6, if (c.isFavorite) 1L else 0L)
                stmt.bindLong(7, if (c.isPinned) 1L else 0L)
                stmt.bindLong(8, c.pinOrder)
                stmt.bindLong(9, if (c.isMuted) 1L else 0L)
                stmt.bindLong(10, 0L)
                stmt.bindLong(11, if (c.isArchived) 1L else 0L)
                stmt.bindLong(12, c.unreadCount.toLong())
                stmt.bindString(13, "${SEED_PREFIX}m_${c.index}_${c.targetMessages - 1}")
                stmt.bindString(14, SAMPLE_TEXTS[c.index % SAMPLE_TEXTS.size])
                stmt.bindString(15, "TEXT")
                stmt.bindLong(16, if (c.index % 2 == 0) 1L else 0L)
                stmt.bindString(17, "READ")
                stmt.bindLong(18, 0L)
                stmt.bindLong(19, c.lastTimestamp)
                stmt.bindString(20, if (c.isGroup) FIRST_NAMES[c.index % FIRST_NAMES.size] else "")
                stmt.bindLong(21, 0L)
                stmt.bindLong(22, 0L)
                stmt.bindLong(23, if (c.index < 5 && !c.isGroup) 1L else 0L)
                stmt.bindLong(24, c.lastTimestamp)
                stmt.bindString(25, "")
                stmt.bindLong(26, if (c.index == 5) 604800L else 0L)
                stmt.bindLong(27, 0L)
                stmt.bindString(28, "")
                stmt.bindLong(29, 0L)
                stmt.bindLong(30, if (c.isLocked) 1L else 0L)
                stmt.bindLong(31, 0L)
                stmt.executeInsert()
            }
            sqlDb.setTransactionSuccessful()
        } finally {
            stmt.close()
            sqlDb.endTransaction()
        }
    }

    private data class MessageInsertStats(
        val messagesInserted: Int,
        val mediaInserted: Int
    )

    private suspend fun insertMessages(
        sqlDb: SupportSQLiteDatabase,
        chatSpecs: List<ChatSpec>,
        preset: Preset,
        nowMs: Long,
        thumbFiles: List<File>,
        onProgress: (Progress) -> Unit
    ): MessageInsertStats {
        val msgStmt = sqlDb.compileStatement(
            """
            INSERT OR REPLACE INTO messages (
                id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type,
                mime_type, local_media_path, media_sha256, file_size, duration_sec, waveform_csv,
                audio_transcript, delivery_status, is_deleted_by_sender, deleted_at, is_edited,
                edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration,
                ephemeral_start, quoted_id, quoted_sender, quoted_body, mentions_csv,
                reaction_summary, is_pinned, pinned_until, pinned_at, delivered_at, read_at,
                played_at, link_url, link_title, link_description, link_thumb_path, media_width,
                media_height, has_hd_copy, quoted_type, interactive_json, is_forwarded,
                forwarding_score, album_parent_id, is_broadcast
            ) VALUES (
                ?, ?, ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?,
                ?, ?, ?
            )
            """.trimIndent()
        )
        val reactStmt = sqlDb.compileStatement(
            "INSERT OR REPLACE INTO message_reactions (message_id, actor, emoji, updated_at) VALUES (?, ?, ?, ?)"
        )
        val pollStmt = sqlDb.compileStatement(
            "INSERT OR REPLACE INTO polls (message_id, chat_jid, options_json, selectable_count) VALUES (?, ?, ?, ?)"
        )
        val voteStmt = sqlDb.compileStatement(
            "INSERT OR REPLACE INTO poll_votes (poll_id, voter, voter_jid, options_json, updated_at) VALUES (?, ?, ?, ?, ?)"
        )

        val totalTarget = chatSpecs.sumOf { it.targetMessages }
        // Spread media rows evenly across messages so we hit preset.mediaRowCount reliably.
        val mediaStride = (totalTarget / preset.mediaRowCount.coerceAtLeast(1)).coerceAtLeast(1)

        var inserted = 0
        var mediaInserted = 0
        var inTxCount = 0

        sqlDb.beginTransactionNonExclusive()
        try {
            for (chat in chatSpecs) {
                val count = chat.targetMessages
                val oldestTs = chat.lastTimestamp - (count.toLong() * 45_000L)
                var prevMsgId: String? = null
                var prevBody = ""

                for (j in 0 until count) {
                    val msgId = "${SEED_PREFIX}m_${chat.index}_$j"
                    val ts = oldestTs + (j.toLong() * 45_000L)

                    val isFromMe: Boolean
                    val senderJid: String
                    val senderName: String
                    if (chat.isLargeGroup) {
                        // Guarantee all 1,000 distinct members send at least one message in each large group.
                        val memberIdx = j % preset.largeGroupMembers
                        isFromMe = false
                        senderJid = memberJid(memberIdx)
                        senderName = "${FIRST_NAMES[memberIdx % FIRST_NAMES.size]} $memberIdx"
                    } else if (chat.isGroup) {
                        isFromMe = (j % 4 == 0)
                        val memberIdx = (chat.index * 7 + j) % 30
                        senderJid = if (isFromMe) OWN_SEED_JID else memberJid(memberIdx)
                        senderName = if (isFromMe) "You" else "${FIRST_NAMES[memberIdx % FIRST_NAMES.size]} $memberIdx"
                    } else if (chat.isChannel) {
                        isFromMe = false
                        senderJid = chat.jid
                        senderName = chat.name
                    } else {
                        isFromMe = (j % 2 == 0)
                        senderJid = if (isFromMe) OWN_SEED_JID else chat.jid
                        senderName = if (isFromMe) "You" else chat.name
                    }

                    // Determine message type:
                    // - Chat 0 (Hero Mixed) cycles through EVERY supported message type & modifier.
                    // - Other chats hit the media quota at mediaStride, plus occasional voice/doc/poll/location.
                    val isHero = chat.index == 0
                    val forceMedia = !isHero && mediaInserted < preset.mediaRowCount && (inserted % mediaStride == 0)
                    val kindSlot = if (isHero) j % 24 else if (forceMedia) (mediaInserted % 4) + 1 else 0

                    var msgType = "TEXT"
                    var body = SAMPLE_TEXTS[(chat.index + j) % SAMPLE_TEXTS.size]
                    var mimeType = ""
                    var localMediaPath: String? = null
                    var fileSize = 0L
                    var durationSec = 0
                    var waveformCsv = ""
                    var audioTranscript: String? = null
                    var deliveryStatus = if (isFromMe) DELIVERY_STATUSES[j % DELIVERY_STATUSES.size] else "READ"
                    var isDeleted = false
                    var deletedAt = 0L
                    var isEdited = false
                    var editedAt = 0L
                    var isViewOnce = false
                    var viewOnceState = "NONE"
                    var isEphemeral = chat.index == 5
                    var ephemeralDuration = if (isEphemeral) 604800 else 0
                    var quotedId: String? = null
                    var quotedSender: String? = null
                    var quotedBody: String? = null
                    var quotedType = ""
                    var mentionsCsv = ""
                    var reactionSummary = ""
                    var isPinned = false
                    var linkUrl = ""
                    var linkTitle = ""
                    var linkDescription = ""
                    var linkThumbPath = ""
                    var mediaWidth = 0
                    var mediaHeight = 0
                    var interactiveJson = ""
                    var isForwarded = false
                    var forwardingScore = 0
                    var albumParentId = ""
                    var isBroadcast = false

                    val thumb = if (thumbFiles.isNotEmpty()) thumbFiles[(chat.index + j) % thumbFiles.size] else null

                    when (kindSlot) {
                        1 -> { // IMAGE
                            msgType = "IMAGE"
                            body = if (j % 3 == 0) "Photo caption #$j" else ""
                            mimeType = "image/jpeg"
                            localMediaPath = thumb?.absolutePath
                            fileSize = 185_000L + (j % 40) * 1_024L
                            mediaWidth = 1280
                            mediaHeight = if (j % 2 == 0) 960 else 1600
                            mediaInserted += 1
                        }
                        2 -> { // VIDEO
                            msgType = "VIDEO"
                            body = if (j % 2 == 0) "Clip #$j" else ""
                            mimeType = "video/mp4"
                            localMediaPath = thumb?.absolutePath
                            fileSize = 2_400_000L
                            durationSec = 14 + (j % 45)
                            mediaWidth = 1280
                            mediaHeight = 720
                            mediaInserted += 1
                        }
                        3 -> { // GIF
                            msgType = "GIF"
                            body = ""
                            mimeType = "image/gif"
                            localMediaPath = thumb?.absolutePath
                            fileSize = 420_000L
                            mediaWidth = 480
                            mediaHeight = 360
                            mediaInserted += 1
                        }
                        4 -> { // STICKER
                            msgType = "STICKER"
                            body = ""
                            mimeType = "image/webp"
                            localMediaPath = thumb?.absolutePath
                            fileSize = 38_000L
                            mediaWidth = 512
                            mediaHeight = 512
                            mediaInserted += 1
                        }
                        5 -> { // PTT (voice note)
                            msgType = "PTT"
                            body = ""
                            mimeType = "audio/ogg; codecs=opus"
                            fileSize = 44_000L
                            durationSec = 8 + (j % 35)
                            waveformCsv = SAMPLE_WAVEFORM
                            audioTranscript = if (j % 2 == 0) "Quick voice note test transcript number $j." else null
                            deliveryStatus = if (isFromMe) "PLAYED" else "READ"
                        }
                        6 -> { // AUDIO
                            msgType = "AUDIO"
                            body = "Track_$j.mp3"
                            mimeType = "audio/mpeg"
                            fileSize = 1_850_000L
                            durationSec = 142
                        }
                        7 -> { // DOCUMENT
                            msgType = "DOCUMENT"
                            body = "Quarterly_Notes_$j.pdf"
                            mimeType = "application/pdf"
                            fileSize = 612_000L
                        }
                        8 -> { // LOCATION
                            msgType = "LOCATION"
                            body = "31.52040, 74.35870 (Central Park — Main Boulevard)"
                        }
                        9 -> { // POLL
                            msgType = "POLL"
                            body = "Which time works best for the sync?"
                            pollStmt.clearBindings()
                            pollStmt.bindString(1, msgId)
                            pollStmt.bindString(2, chat.jid)
                            pollStmt.bindString(3, """["10:00 AM","2:00 PM","6:00 PM"]""")
                            pollStmt.bindLong(4, 1L)
                            pollStmt.executeInsert()

                            voteStmt.clearBindings()
                            voteStmt.bindString(1, msgId)
                            voteStmt.bindString(2, "me")
                            voteStmt.bindString(3, OWN_SEED_JID)
                            voteStmt.bindString(4, """["2:00 PM"]""")
                            voteStmt.bindLong(5, ts + 5_000L)
                            voteStmt.executeInsert()
                        }
                        10 -> { // INTERACTIVE
                            msgType = "INTERACTIVE"
                            body = "Your seed order is ready."
                            interactiveJson = SAMPLE_INTERACTIVE_JSON
                        }
                        11 -> { // CALL
                            msgType = "CALL"
                            body = if (j % 2 == 0) "Missed voice call" else "Missed video call"
                        }
                        12 -> { // SYSTEM
                            msgType = "SYSTEM"
                            body = "Messages in this seed chat are generated locally."
                        }
                        13 -> { // VIEW_ONCE available
                            msgType = "IMAGE"
                            body = ""
                            mimeType = "image/jpeg"
                            isViewOnce = true
                            viewOnceState = "AVAILABLE"
                            mediaWidth = 1080
                            mediaHeight = 1440
                        }
                        14 -> { // VIEW_ONCE_STRIPPED
                            msgType = "VIEW_ONCE_STRIPPED"
                            body = ""
                            isViewOnce = true
                            viewOnceState = "STRIPPED"
                        }
                        15 -> { // UNDECRYPTABLE
                            msgType = "UNDECRYPTABLE"
                            body = "Waiting for this message."
                        }
                        16 -> { // Long text (Read more)
                            msgType = "TEXT"
                            body = LONG_SAMPLE_TEXT
                        }
                        17 -> { // Formatted + link preview
                            msgType = "TEXT"
                            body = "Check *bold*, _italic_, ~strike~, `code` and https://example.com/wupp-seed"
                            linkUrl = "https://example.com/wupp-seed"
                            linkTitle = "Example Seed Link Preview"
                            linkDescription = "Local placeholder link preview card for timeline testing."
                            linkThumbPath = thumb?.absolutePath.orEmpty()
                        }
                        18 -> { // Jumbo emoji
                            msgType = "TEXT"
                            body = JUMBO_EMOJIS[j % JUMBO_EMOJIS.size]
                        }
                        19 -> { // Edited + reactions + pinned
                            msgType = "TEXT"
                            body = "Updated message text #$j (edited)"
                            isEdited = true
                            editedAt = ts + 15_000L
                            reactionSummary = "👍 2, ❤️ 1"
                            isPinned = (j == 19)
                            reactStmt.clearBindings()
                            reactStmt.bindString(1, msgId)
                            reactStmt.bindString(2, "me")
                            reactStmt.bindString(3, "👍")
                            reactStmt.bindLong(4, ts + 20_000L)
                            reactStmt.executeInsert()
                        }
                        20 -> { // Deleted by sender
                            msgType = "TEXT"
                            body = ""
                            isDeleted = true
                            deletedAt = ts + 10_000L
                        }
                        21 -> { // Forwarded many times + reply quote
                            msgType = "TEXT"
                            body = "Forwarded reply message #$j"
                            isForwarded = true
                            forwardingScore = 5
                            if (prevMsgId != null) {
                                quotedId = prevMsgId
                                quotedSender = senderJid
                                quotedBody = prevBody.ifBlank { "Previous message" }
                                quotedType = "TEXT"
                            }
                        }
                        22 -> { // Broadcast + mentions
                            msgType = "TEXT"
                            body = "Hello @seed_member_0001 — broadcast test #$j"
                            isBroadcast = true
                            mentionsCsv = memberJid(1)
                        }
                        23 -> { // Album item (4 photos share albumParentId in hero chat)
                            msgType = "IMAGE"
                            body = ""
                            mimeType = "image/jpeg"
                            localMediaPath = thumb?.absolutePath
                            fileSize = 150_000L
                            mediaWidth = 1080
                            mediaHeight = 1080
                            albumParentId = "${SEED_PREFIX}album_${j / 4}"
                            mediaInserted += 1
                        }
                        else -> {
                            // Standard TEXT; add occasional quote or reaction for realism
                            if (j % 17 == 0 && prevMsgId != null) {
                                quotedId = prevMsgId
                                quotedSender = senderJid
                                quotedBody = prevBody.take(80)
                                quotedType = "TEXT"
                            }
                            if (j % 29 == 0) {
                                reactionSummary = "😂 1"
                            }
                        }
                    }

                    msgStmt.clearBindings()
                    msgStmt.bindString(1, msgId)
                    msgStmt.bindString(2, chat.jid)
                    msgStmt.bindString(3, senderJid)
                    msgStmt.bindString(4, senderName)
                    msgStmt.bindLong(5, if (isFromMe) 1L else 0L)
                    msgStmt.bindLong(6, ts)
                    msgStmt.bindString(7, body)
                    msgStmt.bindString(8, msgType)
                    msgStmt.bindString(9, mimeType)
                    if (localMediaPath != null) msgStmt.bindString(10, localMediaPath) else msgStmt.bindNull(10)
                    msgStmt.bindNull(11) // media_sha256
                    msgStmt.bindLong(12, fileSize)
                    msgStmt.bindLong(13, durationSec.toLong())
                    msgStmt.bindString(14, waveformCsv)
                    if (audioTranscript != null) msgStmt.bindString(15, audioTranscript) else msgStmt.bindNull(15)
                    msgStmt.bindString(16, deliveryStatus)
                    msgStmt.bindLong(17, if (isDeleted) 1L else 0L)
                    msgStmt.bindLong(18, deletedAt)
                    msgStmt.bindLong(19, if (isEdited) 1L else 0L)
                    msgStmt.bindLong(20, editedAt)
                    msgStmt.bindLong(21, if (isViewOnce) 1L else 0L)
                    msgStmt.bindString(22, viewOnceState)
                    msgStmt.bindLong(23, if (isEphemeral) 1L else 0L)
                    msgStmt.bindLong(24, ephemeralDuration.toLong())
                    msgStmt.bindLong(25, if (isEphemeral) ts else 0L)
                    if (quotedId != null) msgStmt.bindString(26, quotedId) else msgStmt.bindNull(26)
                    if (quotedSender != null) msgStmt.bindString(27, quotedSender) else msgStmt.bindNull(27)
                    if (quotedBody != null) msgStmt.bindString(28, quotedBody) else msgStmt.bindNull(28)
                    msgStmt.bindString(29, mentionsCsv)
                    msgStmt.bindString(30, reactionSummary)
                    msgStmt.bindLong(31, if (isPinned) 1L else 0L)
                    msgStmt.bindLong(32, if (isPinned) nowMs + 86_400_000L else 0L)
                    msgStmt.bindLong(33, if (isPinned) ts else 0L)
                    msgStmt.bindLong(34, ts + 1_000L)
                    msgStmt.bindLong(35, ts + 2_000L)
                    msgStmt.bindLong(36, if (deliveryStatus == "PLAYED") ts + 3_000L else 0L)
                    msgStmt.bindString(37, linkUrl)
                    msgStmt.bindString(38, linkTitle)
                    msgStmt.bindString(39, linkDescription)
                    msgStmt.bindString(40, linkThumbPath)
                    msgStmt.bindLong(41, mediaWidth.toLong())
                    msgStmt.bindLong(42, mediaHeight.toLong())
                    msgStmt.bindLong(43, 0L)
                    msgStmt.bindString(44, quotedType)
                    msgStmt.bindString(45, interactiveJson)
                    msgStmt.bindLong(46, if (isForwarded) 1L else 0L)
                    msgStmt.bindLong(47, forwardingScore.toLong())
                    msgStmt.bindString(48, albumParentId)
                    msgStmt.bindLong(49, if (isBroadcast) 1L else 0L)
                    msgStmt.executeInsert()

                    prevMsgId = msgId
                    prevBody = body
                    inserted += 1
                    inTxCount += 1

                    if (inTxCount >= TX_BATCH_SIZE) {
                        sqlDb.setTransactionSuccessful()
                        sqlDb.endTransaction()
                        coroutineContext.ensureActive()
                        onProgress(Progress("Seeding messages ($inserted / $totalTarget)…", inserted, totalTarget))
                        sqlDb.beginTransactionNonExclusive()
                        inTxCount = 0
                    }
                }
            }
            sqlDb.setTransactionSuccessful()
        } finally {
            msgStmt.close()
            reactStmt.close()
            pollStmt.close()
            voteStmt.close()
            sqlDb.endTransaction()
        }

        onProgress(Progress("Seeded $inserted messages", inserted, totalTarget))
        return MessageInsertStats(messagesInserted = inserted, mediaInserted = mediaInserted)
    }

    private fun insertStatuses(
        sqlDb: SupportSQLiteDatabase,
        statusCount: Int,
        nowMs: Long,
        thumbFiles: List<File>
    ) {
        val stmt = sqlDb.compileStatement(
            "INSERT OR REPLACE INTO statuses " +
                "(id, sender_jid, sender_name, caption, msg_type, mime_type, local_media_path, timestamp, is_revoked, revoked_at, is_viewed) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        )
        sqlDb.beginTransactionNonExclusive()
        try {
            for (i in 0 until statusCount) {
                val isText = i % 3 == 0
                val thumb = if (!isText && thumbFiles.isNotEmpty()) thumbFiles[i % thumbFiles.size] else null
                stmt.clearBindings()
                stmt.bindString(1, "${SEED_PREFIX}status_$i")
                stmt.bindString(2, "${SEED_PREFIX}dm_${(i + 2).toString().padStart(4, '0')}@s.whatsapp.net")
                stmt.bindString(3, "${FIRST_NAMES[i % FIRST_NAMES.size]} ${LAST_NAMES[i % LAST_NAMES.size]}")
                stmt.bindString(4, if (isText) "Seed status update #$i" else "Photo status #$i")
                stmt.bindString(5, if (isText) "TEXT" else "IMAGE")
                stmt.bindString(6, if (isText) "" else "image/jpeg")
                if (thumb != null) stmt.bindString(7, thumb.absolutePath) else stmt.bindNull(7)
                stmt.bindLong(8, nowMs - (i.toLong() * 600_000L))
                stmt.bindLong(9, 0L)
                stmt.bindLong(10, 0L)
                stmt.bindLong(11, if (i >= statusCount / 2) 1L else 0L)
                stmt.executeInsert()
            }
            sqlDb.setTransactionSuccessful()
        } finally {
            stmt.close()
            sqlDb.endTransaction()
        }
    }

    /**
     * Generates a small pool of valid local JPEG thumbnails once so 5,000+ media rows
     * render real decodable images without bloating disk or slowing down seeding.
     */
    internal fun ensureFakeThumbnails(context: Context): List<File> {
        val dir = File(context.applicationContext.filesDir, THUMBS_DIR)
        if (!dir.exists()) dir.mkdirs()

        val files = ArrayList<File>(THUMB_POOL_SIZE)
        val palette = intArrayOf(
            Color.rgb(38, 120, 94),
            Color.rgb(52, 98, 152),
            Color.rgb(156, 82, 74),
            Color.rgb(122, 92, 158),
            Color.rgb(176, 128, 48),
            Color.rgb(66, 134, 146)
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until THUMB_POOL_SIZE) {
            val file = File(dir, "seed_thumb_${i.toString().padStart(2, '0')}.jpg")
            if (!file.exists() || file.length() == 0L) {
                val width = if (i % 2 == 0) 160 else 120
                val height = if (i % 2 == 0) 120 else 160
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(palette[i % palette.size])
                paint.color = Color.argb(90, 255, 255, 255)
                canvas.drawCircle(width * 0.35f, height * 0.4f, width * 0.25f, paint)
                paint.color = Color.argb(60, 0, 0, 0)
                canvas.drawRect(0f, height * 0.7f, width.toFloat(), height.toFloat(), paint)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
                }
                bmp.recycle()
            }
            files.add(file)
        }
        return files
    }

    private fun memberJid(index: Int): String =
        "${SEED_PREFIX}member_${index.toString().padStart(4, '0')}@s.whatsapp.net"

    private fun queryCount(sqlDb: SupportSQLiteDatabase, sql: String): Int =
        sqlDb.query(sql).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    private val DELIVERY_STATUSES = arrayOf("SENT", "DELIVERED", "READ", "READ", "READ")

    private val JUMBO_EMOJIS = arrayOf("🔥", "😂😂", "🎉✨🚀", "❤️")

    private const val SAMPLE_WAVEFORM = "12,24,48,64,52,38,70,84,60,44,30,54,76,62,40,22,18,36,58,42"

    private const val SAMPLE_INTERACTIVE_JSON =
        """{"header":"Seed Order #4021","body":"Test interactive card generated locally.","footer":"Wupp Seed","buttons":[{"kind":"reply","label":"Confirm","value":"ok"},{"kind":"copy","label":"Copy code","value":"WUPP-4021"}]}"""

    private val LONG_SAMPLE_TEXT = buildString {
        repeat(14) { idx ->
            append("Line ${idx + 1}: This is a long local seed message built to exercise multi-line wrapping and the Read more toggle inside the chat timeline. ")
        }
    }

    private val FIRST_NAMES = arrayOf(
        "Amina", "Bilal", "Clara", "Danish", "Elena", "Farhan", "Grace", "Hamza",
        "Iris", "Javed", "Kiran", "Liam", "Mariam", "Nadia", "Omar", "Priya",
        "Qasim", "Rania", "Sami", "Tariq", "Uma", "Victor", "Waleed", "Yara", "Zain"
    )

    private val LAST_NAMES = arrayOf(
        "Ahmed", "Bhatti", "Chen", "Diaz", "Evans", "Farooq", "Gomez", "Hassan",
        "Iqbal", "Khan", "Lopez", "Malik", "Noor", "Patel", "Qureshi", "Raza",
        "Shah", "Tanaka", "Usman", "Vargas"
    )

    private val GROUP_NAMES = arrayOf(
        "Weekend Plans", "Project Sync", "Family Chat", "Book Club", "Design Notes",
        "Cricket Squad", "Neighborhood", "Travel Crew", "Study Group", "Coffee Run"
    )

    private val SAMPLE_TEXTS = arrayOf(
        "Hey, are we still on for later today?",
        "Sounds good, I will be there in 10 minutes.",
        "Just finished checking the notes, everything looks solid.",
        "Can you send over the updated file when you get a chance?",
        "Haha that actually worked on the first try!",
        "Let me know once you reach home safely.",
        "Running a few minutes behind, traffic is heavy.",
        "Thanks! Really appreciate the quick turnaround.",
        "Did you see the update from earlier this morning?",
        "Sure thing, let's catch up after lunch.",
        "I left the keys on the counter by the door.",
        "Perfect, see you tomorrow morning!"
    )
}
