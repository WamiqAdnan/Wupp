package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.wa.beastclient.core.service.AccountDataCache
import com.wa.beastclient.core.service.GroupMemberSync
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Part A3.11: Room owns what screens show. Covers migration 21 -> 22, the group member store
 * and its refresh rules, and the account data cache's freshness rule.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GroupMembersAndAccountCacheTest {

    private val schemaDir = File("schemas/com.wa.beastclient.data.db.WaUiDatabase")
    private var db: WaUiDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    private fun inMemoryDb(): WaUiDatabase =
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { db = it }

    @Test
    fun migration21To22AddsTablesAndRoomAcceptsSchema() {
        assertEquals(21, WaUiDatabase.MIGRATION_21_22.startVersion)
        assertEquals(22, WaUiDatabase.MIGRATION_21_22.endVersion)

        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_21_22_members.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        val v19 = JSONObject(File(schemaDir, "19.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { raw ->
            createFromSchema(raw, v19)
            raw.version = 19
        }

        // Room validates every table against the entities when it opens, so a wrong column,
        // default or key in the migration fails here.
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_19_20, WaUiDatabase.MIGRATION_20_21, WaUiDatabase.MIGRATION_21_22, WaUiDatabase.MIGRATION_22_23)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val dao = room.waDao()
                dao.replaceGroupMembers(
                    "G1@g.us",
                    listOf(GroupMemberEntity("G1@g.us", "111@lid", "111@s.whatsapp.net", isAdmin = true)),
                    refreshedAt = 1000L
                )
                assertEquals(1, dao.countGroupMembers("G1@g.us"))
                dao.upsertAccountCache(AccountCacheEntity(AccountCacheEntity.PRIVACY, "{}", 5L))
                assertEquals("{}", dao.getAccountCache(AccountCacheEntity.PRIVACY)?.json)
            }
        } finally {
            room.close()
            dbFile.delete()
        }
    }

    @Test
    fun replaceSwapsTheWholeListAndMarksItFresh() = runBlocking {
        val dao = inMemoryDb().waDao()
        val g = "G2@g.us"
        dao.replaceGroupMembers(
            g,
            listOf(
                GroupMemberEntity(g, "1@lid", "1@s.whatsapp.net"),
                GroupMemberEntity(g, "2@lid", "")
            ),
            refreshedAt = 100L
        )
        dao.markGroupMembersStale(g)
        assertTrue(dao.getGroupMemberSync(g)!!.isStale)

        dao.replaceGroupMembers(g, listOf(GroupMemberEntity(g, "3@lid", "", isAdmin = true)), refreshedAt = 200L)

        val rows = dao.observeGroupMembers(g).first()
        assertEquals(listOf("3@lid"), rows.map { it.memberJid })
        val sync = dao.getGroupMemberSync(g)!!
        assertEquals(200L, sync.refreshedAt)
        assertFalse(sync.isStale)
    }

    @Test
    fun markStaleCreatesASyncRowWhenNoneExistsAndKeepsSavedMembers() = runBlocking {
        val dao = inMemoryDb().waDao()
        dao.markGroupMembersStale("NEW@g.us")
        val created = dao.getGroupMemberSync("NEW@g.us")!!
        assertTrue(created.isStale)
        assertEquals(0L, created.refreshedAt)

        dao.replaceGroupMembers("OLD@g.us", listOf(GroupMemberEntity("OLD@g.us", "9@lid")), refreshedAt = 50L)
        dao.markGroupMembersStale("OLD@g.us")
        assertEquals(1, dao.countGroupMembers("OLD@g.us"))
        assertEquals(50L, dao.getGroupMemberSync("OLD@g.us")!!.refreshedAt)
    }

    @Test
    fun refreshReasonOnlyAsksWhenMissingStaleOrOld() {
        val now = 10L * GroupMemberSync.MAX_AGE_MS
        assertEquals(GroupMemberSync.Reason.MISSING, GroupMemberSync.refreshReason(null, 0, now))
        assertEquals(
            GroupMemberSync.Reason.MISSING,
            GroupMemberSync.refreshReason(GroupMemberSyncEntity("g", now, false), 0, now)
        )
        assertEquals(
            GroupMemberSync.Reason.STALE,
            GroupMemberSync.refreshReason(GroupMemberSyncEntity("g", now, true), 5, now)
        )
        assertEquals(
            GroupMemberSync.Reason.OLD,
            GroupMemberSync.refreshReason(GroupMemberSyncEntity("g", now - GroupMemberSync.MAX_AGE_MS, false), 5, now)
        )
        assertNull(GroupMemberSync.refreshReason(GroupMemberSyncEntity("g", now - 60_000L, false), 5, now))
    }

    @Test
    fun parseGroupInfoReadsRolesAndAliasesAndNeverReturnsAnEmptyList() {
        val raw = JSONObject()
            .put(
                "participants",
                JSONArray()
                    .put(JSONObject().put("jid", "1@lid").put("phoneJid", "1@s.whatsapp.net").put("isSuperAdmin", true))
                    .put(JSONObject().put("jid", "2@s.whatsapp.net").put("phoneJid", "2@lid").put("isAdmin", true))
                    .put(JSONObject().put("jid", "3@lid").put("phoneJid", ""))
                    .put(JSONObject().put("jid", "3@lid").put("phoneJid", ""))
            )
            .toString()
        val parsed = GroupMemberSync.parseGroupInfo("G@g.us", raw)
        assertNotNull(parsed)
        parsed!!
        assertEquals(listOf("1@lid", "2@s.whatsapp.net", "3@lid"), parsed.members.map { it.memberJid })
        assertTrue(parsed.members[0].isAdmin && parsed.members[0].isSuperAdmin)
        assertTrue(parsed.members[1].isAdmin)
        assertFalse(parsed.members[2].isAdmin)
        assertEquals(listOf("1@lid" to "1@s.whatsapp.net", "2@lid" to "2@s.whatsapp.net"), parsed.aliases)
        assertEquals("1@s.whatsapp.net", parsed.members[0].displayJid())
        assertEquals("3@lid", parsed.members[2].displayJid())

        // A failed bridge call answers "{}": that must never wipe a saved list.
        assertNull(GroupMemberSync.parseGroupInfo("G@g.us", "{}"))
        assertNull(GroupMemberSync.parseGroupInfo("G@g.us", """{"participants":[]}"""))
        assertNull(GroupMemberSync.parseGroupInfo("G@g.us", "not json"))
    }

    @Test
    fun accountCacheIsFreshOnlyWithinMaxAge() {
        val now = 100L * AccountDataCache.MAX_AGE_MS
        assertFalse(AccountDataCache.isFresh(null, now))
        assertFalse(AccountDataCache.isFresh(AccountCacheEntity("k", "", now), now))
        assertFalse(AccountDataCache.isFresh(AccountCacheEntity("k", "{}", 0L), now))
        assertTrue(AccountDataCache.isFresh(AccountCacheEntity("k", "{}", now - 1_000L), now))
        assertFalse(AccountDataCache.isFresh(AccountCacheEntity("k", "{}", now - AccountDataCache.MAX_AGE_MS), now))
        // A clock that went backwards must not make an old copy look fresh forever.
        assertFalse(AccountDataCache.isFresh(AccountCacheEntity("k", "{}", now + 60_000L), now))
    }

    @Test
    fun accountCacheDeleteRemovesOnlyThatKey() = runBlocking {
        val dao = inMemoryDb().waDao()
        dao.upsertAccountCache(AccountCacheEntity(AccountCacheEntity.BLOCKLIST, "[]", 1L))
        dao.upsertAccountCache(AccountCacheEntity(AccountCacheEntity.OWN_PROFILE, "{}", 1L))
        dao.deleteAccountCache(AccountCacheEntity.BLOCKLIST)
        assertNull(dao.getAccountCache(AccountCacheEntity.BLOCKLIST))
        assertNotNull(dao.getAccountCache(AccountCacheEntity.OWN_PROFILE))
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
