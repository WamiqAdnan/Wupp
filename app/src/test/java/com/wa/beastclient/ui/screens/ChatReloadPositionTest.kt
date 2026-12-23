package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.room.Room
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.MessageKeysetPagingSource
import com.wa.beastclient.data.db.MessageRow
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** A reload far up a chat leaves the message you're reading where it was (#563). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatReloadPositionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val chat = "15550003333@s.whatsapp.net"
    private val pagerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val listState = LazyListState()
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao
    private lateinit var items: LazyPagingItems<MessageRow>

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
        dao.upsertChat(ChatEntity(jid = chat, name = "Long chat"))
        dao.insertMessagesIgnore((1..600).map(::message))
        db.invalidationTracker.refreshVersionsSync()
    }

    @After
    fun tearDown() {
        pagerScope.cancel()
        db.close()
    }

    private fun message(i: Int) = MessageEntity(
        id = "M$i", chatJid = chat, senderJid = chat, timestamp = 1_000_000L + 1_000L * i, body = "message $i"
    )

    private fun openChat() {
        val pages = Pager(PagingConfig(pageSize = 60, initialLoadSize = 60, prefetchDistance = 20, enablePlaceholders = false)) {
            MessageKeysetPagingSource(db, dao, chat)
        }.flow.cachedIn(pagerScope)
        composeRule.setContent {
            items = pages.collectAsLazyPagingItems()
            val keeper = remember(items) { ReloadPlaceKeeper(listState, items) { it.id } }
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.height(400.dp).fillMaxWidth().keepPlaceOnReload(keeper)
            ) {
                items(count = items.itemCount, key = { items.peek(it)?.id ?: "slot_$it" }) { index ->
                    items[index]
                    Box(Modifier.height(40.dp).fillMaxWidth())
                }
            }
        }
        waitForPages { ::items.isInitialized && items.itemCount >= 60 }
    }

    /** Pages load on background threads and arrive on the main one, so both get their turn here. */
    private fun waitForPages(ready: () -> Boolean) {
        val giveUpAt = System.nanoTime() + 10_000_000_000L
        while (true) {
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()
            val load = items.loadState
            if (ready() && listOf(load.refresh, load.append, load.prepend).none { it is LoadState.Loading }) return
            check(System.nanoTime() < giveUpAt) { "Pages never came: ${items.itemCount} rows, $load" }
            Thread.sleep(10L)
        }
    }

    private fun scrollUpTo(index: Int) {
        while (listState.firstVisibleItemIndex < index) {
            val loaded = items.itemCount
            composeRule.runOnIdle { runBlocking { listState.scrollToItem(minOf(index, loaded - 1), 7) } }
            waitForPages { items.itemCount > loaded || listState.firstVisibleItemIndex >= index }
        }
    }

    /** The bottom message on screen and how far it's scrolled. */
    private fun place(): Pair<Any, Int> = composeRule.runOnIdle {
        listState.layoutInfo.visibleItemsInfo.first().let { it.key to it.offset }
    }

    private fun reloadsAfter(change: suspend () -> Unit) {
        val before = items.itemSnapshotList
        runBlocking { change() }
        waitForPages { items.itemSnapshotList !== before }
    }

    @Test
    fun aNewMessageFarBelowLeavesThePlaceAlone() {
        openChat()
        scrollUpTo(250)
        val before = place()
        reloadsAfter { dao.insertMessagesIgnore(listOf(message(601))) }
        assertTrue("The reload brought a shorter list", items.itemCount < 250)
        assertEquals(before, place())
    }

    @Test
    fun olderMessagesArrivingAtTheTopLeaveThePlaceAlone() {
        openChat()
        scrollUpTo(580)
        val before = place()
        reloadsAfter { dao.insertMessagesIgnore((-49..0).map(::message)) }
        assertEquals(before, place())
    }

    @Test
    fun nearTheNewestMessageNothingChanges() {
        openChat()
        scrollUpTo(5)
        val before = place()
        runBlocking { dao.insertMessagesIgnore(listOf(message(601))) }
        waitForPages { items.peek(0)?.id == "M601" }
        assertEquals(before, place())
    }
}
