package com.wa.beastclient.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * Colors the people you picked from the @ list while you type, like WhatsApp's message box.
 * Only color changes, so the cursor and selection map one to one.
 */
internal class MentionHighlightTransformation(
    private val tokens: List<String>,
    private val color: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(highlightKnownMentions(text, tokens, color), OffsetMapping.Identity)

    override fun equals(other: Any?): Boolean =
        other is MentionHighlightTransformation && other.tokens == tokens && other.color == color

    override fun hashCode(): Int = 31 * tokens.hashCode() + color.hashCode()
}

/** [text] with every known `@Name` in [tokens] colored; anything else is left as it is. */
internal fun highlightKnownMentions(text: AnnotatedString, tokens: List<String>, color: Color): AnnotatedString {
    if (tokens.isEmpty() || !text.text.contains('@')) return text
    val ranges = knownMentionRanges(text.text, tokens.sortedByDescending { it.length })
    if (ranges.isEmpty()) return text
    val builder = AnnotatedString.Builder(text)
    for (range in ranges) {
        builder.addStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold), range.first, range.last + 1)
    }
    return builder.toAnnotatedString()
}
