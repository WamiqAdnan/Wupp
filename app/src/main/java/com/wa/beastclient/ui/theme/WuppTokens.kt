package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Wupp's text size scale. Use these instead of picking sizes by hand so screens
 * share the same steps and headings stand apart from body text.
 */
object WuppTextSize {
    /** Badges, tiny counters. */
    val Micro = 10.sp
    /** Timestamps, helper text under rows. */
    val Caption = 11.sp
    /** Section labels, chips, secondary row text. */
    val Label = 12.sp
    /** Subtitles and dense list text. */
    val BodySmall = 13.sp
    /** Default body and row titles. */
    val Body = 14.sp
    /** Emphasised body, message text. */
    val BodyLarge = 15.sp
    /** Card and sheet titles. */
    val Title = 16.sp
    /** Top bar and dialog titles. */
    val TitleLarge = 18.sp
    /** Screen headers. */
    val Headline = 20.sp
    /** Big headers, onboarding. */
    val HeadlineLarge = 24.sp
    /** Hero numbers and names. */
    val Display = 28.sp
    /** Largest hero text. */
    val DisplayLarge = 32.sp
}

/**
 * Wupp's corner radius scale. Small parts get small radii and big surfaces get
 * big ones, instead of every container sharing one rounded rectangle.
 */
object WuppRadius {
    /** Tiny tags and progress tracks. */
    val XSmall = 4.dp
    /** Thumbnails, small chips. */
    val Small = 8.dp
    /** Buttons, inputs, list tiles. */
    val Medium = 12.dp
    /** Cards and grouped settings. */
    val Large = 16.dp
    /** Floating panels and pills. */
    val XLarge = 20.dp
    /** Large cards and media previews. */
    val XXLarge = 24.dp
    /** Bottom sheets and dialogs. */
    val Sheet = 28.dp
}

/**
 * Colors that stay the same in every theme. They are for screens that are always
 * dark (photo and video viewer, status viewer, camera, calls) and for meanings that
 * never change with the theme, like the end-call red. Screens that follow the theme
 * use [LocalWaColors] instead.
 */
object WuppFixedColors {
    /** Green on always-dark screens: send, progress, selected. WhatsApp's dark-mode green. */
    val Accent = Color(0xFF21C063)
    /** Dark ink on top of [Accent] and other bright buttons. */
    val OnAccent = Color(0xFF0C1317)
    /** Background of always-dark screens. */
    val Surface = Color(0xFF0C1317)
    /** Buttons, chips and input fields on top of photos and videos. */
    val Control = Color(0xFF212A30)
    /** End call, recording, offline and not-sent. */
    val Danger = Color(0xFFE53935)
    /** The disc behind a music file's headphones in a chat, like WhatsApp's orange. */
    val MusicFile = Color(0xFFF5A623)

    // The photo and video preview before sending, measured from WhatsApp's own screen.
    /** Round buttons along the top, and the Filters pill. */
    val PreviewButton = Color(0xFF090E11)
    /** The HD button while HD is off: a darker disc. */
    val PreviewButtonOff = Color(0xFF030507)
    /** The "Add a caption…" bar. */
    val PreviewCaption = Color(0xFF12181C)
    /** The full-width bar behind the chat name and Send. */
    val PreviewBar = Color(0xFF0A1014)
    /** The chat-name chip on that bar. */
    val PreviewChip = Color(0xFF20272B)
    /** Text on that chip. */
    val PreviewChipText = Color(0xFFEAEDEE)
}
