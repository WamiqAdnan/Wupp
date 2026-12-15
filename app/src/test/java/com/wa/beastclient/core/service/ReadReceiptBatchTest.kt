package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Read receipts go out once a message was on screen, batched per chat (Part A5). */
class ReadReceiptBatchTest {

    @Test
    fun onlyUnreadMessagesFromOthersOweAReceipt() {
        assertTrue(needsReadReceipt(isFromMe = false, id = "A1", deliveryStatus = "DELIVERED", msgType = "TEXT"))
        assertTrue(needsReadReceipt(isFromMe = false, id = "A1", deliveryStatus = "", msgType = "IMAGE"))
        assertFalse(needsReadReceipt(isFromMe = true, id = "A1", deliveryStatus = "DELIVERED", msgType = "TEXT"))
        assertFalse(needsReadReceipt(isFromMe = false, id = "A1", deliveryStatus = "READ", msgType = "TEXT"))
        assertFalse(needsReadReceipt(isFromMe = false, id = "A1", deliveryStatus = "PLAYED", msgType = "PTT"))
        assertFalse(needsReadReceipt(isFromMe = false, id = "", deliveryStatus = "DELIVERED", msgType = "TEXT"))
    }

    @Test
    fun infoLinesAndCallEntriesNeverOweAReceipt() {
        assertFalse(needsReadReceipt(isFromMe = false, id = "S1", deliveryStatus = "", msgType = "SYSTEM"))
        assertFalse(needsReadReceipt(isFromMe = false, id = "C1", deliveryStatus = "", msgType = "CALL"))
    }

    @Test
    fun theFirstSendWaitsASecondToGatherWhatIsOnScreen() {
        assertEquals(READ_RECEIPT_BATCH_DELAY_MS, readReceiptFlushDelayMs(nowMs = 50_000L, lastFlushAtMs = null))
    }

    @Test
    fun aChatNeverSendsTwiceWithinTheGap() {
        val last = 10_000L
        // Half a second after the last send: wait out the rest of the 2 s gap.
        assertEquals(READ_RECEIPT_MIN_GAP_MS - 500L, readReceiptFlushDelayMs(nowMs = last + 500L, lastFlushAtMs = last))
        // Long after: back to the normal one-second gather.
        assertEquals(READ_RECEIPT_BATCH_DELAY_MS, readReceiptFlushDelayMs(nowMs = last + 60_000L, lastFlushAtMs = last))
    }

    @Test
    fun theBudgetIsAtMostOneSendPerChatEveryTwoSeconds() {
        assertTrue(READ_RECEIPT_MIN_GAP_MS >= 2_000L)
        assertTrue(READ_RECEIPT_BATCH_DELAY_MS in 1_000L..READ_RECEIPT_MIN_GAP_MS)
        assertEquals(300L, READ_RECEIPT_MIN_VISIBLE_MS)
        assertTrue(READ_RECEIPT_MIN_VISIBLE_FRACTION > 0f && READ_RECEIPT_MIN_VISIBLE_FRACTION <= 1f)
    }

    @Test
    fun aDirectChatSendsOneReceiptForAllItsMessages() {
        val batch = linkedMapOf("A1" to "", "A2" to "", "A3" to "")
        val grouped = groupReadReceiptsBySender(batch, isGroup = false)
        assertEquals(mapOf("" to listOf("A1", "A2", "A3")), grouped)
    }

    @Test
    fun aGroupSendsOneReceiptPerSender() {
        val batch = linkedMapOf(
            "G1" to "111@s.whatsapp.net",
            "G2" to "222@lid",
            "G3" to "111@s.whatsapp.net",
        )
        val grouped = groupReadReceiptsBySender(batch, isGroup = true)
        assertEquals(listOf("G1", "G3"), grouped["111@s.whatsapp.net"])
        assertEquals(listOf("G2"), grouped["222@lid"])
        assertEquals(2, grouped.size)
    }

    @Test
    fun aGroupMessageWithNoKnownSenderIsLeftOut() {
        val grouped = groupReadReceiptsBySender(linkedMapOf("G1" to "", "G2" to "333@lid"), isGroup = true)
        assertEquals(mapOf("333@lid" to listOf("G2")), grouped)
    }
}
