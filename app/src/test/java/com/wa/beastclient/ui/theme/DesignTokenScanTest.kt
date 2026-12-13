package com.wa.beastclient.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Part B: colors, text sizes and corner sizes come from the theme, not from numbers typed into screens.
 *
 * Counts, per file:
 * - raw `Color(0x...)` values outside `ui/theme` (use [LocalWaColors] or [WuppFixedColors]),
 * - `fontSize = 13.sp` style sizes (use [WuppTextSize]),
 * - `RoundedCornerShape(...)` calls with a non-zero `N.dp` (use [WuppRadius]).
 *
 * Files written before the tokens are listed in the baselines below. The lists only shrink: a file
 * may not gain raw values, a new file may not have any, and when a file is moved to tokens its number
 * here has to come down with it. Data palettes (pen colors, accent presets) may stay raw.
 */
class DesignTokenScanTest {

    @Test
    fun colorsComeFromTheTheme() =
        assertBaseline("raw color(s)", "Use LocalWaColors or WuppFixedColors instead.", COLOR_BASELINE) { countRawColors(it) }

    @Test
    fun fontSizesComeFromWuppTextSize() =
        assertBaseline("raw font size(s)", "Use WuppTextSize instead.", FONT_BASELINE) { countRawFontSizes(it) }

    @Test
    fun cornerSizesComeFromWuppRadius() =
        assertBaseline("raw corner size(s)", "Use WuppRadius instead.", RADIUS_BASELINE) { countRawRadii(it) }

    @Test
    fun theScanSeesRawValuesButNotTokens() {
        assertTrue(countRawColors("val a = Color(0xFF2BC46D)") == 1)
        assertTrue(countRawColors("if (dark) Color(0xff0c1317) else Color(0x80000000).copy(alpha = 0.5f)") == 2)
        assertTrue(countRawColors("color = WuppFixedColors.Accent") == 0)
        assertTrue(countRawColors("Color.White.copy(alpha = 0.2f)") == 0)

        assertTrue(countRawFontSizes("fontSize = 13.sp,") == 1)
        assertTrue(countRawFontSizes("fontSize = if (big) 15.5.sp else WuppTextSize.Body,") == 1)
        assertTrue(countRawFontSizes("fontSize = WuppTextSize.Caption,") == 0)
        assertTrue(countRawFontSizes("letterSpacing = 0.2.sp") == 0)

        assertTrue(countRawRadii("RoundedCornerShape(12.dp)") == 1)
        assertTrue(countRawRadii("RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)") == 1)
        assertTrue(countRawRadii("RoundedCornerShape(topStart = WuppRadius.Sheet, bottomEnd = 0.dp)") == 0)
        assertTrue(countRawRadii("RoundedCornerShape(50)") == 0)
        assertTrue(countRawRadii("RoundedCornerShape(WuppRadius.Large)") == 0)

        assertTrue("comment lines are skipped", countRawColors("// was Color(0xFF2BC46D)\n * Color(0xFF000000)") == 0)
    }

    private fun assertBaseline(what: String, fix: String, baseline: Map<String, Int>, count: (String) -> Int) {
        val root = locateMainJavaDir()
        val actual = scan(root, count)
        val problems = mutableListOf<String>()

        for ((file, n) in actual.toSortedMap()) {
            val allowed = baseline[file]
            when {
                allowed == null -> problems += "$file has $n $what. $fix"
                n > allowed -> problems += "$file went from $allowed to $n $what. $fix"
                n < allowed -> problems += "$file is down to $n $what (was $allowed). Lower it in the baseline."
            }
        }
        for (file in baseline.keys - actual.keys) {
            problems += "$file has no $what left. Remove it from the baseline."
        }

        assertTrue(problems.joinToString(separator = "\n", prefix = "\n"), problems.isEmpty())
    }

    companion object {
        /** Raw `Color(0x...)` values per file when the scan was added (Dec 13, 2026). Only goes down. */
        val COLOR_BASELINE: Map<String, Int> = mapOf(
            "com/wa/beastclient/domain/appearance/HomeAppearanceManager.kt" to 10,
            "com/wa/beastclient/ui/calling/ActiveCallFloatingBar.kt" to 3,
            "com/wa/beastclient/ui/calling/CallActivity.kt" to 50,
            "com/wa/beastclient/ui/calling/LockScreenIncomingCall.kt" to 5,
            "com/wa/beastclient/ui/camera/InAppCamera.kt" to 7,
            "com/wa/beastclient/ui/components/CallLogKit.kt" to 1,
            "com/wa/beastclient/ui/components/ChatContextSelectionMenu.kt" to 5,
            "com/wa/beastclient/ui/components/ChatEmojiPickerDock.kt" to 22,
            "com/wa/beastclient/ui/components/ContactQrCodeSheet.kt" to 5,
            "com/wa/beastclient/ui/components/DiagnosticsLogsDialog.kt" to 1,
            "com/wa/beastclient/ui/components/DocumentMessageCard.kt" to 7,
            "com/wa/beastclient/ui/components/DoodleBackground.kt" to 12,
            "com/wa/beastclient/ui/components/ExpressiveKit.kt" to 2,
            "com/wa/beastclient/ui/components/FullScreenMediaViewer.kt" to 13,
            "com/wa/beastclient/ui/components/FullScreenStatusViewer.kt" to 10,
            "com/wa/beastclient/ui/components/GlassChrome.kt" to 6,
            "com/wa/beastclient/ui/components/HomeAppearanceSheet.kt" to 4,
            "com/wa/beastclient/ui/components/InlineTimestampMessage.kt" to 1,
            "com/wa/beastclient/ui/components/LocationMessageHelper.kt" to 15,
            "com/wa/beastclient/ui/components/MediaVaultSheet.kt" to 1,
            "com/wa/beastclient/ui/components/OutboundMediaPreviewDialog.kt" to 9,
            "com/wa/beastclient/ui/components/PhotoEditor.kt" to 10,
            "com/wa/beastclient/ui/components/ProfilePhotoLightbox.kt" to 5,
            "com/wa/beastclient/ui/components/QuickContactDialog.kt" to 2,
            "com/wa/beastclient/ui/components/ScheduledMessagesSheet.kt" to 8,
            "com/wa/beastclient/ui/components/StickerStudioDialog.kt" to 2,
            "com/wa/beastclient/ui/components/ThemePickerComponents.kt" to 2,
            "com/wa/beastclient/ui/components/WhatsAppSettingsDialogs.kt" to 4,
            "com/wa/beastclient/ui/screens/ChatScreen.kt" to 83,
            "com/wa/beastclient/ui/screens/HomeScreen.kt" to 36,
            "com/wa/beastclient/ui/screens/LinkDeviceScreen.kt" to 9
        )

        /** Raw `fontSize = N.sp` per file when the scan was added. Only goes down. */
        val FONT_BASELINE: Map<String, Int> = mapOf(
            "com/wa/beastclient/ui/calling/LockScreenIncomingCall.kt" to 1,
            "com/wa/beastclient/ui/camera/InAppCamera.kt" to 9,
            "com/wa/beastclient/ui/components/EmojiStyleDialog.kt" to 1,
            "com/wa/beastclient/ui/components/NavBarEditor.kt" to 2,
            "com/wa/beastclient/ui/components/OutboundMediaPreviewDialog.kt" to 1,
            "com/wa/beastclient/ui/components/PerChatQuickControlsSheet.kt" to 2,
            "com/wa/beastclient/ui/components/PhotoEditor.kt" to 1,
            "com/wa/beastclient/ui/components/QuickContactDialog.kt" to 1,
            "com/wa/beastclient/ui/components/SettingsBackupDialog.kt" to 14,
            "com/wa/beastclient/ui/components/StatusComposerSheet.kt" to 1,
            "com/wa/beastclient/ui/components/StatusViewersUi.kt" to 5,
            "com/wa/beastclient/ui/components/VoiceTranscriptSetupDialog.kt" to 6,
            "com/wa/beastclient/ui/screens/ChatScreen.kt" to 1,
            "com/wa/beastclient/ui/screens/HomeScreen.kt" to 2
        )

        /** `RoundedCornerShape` calls with a raw non-zero `N.dp` per file when the scan was added. Only goes down. */
        val RADIUS_BASELINE: Map<String, Int> = mapOf(
            "com/wa/beastclient/ui/calling/CallActivity.kt" to 10,
            "com/wa/beastclient/ui/calling/LockScreenIncomingCall.kt" to 1,
            "com/wa/beastclient/ui/camera/InAppCamera.kt" to 7,
            "com/wa/beastclient/ui/components/ChatPeekPopup.kt" to 2,
            "com/wa/beastclient/ui/components/ExperimentalFeatureGate.kt" to 1,
            "com/wa/beastclient/ui/components/FullScreenStatusViewer.kt" to 1,
            "com/wa/beastclient/ui/components/GitHubDialogs.kt" to 3,
            "com/wa/beastclient/ui/components/NavBarEditor.kt" to 2,
            "com/wa/beastclient/ui/components/PhotoCropEditor.kt" to 1,
            "com/wa/beastclient/ui/components/PhotoEditor.kt" to 1,
            "com/wa/beastclient/ui/components/PollMessageCard.kt" to 3,
            "com/wa/beastclient/ui/components/QuickScheduleSheet.kt" to 1,
            "com/wa/beastclient/ui/components/SettingsBackupDialog.kt" to 9,
            "com/wa/beastclient/ui/components/StatusViewersUi.kt" to 1,
            "com/wa/beastclient/ui/components/TailBubbleShape.kt" to 2,
            "com/wa/beastclient/ui/components/ThemePickerComponents.kt" to 3,
            "com/wa/beastclient/ui/components/WhatsAppSettingsDialogs.kt" to 1,
            "com/wa/beastclient/ui/screens/ChatScreen.kt" to 4,
            "com/wa/beastclient/ui/screens/HomeScreen.kt" to 6
        )

        /** Theme files define the palette and scales, so they are not scanned. */
        private const val THEME_DIR = "com/wa/beastclient/ui/theme/"
        private const val MAX_ARGS_CHARS = 600

        private val COLOR = Regex("""\bColor\(\s*0x[0-9A-Fa-f]{6,8}L?\s*\)""")
        private val FONT = Regex("""\bfontSize\s*=\s*([^,\n]*)""")
        private val SP = Regex("""(?<![\w.])\d+(\.\d+)?\.sp\b""")
        private val SHAPE = Regex("""\bRoundedCornerShape\s*\(""")
        private val DP = Regex("""(?<![\w.])(\d+(?:\.\d+)?)\.dp\b""")

        fun scan(root: File, count: (String) -> Int): Map<String, Int> =
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .mapNotNull { file ->
                    val rel = file.relativeTo(root).invariantSeparatorsPath
                    if (rel.startsWith(THEME_DIR)) return@mapNotNull null
                    val n = count(file.readText())
                    if (n > 0) rel to n else null
                }
                .toMap()

        fun countRawColors(source: String): Int = COLOR.findAll(code(source)).count()

        fun countRawFontSizes(source: String): Int =
            FONT.findAll(code(source)).count { SP.containsMatchIn(it.groupValues[1]) }

        fun countRawRadii(source: String): Int {
            val text = code(source)
            return SHAPE.findAll(text).count { match ->
                DP.findAll(argumentsAt(text, match.range.last)).any { it.groupValues[1].toDouble() != 0.0 }
            }
        }

        /** The source without comment lines. */
        private fun code(source: String): String =
            source.split("\n").filterNot { line ->
                val s = line.trimStart()
                s.startsWith("//") || s.startsWith("/*") || s.startsWith("*")
            }.joinToString("\n")

        /** The text between the `(` at [openIndex] and its matching `)`. */
        private fun argumentsAt(text: String, openIndex: Int): String {
            var depth = 0
            val end = minOf(text.length, openIndex + MAX_ARGS_CHARS)
            for (i in openIndex until end) {
                when (text[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return text.substring(openIndex + 1, i)
                    }
                }
            }
            return text.substring(openIndex + 1, end)
        }

        private fun locateMainJavaDir(): File =
            listOf(File("src/main/java"), File("app/src/main/java")).firstOrNull { it.isDirectory }
                ?: error("Could not locate src/main/java from working dir ${File(".").absolutePath}")
    }
}
