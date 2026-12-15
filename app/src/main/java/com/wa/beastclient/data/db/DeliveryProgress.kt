package com.wa.beastclient.data.db

import androidx.room.ColumnInfo

/** A message's ticks and when it reached each (0 = not yet). */
data class MessageDeliveryState(
    @ColumnInfo(name = "delivery_status") val deliveryStatus: String,
    @ColumnInfo(name = "delivered_at") val deliveredAt: Long,
    @ColumnInfo(name = "read_at") val readAt: Long,
    @ColumnInfo(name = "played_at") val playedAt: Long
)

/**
 * Part A4.7: of two statuses for one message, the one further along: clock or not sent (0), one
 * tick (1), two ticks (2), blue (3), played (4). On a tie the [stored] one stays, so a save
 * can't switch between waiting and not sent, or blank out a status ([WaDao.markUnsent] does that).
 * The one exception: a tick saved while offline (`LOCAL_SENT`) gives way to the real one (`SENT`).
 */
internal fun furthestDeliveryStatus(stored: String, incoming: String): String {
    val storedRank = WaDao.deliveryRank(stored)
    val incomingRank = WaDao.deliveryRank(incoming)
    return when {
        incomingRank > storedRank -> incoming
        incomingRank < storedRank -> stored
        stored.equals("LOCAL_SENT", ignoreCase = true) && incoming.equals("SENT", ignoreCase = true) -> incoming
        stored.isNotBlank() -> stored
        else -> incoming
    }
}

/** This message with [stored]'s progress kept: its furthest status and the first time of each tick. */
internal fun MessageEntity.keepingDeliveryProgress(stored: MessageDeliveryState): MessageEntity = copy(
    deliveryStatus = furthestDeliveryStatus(stored.deliveryStatus, deliveryStatus),
    deliveredAt = stored.deliveredAt.takeIf { it > 0L } ?: deliveredAt,
    readAt = stored.readAt.takeIf { it > 0L } ?: readAt,
    playedAt = stored.playedAt.takeIf { it > 0L } ?: playedAt
)
