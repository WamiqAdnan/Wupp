package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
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

/** Broadcast list messages: a new `is_broadcast` column, and old ones move to the sender's chat. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BroadcastMigrationTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration18To19AddsTheColumnAndStrandedMessagesMoveToTheSender() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_18_19.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // A version-18 database with a message saved under a broadcast list, as older builds did.
        val v18 = JSONObject(File(schemaDir, "18.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v18)
            db.execSQL(
                "INSERT INTO messages (id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type, " +
                    "mime_type, file_size, duration_sec, waveform_csv, delivery_status, is_deleted_by_sender, deleted_at, " +
                    "is_edited, edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration, ephemeral_start, " +
                    "mentions_csv, reaction_summary) " +
                    "VALUES ('b1', '1691046288@broadcast', 'bf@s.whatsapp.net', 'Bu Fatima', 0, 5000, 'Jumuah Mubarak', 'TEXT', " +
                    "'', 0, 0, '', 'DELIVERED', 0, 0, 0, 0, 0, 'NONE', 0, 0, 0, '', '')"
            )
            db.version = 18
        }

        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_18_19, WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = room.waDao()
            runBlocking {
                assertEquals(false, dao.getMessage("b1")?.isBroadcast)

                assertEquals(1, dao.moveBroadcastListMessagesToSenders())

                val moved = dao.getMessage("b1")
                assertEquals("bf@s.whatsapp.net", moved?.chatJid)
                assertEquals(true, moved?.isBroadcast)
                // The sender's chat now exists and shows the message.
                val chat = dao.getChat("bf@s.whatsapp.net")
                assertNotNull(chat)
                assertEquals("b1", chat?.lastMessageId)
                assertEquals("Bu Fatima", chat?.name)
                // Nothing is left to move.
                assertEquals(0, dao.moveBroadcastListMessagesToSenders())
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun ownAndStatusMessagesStayWhereTheyAre() {
        val context = RuntimeEnvironment.getApplication()
        val room = Room.inMemoryDatabaseBuilder(context, WaUiDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = room.waDao()
            runBlocking {
                dao.upsertMessage(
                    MessageEntity(id = "own", chatJid = "1691046288@broadcast", senderJid = "me@s.whatsapp.net",
                        isFromMe = true, timestamp = 1, body = "hi", msgType = "TEXT")
                )
                dao.upsertMessage(
                    MessageEntity(id = "st", chatJid = "status@broadcast", senderJid = "bf@s.whatsapp.net",
                        timestamp = 2, body = "status", msgType = "TEXT")
                )
                assertEquals(0, dao.moveBroadcastListMessagesToSenders())
                assertEquals("1691046288@broadcast", dao.getMessage("own")?.chatJid)
                assertEquals("status@broadcast", dao.getMessage("st")?.chatJid)
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun schema19OnlyAddsIsBroadcastToMessages() {
        val v18 = JSONObject(File(schemaDir, "18.json").readText()).getJSONObject("database")
        val v19 = JSONObject(File(schemaDir, "19.json").readText()).getJSONObject("database")
        assertEquals(19, v19.getInt("version"))
        assertEquals(columns(v18, "messages") + "is_broadcast", columns(v19, "messages"))
        assertEquals(tables(v18), tables(v19))
        assertTrue(tables(v18).filter { it != "messages" }.all { columns(v18, it) == columns(v19, it) })
    }

    private fun tables(db: JSONObject): List<String> {
        val entities = db.getJSONArray("entities")
        return (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }
    }

    private fun columns(db: JSONObject, table: String): List<String> {
        val entities = db.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            if (e.getString("tableName") != table) continue
            val fields = e.getJSONArray("fields")
            return (0 until fields.length()).map { fields.getJSONObject(it).getString("columnName") }
        }
        error("no $table")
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
            val triggers = e.optJSONArray("contentSyncTriggers") ?: JSONArray()
            for (j in 0 until triggers.length()) db.execSQL(triggers.getString(j))
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
    }
}
