package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Business messages with buttons keep what they show in a new `interactive_json` column. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class InteractiveMessageMigrationTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration15To16AddsTheColumnAndRoomAcceptsTheResult() {
        assertEquals(15, WaUiDatabase.MIGRATION_15_16.startVersion)
        assertEquals(16, WaUiDatabase.MIGRATION_15_16.endVersion)

        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_15_16.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // A version-15 database exactly as Room created it, with one stored message.
        val v15 = JSONObject(File(schemaDir, "15.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v15)
            db.execSQL(
                "INSERT INTO messages (id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type, " +
                    "mime_type, file_size, duration_sec, waveform_csv, delivery_status, is_deleted_by_sender, deleted_at, " +
                    "is_edited, edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration, ephemeral_start, " +
                    "mentions_csv, reaction_summary) " +
                    "VALUES ('m1', 'c@s.whatsapp.net', 's@s.whatsapp.net', 'S', 0, 1, 'hi', 'TEXT', " +
                    "'', 0, 0, '', 'DELIVERED', 0, 0, 0, 0, 0, 'NONE', 0, 0, 0, '', '')"
            )
            db.version = 15
        }

        // Room runs the migration, then checks every table against what the app expects.
        // A wrong migration throws here.
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_15_16, WaUiDatabase.MIGRATION_16_17, WaUiDatabase.MIGRATION_17_18, WaUiDatabase.MIGRATION_18_19, WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = room.waDao()
            runBlocking {
                // The old message is untouched and has no card.
                val old = dao.getMessage("m1")
                assertEquals("hi", old?.body)
                assertEquals("", old?.interactiveJson)

                // A new business message keeps its card.
                val card = """{"body":"Your code","buttons":[{"kind":"copy","label":"Copy code","value":"123456"}]}"""
                dao.upsertMessage(
                    MessageEntity(
                        id = "m2",
                        chatJid = "c@s.whatsapp.net",
                        senderJid = "c@s.whatsapp.net",
                        timestamp = 2,
                        body = "Your code",
                        msgType = "INTERACTIVE",
                        interactiveJson = card
                    )
                )
                assertEquals(card, dao.getMessage("m2")?.interactiveJson)
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun schema16OnlyAddsInteractiveJsonToMessages() {
        val v15 = JSONObject(File(schemaDir, "15.json").readText()).getJSONObject("database")
        val v16 = JSONObject(File(schemaDir, "16.json").readText()).getJSONObject("database")
        assertEquals(16, v16.getInt("version"))
        assertEquals(columns(v15, "messages") + "interactive_json", columns(v16, "messages"))
        assertEquals(tables(v15), tables(v16))
        assertTrue(tables(v15).filter { it != "messages" }.all { columns(v15, it) == columns(v16, it) })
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
