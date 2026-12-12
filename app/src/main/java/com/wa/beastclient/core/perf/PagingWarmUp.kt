package com.wa.beastclient.core.perf

import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext

/**
 * Loads the first page of a cached paging list ahead of time, so the screen that shows it later
 * has its items on the first frame.
 *
 * Taking the first value of a `cachedIn` flow is not enough: Paging only starts reading the
 * database once something presents the list. This presents it with a presenter that draws
 * nothing, waits for the first page, then lets go. The page stays in the `cachedIn` cache, which
 * the real screen reads.
 *
 * Room drops that cache on the next write to the table, so a warm list goes cold again once a new
 * message lands. Warm again when needed; a list that is still warm is replayed from memory.
 */
internal object PagingWarmUp {
    /**
     * Returns true once the first page is loaded, false on timeout or an empty flow.
     * [mainContext] is where the presenter applies pages; tests pass their own dispatcher.
     */
    suspend fun <T : Any> loadFirstPage(
        pages: Flow<PagingData<T>>,
        timeoutMs: Long,
        mainContext: CoroutineContext = Dispatchers.Main
    ): Boolean {
        return PerfTrace.section("wupp:paging_load") {
            val data = withTimeoutOrNull(timeoutMs) { pages.firstOrNull() } ?: return@section false
            val presenter = object : PagingDataPresenter<T>(mainContext) {
                override suspend fun presentPagingDataEvent(event: PagingDataEvent<T>) = Unit
            }
            coroutineScope {
                // Listen before collecting, so a page that is already cached isn't missed.
                val firstPage = async(start = CoroutineStart.UNDISPATCHED) { presenter.onPagesUpdatedFlow.first() }
                val collecting = launch { presenter.collectFrom(data) }
                val loaded = withTimeoutOrNull(timeoutMs) { firstPage.await() } != null
                firstPage.cancel()
                collecting.cancel()
                loaded
            }
        }
    }
}
