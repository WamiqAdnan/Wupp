package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.wa.beastclient.core.service.OrphanEventBuffer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies Part A2.8 (durable `orphan_events` Room table + migration 19->20 + ordered replay):
 * edits, deletes, reactions, and pins that arrive before their target message survive restarts
 * and apply in exact arrival order as soon as the message lands — with zero lost edits.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OrphanEventMigrationAndReplayTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration19To20AddsOrphanEventsTableAndRoomAcceptsSchema() {
        assertEquals(19, WaUiDatabase.MIGRATION_19_20.startVersion)
        assertEquals(20, WaUiDatabase.MIGRATION_19_20.endVersion)

        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_19_20_orphan.db")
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
            runBlocking {
                val dao = room.waDao()
                dao.enqueueOrphanEventBounded(
                    OrphanEventEntity(
                        targetMessageId = "MSG_1",
                        eventType = "MESSAGE_EDIT",
                        payloadJson = """{"targetMessageId":"MSG_1","newBody":"edited"}""",
                        eventTs = 1000L,
                        createdAt = 1000L
                    )
                )
                assertEquals(1, dao.countOrphanEvents())
                val taken = dao.takeOrphanEventsForMessage("MSG_1")
                assertEquals(1, taken.size)
                assertEquals("MESSAGE_EDIT", taken.single().eventType)
                assertEquals(0, dao.countOrphanEvents())
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun editsArrivingBeforeMessageSurviveRestartAndApplyInOrderWithNoLostEdit() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("orphan_restart_edit.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // Session 1: two edits arrive BEFORE the target message is ever stored.
        val db1 = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val buffer1 = OrphanEventBuffer()
                buffer1.park(
                    dao = db1.waDao(),
                    targetMessageId = "M_EDIT_1",
                    eventType = "MESSAGE_EDIT",
                    payload = JSONObject()
                        .put("targetMessageId", "M_EDIT_1")
                        .put("newBody", "first edit")
                        .put("editedAt", 2000L),
                    eventTs = 2000L,
                    nowMs = 2000L
                )
                buffer1.park(
                    dao = db1.waDao(),
                    targetMessageId = "M_EDIT_1",
                    eventType = "MESSAGE_EDIT",
                    payload = JSONObject()
                        .put("targetMessageId", "M_EDIT_1")
                        .put("newBody", "second edit")
                        .put("editedAt", 3000L),
                    eventTs = 3000L,
                    nowMs = 3000L
                )
                assertEquals(2, db1.waDao().countOrphanEvents())
            }
        } finally {
            db1.close()
        }

        // Session 2 (simulated process restart): message finally lands, fresh OrphanEventBuffer replays both edits.
        val db2 = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val dao = db2.waDao()
                val buffer2 = OrphanEventBuffer()
                dao.upsertIncomingMessageAndRefreshChat(
                    message = MessageEntity(
                        id = "M_EDIT_1",
                        chatJid = "alice@s.whatsapp.net",
                        senderJid = "alice@s.whatsapp.net",
                        senderName = "Alice",
                        isFromMe = false,
                        timestamp = 1000L,
                        body = "original text"
                    ),
                    chatNameHint = "Alice",
                    isGroup = false,
                    incrementUnread = true
                )

                val replayed = buffer2.drainForMessage(dao, "M_EDIT_1") { eventType, payload ->
                    assertEquals("MESSAGE_EDIT", eventType)
                    dao.applyMessageEdit(
                        targetId = payload.getString("targetMessageId"),
                        newText = payload.getString("newBody"),
                        editedAt = payload.getLong("editedAt"),
                        keepHistory = true
                    )
                }

                assertEquals(2, replayed)
                assertEquals(0, dao.countOrphanEvents())
                val stored = dao.getMessage("M_EDIT_1")
                assertNotNull(stored)
                assertEquals("second edit", stored!!.body)
                assertTrue(stored.isEdited)
                val editHistory = dao.getMessageEditsOnce("M_EDIT_1").map { it.oldText }
                assertEquals(listOf("first edit", "original text"), editHistory)
            }
        } finally {
            db2.close()
            dbFile.delete()
        }
    }

    @Test
    fun batchDrainReplaysReactionsPinsAndRevokesInOrderAndEnforcesRowCap() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            WaUiDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val dao = db.waDao()
            val buffer = OrphanEventBuffer(maxRows = 5)

            // Park reaction + pin + revoke for a message that hasn't landed yet.
            buffer.park(
                dao = dao,
                targetMessageId = "HIST_1",
                eventType = "MESSAGE_REACTION",
                payload = JSONObject().put("targetMessageId", "HIST_1").put("emoji", "🔥"),
                eventTs = 100L,
                nowMs = 100L
            )
            buffer.park(
                dao = dao,
                targetMessageId = "HIST_1",
                eventType = "MESSAGE_PIN_IN_CHAT",
                payload = JSONObject().put("targetMessageId", "HIST_1").put("isUnpin", false),
                eventTs = 200L,
                nowMs = 200L
            )
            buffer.park(
                dao = dao,
                targetMessageId = "HIST_1",
                eventType = "MESSAGE_REVOKE",
                payload = JSONObject().put("targetMessageId", "HIST_1").put("revokedAt", 300L),
                eventTs = 300L,
                nowMs = 300L
            )

            // Batch drain matching HIST_1 replays in exact arrival order.
            val order = mutableListOf<String>()
            val count = buffer.drainForMessages(dao, listOf("OTHER_1", "HIST_1", "OTHER_2")) { type, _ ->
                order.add(type)
            }
            assertEquals(3, count)
            assertEquals(listOf("MESSAGE_REACTION", "MESSAGE_PIN_IN_CHAT", "MESSAGE_REVOKE"), order)
            assertEquals(0, dao.countOrphanEvents())

            // Verify bounded cap trims oldest rows while keeping newest 5 intact.
            for (i in 1..8) {
                buffer.park(
                    dao = dao,
                    targetMessageId = "CAP_$i",
                    eventType = "MESSAGE_EDIT",
                    payload = JSONObject().put("targetMessageId", "CAP_$i").put("newBody", "v$i"),
                    eventTs = i.toLong(),
                    nowMs = i.toLong()
                )
            }
            assertEquals(5, dao.countOrphanEvents())
            assertTrue(dao.getOrphanEventsForMessage("CAP_1").isEmpty())
            assertTrue(dao.getOrphanEventsForMessage("CAP_3").isEmpty())
            assertEquals(1, dao.getOrphanEventsForMessage("CAP_4").size)
            assertEquals(1, dao.getOrphanEventsForMessage("CAP_8").size)
        } finally {
            db.close()
        }
    }

    private fun createFromSchema(db: SQLiteDatabase, schema: JSONObject) {
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val name = e.getString("tableName")
            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", name))
            val indices = e.optJSONArray("indices") ?: JSONArray()
            for (j in 0 until indices.length()) {
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
            }
        }
        val views = schema.optJSONArray("views") ?: JSONArray()
        for (i in 0 until views.length()) {
            val v = views.getJSONObject(i)
            db.execSQL(v.getString("createSql").replace("\${VIEW_NAME}", v.getString("viewName")))
        }
        val setup = schema.optJSONArray("setupQueries") ?: JSONArray()
        for (i in 0 until setup.length()) {
            db.execSQL(setup.getString(i))
        }
    }
}
