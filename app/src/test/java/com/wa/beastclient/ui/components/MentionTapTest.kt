package com.wa.beastclient.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #795: a mention in a message knows who it is, so a tap can open that person. */
class MentionTapTest {

    private val green = Color(0xFF00A884)

    /** Each tagged mention as (shown text, jid). */
    private fun mentionTags(styled: AnnotatedString): List<Pair<String, String>> =
        styled.getStringAnnotations(MESSAGE_MENTION_TAG, 0, styled.length)
            .map { styled.text.substring(it.start, it.end) to it.item }

    private fun format(text: String, resolved: ResolvedMentions, highlight: Boolean = true) =
        formatWhatsAppBody(
            text = text,
            linkColor = green,
            codeBg = Color.Gray,
            highlightMentions = highlight,
            mentionTokens = resolved.tokens,
            mentionJids = resolved.jids
        )

    @Test
    fun resolveMentionsKeepsWhoEachNameIs() {
        val resolved = resolveMentions("Hi @12345 and @678", "12345@lid,678@s.whatsapp.net") { jid ->
            if (jid.startsWith("12345")) "John Smith" else null
        }
        assertEquals("Hi @John Smith and @678", resolved.text)
        assertEquals(mapOf("@John Smith" to "12345@lid", "@678" to "678@s.whatsapp.net"), resolved.jids)
    }

    @Test
    fun everyoneIsNotAPersonSoItGetsNoTap() {
        val resolved = resolveMentions("@120363 meeting now", "120363@g.us") { null }
        assertEquals("@everyone meeting now", resolved.text)
        assertTrue(resolved.jids.isEmpty())
        assertTrue(mentionTags(format(resolved.text, resolved)).isEmpty())
    }

    @Test
    fun twoPeopleWithTheSameNameAreNeverMixedUp() {
        val resolved = resolveMentions("@111 and @222", "111@lid,222@lid") { "Ali" }
        assertEquals("@Ali and @Ali", resolved.text)
        assertTrue(resolved.jids.isEmpty())
    }

    @Test
    fun bubbleTagsTheWholeMultiWordNameWithItsJid() {
        val resolved = resolveMentions("Hi @12345 and @678 see you", "12345@lid,678@lid") { jid ->
            if (jid.startsWith("12345")) "John Smith" else "Ana María López"
        }
        val styled = format(resolved.text, resolved)
        assertEquals(
            listOf("@John Smith" to "12345@lid", "@Ana María López" to "678@lid"),
            mentionTags(styled)
        )
    }

    @Test
    fun mentionNextToALinkKeepsBothTaps() {
        val resolved = resolveMentions("@12345 look at https://example.com ok", "12345@lid") { "Sara" }
        val styled = format(resolved.text, resolved)
        assertEquals(listOf("@Sara" to "12345@lid"), mentionTags(styled))
        assertEquals(
            listOf("https://example.com"),
            styled.getStringAnnotations(MESSAGE_URL_TAG, 0, styled.length).map { it.item }
        )
    }

    @Test
    fun unknownAtWordsAndPlainTextGetNoTag() {
        val resolved = resolveMentions("@12345 and @random", "12345@lid") { "Sara" }
        assertEquals(listOf("@Sara" to "12345@lid"), mentionTags(format(resolved.text, resolved)))
        assertTrue(mentionTags(format(resolved.text, resolved, highlight = false)).isEmpty())
    }
}
