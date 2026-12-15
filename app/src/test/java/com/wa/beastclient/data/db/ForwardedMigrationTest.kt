package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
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

/** Messages remember whether they were forwarded, and how many times, in two new columns. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ForwardedMigrationTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration16To17AddsTheColumnsAndRoomAcceptsTheResult() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_16_17.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // A version-16 database exactly as Room created it, with one stored message.
        val v16 = JSONObject(File(schemaDir, "16.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v16)
            db.execSQL(
                "INSERT INTO messages (id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type, " +
                    "mime_type, file_size, duration_sec, waveform_csv, delivery_status, is_deleted_by_sender, deleted_at, " +
                    "is_edited, edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration, ephemeral_start, " +
                    "mentions_csv, reaction_summary) " +
                    "VALUES ('m1', 'c@s.whatsapp.net', 's@s.whatsapp.net', 'S', 0, 1, 'hi', 'TEXT', " +
                    "'', 0, 0, '', 'DELIVERED', 0, 0, 0, 0, 0, 'NONE', 0, 0, 0, '', '')"
            )
            db.version = 16
        }

        // Room runs the migration, then checks every table against what the app expects.
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_16_17, WaUiDatabase.MIGRATION_17_18, WaUiDatabase.MIGRATION_18_19, WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = room.waDao()
            runBlocking {
                // The old message wasn't forwarded.
                val old = dao.getMessage("m1")
                assertEquals("hi", old?.body)
                assertFalse(old!!.isForwarded)
                assertEquals(0, old.forwardingScore)

                // A forwarded message keeps its label and count.
                dao.upsertMessage(
                    MessageEntity(
                        id = "m2",
                        chatJid = "c@s.whatsapp.net",
                        senderJid = "c@s.whatsapp.net",
                        timestamp = 2,
                        body = "viral",
                        isForwarded = true,
                        forwardingScore = 127
                    )
                )
                val fwd = dao.getMessage("m2")
                assertTrue(fwd!!.isForwarded)
                assertEquals(127, fwd.forwardingScore)
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun schema17OnlyAddsTheForwardColumnsToMessages() {
        val v16 = JSONObject(File(schemaDir, "16.json").readText()).getJSONObject("database")
        val v17 = JSONObject(File(schemaDir, "17.json").readText()).getJSONObject("database")
        assertEquals(17, v17.getInt("version"))
        assertEquals(columns(v16, "messages") + listOf("is_forwarded", "forwarding_score"), columns(v17, "messages"))
        assertEquals(tables(v16), tables(v17))
        assertTrue(tables(v16).filter { it != "messages" }.all { columns(v16, it) == columns(v17, it) })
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
