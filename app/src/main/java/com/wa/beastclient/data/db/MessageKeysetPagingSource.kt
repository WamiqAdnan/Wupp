package com.wa.beastclient.data.db

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.ColumnInfo
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A message's place in its chat's timeline (Part A3.5). The timeline is ordered by
 * (timestamp, id), so this pair is unique and never shifts when other messages land.
 */
data class MessageKey(
    @ColumnInfo(name = "timestamp")
    val timestamp: Long,
    @ColumnInfo(name = "id")
    val id: String
)

/** This message's [MessageKey]. */
fun ChatMessage.messageKey(): MessageKey = MessageKey(timestamp, id)

/** Where a chat's timeline starts when it loads or reloads. */
sealed interface MessagePageStart {
    /** At the newest message, as when a chat opens. */
    data object Newest : MessagePageStart

    /** Around one message, for a jump to a quote, mention, search hit or the unread line. */
    data class Around(val key: MessageKey) : MessagePageStart
}

/**
 * Pages a chat's timeline by key instead of by offset (Part A3.5).
 *
 * Newest first, as the chat list draws it (reverseLayout). "Append" loads older messages,
 * "prepend" loads newer ones. Every page starts right after a known message, so a page never
 * repeats or skips a message, however many land while you scroll: there are no offsets to shift.
 * Each read seeks the (chat_jid, timestamp, id) index, so loading far back costs the same as
 * loading the newest page, and a jump loads the stretch around the target in one read instead of
 * paging through everything newer first.
 *
 * Like Room's own paging source, it reloads when the messages table changes. Rows are slim
 * [MessageRow]s (Part A3.4).
 *
 * @param start where the first load lands. Null means the refresh key Paging passes in (the
 *   message under the reading position), or the newest message when there is none.
 */
class MessageKeysetPagingSource(
    private val db: RoomDatabase,
    private val dao: WaDao,
    private val chatJid: String,
    private val start: MessagePageStart? = null
) : PagingSource<MessageKey, MessageRow>() {

    /** Ids already handed out by this source; a page never repeats one (a duplicate key crashes the list, #412). */
    private val seenIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val firstLoadDone = AtomicBoolean(false)
    private val changedDuringFirstLoad = AtomicBoolean(false)
    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        watchScope.launch {
            db.invalidationTracker.createFlow(MESSAGES_TABLE, emitInitialState = false).collect {
                if (firstLoadDone.get()) {
                    invalidate()
                } else {
                    // Reload once the first page is shown, not before: under a busy sync a reload
                    // during every first load would never let a page through.
                    changedDuringFirstLoad.set(true)
                }
            }
        }
        registerInvalidatedCallback { watchScope.cancel() }
    }

    override suspend fun load(params: LoadParams<MessageKey>): LoadResult<MessageKey, MessageRow> {
        val size = params.loadSize.coerceAtLeast(1)
        val page = try {
            when (params) {
                is LoadParams.Refresh -> loadStart(start ?: params.key?.let { MessagePageStart.Around(it) } ?: MessagePageStart.Newest, size)
                is LoadParams.Append -> loadOlder(params.key, size)
                is LoadParams.Prepend -> loadNewer(params.key, size)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return LoadResult.Error(e)
        }
        if (invalid) return LoadResult.Invalid()
        if (firstLoadDone.compareAndSet(false, true) && changedDuringFirstLoad.get()) {
            // A message landed while the first page was read: show this page, then reload.
            watchScope.launch { invalidate() }
        }
        return page
    }

    private suspend fun loadStart(start: MessagePageStart, size: Int): LoadResult.Page<MessageKey, MessageRow> =
        when (start) {
            MessagePageStart.Newest -> {
                val rows = dao.newestMessageRows(chatJid, size)
                page(rows, prevKey = null, nextKey = if (rows.size < size) null else rows.last().messageKey())
            }
            is MessagePageStart.Around -> {
                val key = start.key
                // Half the page newer than the target, the rest from the target back. Near
                // either end the other side fills up, so the page is still full.
                val newerWanted = (size / 2).coerceAtLeast(1)
                val newer = dao.newerMessageRows(chatJid, key.timestamp, key.id, newerWanted)
                val olderWanted = (size - newer.size).coerceAtLeast(1)
                val older = dao.messageRowsAtOrOlder(chatJid, key.timestamp, key.id, olderWanted)
                val rows = newer.asReversed() + older
                page(
                    rows,
                    prevKey = if (newer.size < newerWanted || rows.isEmpty()) null else rows.first().messageKey(),
                    nextKey = if (older.size < olderWanted || rows.isEmpty()) null else rows.last().messageKey()
                )
            }
        }

    private suspend fun loadOlder(after: MessageKey, size: Int): LoadResult.Page<MessageKey, MessageRow> {
        val rows = dao.olderMessageRows(chatJid, after.timestamp, after.id, size)
        return page(rows, prevKey = null, nextKey = if (rows.size < size) null else rows.last().messageKey())
    }

    private suspend fun loadNewer(before: MessageKey, size: Int): LoadResult.Page<MessageKey, MessageRow> {
        val oldestFirst = dao.newerMessageRows(chatJid, before.timestamp, before.id, size)
        val rows = oldestFirst.asReversed()
        return page(rows, prevKey = if (oldestFirst.size < size) null else rows.first().messageKey(), nextKey = null)
    }

    /** Keys come from the rows as read, so a skipped repeat never stalls paging. */
    private fun page(rows: List<MessageRow>, prevKey: MessageKey?, nextKey: MessageKey?) =
        LoadResult.Page(data = keepFirstSeen(rows), prevKey = prevKey, nextKey = nextKey)

    /** Drops rows this source already handed out. Normally none: keyed pages can't overlap. */
    internal fun keepFirstSeen(rows: List<MessageRow>): List<MessageRow> = rows.filter { seenIds.add(it.id) }

    /** Reloads around the message under the reading position, so the list stays where it was. */
    override fun getRefreshKey(state: PagingState<MessageKey, MessageRow>): MessageKey? {
        val anchor = state.anchorPosition ?: return null
        return state.closestItemToPosition(anchor)?.messageKey()
    }

    private companion object {
        const val MESSAGES_TABLE = "messages"
    }
}

/**
 * Steers one chat's pager (Part A3.5): the next source it makes starts where [restartAt] asked.
 * One per cached chat pager in the ViewModel.
 */
class MessagePagerControl {
    private var pending: MessagePageStart? = null
    private var current: PagingSource<*, *>? = null
    private var awayFromNewest = false

    /**
     * True after a jump moved the pages to an older stretch, until they're moved back to the
     * newest message. Reloads in between keep the reading position, so they don't change it.
     */
    val isAwayFromNewest: Boolean
        get() = synchronized(this) { awayFromNewest }

    /** For the pager's source factory: makes the next source, handing it any requested start. */
    fun newSource(make: (MessagePageStart?) -> MessageKeysetPagingSource): MessageKeysetPagingSource =
        // One step, so a restart lands either before (this source takes it) or after (this
        // source is the one it invalidates), never in between.
        synchronized(this) {
            val start = pending
            pending = null
            when (start) {
                is MessagePageStart.Around -> awayFromNewest = true
                MessagePageStart.Newest -> awayFromNewest = false
                null -> Unit
            }
            make(start).also { current = it }
        }

    /** Reloads the timeline at [start]. Safe from any thread; the last request wins. */
    fun restartAt(start: MessagePageStart) {
        val toInvalidate = synchronized(this) {
            pending = start
            current
        }
        toInvalidate?.invalidate()
    }
}
