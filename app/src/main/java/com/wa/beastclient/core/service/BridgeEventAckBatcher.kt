package com.wa.beastclient.core.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coalesces durable journal acknowledgements (`__seq`) after Room commits so normal bursts send
 * one batched JNI ack instead of one per message, while large `HISTORY_SYNC_BATCH` commits flush
 * immediately so a mid-sync kill never repeats an already-saved batch (Part A2.9).
 */
internal class BridgeEventAckBatcher(
    private val scope: CoroutineScope,
    private val maxBatchSize: Int = DEFAULT_MAX_BATCH_SIZE,
    private val flushDelayMs: Long = DEFAULT_FLUSH_DELAY_MS,
    private val sendAck: (LongArray) -> Unit
) {
    private val lock = Any()
    private val pending = ArrayList<Long>(maxBatchSize.coerceAtLeast(1))
    private var flushJob: Job? = null

    fun ack(seq: Long, immediate: Boolean = false) {
        if (seq <= 0L) return
        var batchToSend: LongArray? = null
        synchronized(lock) {
            pending.add(seq)
            if (immediate || pending.size >= maxBatchSize.coerceAtLeast(1)) {
                batchToSend = drainLocked()
            } else if (flushJob == null) {
                flushJob = scope.launch {
                    delay(flushDelayMs)
                    flushNow()
                }
            }
        }
        batchToSend?.let { runCatching { sendAck(it) } }
    }

    fun flushNow() {
        val batchToSend = synchronized(lock) { drainLocked() }
        batchToSend?.let { runCatching { sendAck(it) } }
    }

    private fun drainLocked(): LongArray? {
        flushJob?.cancel()
        flushJob = null
        if (pending.isEmpty()) return null
        val out = LongArray(pending.size) { pending[it] }
        pending.clear()
        return out
    }

    companion object {
        const val DEFAULT_MAX_BATCH_SIZE = 32
        const val DEFAULT_FLUSH_DELAY_MS = 250L
    }
}
