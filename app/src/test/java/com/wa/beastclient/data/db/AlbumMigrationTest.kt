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

/** Photos and videos sent together remember their album in a new `album_parent_id` column. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AlbumMigrationTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration17To18AddsTheColumnAndRoomAcceptsTheResult() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_17_18.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // A version-17 database exactly as Room created it, with one stored photo.
        val v17 = JSONObject(File(schemaDir, "17.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v17)
            db.execSQL(
                "INSERT INTO messages (id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type, " +
                    "mime_type, file_size, duration_sec, waveform_csv, delivery_status, is_deleted_by_sender, deleted_at, " +
                    "is_edited, edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration, ephemeral_start, " +
                    "mentions_csv, reaction_summary) " +
                    "VALUES ('m1', 'c@s.whatsapp.net', 's@s.whatsapp.net', 'S', 0, 1, '', 'IMAGE', " +
                    "'image/jpeg', 0, 0, '', 'DELIVERED', 0, 0, 0, 0, 0, 'NONE', 0, 0, 0, '', '')"
            )
            db.version = 17
        }

        // Room runs the migration, then checks every table against what the app expects.
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_17_18, WaUiDatabase.MIGRATION_18_19, WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = room.waDao()
            runBlocking {
                // The old photo has no album.
                assertEquals("", dao.getMessage("m1")?.albumParentId)

                // A new album photo keeps its album.
                dao.upsertMessage(
                    MessageEntity(
                        id = "m2",
                        chatJid = "c@s.whatsapp.net",
                        senderJid = "c@s.whatsapp.net",
                        timestamp = 2,
                        body = "",
                        msgType = "IMAGE",
                        albumParentId = "ALBUM1"
                    )
                )
                assertEquals("ALBUM1", dao.getMessage("m2")?.albumParentId)
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun schema18OnlyAddsAlbumParentIdToMessages() {
        val v17 = JSONObject(File(schemaDir, "17.json").readText()).getJSONObject("database")
        val v18 = JSONObject(File(schemaDir, "18.json").readText()).getJSONObject("database")
        assertEquals(18, v18.getInt("version"))
        assertEquals(columns(v17, "messages") + "album_parent_id", columns(v18, "messages"))
        assertEquals(tables(v17), tables(v18))
        assertTrue(tables(v17).filter { it != "messages" }.all { columns(v17, it) == columns(v18, it) })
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
