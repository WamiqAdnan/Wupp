package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Part A3.8: how the database is opened and which writes are skipped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WritePathTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var db: WaUiDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    private fun fileDb(): WaUiDatabase {
        val file = File(app.cacheDir, "write-path-test.db")
        app.deleteDatabase(file.absolutePath)
        return Room.databaseBuilder(app, WaUiDatabase::class.java, file.absolutePath)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(WaUiDatabase.Companion.ConnectionSetupCallback)
            .allowMainThreadQueries()
            .build()
            .also { db = it }
    }

    private fun memoryDb(): WaUiDatabase =
        Room.inMemoryDatabaseBuilder(app, WaUiDatabase::class.java)
            .addCallback(WaUiDatabase.Companion.ConnectionSetupCallback)
            .allowMainThreadQueries()
            .build()
            .also { db = it }

    /** Reads a pragma on the writer: inside a transaction every statement runs on that connection. */
    private fun writerPragma(database: WaUiDatabase, pragma: String): String {
        var value = ""
        database.runInTransaction {
            database.openHelper.writableDatabase.query("PRAGMA $pragma").use { c ->
                c.moveToFirst()
                value = c.getString(0)
            }
        }
        return value
    }

    @Test
    fun theWriterUsesWalWithNormalSync() {
        val database = fileDb()
        assertEquals("wal", writerPragma(database, "journal_mode").lowercase())
        assertEquals("1 is NORMAL: no fsync on every commit", "1", writerPragma(database, "synchronous"))
    }

    @Test
    fun aDatabaseWithoutWalKeepsItsSyncMode() {
        val plain = Room.inMemoryDatabaseBuilder(app, WaUiDatabase::class.java).allowMainThreadQueries().build()
        val untouched = try { writerPragma(plain, "synchronous") } finally { plain.close() }
        // In-memory databases can't use WAL, and NORMAL is only safe with WAL.
        assertEquals(untouched, writerPragma(memoryDb(), "synchronous"))
    }

    @Test
    fun theSameContactAgainIsNotRewritten() = runBlocking<Unit> {
        val dao = memoryDb().waDao()
        val jid = "15550001234@s.whatsapp.net"
        fun rowId(): Long = db!!.openHelper.readableDatabase
            .query("SELECT rowid FROM contacts WHERE jid = ?", arrayOf<Any>(jid))
            .use { c -> c.moveToFirst(); c.getLong(0) }

        dao.upsertContacts(listOf(ContactEntity(jid = jid, name = "Sara", updatedAt = 1_000L)))
        val first = rowId()

        // Each new DM from Sara brings the same name with a newer time.
        dao.upsertContacts(listOf(ContactEntity(jid = jid, name = "Sara", updatedAt = 2_000L)))
        dao.upsertContacts(listOf(ContactEntity(jid = jid, name = "Sara", updatedAt = 3_000L)))
        assertEquals("A replace would give the row a new rowid", first, rowId())

        dao.upsertContacts(listOf(ContactEntity(jid = jid, name = "Sara K", updatedAt = 4_000L)))
        assertNotEquals("A real change is still written", first, rowId())
        assertEquals("Sara K", dao.getContact(jid)!!.name)
    }
}
