package com.wa.beastclient.core.service

import android.app.Application
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.PollEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The quote hint tells the bridge what a replied-to message is, so the quote reaches WhatsApp as
 * the same kind of message instead of an empty text quote.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuoteHintTest {
    private fun msg(type: String, body: String = "", mime: String = "", seconds: Int = 0, viewOnce: Boolean = false) =
        MessageEntity(
            id = "Q1",
            chatJid = "123@s.whatsapp.net",
            senderJid = "123@s.whatsapp.net",
            timestamp = 1_000L,
            body = body,
            msgType = type,
            mimeType = mime,
            durationSec = seconds,
            isViewOnce = viewOnce
        )

    private fun hint(m: MessageEntity, poll: PollEntity? = null) = JSONObject(quoteHintJson(m, poll))

    @Test
    fun voice_note_keeps_its_kind_and_length() {
        val h = hint(msg("PTT", mime = "audio/ogg; codecs=opus", seconds = 16))
        assertEquals("PTT", h.getString("type"))
        assertEquals(16, h.getInt("seconds"))
        assertEquals("audio/ogg; codecs=opus", h.getString("mime"))
        assertFalse(h.has("viewOnce"))
        assertTrue(h.getString("text").contains("0:16"))
    }

    @Test
    fun photo_without_caption_is_still_a_photo() {
        val h = hint(msg("IMAGE", mime = "image/jpeg"))
        assertEquals("IMAGE", h.getString("type"))
        assertEquals("image/jpeg", h.getString("mime"))
    }

    @Test
    fun view_once_and_opened_view_once_are_marked() {
        val fresh = hint(msg("VIDEO", mime = "video/mp4", viewOnce = true))
        assertEquals("VIDEO", fresh.getString("type"))
        assertTrue(fresh.getBoolean("viewOnce"))

        val opened = hint(msg("VIEW_ONCE_STRIPPED", mime = "video/mp4"))
        assertEquals("VIDEO", opened.getString("type"))
        assertTrue(opened.getBoolean("viewOnce"))

        val openedPhoto = hint(msg("VIEW_ONCE_STRIPPED"))
        assertEquals("IMAGE", openedPhoto.getString("type"))
    }

    @Test
    fun gif_is_marked_as_gif() {
        val h = hint(msg("GIF", mime = "video/mp4"))
        assertEquals("GIF", h.getString("type"))
        assertTrue(h.getBoolean("gif"))
    }

    @Test
    fun location_sends_the_place_and_only_a_real_name() {
        val named = hint(msg("LOCATION", body = "24.86,67.0 (Clifton Beach — Karachi)"))
        assertEquals("LOCATION", named.getString("type"))
        assertEquals(24.86, named.getDouble("lat"), 0.0001)
        assertEquals(67.0, named.getDouble("lon"), 0.0001)
        assertEquals("Clifton Beach", named.getString("placeName"))
        assertEquals("Karachi", named.getString("placeAddress"))

        val bare = hint(msg("LOCATION", body = "24.86,67.0"))
        assertEquals(24.86, bare.getDouble("lat"), 0.0001)
        assertFalse(bare.has("placeName"))
        assertFalse(bare.has("placeAddress"))
    }

    @Test
    fun contact_sends_its_name_and_a_card() {
        val h = hint(msg("CONTACT", body = "Ali Khan\n+92 300 1234567", mime = "text/vcard"))
        assertEquals("CONTACT", h.getString("type"))
        assertEquals("Ali Khan", h.getString("contactName"))
        val card = h.getString("vcard")
        assertTrue(card.startsWith("BEGIN:VCARD"))
        assertTrue(card.contains("FN:Ali Khan"))
        assertTrue(card.contains("TEL;TYPE=CELL:+92 300 1234567"))
        assertTrue(card.endsWith("END:VCARD"))
    }

    @Test
    fun poll_sends_its_options() {
        val poll = PollEntity(
            messageId = "Q1",
            chatJid = "123@s.whatsapp.net",
            optionsJson = """["Tea"," Coffee ",""]""",
            selectableCount = 2
        )
        val h = hint(msg("POLL", body = "Drink?"), poll)
        assertEquals("POLL", h.getString("type"))
        val options = h.getJSONArray("pollOptions")
        assertEquals(2, options.length())
        assertEquals("Tea", options.getString(0))
        assertEquals("Coffee", options.getString(1))
        assertEquals(2, h.getInt("pollSelectable"))
    }

    @Test
    fun other_kinds_carry_a_label_so_the_quote_is_never_blank() {
        val h = hint(msg("CALL", body = "Voice call"))
        assertEquals("CALL", h.getString("type"))
        assertTrue(h.getString("text").contains("Voice call"))
    }
}
