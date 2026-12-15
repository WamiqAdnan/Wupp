package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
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

/** #481: the reply bar keeps the replied-to message's type in a new `quoted_type` column. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuotedTypeMigrationTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration13To14AddsQuotedTypeAndRoomAcceptsTheResult() {
        assertEquals(13, WaUiDatabase.MIGRATION_13_14.startVersion)
        assertEquals(14, WaUiDatabase.MIGRATION_13_14.endVersion)

        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_13_14.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // A version-13 database exactly as Room created it, with one stored reply.
        val v13 = JSONObject(File(schemaDir, "13.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v13)
            db.execSQL(
                "INSERT INTO messages (id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type, " +
                    "mime_type, file_size, duration_sec, waveform_csv, delivery_status, is_deleted_by_sender, deleted_at, " +
                    "is_edited, edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration, ephemeral_start, " +
                    "mentions_csv, reaction_summary, quoted_id, quoted_body) " +
                    "VALUES ('m1', 'c@s.whatsapp.net', 's@s.whatsapp.net', 'S', 0, 1, 'hi', 'TEXT', " +
                    "'', 0, 0, '', 'DELIVERED', 0, 0, 0, 0, 0, 'NONE', 0, 0, 0, '', '', 'q1', 'Photo')"
            )
            db.version = 13
        }

        // Room runs the migrations up to the current version, then checks every table against
        // what the app expects. A wrong migration throws here.
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_13_14, WaUiDatabase.MIGRATION_14_15, WaUiDatabase.MIGRATION_15_16, WaUiDatabase.MIGRATION_16_17, WaUiDatabase.MIGRATION_17_18, WaUiDatabase.MIGRATION_18_19, WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase
            db.query("SELECT quoted_type, quoted_body FROM messages WHERE id = 'm1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("", c.getString(0))
                assertEquals("Photo", c.getString(1))
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun schema14OnlyAddsQuotedTypeToMessages() {
        val v13 = JSONObject(File(schemaDir, "13.json").readText()).getJSONObject("database")
        val v14 = JSONObject(File(schemaDir, "14.json").readText()).getJSONObject("database")
        assertEquals(14, v14.getInt("version"))
        val before = columns(v13, "messages")
        val after = columns(v14, "messages")
        assertEquals(before + "quoted_type", after)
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
