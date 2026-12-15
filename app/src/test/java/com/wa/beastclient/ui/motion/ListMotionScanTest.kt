package com.wa.beastclient.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Part C2, rule 7: lists animate placement only — no per-item fade-ins while scrolling, ever.
 *
 * Compose's `Modifier.animateItem()` enables default spring fade-in and fade-out unless
 * `fadeInSpec = null` and `fadeOutSpec = null` are passed explicitly. This scan fails CI if any
 * `animateItem(...)` call omits them or passes a non-null fade spec.
 */
class ListMotionScanTest {

    data class Violation(val file: String, val line: Int, val detail: String)

    @Test
    fun allAnimateItemCallsDisablePerItemFades() {
        val root = locateMainJavaDir()
        var totalCalls = 0
        val violations = mutableListOf<Violation>()

        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(root).invariantSeparatorsPath
                val (count, fileViolations) = scanSource(rel, file.readText())
                totalCalls += count
                violations += fileViolations
            }

        assertTrue("Expected at least 3 animateItem calls across the app, saw $totalCalls", totalCalls >= 3)
        assertTrue(
            "Found animateItem() call(s) that allow per-item fades (pass fadeInSpec = null, fadeOutSpec = null):\n" +
                violations.joinToString("\n") { "  ${it.file}:${it.line} -> ${it.detail}" },
            violations.isEmpty()
        )
    }

    @Test
    fun scannerCatchesDefaultAndNonNullFadesAndAllowsPlacementOnly() {
        val sample = """
            val a = Modifier.animateItem()
            val b = Modifier.animateItem(placementSpec = WuppMotion.springLayout())
            val c = Modifier.animateItem(
                fadeInSpec = tween(200),
                placementSpec = null,
                fadeOutSpec = null
            )
            val d = Modifier.animateItem(
                fadeInSpec = null,
                placementSpec = WuppMotion.springLayout(IntOffset.VisibilityThreshold),
                fadeOutSpec = null
            )
        """.trimIndent()

        val (count, violations) = scanSource("Sample.kt", sample)
        assertEquals(4, count)
        assertEquals(3, violations.size)
    }

    @Test
    fun noLayoutSizeAnimationsInsideListFiles() {
        val root = locateMainJavaDir()
        val listFiles = listOf(
            "com/wa/beastclient/ui/screens/HomeScreen.kt",
            "com/wa/beastclient/ui/screens/ChatScreen.kt",
            "com/wa/beastclient/ui/components/VoiceNoteBubble.kt",
            "com/wa/beastclient/ui/components/InlineTimestampMessage.kt"
        )
        val problems = mutableListOf<String>()
        for (rel in listFiles) {
            val file = File(root, rel)
            assertTrue("Expected $rel to exist", file.isFile)
            val lines = file.readLines()
            lines.forEachIndexed { idx, line ->
                val trimmed = line.trimStart()
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("import ")) {
                    return@forEachIndexed
                }
                if (trimmed.contains(".animateContentSize(")) {
                    problems += "$rel:${idx + 1} animates layout size with animateContentSize()"
                }
                if (rel.endsWith("InlineTimestampMessage.kt") &&
                    (trimmed.contains("expandHorizontally(") || trimmed.contains("shrinkHorizontally("))
                ) {
                    problems += "$rel:${idx + 1} animates layout width inside a message bubble"
                }
            }
        }
        assertTrue(
            "Found layout-size animations inside list files (Part C2, rule 8):\n" +
                problems.joinToString("\n") { "  $it" },
            problems.isEmpty()
        )
    }

    companion object {
        private val ANIMATE_ITEM = Regex("""\.animateItem\s*\(""")
        private val FADE_IN_NULL = Regex("""\bfadeInSpec\s*=\s*null\b""")
        private val FADE_OUT_NULL = Regex("""\bfadeOutSpec\s*=\s*null\b""")

        fun scanSource(fileName: String, source: String): Pair<Int, List<Violation>> {
            val violations = mutableListOf<Violation>()
            var count = 0
            for (match in ANIMATE_ITEM.findAll(source)) {
                val lineStart = source.lastIndexOf('\n', match.range.first).let { if (it < 0) 0 else it + 1 }
                val linePrefix = source.substring(lineStart, match.range.first).trimStart()
                if (linePrefix.startsWith("//") || linePrefix.startsWith("*") || linePrefix.startsWith("/*")) {
                    continue
                }
                count++
                val args = argumentsAt(source, match.range.last)
                val hasFadeInNull = FADE_IN_NULL.containsMatchIn(args)
                val hasFadeOutNull = FADE_OUT_NULL.containsMatchIn(args)
                if (!hasFadeInNull || !hasFadeOutNull) {
                    val line = source.substring(0, match.range.first).count { it == '\n' } + 1
                    violations += Violation(
                        file = fileName,
                        line = line,
                        detail = args.replace(Regex("""\s+"""), " ").trim().ifEmpty { "<empty args>" }
                    )
                }
            }
            return count to violations
        }

        private fun argumentsAt(text: String, openIndex: Int): String {
            var depth = 0
            val end = minOf(text.length, openIndex + 600)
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
