package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Messages sent offline are kept in a new `outbox` table until they go out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OutboxMigrationTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")

    @Test
    fun migration14To15AddsTheOutboxAndRoomAcceptsTheResult() {
        assertEquals(14, WaUiDatabase.MIGRATION_14_15.startVersion)
        assertEquals(15, WaUiDatabase.MIGRATION_14_15.endVersion)

        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_14_15.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        val v14 = JSONObject(File(schemaDir, "14.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, v14)
            db.version = 14
        }

        // Room runs the migration, then checks every table against what the app expects.
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_14_15, WaUiDatabase.MIGRATION_15_16, WaUiDatabase.MIGRATION_16_17, WaUiDatabase.MIGRATION_17_18, WaUiDatabase.MIGRATION_18_19, WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = room.waDao()
            runBlocking {
                dao.upsertOutbox(OutboxEntity("3EB0AAA", "c@s.whatsapp.net", "TEXT", "{}", createdAt = 2))
                dao.upsertOutbox(OutboxEntity("3EB0BBB", "c@s.whatsapp.net", "TEXT", "{}", createdAt = 1))
                assertEquals(listOf("3EB0BBB", "3EB0AAA"), dao.getOutbox().map { it.messageId })
                dao.updateOutboxAttempt("3EB0AAA", attempts = 2, lastError = "timeout")
                val row = dao.getOutboxRow("3EB0AAA")
                assertEquals(2, row?.attempts)
                assertEquals("timeout", row?.lastError)
                dao.deleteOutboxRow("3EB0AAA")
                assertNull(dao.getOutboxRow("3EB0AAA"))
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun schema15OnlyAddsTheOutboxTable() {
        val v14 = JSONObject(File(schemaDir, "14.json").readText()).getJSONObject("database")
        val v15 = JSONObject(File(schemaDir, "15.json").readText()).getJSONObject("database")
        assertEquals(15, v15.getInt("version"))
        assertEquals(tables(v14) + "outbox", tables(v15))
        assertTrue(tables(v14).all { columns(v14, it) == columns(v15, it) })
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
