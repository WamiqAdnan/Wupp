package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies Part A3.2: the composite `(chat_jid, timestamp, id)` index on `messages` migrates
 * cleanly (v20 -> v21), replaces the superseded `(chat_jid, timestamp)` index, and eliminates
 * `USE TEMP B-TREE FOR ORDER BY` in SQLite's `EXPLAIN QUERY PLAN` across all per-chat queries.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MessageIndexQueryPlanTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    private fun openInMemoryDb(): WaUiDatabase =
        Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            WaUiDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()

    private fun explainQueryPlan(db: SupportSQLiteDatabase, sql: String, args: Array<Any> = emptyArray()): List<String> {
        val details = mutableListOf<String>()
        db.query("EXPLAIN QUERY PLAN $sql", args).use { cursor ->
            val detailIdx = cursor.getColumnIndex("detail").takeIf { it >= 0 } ?: (cursor.columnCount - 1)
            while (cursor.moveToNext()) {
                details.add(cursor.getString(detailIdx))
            }
        }
        return details
    }

    private fun assertUsesCompositeIndexWithNoTempBTree(
        db: SupportSQLiteDatabase,
        label: String,
        sql: String,
        args: Array<Any>
    ) {
        val plan = explainQueryPlan(db, sql, args)
        val rendered = plan.joinToString(" | ")
        assertTrue(
            "$label should produce a non-empty EXPLAIN QUERY PLAN",
            plan.isNotEmpty()
        )
        assertFalse(
            "$label must not use a temp B-tree sort, got: $rendered",
            plan.any { it.contains("TEMP B-TREE", ignoreCase = true) }
        )
        assertTrue(
            "$label should use index_messages_chat_jid_timestamp_id, got: $rendered",
            plan.any { it.contains("index_messages_chat_jid_timestamp_id", ignoreCase = true) }
        )
    }

    @Test
    fun migration20To21ReplacesChatTimestampIndexWithCompositeIndexAndRoomAcceptsSchema() {
        assertEquals(20, WaUiDatabase.MIGRATION_20_21.startVersion)
        assertEquals(21, WaUiDatabase.MIGRATION_20_21.endVersion)

        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_20_21_index.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        val v19 = JSONObject(File(schemaDir, "19.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v19)
            db.version = 19
        }

        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val sqldb = room.openHelper.readableDatabase
            val indexNames = mutableSetOf<String>()
            sqldb.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'messages'").use { c ->
                while (c.moveToNext()) indexNames.add(c.getString(0))
            }
            assertTrue(
                "Expected index_messages_chat_jid_timestamp_id in $indexNames",
                "index_messages_chat_jid_timestamp_id" in indexNames
            )
            assertFalse(
                "Superseded index_messages_chat_jid_timestamp should be dropped, found $indexNames",
                "index_messages_chat_jid_timestamp" in indexNames
            )

            val indexedColumns = mutableListOf<String>()
            sqldb.query("PRAGMA index_info('index_messages_chat_jid_timestamp_id')").use { c ->
                val nameCol = c.getColumnIndex("name")
                while (c.moveToNext()) indexedColumns.add(c.getString(nameCol))
            }
            assertEquals(listOf("chat_jid", "timestamp", "id"), indexedColumns)
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun explainQueryPlanShowsNoTempBTreeForAllPerChatMessageQueries() = runBlocking {
        val db = openInMemoryDb()
        try {
            val dao = db.waDao()
            val chatA = "15550001001@s.whatsapp.net"
            val chatB = "15550001002@s.whatsapp.net"
            dao.upsertChat(ChatEntity(jid = chatA, name = "Chat A"))
            dao.upsertChat(ChatEntity(jid = chatB, name = "Chat B"))

            // Seed multiple chats including tie timestamps so SQLite has realistic stats.
            val batch = buildList {
                for (i in 1..200) {
                    val jid = if (i % 2 == 0) chatA else chatB
                    add(
                        MessageEntity(
                            id = "MSG_${i.toString().padStart(4, '0')}",
                            chatJid = jid,
                            senderJid = jid,
                            timestamp = 1_700_000_000_000L + (i / 3) * 1_000L,
                            body = if (i % 5 == 0) "https://example.com/$i" else "message $i",
                            msgType = if (i % 7 == 0) "IMAGE" else "TEXT",
                            localMediaPath = if (i % 7 == 0) "/tmp/img_$i.jpg" else null
                        )
                    )
                }
            }
            dao.insertMessagesIgnore(batch)

            val sqldb = db.openHelper.readableDatabase

            // 1. Main chat timeline: keyset pages (Part A3.5). See also the seek test below.
            for ((label, sql, args) in keysetTimelineQueries(chatA)) {
                assertUsesCompositeIndexWithNoTempBTree(sqldb, label, sql, args)
            }

            // 2. Recent messages, latest message, paged ascending export, boundary helpers.
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "observeRecentMessages",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? ORDER BY timestamp DESC, id DESC LIMIT ?",
                arrayOf(chatA, 200)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "getLatestMessageForChat",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? ORDER BY timestamp DESC, id DESC LIMIT 1",
                arrayOf(chatA)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "getMessagesForChatPageAsc",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? ORDER BY timestamp ASC, id ASC LIMIT ? OFFSET ?",
                arrayOf(chatA, 500, 0)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "getNextNewerMessage",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND timestamp > ? ORDER BY timestamp ASC LIMIT 1",
                arrayOf(chatA, 1_700_000_010_000L)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "getOldestServerMessage",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND msg_type NOT IN ('CALL', 'SYSTEM') AND id NOT LIKE 'LOCAL!_%' ESCAPE '!' AND id NOT LIKE 'MEDIA!_%' ESCAPE '!' ORDER BY timestamp ASC, id ASC LIMIT 1",
                arrayOf(chatA)
            )

            // 3. Media, documents, links, and unread-receipt queries.
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "observeChatGalleryMedia",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND is_view_once = 0 AND (msg_type = 'IMAGE' OR msg_type = 'VIDEO') AND local_media_path IS NOT NULL AND local_media_path != '' ORDER BY timestamp ASC, id ASC LIMIT ?",
                arrayOf(chatA, 500)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "observeChatMediaWallItems",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND is_view_once = 0 AND is_deleted_by_sender = 0 AND (msg_type = 'IMAGE' OR msg_type = 'VIDEO') ORDER BY timestamp DESC, id DESC LIMIT 400",
                arrayOf(chatA)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "observeChatDocumentMessages",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND is_view_once = 0 AND is_deleted_by_sender = 0 AND (msg_type = 'DOCUMENT' OR LOWER(mime_type) LIKE 'application/%' OR (file_size > 0 AND msg_type = 'TEXT')) ORDER BY timestamp DESC, id DESC LIMIT 300",
                arrayOf(chatA)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "observeChatLinkMessages",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND is_view_once = 0 AND is_deleted_by_sender = 0 AND (LOWER(body) LIKE '%http://%' OR LOWER(body) LIKE '%https://%' OR LOWER(body) LIKE '%www.%') ORDER BY timestamp DESC, id DESC LIMIT 300",
                arrayOf(chatA)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "getUnreadIncomingIds",
                "SELECT id FROM messages WHERE chat_jid = ? AND is_from_me = 0 AND delivery_status != 'READ' AND delivery_status != 'PLAYED' ORDER BY timestamp DESC, id DESC LIMIT 25",
                arrayOf(chatA)
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "searchInChat",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND (body LIKE '%' || ? || '%' OR audio_transcript LIKE '%' || ? || '%') ORDER BY timestamp DESC LIMIT 5000",
                arrayOf(chatA, "message", "message")
            )

            // 4. Keyset paging shape (A3.5) — both older and newer directions.
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "keyset older page",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND (timestamp, id) < (?, ?) ORDER BY timestamp DESC, id DESC LIMIT 40",
                arrayOf(chatA, 1_700_000_020_000L, "MSG_0050")
            )
            assertUsesCompositeIndexWithNoTempBTree(
                sqldb,
                "keyset newer page",
                "SELECT $SAFE_MESSAGE_COLUMNS FROM messages WHERE chat_jid = ? AND (timestamp, id) > (?, ?) ORDER BY timestamp ASC, id ASC LIMIT 40",
                arrayOf(chatA, 1_700_000_020_000L, "MSG_0050")
            )

            // 5. Verify deterministic tie-breaking by id DESC for equal timestamps.
            val recent = dao.observeRecentMessages(chatA, limit = 10).first()
            assertEquals(10, recent.size)
            for (idx in 0 until recent.size - 1) {
                val cur = recent[idx]
                val next = recent[idx + 1]
                assertTrue(
                    "Expected DESC (timestamp, id) order at $idx: $cur vs $next",
                    cur.timestamp > next.timestamp || (cur.timestamp == next.timestamp && cur.id > next.id)
                )
            }
        } finally {
            db.close()
        }
    }

    private fun createFromSchema(db: SQLiteDatabase, schema: JSONObject) {
        val entities: JSONArray = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")
            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
            db.execSQL(createSql)
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                val indexSql = indices.getJSONObject(j)
                    .getString("createSql")
                    .replace("\${TABLE_NAME}", tableName)
                db.execSQL(indexSql)
            }
        }
    }

    /** The four keyset page reads of [MessageKeysetPagingSource], as [WaDao] runs them. */
    private fun keysetTimelineQueries(chat: String): List<Triple<String, String, Array<Any>>> {
        val ts = 1_700_000_000_000L + 30 * 1_000L
        val id = "MSG_0090"
        return listOf(
            Triple(
                "newestMessageRows",
                "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = ? ORDER BY timestamp DESC, id DESC LIMIT ?",
                arrayOf<Any>(chat, 60)
            ),
            Triple(
                "olderMessageRows",
                "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = ? AND timestamp <= ? AND (timestamp < ? OR id < ?) " +
                    "ORDER BY timestamp DESC, id DESC LIMIT ?",
                arrayOf<Any>(chat, ts, ts, id, 60)
            ),
            Triple(
                "messageRowsAtOrOlder",
                "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = ? AND timestamp <= ? AND (timestamp < ? OR id <= ?) " +
                    "ORDER BY timestamp DESC, id DESC LIMIT ?",
                arrayOf<Any>(chat, ts, ts, id, 30)
            ),
            Triple(
                "newerMessageRows",
                "SELECT $MESSAGE_ROW_COLUMNS FROM messages WHERE chat_jid = ? AND timestamp >= ? AND (timestamp > ? OR id > ?) " +
                    "ORDER BY timestamp ASC, id ASC LIMIT ?",
                arrayOf<Any>(chat, ts, ts, id, 30)
            )
        )
    }

    @Test
    fun keysetPageReadsSeekTheIndexInsteadOfScanningFromTheNewest() = runBlocking {
        val db = openInMemoryDb()
        try {
            val dao = db.waDao()
            val chat = "15550001003@s.whatsapp.net"
            dao.upsertChat(ChatEntity(jid = chat, name = "Seek"))
            dao.insertMessagesIgnore(
                (1..300).map { i ->
                    MessageEntity(
                        id = "MSG_${i.toString().padStart(4, '0')}",
                        chatJid = chat,
                        senderJid = chat,
                        timestamp = 1_700_000_000_000L + (i / 3) * 1_000L,
                        body = "m$i"
                    )
                }
            )
            val sqldb = db.openHelper.readableDatabase
            for ((label, sql, args) in keysetTimelineQueries(chat).drop(1)) {
                val plan = explainQueryPlan(sqldb, sql, args).joinToString(" | ")
                // A range on timestamp means SQLite jumps straight to the key, so a page far back
                // costs the same as the newest one.
                assertTrue(
                    "$label should seek by timestamp, got: $plan",
                    plan.contains("timestamp<", ignoreCase = true) || plan.contains("timestamp>", ignoreCase = true)
                )
                assertFalse("$label must not sort in a temp B-tree, got: $plan", plan.contains("TEMP B-TREE", ignoreCase = true))
            }
        } finally {
            db.close()
        }
    }
}
