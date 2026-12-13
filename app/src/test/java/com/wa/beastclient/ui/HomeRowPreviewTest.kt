package com.wa.beastclient.ui

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.GroupLastSenderRow
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.ui.components.formatChatListTime
import com.wa.beastclient.ui.screens.ChatPreviewIcon
import com.wa.beastclient.ui.screens.resolveChatRowPreview
import com.wa.beastclient.ui.screens.selfChatTickStatus
import com.wa.beastclient.ui.screens.stripPreviewEmoji
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** The Home list's last-message line and time, matched to WhatsApp. */
class HomeRowPreviewTest {
    private lateinit var savedLocale: Locale
    private lateinit var savedZone: TimeZone

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
        savedZone = TimeZone.getDefault()
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
        TimeZone.setDefault(savedZone)
    }

    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(y, m - 1, d, h, min)
        }.timeInMillis

    @Test
    fun listTime_todayYesterdayWeekdayDate() {
        val now = at(2026, 12, 4, 18, 0) // a Friday
        assertEquals("9:05 AM", formatChatListTime(at(2026, 12, 4, 9, 5), now, includeSeconds = false, use24Hour = false))
        assertEquals("Yesterday", formatChatListTime(at(2026, 12, 3, 23, 59), now, includeSeconds = false, use24Hour = false))
        assertEquals("Monday", formatChatListTime(at(2026, 11, 30), now, includeSeconds = false, use24Hour = false))
        assertEquals("11/20/26", formatChatListTime(at(2026, 11, 20), now, includeSeconds = false, use24Hour = false))
        assertEquals("", formatChatListTime(0L, now, includeSeconds = false, use24Hour = false))
    }

    private val group = ChatEntity(jid = "1@g.us", name = "Family", isGroup = true)
    private val dm = ChatEntity(jid = "2@s.whatsapp.net", name = "Ali")

    @Test
    fun voiceNote_showsMicAndLengthOnly() {
        val chat = dm.copy(lastMessageType = "PTT", lastMessagePreview = "🎤 Voice message (0:06)")
        val p = resolveChatRowPreview(chat)
        assertEquals(ChatPreviewIcon.VOICE, p.icon)
        assertEquals("0:06", p.text)
    }

    @Test
    fun photoWithCaption_keepsCaptionAndAddsIcon() {
        val p = resolveChatRowPreview(dm.copy(lastMessageType = "IMAGE", lastMessagePreview = "Look at this"))
        assertEquals(ChatPreviewIcon.PHOTO, p.icon)
        assertEquals("Look at this", p.text)
        val bare = resolveChatRowPreview(dm.copy(lastMessageType = "IMAGE", lastMessagePreview = "📷 Photo"))
        assertEquals("Photo", bare.text)
    }

    @Test
    fun calls_showTitleOnlyAndMissedIsMarked() {
        val out = resolveChatRowPreview(
            dm.copy(lastMessageType = "CALL", lastMessagePreview = "📞 Voice call · 9 sec", lastMessageFromMe = true)
        )
        assertEquals(ChatPreviewIcon.CALL_OUT, out.icon)
        assertEquals("Voice call", out.text)

        val missed = resolveChatRowPreview(
            dm.copy(lastMessageType = "CALL", lastMessagePreview = "📞 Missed video call")
        )
        assertEquals(ChatPreviewIcon.VIDEO_CALL_MISSED, missed.icon)
        assertTrue(missed.icon!!.isMissedCall)
        assertEquals("Missed video call", missed.text)
    }

    @Test
    fun groupSender_getsTildeOnlyWhenUnsavedAndNamed() {
        val chat = group.copy(lastMessagePreview = "Hi all", lastMessageType = "TEXT", lastMessageSenderName = "Sara")
        val unsaved = resolveChatRowPreview(chat, unsavedSender = true)
        assertEquals("Sara", unsaved.sender)
        assertTrue(unsaved.unsavedSender)
        assertNull(unsaved.icon)
        assertFalse(resolveChatRowPreview(chat, unsavedSender = false).unsavedSender)

        val numberOnly = resolveChatRowPreview(chat.copy(lastMessageSenderName = "+92 300 1234567"), unsavedSender = true)
        assertFalse(numberOnly.unsavedSender)
    }

    @Test
    fun deletedAndTyping_haveNoIcon() {
        assertNull(resolveChatRowPreview(dm.copy(lastMessageType = "IMAGE", lastMessagePreview = "🚫 Deleted message", lastMessageIsDeleted = true)).icon)
        assertNull(resolveChatRowPreview(dm.copy(lastMessageType = "IMAGE", lastMessagePreview = "x"), typing = "composing").icon)
    }

    @Test
    fun stripPreviewEmoji_onlyDropsKnownPrefixes() {
        assertEquals("Photo", stripPreviewEmoji("📷 Photo"))
        assertEquals("😂 lol", stripPreviewEmoji("😂 lol"))
    }

    @Test
    fun selfChat_sentMessagesShowAsRead() {
        assertEquals("READ", selfChatTickStatus("SENT"))
        assertEquals("READ", selfChatTickStatus("DELIVERED"))
        assertEquals("PENDING", selfChatTickStatus("PENDING"))
    }

    @Test
    fun quickReply_inSameSecond_becomesLastMessage() {
        // Your question at 12:00:00.800 (phone clock), Meta AI's answer stamped 12:00:00 by the server.
        assertTrue(WaDao.shouldAdvanceChatPreview(1_000L, false, true, false, 1_800L, true))
        // An old incoming message arriving late does not take over.
        assertFalse(WaDao.shouldAdvanceChatPreview(1_000L, false, true, false, 60_000L, true))
        // Older incoming after someone else's message: unchanged rule.
        assertFalse(WaDao.shouldAdvanceChatPreview(1_000L, false, true, false, 1_800L, false))
        assertTrue(WaDao.shouldAdvanceChatPreview(2_000L, false, false, false, 1_800L, false))
    }

    @Test
    fun unsavedSenders_respectSavedAliases() {
        val rows = listOf(
            GroupLastSenderRow("a@g.us", "111:3@s.whatsapp.net"),
            GroupLastSenderRow("b@g.us", "999@lid"),
            GroupLastSenderRow("c@g.us", "555@s.whatsapp.net")
        )
        val saved = setOf("111@s.whatsapp.net", "222@s.whatsapp.net")
        val aliases = mapOf("999@lid" to "222@s.whatsapp.net")
        assertEquals(setOf("c@g.us"), groupsWithUnsavedSender(rows, saved, aliases))
    }
}
