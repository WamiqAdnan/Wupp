package com.wa.beastclient.data.db

import android.app.Application
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.testing.TestPager
import androidx.room.Room
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Part A3.5: chat pages by (timestamp, id) key. Pages never overlap or skip, a jump loads around
 * its target in one read, and the source reloads when messages change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MessageKeysetPagingSourceTest {
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao
    private val chat = "15550003333@s.whatsapp.net"
    private val otherChat = "15550004444@s.whatsapp.net"
    private val config = PagingConfig(pageSize = 20, initialLoadSize = 30, prefetchDistance = 5, enablePlaceholders = false)
    private val sources = mutableListOf<MessageKeysetPagingSource>()

    /** 250 messages, three to a timestamp so ties are settled by id; inserted out of order. */
    private lateinit var expectedNewestFirst: List<String>

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
        dao.upsertChat(ChatEntity(jid = chat, name = "Keyset"))
        dao.upsertChat(ChatEntity(jid = otherChat, name = "Other"))
        val rows = (1..250).map { i ->
            MessageEntity(
                id = "M" + i.toString().padStart(4, '0'),
                chatJid = chat,
                senderJid = chat,
                timestamp = 1_000L * (i / 3),
                body = "message $i"
            )
        }
        dao.insertMessagesIgnore(rows.shuffled(java.util.Random(7)))
        // Same ids' neighbours in another chat must never leak in.
        dao.insertMessagesIgnore(
            (1..40).map { i ->
                MessageEntity(id = "X$i", chatJid = otherChat, senderJid = otherChat, timestamp = 1_000L * i, body = "x")
            }
        )
        expectedNewestFirst = rows
            .sortedWith(compareByDescending<MessageEntity> { it.timestamp }.thenByDescending { it.id })
            .map { it.id }
        // Let Room finish noticing the seed writes, so they don't reload the sources under test.
        db.invalidationTracker.refreshVersionsSync()
    }

    @After
    fun tearDown() {
        sources.forEach { it.invalidate() }
        db.close()
    }

    private fun source(start: MessagePageStart? = null) =
        MessageKeysetPagingSource(db, dao, chat, start).also { sources += it }

    private fun keyOf(id: String): MessageKey = runBlocking { dao.getMessageKeyInChat(chat, id)!! }

    @Test
    fun newestThenOlderPagesWalkTheWholeChatOnceInOrder() = runBlocking {
        val pager = TestPager(config, source())
        val first = pager.refresh() as PagingSource.LoadResult.Page
        assertNull("The newest page has nothing newer", first.prevKey)
        assertEquals(expectedNewestFirst.take(30), first.data.map { it.id })
        while (pager.append() != null) Unit
        val all = pager.getPages().flatMap { it.data }.map { it.id }
        assertEquals(expectedNewestFirst, all)
        assertNull("The oldest page ends the chat", pager.getPages().last().nextKey)
    }

    @Test
    fun aroundLoadCentresTheTargetAndPagesBothWays() = runBlocking {
        val target = expectedNewestFirst[150]
        val pager = TestPager(config, source())
        val around = pager.refresh(initialKey = keyOf(target)) as PagingSource.LoadResult.Page
        val ids = around.data.map { it.id }
        // Half the page newer than the target, then the target and older ones.
        assertEquals(expectedNewestFirst.subList(135, 165), ids)
        assertNotNull(around.prevKey)
        assertNotNull(around.nextKey)

        while (pager.prepend() != null) Unit
        while (pager.append() != null) Unit
        val all = pager.getPages().flatMap { it.data }.map { it.id }
        assertEquals("Paging out from a jump reaches both ends with nothing repeated", expectedNewestFirst, all)
        assertNull(pager.getPages().first().prevKey)
    }

    @Test
    fun aroundNearTheNewestEndFillsFromOlderAndHasNothingNewer() = runBlocking {
        val target = expectedNewestFirst[3]
        val page = TestPager(config, source()).refresh(initialKey = keyOf(target)) as PagingSource.LoadResult.Page
        assertEquals(expectedNewestFirst.take(30), page.data.map { it.id })
        assertNull("At the newest end there is nothing to prepend", page.prevKey)
    }

    @Test
    fun aroundNearTheOldestEndHasNothingOlder() = runBlocking {
        val target = expectedNewestFirst[248]
        val page = TestPager(config, source()).refresh(initialKey = keyOf(target)) as PagingSource.LoadResult.Page
        assertTrue(target in page.data.map { it.id })
        assertNull(page.nextKey)
        assertEquals(expectedNewestFirst.last(), page.data.last().id)
    }

    @Test
    fun requestedStartWinsOverTheRefreshKey() = runBlocking {
        val target = expectedNewestFirst[200]
        val jumped = TestPager(config, source(MessagePageStart.Around(keyOf(target)))).refresh(initialKey = keyOf(expectedNewestFirst[10]))
        assertTrue(target in (jumped as PagingSource.LoadResult.Page).data.map { it.id })

        val newest = TestPager(config, source(MessagePageStart.Newest)).refresh(initialKey = keyOf(target))
        assertEquals(expectedNewestFirst.take(30), (newest as PagingSource.LoadResult.Page).data.map { it.id })
    }

    @Test
    fun olderPagesDontShiftWhenNewMessagesLand() = runBlocking {
        val boundary = keyOf(expectedNewestFirst[59])
        val before = dao.olderMessageRows(chat, boundary.timestamp, boundary.id, 20).map { it.id }
        dao.insertMessagesIgnore(
            (1..45).map { i ->
                MessageEntity(id = "N$i", chatJid = chat, senderJid = chat, timestamp = 10_000_000L + i, body = "new $i")
            }
        )
        val after = dao.olderMessageRows(chat, boundary.timestamp, boundary.id, 20).map { it.id }
        assertEquals("An offset page would have moved 45 rows; a keyed page stays put", before, after)
        assertEquals(expectedNewestFirst.subList(60, 80), after)
    }

    @Test
    fun refreshKeyIsTheMessageUnderTheReadingPosition() = runBlocking {
        val pager = TestPager(config, source())
        pager.refresh()
        pager.append()
        val state: PagingState<MessageKey, MessageRow> = pager.getPagingState(anchorPosition = 37)
        val key = source().getRefreshKey(state)
        assertEquals(keyOf(expectedNewestFirst[37]), key)
        assertNull(source().getRefreshKey(PagingState(emptyList(), null, config, 0)))
    }

    @Test
    fun aMessageKeyBelongsToItsOwnChatOnly() = runBlocking {
        assertNotNull(dao.getMessageKeyInChat(chat, expectedNewestFirst[5]))
        assertNull(dao.getMessageKeyInChat(otherChat, expectedNewestFirst[5]))
        assertNull(dao.getMessageKeyInChat(chat, "missing"))
    }

    @Test
    fun repeatsAreDroppedWithinOneSource() {
        val src = source()
        val rows = runBlocking { dao.newestMessageRows(chat, 5) }
        assertEquals(5, src.keepFirstSeen(rows).size)
        assertEquals(0, src.keepFirstSeen(rows).size)
        assertEquals(2, src.keepFirstSeen(runBlocking { dao.newestMessageRows(chat, 7) }).size)
    }

    @Test
    fun aNewMessageReloadsTheSource() = runBlocking {
        val src = source()
        TestPager(config, src).refresh()
        assertFalse(src.invalid)
        delay(300) // the source starts watching the table in the background
        dao.upsertMessage(MessageEntity(id = "LIVE", chatJid = chat, senderJid = chat, timestamp = 99_000_000L, body = "hi"))
        db.invalidationTracker.refreshVersionsSync()
        val reloaded = withTimeoutOrNull(5_000L) {
            while (!src.invalid) delay(20)
            true
        }
        assertEquals(true, reloaded)
    }

    @Test
    fun pagerControlHandsTheJumpToTheNextSourceAndTracksWhereItIs() {
        val control = MessagePagerControl()
        val target = MessagePageStart.Around(keyOf(expectedNewestFirst[100]))
        var startedWith: MessagePageStart? = MessagePageStart.Newest

        val first = control.newSource { start -> startedWith = start; source(start) }
        assertNull(startedWith)
        assertFalse(control.isAwayFromNewest)

        control.restartAt(target)
        assertTrue("Restarting invalidates the live source so Paging makes a new one", first.invalid)
        control.newSource { start -> startedWith = start; source(start) }
        assertEquals(target, startedWith)
        assertTrue(control.isAwayFromNewest)

        // A plain reload keeps the reading position, so the pages are still away.
        control.newSource { start -> startedWith = start; source(start) }
        assertNull(startedWith)
        assertTrue(control.isAwayFromNewest)

        control.restartAt(MessagePageStart.Newest)
        control.newSource { start -> startedWith = start; source(start) }
        assertEquals(MessagePageStart.Newest, startedWith)
        assertFalse(control.isAwayFromNewest)
    }
}
