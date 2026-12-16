package com.wa.beastclient.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * One hand-drawn glyph per Settings option, so no two rows share an icon. Each glyph is a set
 * of line paths on a 24 unit grid; the active [WuppIconPack] decides the pen (weight, caps,
 * corners, duotone fill), so the whole list changes character with the pack.
 */
object WuppGlyphs {

    private const val PREFIX = "Glyph."
    private val defs = LinkedHashMap<String, Array<out String>>()
    private val cache = ConcurrentHashMap<String, ImageVector>()

    /** Every glyph name, for tests and previews. */
    val names: Set<String> get() = defs.keys

    internal fun isGlyph(name: String) = name.startsWith(PREFIX)

    internal fun forPack(name: String, pack: WuppIconPack): ImageVector? {
        val key = name.removePrefix(PREFIX)
        val paths = defs[key] ?: return null
        return cache.getOrPut("${pack.storageKey}/$key") { render(key, paths, pack) }
    }

    private fun render(name: String, paths: Array<out String>, pack: WuppIconPack): ImageVector {
        val square = pack == WuppIconPack.SHARP || pack == WuppIconPack.PIXEL
        val width = when (pack) {
            WuppIconPack.THREAD, WuppIconPack.AUTO -> 1.6f
            WuppIconPack.OUTLINE -> 1.8f
            WuppIconPack.DUOTONE -> 1.7f
            WuppIconPack.SHARP -> 1.9f
            WuppIconPack.CLASSIC -> 2.1f
            WuppIconPack.PIXEL -> 2.4f
        }
        val builder = ImageVector.Builder(
            name = "$PREFIX$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        for (d in paths) {
            val closed = d.trimEnd().endsWith("z", ignoreCase = true)
            val duoFill = pack == WuppIconPack.DUOTONE && closed
            builder.addPath(
                pathData = addPathNodes(d),
                fill = if (duoFill) SolidColor(Color.Black) else null,
                fillAlpha = if (duoFill) 0.28f else 1f,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = if (square) StrokeCap.Square else StrokeCap.Round,
                strokeLineJoin = if (square) StrokeJoin.Miter else StrokeJoin.Round
            )
        }
        return builder.build()
    }

    private fun glyph(name: String, vararg d: String): ImageVector {
        check(defs.put(name, d) == null) { "Duplicate glyph $name" }
        return render(name, d, WuppIconPack.THREAD)
    }

    private fun c(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private const val RING = "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z"
    private const val SHIELD = "M12 3.5L5 6v5.5c0 4.2 3 7.6 7 9c4-1.4 7-4.8 7-9V6z"
    private const val CALL = "M8.2 3.8L6.1 4a2 2 0 0 0-1.8 2.2a15.5 15.5 0 0 0 13.5 13.5a2 2 0 0 0 2.2-1.8l.2-2.1a1 1 0 0 0-.7-1l-3-1a1 1 0 0 0-1.1.3l-1.3 1.5a11 11 0 0 1-4.6-4.6l1.5-1.3a1 1 0 0 0 .3-1.1l-1-3a1 1 0 0 0-1-.7z"
    private const val BELL = "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15z"
    private const val CLOUD = "M7 18.5a4.5 4.5 0 0 1-.6-9a6 6 0 0 1 11.4 1.5a3.8 3.8 0 0 1-.8 7.5"
    private const val CHAT = "M6.2 16.9A2.5 2.5 0 0 1 4 14.5v-8A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v8a2.5 2.5 0 0 1-2.5 2.5H10.5l-4.3 3.2z"
    private const val LOCK_BODY = "M6.5 10.5h11A1.5 1.5 0 0 1 19 12v7a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 19v-7a1.5 1.5 0 0 1 1.5-1.5z"
    private const val SHACKLE = "M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5"
    private const val FRAME = "M3.5 5.5A1.5 1.5 0 0 1 5 4h14a1.5 1.5 0 0 1 1.5 1.5v13A1.5 1.5 0 0 1 19 20H5a1.5 1.5 0 0 1-1.5-1.5z"
    private const val BOOK = "M6 3.5h11.5a1 1 0 0 1 1 1v15a1 1 0 0 1-1 1H6a1.5 1.5 0 0 1-1.5-1.5v-14A1.5 1.5 0 0 1 6 3.5z"
    private const val MEGAPHONE = "M4 10v4a1 1 0 0 0 1 1h2l6 4V5L7 9H5a1 1 0 0 0-1 1z"
    private const val SLASH = "M3.5 3.5l17 17"

    // Account
    val AccountSwitch = glyph(
        "AccountSwitch", c(9.5f, 8f, 3f), "M3.5 19.5a6 6 0 0 1 10-4.5",
        "M15.5 13.5H21", "M19 11.5l2 2l-2 2", "M21 18.5h-5.5", "M17.5 16.5l-2 2l2 2"
    )
    val PrivacyKey = glyph("PrivacyKey", SHIELD, c(12f, 10.5f, 1.6f), "M12 12.1v3")
    val BlockedPerson = glyph(
        "BlockedPerson", c(9f, 8f, 3f), "M3.5 19a5.5 5.5 0 0 1 9-4.2", c(17.5f, 16.5f, 3.5f), "M15 19l5-5"
    )
    val Gauge = glyph(
        "Gauge", "M4 17a8 8 0 1 1 16 0", "M12 17l3.5-5", c(12f, 17f, 1.2f),
        "M6.3 11.3l1 .8", "M12 9v1.2", "M17.7 11.3l-1 .8"
    )

    // Privacy
    val Airplane = glyph(
        "Airplane",
        "M12 3c.8 0 1.3.9 1.3 2v4.5l7.2 4v2l-7.2-2v4l2.2 1.6v1.4L12 19.6l-3.5.9v-1.4l2.2-1.6v-4l-7.2 2v-2l7.2-4V5c0-1.1.5-2 1.3-2z"
    )
    val Ghost = glyph(
        "Ghost", "M6 20V10a6 6 0 0 1 12 0v10l-2-1.5L14 20l-2-1.5L10 20l-2-1.5z", "M10 10.5v1", "M14 10.5v1"
    )
    val ConfirmSend = glyph("ConfirmSend", "M3 10.5L17 4l-4.5 13.5l-2.5-5.5z", "M10 12l7-8", "M15 18.5l2 2l4-4.5")
    val TickSlash = glyph("TickSlash", "M5 13l4 4L19 7", SLASH)
    val ReplyTick = glyph(
        "ReplyTick", "M8 4L3.5 8.5L8 13", "M3.5 8.5H11a5 5 0 0 1 5 5", "M12.5 18.5l2.5 2.5l5.5-5.5"
    )
    val HeadphonesSlash = glyph(
        "HeadphonesSlash", "M4 15v-3a8 8 0 0 1 16 0v3", "M4 15h3v5H5a1 1 0 0 1-1-1z",
        "M20 15h-3v5h2a1 1 0 0 0 1-1z", SLASH
    )
    val TypingBubble = glyph("TypingBubble", CHAT, c(8.5f, 10.5f, .9f), c(12f, 10.5f, .9f), c(15.5f, 10.5f, .9f))
    val TrashRestore = glyph(
        "TrashRestore", "M5 7h14", "M7 7l.8 12a1.5 1.5 0 0 0 1.5 1.4h5.4a1.5 1.5 0 0 0 1.5-1.4L17 7",
        "M10 7V5h4v2", "M12 17v-6", "M9.5 13.5L12 11l2.5 2.5"
    )
    val OnceRing = glyph(
        "OnceRing", "M12 3.5a8.5 8.5 0 0 1 8.5 8.5", "M20.5 12a8.5 8.5 0 0 1-8.5 8.5",
        "M12 20.5A8.5 8.5 0 0 1 3.5 12", "M3.5 12A8.5 8.5 0 0 1 6 6", "M10.5 9.5L12.5 8v8", "M10.5 16h4"
    )
    val Hourglass = glyph(
        "Hourglass", "M7 3.5h10", "M7 20.5h10",
        "M8 3.5V6a4 4 0 0 0 1.6 3.2L12 11l2.4-1.8A4 4 0 0 0 16 6V3.5",
        "M8 20.5V18a4 4 0 0 1 1.6-3.2L12 13l2.4 1.8A4 4 0 0 1 16 18v2.5"
    )
    val NameTag = glyph(
        "NameTag",
        "M3.5 7.5A1.5 1.5 0 0 1 5 6h14a1.5 1.5 0 0 1 1.5 1.5v9A1.5 1.5 0 0 1 19 18H5a1.5 1.5 0 0 1-1.5-1.5z",
        "M7 10h2", "M10.5 10h2", "M7 14h10"
    )
    val AvatarHidden = glyph(
        "AvatarHidden", "M4.5 4.5h15v15h-15z", c(12f, 10f, 2.8f), "M7 19.5a5 5 0 0 1 10 0", "M4.5 4.5l15 15"
    )
    val Padlock = glyph("Padlock", LOCK_BODY, SHACKLE, "M12 14.5v2")
    val Screenshot = glyph(
        "Screenshot",
        "M7.5 2.5h9A1.5 1.5 0 0 1 18 4v16a1.5 1.5 0 0 1-1.5 1.5h-9A1.5 1.5 0 0 1 6 20V4a1.5 1.5 0 0 1 1.5-1.5z",
        "M9 8V6.5h1.5", "M15 8V6.5h-1.5", "M9 15v1.5h1.5", "M15 15v1.5h-1.5"
    )
    val LockNow = glyph("LockNow", LOCK_BODY, SHACKLE, "M12.8 12.5l-2 3h2.5l-2 3")

    // Calls
    val CallSetup = glyph(
        "CallSetup", CALL, c(18f, 6f, 1.4f), "M18 2.8v1", "M18 8.2v1", "M14.8 6h1", "M20.2 6h1"
    )
    val Switches = glyph(
        "Switches",
        "M3.5 8a3 3 0 0 1 3-3h11a3 3 0 0 1 0 6h-11a3 3 0 0 1-3-3z", c(17.5f, 8f, 1.6f),
        "M3.5 16a3 3 0 0 1 3-3h11a3 3 0 0 1 0 6h-11a3 3 0 0 1-3-3z", c(6.5f, 16f, 1.6f)
    )
    val RingHandoff = glyph(
        "RingHandoff", "M5 16v-4.5a5 5 0 0 1 10 0V16l1.2 1.2H3.8z", "M8.5 20a1.5 1.5 0 0 0 3 0",
        "M15 5h5v5", "M20 5l-5 5"
    )
    val PhoneQuestion = glyph(
        "PhoneQuestion", CALL, "M15.5 4.5a2 2 0 1 1 2.5 1.9c-.5.2-.8.6-.8 1.1v.5", "M17.2 10v.1"
    )
    val PhoneShield = glyph("PhoneShield", SHIELD, "M9.5 9.5l5 5", "M14.5 9.5l-5 5")
    val PipTap = glyph(
        "PipTap",
        "M3.5 6.5A1.5 1.5 0 0 1 5 5h14a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5z",
        "M12.5 12h5v4h-5z"
    )
    val Record = glyph("Record", RING, c(12f, 12f, 3.5f))

    // Tools and storage
    val HistoryDoc = glyph(
        "HistoryDoc", "M6 3.5h7l4 4V11", "M11 20.5H6a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1",
        c(16.5f, 16.5f, 4f), "M16.5 14.5v2l1.3 1"
    )
    val Vault = glyph(
        "Vault",
        "M4 5.5A1.5 1.5 0 0 1 5.5 4h13A1.5 1.5 0 0 1 20 5.5v12a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 17.5z",
        c(12f, 11.5f, 3.5f), "M12 8v1.2", "M15.5 11.5h-1.2", "M7 19v1.5", "M17 19v1.5"
    )
    val Sticker = glyph(
        "Sticker",
        "M5 4.5h14a.5.5 0 0 1 .5.5v8.5l-6 6H5a.5.5 0 0 1-.5-.5V5a.5.5 0 0 1 .5-.5z",
        "M13.5 19.5V15a1.5 1.5 0 0 1 1.5-1.5h4.5", c(9.5f, 9.5f, .8f), c(14.5f, 9.5f, .8f)
    )
    val Database = glyph(
        "Database",
        "M5 6c0-1.4 3.1-2.5 7-2.5S19 4.6 19 6s-3.1 2.5-7 2.5S5 7.4 5 6z",
        "M5 6v12c0 1.4 3.1 2.5 7 2.5s7-1.1 7-2.5V6",
        "M5 12c0 1.4 3.1 2.5 7 2.5s7-1.1 7-2.5"
    )
    val DownloadTray = glyph(
        "DownloadTray", "M12 3.5v10", "M8 9.5l4 4l4-4", "M4 14v4.5A1.5 1.5 0 0 0 5.5 20h13a1.5 1.5 0 0 0 1.5-1.5V14"
    )
    val Signal = glyph("Signal", "M5 19v-3", "M9.5 19v-6", "M14 19v-9", "M18.5 19V5")
    val Wifi = glyph(
        "Wifi", "M2.5 9.5a13.5 13.5 0 0 1 19 0", "M5.5 12.8a9 9 0 0 1 13 0", "M8.5 16a4.5 4.5 0 0 1 7 0",
        c(12f, 19f, .9f)
    )
    val Globe = glyph(
        "Globe", RING, "M3.5 12h17", "M12 3.5c2.5 2.5 3.5 5.5 3.5 8.5s-1 6-3.5 8.5",
        "M12 3.5C9.5 6 8.5 9 8.5 12s1 6 3.5 8.5"
    )
    val PhotoStack = glyph(
        "PhotoStack", "M8 3.5h11a1.5 1.5 0 0 1 1.5 1.5v11",
        "M3.5 8A1.5 1.5 0 0 1 5 6.5h10A1.5 1.5 0 0 1 16.5 8v10a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18z",
        "M6 13s1.5-2.5 4-2.5s4 2.5 4 2.5s-1.5 2.5-4 2.5S6 13 6 13z"
    )
    val ImageSlash = glyph(
        "ImageSlash", "M4.5 5.5a1 1 0 0 1 1-1h13a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1z",
        "M4.5 16l4.5-4.5l4 4", SLASH
    )

    // Look and feel
    val Wallpaper = glyph(
        "Wallpaper", "M4 8V5a1 1 0 0 1 1-1h3", "M16 4h3a1 1 0 0 1 1 1v3", "M20 16v3a1 1 0 0 1-1 1h-3",
        "M8 20H5a1 1 0 0 1-1-1v-3", "M7 16l3.5-4l2.5 3l1.5-1.5l2.5 2.5", c(15f, 9f, 1.3f)
    )
    val FontSize = glyph("FontSize", "M3 19L8.5 5L14 19", "M5 14.5h7", "M15 19l3-8l3 8", "M16.2 16h3.6")
    val Typeface = glyph("Typeface", "M5 6V4.5h14V6", "M12 4.5v15", "M9 19.5h6")
    val EnterKey = glyph("EnterKey", "M20 5v7a3 3 0 0 1-3 3H5", "M9 11l-4 4l4 4")
    val ReactionAdd = glyph(
        "ReactionAdd", "M20.5 12A8.5 8.5 0 1 1 13 3.6", "M8.5 14a4 4 0 0 0 7 0", c(9f, 9.8f, .7f),
        c(15f, 9.8f, .7f), "M19 2.5v5", "M16.5 5h5"
    )
    val Language = glyph(
        "Language", "M3.5 5.5h9", "M8 3.5v2", "M5.5 5.5c.5 3.5 2.5 6.5 6 8", "M10.5 5.5c-.5 3-2 5.5-5.5 7.5",
        "M12.5 20.5l4-9.5l4 9.5", "M14 17h5"
    )
    val Columns = glyph(
        "Columns",
        "M4 6a1 1 0 0 1 1-1h2a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z",
        "M10 6a1 1 0 0 1 1-1h2a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1z",
        "M16 6a1 1 0 0 1 1-1h2a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1z"
    )
    val IdCard = glyph(
        "IdCard",
        "M3.5 6.5A1.5 1.5 0 0 1 5 5h14a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5z",
        c(8.5f, 11f, 2f), "M5.8 16a2.8 2.8 0 0 1 5.4 0", "M14 10h3.5", "M14 13.5h3.5"
    )
    val Layout = glyph("Layout", FRAME, "M3.5 9h17", "M9 9v11")
    val Rows = glyph("Rows", "M4 6h16", "M4 10h16", "M4 14h16", "M4 18h16")
    val Peek = glyph(
        "Peek",
        "M5 5.5A1.5 1.5 0 0 1 6.5 4h11A1.5 1.5 0 0 1 19 5.5v7a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 12.5z",
        "M8 8h8", "M8 10.8h5", c(12f, 19f, 2f)
    )
    val Stopwatch = glyph(
        "Stopwatch", c(12f, 13.5f, 7f), "M10 2.5h4", "M12 2.5v4", "M12 13.5V10", "M18 7l1.5-1.5"
    )
    val RefreshWave = glyph(
        "RefreshWave", "M2.5 12c1.5-4 3-4 4.5 0s3 4 4.5 0s3-4 4.5 0s3 4 4.5 0", "M7 19h10"
    )
    val Clock24 = glyph(
        "Clock24", RING, "M12 7.5V12h4", "M12 3.5V5", "M20.5 12H19", "M12 20.5V19", "M3.5 12H5"
    )
    val CameraSlash = glyph(
        "CameraSlash",
        "M4.5 7.5h3L9 5h6l1.5 2.5h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-10a1 1 0 0 1 1-1z",
        c(12f, 13f, 3.2f), SLASH
    )
    val BadgeSlash = glyph(
        "BadgeSlash", "M4.5 7A2.5 2.5 0 0 1 7 4.5h6", "M19.5 11v6a2.5 2.5 0 0 1-2.5 2.5H7A2.5 2.5 0 0 1 4.5 17V7",
        c(18f, 6f, 2.5f), SLASH
    )
    val AddressBook = glyph(
        "AddressBook", BOOK, c(11.5f, 10f, 2.2f), "M8 16a3.5 3.5 0 0 1 7 0", "M18.5 7.5H20", "M18.5 12H20"
    )
    val PhonebookStar = glyph(
        "PhonebookStar", BOOK,
        "M11.5 7.5l1.2 2.4l2.6.4l-1.9 1.8l.5 2.6l-2.4-1.3l-2.4 1.3l.5-2.6l-1.9-1.8l2.6-.4z", "M8 17.5h7"
    )
    val BookRefresh = glyph("BookRefresh", BOOK, "M15 12a3.5 3.5 0 1 1-1-2.5", "M14.5 7v2.5H12")
    val MegaphoneSlash = glyph("MegaphoneSlash", MEGAPHONE, "M16.5 9a4 4 0 0 1 0 6", SLASH)
    val NavBar = glyph(
        "NavBar",
        "M7 2.5h10A1.5 1.5 0 0 1 18.5 4v16a1.5 1.5 0 0 1-1.5 1.5H7A1.5 1.5 0 0 1 5.5 20V4A1.5 1.5 0 0 1 7 2.5z",
        "M5.5 17h13", c(9f, 19.2f, .6f), c(12f, 19.2f, .6f), c(15f, 19.2f, .6f)
    )

    // Notifications
    val BellDot = glyph("BellDot", BELL, "M10 20.5a2 2 0 0 0 4 0", c(18.5f, 5.5f, 2.2f))
    /** Two cards tucked behind one: grouped notifications (#351). */
    val NotifyStack = glyph(
        "NotifyStack",
        "M5.5 9h13a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18.5v-8A1.5 1.5 0 0 1 5.5 9z",
        "M6.5 6h11", "M8.5 3.5h7", "M7.5 13h6", "M7.5 16h9"
    )
    /** Dashed status ring held by two bars: stop statuses moving on (#363). */
    val StatusHold = glyph(
        "StatusHold",
        "M12 3.5a8.5 8.5 0 0 1 8.5 8.5", "M20.5 12a8.5 8.5 0 0 1-4 7.2", "M13.5 20.4a8.5 8.5 0 0 1-6.5-1.6",
        "M5 17a8.5 8.5 0 0 1-1.5-5", "M3.5 12A8.5 8.5 0 0 1 9 4.1", "M10 9v6", "M14 9v6"
    )
    /** Peeled sticker with a tick: ask before sending a sticker (#267). */
    val StickerCheck = glyph(
        "StickerCheck",
        "M5 4.5h14a.5.5 0 0 1 .5.5v7", "M11.5 19.5H5a.5.5 0 0 1-.5-.5V5",
        c(9.5f, 9.5f, .8f), c(14.5f, 9.5f, .8f), "M13.5 18l2.5 2.5l4.5-5"
    )
    /** Ghost with a turn arrow: flip between privacy profiles (#315). */
    val GhostSwap = glyph(
        "GhostSwap",
        "M4 20V11a5 5 0 0 1 10 0v9l-1.7-1.3L10.7 20L9 18.7L7.3 20L5.7 18.7z",
        "M7.5 11.5v.8", "M10.5 11.5v.8", "M16.5 5.5a4.5 4.5 0 0 1 3.5 4.4", "M18.3 11.5L20 9.9l1.5 1.8"
    )
    val BellRinging = glyph(
        "BellRinging", BELL, "M10 20.5a2 2 0 0 0 4 0", "M2.5 8a7 7 0 0 1 2-4", "M21.5 8a7 7 0 0 0-2-4"
    )
    val PreviewBanner = glyph(
        "PreviewBanner",
        "M3.5 5.5A1.5 1.5 0 0 1 5 4h14a1.5 1.5 0 0 1 1.5 1.5v5A1.5 1.5 0 0 1 19 12H5a1.5 1.5 0 0 1-1.5-1.5z",
        "M6.5 8h8", "M5 16h14", "M5 19.5h9"
    )
    val Vibrate = glyph(
        "Vibrate", "M8.5 4.5h7a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-7a1 1 0 0 1-1-1v-13a1 1 0 0 1 1-1z",
        "M4.5 8v8", "M2 10v4", "M19.5 8v8", "M22 10v4"
    )
    val Speaker = glyph(
        "Speaker", "M4 9.5v5h3.5l4.5 4v-13l-4.5 4z", "M15.5 9a4 4 0 0 1 0 6", "M18.5 6.5a7.5 7.5 0 0 1 0 11"
    )
    val BannerOn = glyph(
        "BannerOn", "M3.5 4.5h17v5h-17z", "M6.5 7h7", "M8 15a4 4 0 0 1 7-1.5", "M15.5 11.5v2.2h-2.2",
        "M16 17.5a4 4 0 0 1-7 1.5", "M8.5 21v-2.2h2.2"
    )
    val BannerOff = glyph("BannerOff", "M3.5 4.5h17v5h-17z", "M6.5 7h7", "M5 14h14", "M5 18h9", SLASH)
    val BatteryBolt = glyph(
        "BatteryBolt",
        "M6 6.5h11A1.5 1.5 0 0 1 18.5 8v8a1.5 1.5 0 0 1-1.5 1.5H6A1.5 1.5 0 0 1 4.5 16V8A1.5 1.5 0 0 1 6 6.5z",
        "M21 10v4", "M12.5 8.5l-2.5 4h3l-2.5 3"
    )

    // About and help
    val UpdateArrow = glyph("UpdateArrow", RING, "M12 7.5v8", "M8.5 12.5L12 16l3.5-3.5")
    val Flask = glyph(
        "Flask", "M9.5 3.5h5", "M10.5 3.5V9L5 18.5a1.5 1.5 0 0 0 1.3 2h11.4a1.5 1.5 0 0 0 1.3-2L13.5 9V3.5",
        "M7.5 14.5h9"
    )
    val CloudUp = glyph("CloudUp", CLOUD, "M12 19v-8", "M9.5 13.5L12 11l2.5 2.5")
    val CloudDown = glyph("CloudDown", CLOUD, "M12 11v8", "M9.5 16.5L12 19l2.5-2.5")
    val Bug = glyph(
        "Bug", "M8 10a4 4 0 0 1 8 0v4a4 4 0 0 1-8 0z", "M9.5 6.5L8 4.5", "M14.5 6.5L16 4.5",
        "M8 12H4.5", "M16 12h3.5", "M8 15.5l-3 2", "M16 15.5l3 2", "M8.2 9l-3-1.5", "M15.8 9l3-1.5", "M12 10v8"
    )
    val Bulb = glyph(
        "Bulb", "M9 15.5c-1.8-1.1-3-3.1-3-5.5a6 6 0 0 1 12 0c0 2.4-1.2 4.4-3 5.5V17H9z", "M10 20.5h4"
    )
    val FeedbackStar = glyph(
        "FeedbackStar", CHAT, "M12 7.3l1 2l2.2.3l-1.6 1.5l.4 2.2l-2-1l-2 1l.4-2.2l-1.6-1.5l2.2-.3z"
    )
    val Terminal = glyph("Terminal", FRAME, "M7 9.5l3 2.5l-3 2.5", "M12 15h5")
    val CommunityRing = glyph(
        "CommunityRing", c(12f, 10f, 2.5f), "M8 17.5a4 4 0 0 1 8 0", c(4.5f, 9f, 1.5f), c(19.5f, 9f, 1.5f),
        "M2 17a3 3 0 0 1 4.5-2.4", "M22 17a3 3 0 0 0-4.5-2.4"
    )
    val CodeBranch = glyph(
        "CodeBranch", c(6.5f, 5.5f, 2f), c(6.5f, 18.5f, 2f), c(17.5f, 8f, 2f), "M6.5 7.5v9",
        "M17.5 10c0 4-4 4.5-9.5 6.5"
    )

    val LinkOpen = glyph(
        "LinkOpen", "M9 15l-2 2a3.5 3.5 0 0 1-5-5l3-3a3.5 3.5 0 0 1 5 0",
        "M10.5 13.5l3-3", "M14 9l2-2a3.5 3.5 0 0 1 5 5l-3 3a3.5 3.5 0 0 1-5 0", "M15 20.5h5.5V15", "M20.5 20.5l-4-4"
    )

    // Settings landing: categories
    val CatAll = glyph("CatAll", "M4 4h6.5v6.5H4z", "M13.5 4H20v6.5h-6.5z", "M4 13.5h6.5V20H4z", c(16.75f, 16.75f, 3.25f))
    // Main Settings categories: plain, familiar shapes so each one reads at a glance.
    val CatAccount = glyph("CatAccount", c(12f, 8.5f, 3.5f), "M5 20a7 7 0 0 1 14 0")
    val CatPrivacy = glyph(
        "CatPrivacy", "M7.5 11V8a4.5 4.5 0 0 1 9 0v3",
        "M6.5 11h11a1.5 1.5 0 0 1 1.5 1.5v6a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 18.5v-6A1.5 1.5 0 0 1 6.5 11z",
        "M12 14.5v2"
    )
    val CatCalls = glyph("CatCalls", CALL)
    val CatMedia = glyph(
        "CatMedia",
        "M6 4.5h12A1.5 1.5 0 0 1 19.5 6v12a1.5 1.5 0 0 1-1.5 1.5H6A1.5 1.5 0 0 1 4.5 18V6A1.5 1.5 0 0 1 6 4.5z",
        "M4.5 16l4-4l3.5 3.5l2.5-2.5l5 5", c(15f, 9f, 1.4f)
    )
    val CatAppearance = glyph(
        "CatAppearance",
        "M12 3.5a8.5 8.5 0 1 0 0 17c1.3 0 1.9-.9 1.9-1.8c0-1-.8-1.4-.8-2.3c0-1 .8-1.7 1.9-1.7h1.6a3.9 3.9 0 0 0 3.9-3.9C20.5 7 16.7 3.5 12 3.5z",
        c(7.8f, 11.5f, .9f), c(10f, 7.6f, .9f), c(14.6f, 7.6f, .9f)
    )
    val CatAlerts = glyph("CatAlerts", BELL, "M10 20.5a2 2 0 0 0 4 0")
    val CatUpdates = glyph("CatUpdates", "M12 4v10", "M8 10.5l4 4l4-4", "M5 15.5V18a1.5 1.5 0 0 0 1.5 1.5h11A1.5 1.5 0 0 0 19 18v-2.5")

    // Settings landing: quick rows
    val QuickQr = glyph(
        "QuickQr", "M4 8V5a1 1 0 0 1 1-1h3", "M16 4h3a1 1 0 0 1 1 1v3", "M20 16v3a1 1 0 0 1-1 1h-3",
        "M8 20H5a1 1 0 0 1-1-1v-3", "M8 8h3v3H8z", "M13 13h3v3h-3z", "M13 8h3", "M8 13v3"
    )

    // Chat attach sheet
    val AttachGallery = glyph(
        "AttachGallery", "M6 5.5l10-1.8a1 1 0 0 1 1.2.8l.3 1.5",
        "M4.5 8.5a1 1 0 0 1 1-1h13a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1z",
        "M4.5 17l4-3.5l3.5 3l2.5-2l5 3.5", c(15.5f, 11.5f, 1.3f)
    )
    val AttachCamera = glyph(
        "AttachCamera",
        "M4.5 8H7l1.5-2.5h7L17 8h2.5a1 1 0 0 1 1 1v9.5a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z",
        c(12f, 13.5f, 3.5f), c(12f, 13.5f, 1.2f), "M17.5 11h.8"
    )
    val AttachDocument = glyph(
        "AttachDocument", "M7 3.5h6.5L18 8v11.5a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z",
        "M13.5 3.5V8H18", "M9.5 9v5.5a1.5 1.5 0 0 0 3 0V10"
    )
    val AttachContact = glyph("AttachContact", c(11f, 9f, 3.2f), "M4.5 20a6.5 6.5 0 0 1 13 0", "M18.5 5.5h4", "M20.5 3.5v4")
    val AttachAudio = glyph("AttachAudio", "M9 18V6l10-2v12", c(6.5f, 18f, 2.5f), c(16.5f, 16f, 2.5f))
    val AttachPoll = glyph("AttachPoll", "M6 19.5v-8", "M12 19.5v-14", "M18 19.5v-5", "M3.5 20.5h17")
    val AttachLocation = glyph(
        "AttachLocation", "M12 13.5s-4.5-3.9-4.5-7.5a4.5 4.5 0 0 1 9 0c0 3.6-4.5 7.5-4.5 7.5z", c(12f, 6f, 1.5f),
        "M7 14.5L3.5 16v4.5l5-2l7 2l5-2V14l-3.5 1"
    )
    /** Optional attach-menu shortcut to this chat's privacy controls (#768). */
    val AttachPrivacy = glyph(
        "AttachPrivacy", SHIELD, "M9 10.5h6", "M9 14h6", c(10.5f, 10.5f, .9f), c(13.5f, 14f, .9f)
    )
    val AttachSticker = glyph(
        "AttachSticker", "M12 3.5a8.5 8.5 0 1 0 8.5 8.5", "M12 3.5v5a3.5 3.5 0 0 0 3.5 3.5h5",
        "M8.5 15a4 4 0 0 0 6 .5", c(9f, 10f, .7f)
    )
}
