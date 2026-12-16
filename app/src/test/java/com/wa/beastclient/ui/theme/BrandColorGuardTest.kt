package com.wa.beastclient.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Part B rule: Wupp looks and feels familiar, but uses its own colors. This fails if one of the
 * official app's well-known palette values shows up anywhere in the app's code or resources,
 * as `0xFF......`, `0x66......` or `#......`. Pick a Wupp token instead (`WaColors`, `WuppFixedColors`).
 * The few exceptions the owner picked on purpose are listed in [ALLOWED].
 */
class BrandColorGuardTest {

    @Test
    fun noOfficialAppPaletteColors() {
        val main = locateMainDir()
        val hits = mutableListOf<String>()
        main.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val path = file.relativeTo(main).invariantSeparatorsPath
                file.readLines().forEachIndexed { i, line ->
                    PATTERN.findAll(line).forEach { m ->
                        val allowed = ALLOWED[path].orEmpty()
                        if (allowed.none { m.value.endsWith(it, ignoreCase = true) }) {
                            hits += "$path:${i + 1}  ${m.value}"
                        }
                    }
                }
            }
        assertTrue(
            "These are the official app's own palette values. Use a Wupp color instead:\n" + hits.joinToString("\n"),
            hits.isEmpty()
        )
    }

    @Test
    fun guardMatchesEveryAlphaAndCase() {
        assertTrue(PATTERN.containsMatchIn("Color(0xFF0B141A)"))
        assertTrue(PATTERN.containsMatchIn("Color(0x660b141a)"))
        assertTrue(PATTERN.containsMatchIn("android:fillColor=\"#00A884\""))
        assertTrue(!PATTERN.containsMatchIn("Color(0xFF0C1317)"))
        assertTrue("a longer number isn't a match", !PATTERN.containsMatchIn("0x10B141A0"))
    }

    companion object {
        /** Well-known colors of the official app's brand and UI, in both modes. */
        private val OFFICIAL_PALETTE = listOf(
            "25D366", "128C7E", "075E54", "34B7F1", "DCF8C6", "ECE5DD", // brand
            "00A884", "008069", "53BDEB", "D9FDD3", "EFEAE2", "F0F2F5", // light UI
            "0B141A", "111B21", "202C33", "005C4B", "8696A0", "667781", // dark UI
            "54656F", "E9EDEF"
        )

        /**
         * Exceptions the owner chose on purpose. The Dark theme copies WhatsApp's dark-mode colors
         * exactly (Dec 16, 2026), so its selected-chip label is allowed in the theme file only.
         */
        private val ALLOWED: Map<String, Set<String>> = mapOf(
            "java/com/wa/beastclient/ui/theme/WuppTheme.kt" to setOf("D9FDD3")
        )

        private val PATTERN = Regex(
            "(?:0x|#)(?:[0-9A-Fa-f]{2})?(?:" + OFFICIAL_PALETTE.joinToString("|") + ")(?![0-9A-Fa-f])",
            RegexOption.IGNORE_CASE
        )

        private fun locateMainDir(): File =
            listOf(File("src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
                ?: error("Could not locate src/main from working dir ${File(".").absolutePath}")
    }
}
