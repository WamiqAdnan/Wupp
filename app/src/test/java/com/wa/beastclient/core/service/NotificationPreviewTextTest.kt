package com.wa.beastclient.core.service

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** The text under a message notification, written the way WhatsApp writes it. */
class NotificationPreviewTextTest {
    private lateinit var savedLocale: Locale

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
    }

    private fun preview(type: String, body: String = "", seconds: Int = 0, viewOnce: Boolean = false) =
        notificationBodyPreview(msgType = type, body = body, isViewOnce = viewOnce, durationSec = seconds)

    @Test
    fun voiceNoteShowsMicAndLengthLikeWhatsApp() {
        assertEquals("🎤 Sent a voice message (0:16)", preview("PTT", seconds = 16))
        assertEquals("🎤 Sent a voice message (0:04)", preview("PTT", seconds = 4))
        assertEquals("🎤 Sent a voice message (2:05)", preview("PTT", seconds = 125))
    }

    @Test
    fun voiceNoteWithUnknownLengthDropsTheBrackets() {
        assertEquals("🎤 Sent a voice message", preview("PTT"))
    }

    @Test
    fun audioFileKeepsItsOwnLabel() {
        assertEquals("🎵 Audio (0:04)", preview("AUDIO", seconds = 4))
        assertEquals("🎵 Audio", preview("AUDIO"))
    }

    @Test
    fun mediaGetsItsEmojiAndTranslatedWord() {
        assertEquals("📷 Photo", preview("IMAGE"))
        assertEquals("🎥 Video", preview("VIDEO"))
        assertEquals("📄 Document", preview("DOCUMENT"))
        assertEquals("💟 Sticker", preview("STICKER"))
    }

    @Test
    fun captionsKeepTheMediaEmoji() {
        assertEquals("📷 Look at this", preview("IMAGE", body = "Look at this"))
        assertEquals("🎥 Goal!", preview("VIDEO", body = " Goal! "))
        assertEquals("📄 report.pdf", preview("DOCUMENT", body = "report.pdf"))
    }

    @Test
    fun textAndPollsStayAsTheyWere() {
        assertEquals("See you at 5", preview("TEXT", body = "See you at 5"))
        assertEquals("📊 Lunch?", preview("POLL", body = "Lunch?"))
    }

    @Test
    fun viewOnceNeverShowsTheLength() {
        val text = preview("PTT", seconds = 16, viewOnce = true)
        assertTrue(text, text.isNotBlank() && !text.contains("0:16"))
    }

    @Test
    fun clockPassesAnHour() {
        assertEquals("0:00", formatMediaClock(-3))
        assertEquals("59:59", formatMediaClock(3599))
        assertEquals("1:02:09", formatMediaClock(3729))
    }

    @Test
    fun everyLanguageHasTheVoiceLinesWithThePlaceholder() {
        val res = listOf("src/main/res", "app/src/main/res").map(::File).first { it.isDirectory }
        val folders = res.listFiles { f -> f.name == "values" || f.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").isFile }
        assertTrue(folders.size >= 6)
        for (folder in folders) {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(folder, "strings.xml"))
            val nodes = doc.getElementsByTagName("string")
            val strings = (0 until nodes.length).associate {
                val el = nodes.item(it) as org.w3c.dom.Element
                el.getAttribute("name") to el.textContent
            }
            val withLength = strings["notification_voice_message_sent_duration"]
            val plain = strings["notification_voice_message_sent"]
            assertTrue("${folder.name} is missing the voice line with length", withLength != null && withLength.contains("%1\$s"))
            assertTrue("${folder.name} is missing the voice line", !plain.isNullOrBlank() && !plain.contains("%"))
        }
    }
}
