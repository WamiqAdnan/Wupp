package com.wa.beastclient.domain.scheduling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #707: @mentions survive into scheduled messages. */
class ScheduledMentionsTest {

    private fun msg(chatJid: String, mentionsCsv: String = "") = ScheduledMessage(
        chatJid = chatJid,
        text = "hi",
        scheduledEpochMs = 0L,
        mentionsCsv = mentionsCsv
    )

    @Test
    fun groupKeepsPickedMentionsAndWireText() {
        val out = msg("123-456@g.us").withMentions(
            wireText = "hi @15550001",
            pickedMentionsCsv = "15550001@s.whatsapp.net"
        )
        assertEquals("hi @15550001", out.text)
        assertEquals("15550001@s.whatsapp.net", out.mentionsCsv)
        assertFalse(out.mentionEveryone)
    }

    @Test
    fun editKeepsEarlierMentionsWithoutDuplicates() {
        val out = msg("123-456@g.us", mentionsCsv = "1@s.whatsapp.net").withMentions(
            wireText = "hi @1 and @2",
            pickedMentionsCsv = "1@s.whatsapp.net,2@s.whatsapp.net"
        )
        assertEquals("1@s.whatsapp.net,2@s.whatsapp.net", out.mentionsCsv)
    }

    @Test
    fun editThatRemovesAnAtDropsThatMention() {
        val out = msg("123-456@g.us", mentionsCsv = "1@s.whatsapp.net,2@s.whatsapp.net")
            .withMentions(wireText = "hi @2")
        assertEquals("2@s.whatsapp.net", out.mentionsCsv)
    }

    @Test
    fun atAllOrEveryoneMentionsEveryoneInGroups() {
        assertTrue(msg("1-2@g.us").withMentions(wireText = "meeting @all").mentionEveryone)
        assertTrue(msg("1-2@g.us").withMentions(wireText = "@Everyone ready?").mentionEveryone)
        assertTrue(msg("1-2@g.us").withMentions(wireText = "x", everyoneFromComposer = true).mentionEveryone)
    }

    @Test
    fun everyoneNotTriggeredByEmailsOrLongerWords() {
        assertFalse(textMentionsEveryone("mail me at bob@all.com"))
        assertFalse(textMentionsEveryone("@allison hi"))
        assertTrue(textMentionsEveryone("(@all)"))
    }

    @Test
    fun directChatsNeverCarryMentions() {
        val out = msg("15550001@s.whatsapp.net").withMentions(
            wireText = "hi @all",
            pickedMentionsCsv = "2@s.whatsapp.net",
            everyoneFromComposer = true
        )
        assertEquals("", out.mentionsCsv)
        assertFalse(out.mentionEveryone)
    }
}
