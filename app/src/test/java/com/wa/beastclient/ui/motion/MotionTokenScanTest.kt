package com.wa.beastclient.ui.motion

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Part C1.3: animation timing comes from [WuppMotion], not from numbers typed into screens.
 *
 * Counts, per file, the `tween(...)`, `spring(...)`, `CubicBezierEasing(...)` and `WuppMotion.x(...)`
 * calls that have a number literal in their arguments (`tween(180)`, `spring(stiffness = 500f)`,
 * `tween(if (closing) 70 else 180)`). Named constants such as `Spring.StiffnessMedium` don't count.
 *
 * Files written before the tokens existed are listed in [BASELINE]. The list only shrinks: a file
 * may not gain raw timings, a new file may not have any, and when a file is moved to tokens
 * (C1.2, one PR per file) its number here has to come down with it.
 */
class MotionTokenScanTest {

    @Test
    fun animationTimingComesFromWuppMotion() {
        val root = locateMainJavaDir()
        val actual = scan(root)
        val problems = mutableListOf<String>()

        for ((file, count) in actual.toSortedMap()) {
            val allowed = BASELINE[file]
            when {
                allowed == null ->
                    problems += "$file has $count raw timing number(s). Use a WuppMotion token instead."
                count > allowed ->
                    problems += "$file went from $allowed to $count raw timing numbers. Use a WuppMotion token instead."
                count < allowed ->
                    problems += "$file is down to $count raw timing numbers (was $allowed). Lower it in BASELINE."
            }
        }
        for (file in BASELINE.keys - actual.keys) {
            problems += "$file has no raw timing numbers left. Remove it from BASELINE."
        }

        assertTrue(problems.joinToString(separator = "\n", prefix = "\n"), problems.isEmpty())
    }

    @Test
    fun theScanSeesRawNumbersButNotTokens() {
        fun count(src: String) = countRawTimings(src)
        assertTrue(count("val a = tween<Float>(180)") == 1)
        assertTrue(count("animationSpec = tween(durationMillis = 360)") == 1)
        assertTrue(count("tween(if (closing) 70 else 180)") == 1)
        assertTrue(count("spring(dampingRatio = 0.72f, stiffness = 500f)") == 1)
        assertTrue(count("spring<Float>(\n  dampingRatio = 0.8f,\n  stiffness = Spring.StiffnessMedium\n)") == 1)
        assertTrue(count("WuppMotion.enter(180)") == 1)
        assertTrue(count("tween(WuppMotion.MEDIUM_MS, easing = WuppMotion.StandardEasing)") == 0)
        assertTrue(count("spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)") == 0)
        assertTrue(count("WuppMotion.springGesture()") == 0)
        assertTrue(count("tween(ROW_2_FADE_MS)") == 0)
        assertTrue("comment lines are skipped", count("// was tween(180)\n * tween(220)") == 0)
    }

    companion object {
        /** Raw timing numbers per file when the tokens were added (Dec 13, 2026). Only goes down. */
        val BASELINE: Map<String, Int> = mapOf(
            "com/wa/beastclient/ui/calling/CallActivity.kt" to 7,
            "com/wa/beastclient/ui/calling/LockScreenIncomingCall.kt" to 2,
            "com/wa/beastclient/ui/camera/InAppCamera.kt" to 7,
            "com/wa/beastclient/ui/components/ExpressiveKit.kt" to 2,
            "com/wa/beastclient/ui/components/FullScreenMediaViewer.kt" to 1,
            "com/wa/beastclient/ui/components/GlassChrome.kt" to 10,
            "com/wa/beastclient/ui/components/HomeAppearanceSheet.kt" to 1,
            "com/wa/beastclient/ui/components/OutboundMediaPreviewDialog.kt" to 3,
            "com/wa/beastclient/ui/components/QuickContactDialog.kt" to 1,
            "com/wa/beastclient/ui/components/StatusCardVideo.kt" to 1,
            "com/wa/beastclient/ui/components/StatusComposerSheet.kt" to 1,
            "com/wa/beastclient/ui/components/TypingDots.kt" to 1,
            "com/wa/beastclient/ui/screens/ChatScreen.kt" to 16,
            "com/wa/beastclient/ui/screens/HomeScreen.kt" to 13
        )

        private const val TOKENS_FILE = "com/wa/beastclient/ui/motion/WuppMotion.kt"
        private const val MAX_ARGS_CHARS = 600

        private val CALL = Regex("""\b(tween|spring|CubicBezierEasing|WuppMotion\.\w+)\s*(<[^<>()]*>)?\s*\(""")
        private val NUMBER = Regex("""(?<![\w.])\d+(\.\d+)?[fFL]?\b""")

        fun scan(root: File): Map<String, Int> =
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .mapNotNull { file ->
                    val rel = file.relativeTo(root).invariantSeparatorsPath
                    if (rel == TOKENS_FILE) return@mapNotNull null
                    val count = countRawTimings(file.readText())
                    if (count > 0) rel to count else null
                }
                .toMap()

        fun countRawTimings(source: String): Int {
            val text = source.split("\n").filterNot { line ->
                val s = line.trimStart()
                s.startsWith("//") || s.startsWith("/*") || s.startsWith("*")
            }.joinToString("\n")
            return CALL.findAll(text).count { match ->
                NUMBER.containsMatchIn(argumentsAt(text, match.range.last))
            }
        }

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
            return text.substring(openIndex + 1, minOf(text.length, openIndex + MAX_ARGS_CHARS))
        }

        private fun locateMainJavaDir(): File =
            listOf(File("src/main/java"), File("app/src/main/java")).firstOrNull { it.isDirectory }
                ?: error("Could not locate src/main/java from working dir ${File(".").absolutePath}")
    }
}
