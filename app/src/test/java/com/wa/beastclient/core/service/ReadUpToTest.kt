package com.wa.beastclient.core.service

import com.wa.beastclient.data.db.UnreadMessageSenderTuple
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadUpToTest {

    private fun t(id: String, sender: String = "a@s.whatsapp.net") = UnreadMessageSenderTuple(id, sender)

    @Test
    fun chosenMessageComesFirstAndDuplicatesAreDropped() {
        val batches = planReadUpToReceipts(
            target = t("m5"),
            unreadBefore = listOf(t("m5"), t("m4"), t("m3")),
            recentBefore = listOf(t("m5"), t("m4"), t("m2")),
            isGroup = false
        )
        assertEquals(listOf(ReadReceiptBatch("", listOf("m5", "m4", "m3", "m2"))), batches)
    }

    @Test
    fun directChatsSendWithBlankSender() {
        val batches = planReadUpToReceipts(t("m1"), emptyList(), emptyList(), isGroup = false)
        assertEquals("", batches.single().senderJid)
    }

    @Test
    fun groupsSendOneReceiptPerSender() {
        val batches = planReadUpToReceipts(
            target = t("m4", "a@lid"),
            unreadBefore = listOf(t("m3", "b@lid"), t("m2", "a@lid")),
            recentBefore = listOf(t("m1", "c@lid")),
            isGroup = true
        )
        assertEquals(
            listOf(
                ReadReceiptBatch("a@lid", listOf("m4", "m2")),
                ReadReceiptBatch("b@lid", listOf("m3")),
                ReadReceiptBatch("c@lid", listOf("m1"))
            ),
            batches
        )
    }

    @Test
    fun capsTotalAndSplitsIntoBatches() {
        val unread = (1..150).map { t("u$it") }
        val batches = planReadUpToReceipts(t("target"), unread, emptyList(), isGroup = false)
        assertEquals(READ_UP_TO_MAX_RECEIPTS, batches.sumOf { it.ids.size })
        assertTrue(batches.all { it.ids.size <= READ_UP_TO_BATCH_SIZE })
        assertEquals("target", batches.first().ids.first())
        assertEquals(READ_UP_TO_MAX_RECEIPTS / READ_UP_TO_BATCH_SIZE, batches.size)
    }

    @Test
    fun blankIdsAreSkipped() {
        val batches = planReadUpToReceipts(t("m2"), listOf(t(""), t("m1")), emptyList(), isGroup = false)
        assertEquals(listOf("m2", "m1"), batches.single().ids)
    }
}
