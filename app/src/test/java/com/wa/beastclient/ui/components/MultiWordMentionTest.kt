package com.wa.beastclient.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.wa.beastclient.ui.screens.buildOutboundMentionPayload
import com.wa.beastclient.ui.screens.composerMentionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #723 / #724: names with spaces are one mention, in the bubble, the message box and on the wire. */
class MultiWordMentionTest {

    private val green = Color(0xFF00A884)

    private fun coloredParts(styled: AnnotatedString): List<String> =
        styled.spanStyles.filter { it.item.color == green }.map { styled.text.substring(it.start, it.end) }

    @Test
    fun resolveMentionsReturnsTheWholeNameAsAToken() {
        val resolved = resolveMentions("Hi @12345, ready?", "12345@s.whatsapp.net") { "John Smith" }
        assertEquals("Hi @John Smith, ready?", resolved.text)
        assertEquals(listOf("@John Smith"), resolved.tokens)
    }

    @Test
    fun bubbleColorsTheWholeMultiWordName() {
        val resolved = resolveMentions("Hi @12345 and @678 see you", "12345@lid,678@lid") { jid ->
            if (jid.startsWith("12345")) "John Smith" else "Ana María López"
        }
        val styled = formatWhatsAppBody(
            text = resolved.text,
            linkColor = green,
            codeBg = Color.Gray,
            highlightMentions = true,
            mentionTokens = resolved.tokens
        )
        assertEquals("Hi @John Smith and @Ana María López see you", styled.text)
        assertEquals(listOf("@John Smith", "@Ana María López"), coloredParts(styled))
    }

    @Test
    fun shorterNameNeverTakesTheStartOfALongerOne() {
        val tokens = listOf("@Alina", "@Ali")
        assertEquals(6, knownMentionLengthAt("@Alina hi", 0, tokens))
        assertEquals(4, knownMentionLengthAt("@Ali, hi", 0, tokens))
        // "@Ali" followed by a letter isn't that mention.
        assertEquals(0, knownMentionLengthAt("@Alix", 0, listOf("@Ali")))
    }

    @Test
    fun mentionShownAsPhoneNumberStaysAMention() {
        val styled = formatWhatsAppBody(
            text = "ping @+92 300 1234567 now",
            linkColor = green,
            codeBg = Color.Gray,
            highlightMentions = true,
            mentionTokens = listOf("@+92 300 1234567")
        )
        assertEquals(listOf("@+92 300 1234567"), coloredParts(styled))
        assertTrue(styled.getStringAnnotations(MESSAGE_URL_TAG, 0, styled.length).isEmpty())
    }

    @Test
    fun unknownAtWordsStillUseTheOldOneWordHighlight() {
        val styled = formatWhatsAppBody(
            text = "hey @all look",
            linkColor = green,
            codeBg = Color.Gray,
            highlightMentions = true,
            mentionTokens = emptyList()
        )
        assertEquals(listOf("@all"), coloredParts(styled))
    }

    @Test
    fun composerColorsOnlyPickedNames() {
        val tokens = composerMentionTokens(picked = listOf("@John Smith"), allowMentionAll = false)
        val styled = highlightKnownMentions(AnnotatedString("Hi @John Smith and @Bob"), tokens, green)
        assertEquals(listOf("@John Smith"), coloredParts(styled))
        assertEquals(listOf("@all", "@John Smith").sorted(), composerMentionTokens(listOf("@John Smith"), true).sorted())
    }

    @Test
    fun sendingReplacesTheLongestNameFirst() {
        val (wire, csv) = buildOutboundMentionPayload(
            text = "@Ali and @Alina, also @John Smith",
            selectedMentions = linkedMapOf(
                "@Ali" to "111@lid",
                "@Alina" to "222@lid",
                "@John Smith" to "333@lid"
            )
        )
        assertEquals("@111 and @222, also @333", wire)
        assertEquals(setOf("111@lid", "222@lid", "333@lid"), csv.split(',').toSet())
    }

    @Test
    fun sendingSkipsANameThatIsOnlyPartOfAWord() {
        val (wire, csv) = buildOutboundMentionPayload(
            text = "mail @Alix today",
            selectedMentions = mapOf("@Ali" to "111@lid")
        )
        assertEquals("mail @Alix today", wire)
        assertEquals("", csv)
    }
}
