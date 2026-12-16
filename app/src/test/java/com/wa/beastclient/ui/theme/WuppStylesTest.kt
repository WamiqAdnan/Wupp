package com.wa.beastclient.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Translate
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.components.ReceiptLevel
import com.wa.beastclient.ui.components.groupCallLogs
import com.wa.beastclient.ui.components.parseCallLog
import com.wa.beastclient.ui.components.receiptLevelOf
import com.wa.beastclient.ui.icons.WuppIconPack
import com.wa.beastclient.ui.icons.WuppGlyphs
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppStylesTest {

    @Test
    fun removedThemesMoveToTheirClosestMatch() {
        assertEquals(WuppThemeMode.PAPER_INK, WuppThemeMode.fromStorageKey("matcha", legacyDarkFallback = false))
        assertEquals(WuppThemeMode.GLACIER, WuppThemeMode.fromStorageKey("deep_sea", legacyDarkFallback = true))
        assertEquals(WuppThemeMode.GLACIER, WuppThemeMode.fromStorageKey("glacier", legacyDarkFallback = false))
        assertEquals(WuppThemeMode.AMOLED, WuppThemeMode.fromStorageKey("dark", legacyDarkFallback = false))
        assertEquals(WuppThemeMode.GLACIER, WuppThemeMode.fromStorageKey("aurora", legacyDarkFallback = false))
        assertEquals(WuppThemeMode.SAKURA, WuppThemeMode.fromStorageKey("lavender", legacyDarkFallback = false))
        assertEquals(WuppThemeMode.LIGHT, WuppThemeMode.fromStorageKey("ios", legacyDarkFallback = true))
        assertEquals(9, WuppThemeMode.entries.size)
    }

    @Test
    fun unknownStyleKeysFallBackToDefaults() {
        assertEquals(WuppTickStyle.AUTO, WuppTickStyle.fromStorageKey("nope"))
        assertEquals(WuppBubbleStyle.AUTO, WuppBubbleStyle.fromStorageKey(null))
        assertEquals(WuppIconPack.AUTO, WuppIconPack.fromStorageKey(""))
        assertEquals(WuppTickStyle.DIAMONDS, WuppTickStyle.fromStorageKey("DIAMONDS"))
    }

    @Test
    fun iconPacksSwapKnownIconsAndKeepNamesStable() {
        assertSame(Icons.Rounded.Call, WuppIconPack.CLASSIC.resolve(Icons.Rounded.Call))
        assertEquals("Thread.Call", WuppIconPack.THREAD.resolve(Icons.Rounded.Call).name)
        assertEquals("Pixel.Call", WuppIconPack.PIXEL.resolve(Icons.Rounded.Call).name)
        assertEquals("Outlined.Call", WuppIconPack.OUTLINE.resolve(Icons.Rounded.Call).name)
        assertEquals("Sharp.Call", WuppIconPack.SHARP.resolve(Icons.Rounded.Call).name)
        assertEquals("TwoTone.Call", WuppIconPack.DUOTONE.resolve(Icons.Rounded.Call).name)
    }

    @Test
    fun customPacksFallBackToMaterialWhenNoDrawingExists() {
        assertEquals("Outlined.Translate", WuppIconPack.THREAD.resolve(Icons.Rounded.Translate).name)
        assertEquals("Sharp.Translate", WuppIconPack.PIXEL.resolve(Icons.Rounded.Translate).name)
    }

    @Test
    fun directionalIconsStayMirroredInCustomPacks() {
        assertTrue(WuppIconPack.THREAD.resolve(Icons.AutoMirrored.Rounded.ArrowBack).autoMirror)
        assertTrue(WuppIconPack.PIXEL.resolve(Icons.AutoMirrored.Rounded.ArrowBack).autoMirror)
    }

    @Test
    fun everyHandDrawnIconBuildsWithoutCrashing() {
        // Path strings are parsed lazily at runtime, so build every one here.
        for (owner in listOf<Any>(com.wa.beastclient.ui.icons.ThreadIcons, com.wa.beastclient.ui.icons.PixelIcons)) {
            val lazies = owner.javaClass.declaredFields
                .filter { Lazy::class.java.isAssignableFrom(it.type) }
                .onEach { it.isAccessible = true }
                .map { it.get(owner) as Lazy<*> }
            assertTrue(lazies.size > 40)
            lazies.forEach { assertTrue((it.value as androidx.compose.ui.graphics.vector.ImageVector).root.size > 0) }
        }
    }

    @Test
    fun everySettingsGlyphIsUniqueAndBuildsInEveryPack() {
        val names = WuppGlyphs.names
        assertTrue(names.size >= 77)
        for (pack in WuppIconPack.entries) {
            for (name in names) {
                val icon = pack.resolve(androidx.compose.ui.graphics.vector.ImageVector.Builder(
                    name = "Glyph.$name", defaultWidth = 24.dp, defaultHeight = 24.dp,
                    viewportWidth = 24f, viewportHeight = 24f
                ).build())
                assertEquals("Glyph.$name", icon.name)
                assertTrue(icon.root.size > 0)
            }
        }
    }

    @Test
    fun everyThemeBringsItsOwnLook() {
        val looks = WuppThemeMode.entries.map { it.look() }
        assertTrue(looks.none { it.iconPack == WuppIconPack.AUTO || it.tickStyle == WuppTickStyle.AUTO || it.bubbleStyle == WuppBubbleStyle.AUTO })
        assertEquals(WuppThemeMode.entries.size, looks.toSet().size)
        val picked = resolveThemeLook(WuppThemeMode.SYNTHWAVE, WuppIconPack.OUTLINE, WuppTickStyle.AUTO, WuppBubbleStyle.AUTO)
        assertEquals(WuppIconPack.OUTLINE, picked.iconPack)
        assertEquals(WuppTickStyle.BARS, picked.tickStyle)
    }

    @Test
    fun receiptLevelsMapEveryStatus() {
        assertEquals(ReceiptLevel.READ, receiptLevelOf("played"))
        assertEquals(ReceiptLevel.DELIVERED, receiptLevelOf("DELIVERED"))
        assertEquals(ReceiptLevel.SENT, receiptLevelOf("LOCAL_SENT"))
        assertEquals(ReceiptLevel.PENDING, receiptLevelOf(""))
    }

    private fun call(id: String, jid: String, body: String, at: Long, fromMe: Boolean = false) = MessageEntity(
        id = id,
        chatJid = jid,
        senderJid = jid,
        isFromMe = fromMe,
        timestamp = at,
        body = body,
        msgType = "CALL"
    )

    @Test
    fun missedCallsCountOnlyWhenIncoming() {
        val incoming = parseCallLog(call("1", "a@s.whatsapp.net", "Missed voice call|No answer", 1_000L))
        val outgoing = parseCallLog(call("2", "a@s.whatsapp.net", "Voice call|No answer", 1_000L, fromMe = true))
        assertTrue(incoming.isMissed)
        assertFalse(outgoing.isMissed)
        assertTrue(parseCallLog(call("3", "a@s.whatsapp.net", "Video call|2 min", 1_000L)).isVideo)
    }

    @Test
    fun backToBackCallsWithOnePersonMerge() {
        val day = 1_750_000_000_000L
        val logs = listOf(
            call("1", "a@s.whatsapp.net", "Missed voice call|No answer", day + 3_000),
            call("2", "a@s.whatsapp.net", "Missed voice call|No answer", day + 2_000),
            call("3", "b@s.whatsapp.net", "Voice call|1 min", day + 1_000),
            call("4", "a@s.whatsapp.net", "Missed voice call|No answer", day)
        )
        val groups = groupCallLogs(logs)
        assertEquals(listOf(2, 1, 1), groups.map { it.count })
        assertEquals("1", groups.first().head.id)
        assertNotEquals(groups[0].head.chatJid, groups[1].head.chatJid)
    }

    @Test
    fun callsOnDifferentDaysStaySeparate() {
        val day = 1_750_000_000_000L
        val logs = listOf(
            call("1", "a@s.whatsapp.net", "Voice call|1 min", day + 2 * 86_400_000L),
            call("2", "a@s.whatsapp.net", "Voice call|1 min", day)
        )
        assertEquals(2, groupCallLogs(logs).size)
    }
}
