package com.wa.beastclient.core.perf

import android.content.Context
import android.os.SystemClock
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import kotlin.coroutines.coroutineContext

/**
 * Debug-only deterministic bridge event replay (A1.3).
 *
 * Feeds a recorded JSON-lines (`.jsonl`) burst of bridge events directly into Room
 * without any network connection, so a 10,000-message history sync or a 200-message
 * live burst can be repeated on demand with identical results.
 *
 * Every replayed row uses a `seed_replay_` prefix so [DebugDatabaseSeeder.clearSeededData]
 * cleans it up alongside seeded rows.
 */
object DebugEventReplay {

    const val REPLAY_PREFIX = "seed_replay_"
    private const val REPLAY_DIR = "debug_event_replays"
    private const val BATCH_SIZE = 200

    data class ReplayResult(
        val eventCount: Int,
        val messagesApplied: Int,
        val chatsTouched: Int,
        val droppedEvents: Int,
        val elapsedMs: Long
    )

    /**
     * Writes a deterministic JSONL file containing [messageCount] `MESSAGE` events across
     * [chatCount] chats (fixed timestamps and IDs so repeated runs are byte-for-byte identical).
     */
    suspend fun generateDeterministicBurstFile(
        context: Context,
        fileName: String = "history_sync_10k.jsonl",
        messageCount: Int = 10_000,
        chatCount: Int = 50
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.applicationContext.filesDir, REPLAY_DIR).apply { mkdirs() }
        val file = File(dir, fileName)
        val baseTs = 1_760_000_000_000L // fixed epoch for deterministic replay
        val safeChats = chatCount.coerceAtLeast(1)

        BufferedWriter(FileWriter(file)).use { out ->
            for (i in 0 until messageCount) {
                val chatIdx = i % safeChats
                val chatJid = "${REPLAY_PREFIX}chat_${chatIdx.toString().padStart(3, '0')}@s.whatsapp.net"
                val isFromMe = (i % 2 == 0)
                val ts = baseTs + (i.toLong() * 1_000L)
                val obj = JSONObject().apply {
                    put("type", "MESSAGE")
                    put(
                        "payload",
                        JSONObject().apply {
                            put("id", "${REPLAY_PREFIX}msg_${i.toString().padStart(6, '0')}")
                            put("chatJid", chatJid)
                            put("senderJid", if (isFromMe) "seed_self@s.whatsapp.net" else chatJid)
                            put("senderName", if (isFromMe) "You" else "Replay Contact #$chatIdx")
                            put("isFromMe", isFromMe)
                            put("timestamp", ts)
                            put("body", "Replayed sync message #$i for deterministic perf testing.")
                            put("msgType", "TEXT")
                            put("deliveryStatus", "READ")
                        }
                    )
                }
                out.write(obj.toString())
                out.newLine()
            }
        }
        file
    }

    /**
     * Replays a JSONL file of recorded bridge events into [db] in batched transactions,
     * emitting Perfetto `wupp:bridge_event_parse` and `wupp:db_write_batch` sections.
     */
    suspend fun replayJsonlFile(
        file: File,
        db: WaUiDatabase,
        clearPreviousReplayRows: Boolean = true,
        onProgress: (processed: Int, totalHint: Int) -> Unit = { _, _ -> }
    ): ReplayResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val dao = db.waDao()

        if (clearPreviousReplayRows) {
            val sqlDb = db.openHelper.writableDatabase
            sqlDb.beginTransactionNonExclusive()
            try {
                sqlDb.execSQL("DELETE FROM messages WHERE id LIKE '${REPLAY_PREFIX}%'")
                sqlDb.execSQL("DELETE FROM chats WHERE jid LIKE '${REPLAY_PREFIX}%'")
                sqlDb.setTransactionSuccessful()
            } finally {
                sqlDb.endTransaction()
            }
        }

        var eventCount = 0
        var messagesApplied = 0
        var dropped = 0
        val touchedChats = LinkedHashMap<String, ChatEntity>()
        val msgBatch = ArrayList<MessageEntity>(BATCH_SIZE)

        suspend fun flushBatch() {
            if (msgBatch.isEmpty()) return
            PerfTrace.section("wupp:db_write_batch") {
                dao.insertMessagesIgnore(msgBatch)
            }
            messagesApplied += msgBatch.size
            msgBatch.clear()
        }

        BufferedReader(FileReader(file)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                coroutineContext.ensureActive()
                eventCount += 1

                val parsed = PerfTrace.section("wupp:bridge_event_parse") {
                    runCatching {
                        val root = JSONObject(line)
                        val type = root.optString("type")
                        val payload = root.optJSONObject("payload")
                        type to payload
                    }.getOrNull()
                }
                if (parsed == null || parsed.second == null) {
                    dropped += 1
                    continue
                }
                val (type, payload) = parsed
                if (type == "MESSAGE") {
                    val id = payload!!.optString("id")
                    val chatJid = payload.optString("chatJid")
                    if (id.isBlank() || chatJid.isBlank()) {
                        dropped += 1
                        continue
                    }
                    val senderJid = payload.optString("senderJid", chatJid)
                    val senderName = payload.optString("senderName", "")
                    val isFromMe = payload.optBoolean("isFromMe", false)
                    val ts = payload.optLong("timestamp", 0L)
                    val body = payload.optString("body", "")
                    val msgType = payload.optString("msgType", "TEXT")
                    val deliveryStatus = payload.optString("deliveryStatus", "READ")

                    msgBatch.add(
                        MessageEntity(
                            id = id,
                            chatJid = chatJid,
                            senderJid = senderJid,
                            senderName = senderName,
                            isFromMe = isFromMe,
                            timestamp = ts,
                            body = body,
                            msgType = msgType,
                            deliveryStatus = deliveryStatus
                        )
                    )
                    touchedChats[chatJid] = ChatEntity(
                        jid = chatJid,
                        name = senderName.ifBlank { chatJid.substringBefore("@") },
                        lastMessageId = id,
                        lastMessagePreview = body,
                        lastMessageType = msgType,
                        lastMessageFromMe = isFromMe,
                        lastMessageStatus = deliveryStatus,
                        lastMessageTimestamp = ts
                    )

                    if (msgBatch.size >= BATCH_SIZE) {
                        flushBatch()
                        onProgress(eventCount, eventCount)
                    }
                }
            }
        }

        flushBatch()
        if (touchedChats.isNotEmpty()) {
            PerfTrace.section("wupp:db_write_batch") {
                dao.upsertChats(touchedChats.values.toList())
            }
        }
        db.invalidationTracker.refreshVersionsAsync()

        ReplayResult(
            eventCount = eventCount,
            messagesApplied = messagesApplied,
            chatsTouched = touchedChats.size,
            droppedEvents = dropped,
            elapsedMs = SystemClock.elapsedRealtime() - startMs
        )
    }
}
