package com.wa.beastclient.ui.components

import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaAlbumTest {

    private fun photo(
        id: String,
        ts: Long,
        album: String = "",
        type: String = "IMAGE",
        sender: String = "a@s.whatsapp.net",
        caption: String = "",
        fromMe: Boolean = false
    ) = MessageEntity(
        id = id,
        chatJid = "g@g.us",
        senderJid = sender,
        timestamp = ts,
        body = caption,
        msgType = type,
        isFromMe = fromMe,
        albumParentId = album
    )

    /** The chat list is newest first, so reverse a list written oldest first. */
    private fun runAt(index: Int, oldestFirst: List<MessageEntity>): MediaAlbum.Run? {
        val rows = oldestFirst.reversed()
        return MediaAlbum.runAt(index, rows.size, { rows.getOrNull(it) })
    }

    @Test
    fun fourLinkedItemsMakeOneAlbumWithPhotosAndVideosMixed() {
        val items = listOf(
            photo("1", 0, "A"),
            photo("2", 5_000, "A", type = "VIDEO"),
            photo("3", 6_000, "A"),
            photo("4", 7_000, "A")
        )
        for (row in 0..3) {
            val run = runAt(row, items)!!
            assertEquals(0, run.newestIndex)
            assertEquals(3, run.oldestIndex)
            assertEquals(listOf("1", "2", "3", "4"), run.items.map { it.id })
        }
    }

    @Test
    fun twoOrThreeLinkedItemsMakeAnAlbum() {
        val two = listOf(photo("1", 0, "A"), photo("2", 1, "A"))
        assertEquals(listOf("1", "2"), runAt(0, two)!!.items.map { it.id })
        val three = listOf(photo("1", 0, "A"), photo("2", 1, "A"), photo("3", 2, "A"))
        assertEquals(3, runAt(1, three)!!.items.size)
    }

    @Test
    fun twoOrThreeWithoutALinkStaySeparate() {
        val items = listOf(photo("1", 0), photo("2", 1), photo("3", 2))
        assertNull(runAt(0, items))
    }

    @Test
    fun aCaptionedAlbumStaysTogetherWithTheCaptionUnderIt() {
        // #622: two photos with "beautiful" on the first.
        val items = listOf(photo("1", 0, "A", caption = "beautiful"), photo("2", 1, "A"))
        val run = runAt(0, items)!!
        assertEquals(listOf("1", "2"), run.items.map { it.id })
        assertEquals("beautiful", MediaAlbum.caption(run.items))
        assertEquals("", MediaAlbum.caption(listOf(photo("3", 2, "A"))))
    }

    @Test
    fun withoutALinkTheyGroupWhenSentWithinAMinute() {
        val close = (0 until 5).map { photo("$it", it * 20_000L) }
        assertEquals(5, runAt(2, close)!!.items.size)

        val apart = (0 until 5).map { photo("$it", it * 120_000L) }
        assertNull(runAt(2, apart))
    }

    @Test
    fun aCaptionWithoutALinkOtherSenderOrOtherAlbumBreaksTheRun() {
        val items = listOf(
            photo("1", 0, "A"),
            photo("2", 1, "B"),
            photo("3", 2, "B", sender = "b@s.whatsapp.net"),
            photo("4", 3),
            photo("5", 4),
            photo("6", 5),
            photo("7", 6, caption = "look"),
            photo("8", 7)
        )
        // Rows newest first: 8=0, 7=1, 6=2, 5=3, 4=4, 3=5, 2=6, 1=7
        assertNull(runAt(7, items)) // album A has 1
        assertNull(runAt(6, items)) // album B's other item is from someone else
        assertNull(runAt(3, items)) // 4, 5, 6 without a link: only 3
        assertNull(runAt(1, items)) // the captioned photo without a link stands alone
    }

    @Test
    fun aRowThatIsNotLoadedEndsTheRun() {
        val rows = (0 until 6).map { photo("$it", 10L - it, "A") }
        val run = MediaAlbum.runAt(0, rows.size, { if (it >= 4) null else rows[it] })!!
        assertEquals(4, run.items.size)
    }

    @Test
    fun hiddenRowsInsideAnAlbumAreSkipped() {
        val hidden = MessageEntity(id = "h", chatJid = "g@g.us", senderJid = "", timestamp = 3, body = "", msgType = "UNKNOWN")
        val rows = listOf(photo("4", 4, "A"), hidden, photo("3", 2, "A"), photo("2", 1, "A"), photo("1", 0, "A"))
        val run = MediaAlbum.runAt(2, rows.size, { rows.getOrNull(it) }, skip = { it.msgType == "UNKNOWN" })!!
        assertEquals(listOf("1", "2", "3", "4"), run.items.map { it.id })
        assertEquals(0, run.newestIndex)
    }

    @Test
    fun reactionsOnEveryPhotoOfTheAlbumAreAddedUp() {
        val items = listOf(photo("1", 0, "A"), photo("2", 1, "A"), photo("3", 2, "A"), photo("4", 3, "A"))
        val counts = mapOf("1" to listOf("❤️" to 2), "3" to listOf("😂" to 1, "❤️" to 1), "other" to listOf("👍" to 9))
        assertEquals(listOf("❤️" to 3, "😂" to 1), MediaAlbum.reactionCounts(items, counts))
        assertEquals(listOf("1", "3"), MediaAlbum.reacted(items, counts).map { it.id })
    }

    @Test
    fun olderReactionsWithoutNamesCountToo() {
        val items = listOf(photo("1", 0, "A"), photo("2", 1, "A").copy(reactionSummary = "🔥 💯"))
        assertEquals(listOf("🔥" to 1, "💯" to 1), MediaAlbum.reactionCounts(items, emptyMap()))
        assertEquals(listOf("2"), MediaAlbum.reacted(items, emptyMap()).map { it.id })
    }

    @Test
    fun anAlbumNobodyReactedToHasNoReactions() {
        val items = listOf(photo("1", 0, "A"), photo("2", 1, "A"))
        assertEquals(emptyList<Pair<String, Int>>(), MediaAlbum.reactionCounts(items, emptyMap()))
        assertEquals(emptyList<MessageEntity>(), MediaAlbum.reacted(items, emptyMap()))
    }

    @Test
    fun plusCountIsWhatTheGridDoesNotShow() {
        assertEquals(0, MediaAlbum.hiddenCount(4))
        assertEquals(3, MediaAlbum.hiddenCount(7))
    }
}
