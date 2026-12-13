package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Lint-style guard for Part A3.3: every Room `@Query` that reads rows `FROM messages` must either
 * include a `LIMIT` clause or return a `PagingSource` so no query can ever load an unbounded
 * message table into RAM / Android's 2 MB `CursorWindow`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MessageQueryBoundsLintTest {

    data class QueryViolation(
        val file: String,
        val line: Int,
        val functionName: String,
        val returnType: String,
        val sqlPreview: String
    )

    data class ScanResult(
        val checkedMessageSelects: Int,
        val violations: List<QueryViolation>
    )

    @Test
    fun everySelectFromMessagesQueryInAllDaosHasLimitOrPaging() {
        val mainJavaDir = locateMainJavaDir()
        val daoFiles = mainJavaDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("@Dao") }
            .toList()

        assertTrue("Expected at least one @Dao file under ${mainJavaDir.absolutePath}", daoFiles.isNotEmpty())

        var totalChecked = 0
        val allViolations = mutableListOf<QueryViolation>()
        for (file in daoFiles) {
            val result = scanDaoSource(file.name, file.readText())
            totalChecked += result.checkedMessageSelects
            allViolations += result.violations
        }

        assertTrue(
            "Expected to scan at least 25 SELECT ... FROM messages queries, only saw $totalChecked",
            totalChecked >= 25
        )
        assertTrue(
            "Found unbounded SELECT ... FROM messages @Query without LIMIT or PagingSource:\n" +
                allViolations.joinToString("\n") {
                    "  ${it.file}:${it.line} ${it.functionName}(): ${it.returnType} -> ${it.sqlPreview}"
                },
            allViolations.isEmpty()
        )
    }

    @Test
    fun scannerCatchesUnboundedMessagesQueryAndAllowsBoundedAndPagedQueries() {
        val sample = """
            @Dao
            interface SampleDao {
                @Query("SELECT * FROM messages WHERE chat_jid = :chatJid")
                suspend fun badUnbounded(chatJid: String): List<MessageEntity>

                @Query(
                    "SELECT id FROM messages " +
                        "WHERE is_from_me = 0"
                )
                suspend fun badConcatenated(): List<String>

                @Query("SELECT * FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp DESC, id DESC LIMIT :limit")
                suspend fun goodLimited(chatJid: String, limit: Int = 200): List<MessageEntity>

                @Query("SELECT * FROM messages WHERE chat_jid = :chatJid ORDER BY timestamp DESC, id DESC")
                fun goodPaged(chatJid: String): PagingSource<Int, MessageEntity>

                @Query("SELECT COUNT(*) FROM messages WHERE chat_jid = :chatJid")
                suspend fun goodCount(chatJid: String): Int

                @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE chat_jid = :chatJid)")
                suspend fun goodExists(chatJid: String): Boolean

                @Query("DELETE FROM messages WHERE chat_jid = :chatJid")
                suspend fun goodDelete(chatJid: String)
            }
        """.trimIndent()

        val result = scanDaoSource("SampleDao.kt", sample)
        assertEquals(listOf("badUnbounded", "badConcatenated"), result.violations.map { it.functionName })
    }

    @Test
    fun pagedGetMessageMediaRefsReadsAcrossMultiplePagesWithoutLoss() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            WaUiDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.waDao()
            val chatJid = "15550009999@s.whatsapp.net"
            dao.upsertChat(ChatEntity(jid = chatJid, name = "Media Chat"))

            val total = 1_120 // spans 3 pages of 500 rows (500 + 500 + 120)
            val rows = (1..total).map { i ->
                MessageEntity(
                    id = "MEDIA_${i.toString().padStart(4, '0')}",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = 1_700_000_000_000L + i,
                    msgType = "IMAGE",
                    localMediaPath = "/data/user/0/com.wa.beastclient/files/media/img_$i.jpg"
                )
            }
            dao.insertMessagesIgnore(rows)

            // Verify individual page stays bounded.
            assertEquals(500, dao.getMessageMediaRefsPage(limit = 500, offset = 0).size)
            assertEquals(500, dao.getMessageMediaRefsPage(limit = 500, offset = 500).size)
            assertEquals(120, dao.getMessageMediaRefsPage(limit = 500, offset = 1000).size)

            // Verify paging helper collects every row without loss.
            val all = dao.getMessageMediaRefs()
            assertEquals(total, all.size)
            assertEquals("MEDIA_0001", all.first().id)
            assertEquals("MEDIA_1120", all.last().id)
        } finally {
            db.close()
        }
    }

    private fun locateMainJavaDir(): File {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate src/main/java from working dir ${File(".").absolutePath}")
    }

    private fun scanDaoSource(fileName: String, source: String): ScanResult {
        val violations = mutableListOf<QueryViolation>()
        var checkedSelects = 0
        val marker = "@Query("
        var searchFrom = 0

        while (true) {
            val start = source.indexOf(marker, searchFrom)
            if (start < 0) break

            // Walk balanced parentheses for @Query(...), respecting string literals.
            var i = start + marker.length
            var depth = 1
            var inTriple = false
            var inDouble = false
            while (i < source.length && depth > 0) {
                when {
                    inTriple -> {
                        if (source.startsWith("\"\"\"", i)) {
                            inTriple = false
                            i += 3
                            continue
                        }
                    }
                    inDouble -> {
                        if (source[i] == '\\') {
                            i += 2
                            continue
                        }
                        if (source[i] == '"') {
                            inDouble = false
                        }
                    }
                    else -> {
                        if (source.startsWith("\"\"\"", i)) {
                            inTriple = true
                            i += 3
                            continue
                        }
                        when (source[i]) {
                            '"' -> inDouble = true
                            '(' -> depth++
                            ')' -> depth--
                        }
                    }
                }
                i++
            }

            val rawArg = source.substring(start + marker.length, (i - 1).coerceAtLeast(start + marker.length))
            val sql = extractSqlFromKotlinExpression(rawArg)
            val tail = source.substring(i, (i + 300).coerceAtMost(source.length))
            val fnMatch = Regex("""(?:suspend\s+)?fun\s+(\w+)\s*\([^)]*\)\s*(?::\s*([^\n={]+))?""").find(tail)
            val fnName = fnMatch?.groupValues?.get(1).orEmpty().ifBlank { "<unknown>" }
            val returnType = fnMatch?.groupValues?.get(2).orEmpty().trim()
            val normalizedSql = sql.replace(Regex("""\s+"""), " ").trim()

            if (SELECT_START_REGEX.containsMatchIn(normalizedSql) && FROM_MESSAGES_REGEX.containsMatchIn(normalizedSql)) {
                checkedSelects++
                val hasLimit = LIMIT_REGEX.containsMatchIn(normalizedSql)
                val isPaging = returnType.contains("PagingSource")
                val isScalarAggregate = isSingleRowScalarQuery(normalizedSql)

                if (!hasLimit && !isPaging && !isScalarAggregate) {
                    val line = source.substring(0, start).count { it == '\n' } + 1
                    violations += QueryViolation(
                        file = fileName,
                        line = line,
                        functionName = fnName,
                        returnType = returnType,
                        sqlPreview = normalizedSql.take(160)
                    )
                }
            }

            searchFrom = i
        }

        return ScanResult(checkedSelects, violations)
    }

    private fun extractSqlFromKotlinExpression(expr: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < expr.length) {
            when {
                expr.startsWith("\"\"\"", i) -> {
                    val end = expr.indexOf("\"\"\"", i + 3)
                    if (end < 0) break
                    sb.append(expr.substring(i + 3, end)).append(' ')
                    i = end + 3
                }
                expr[i] == '"' -> {
                    i++
                    while (i < expr.length && expr[i] != '"') {
                        if (expr[i] == '\\' && i + 1 < expr.length) {
                            i += 2
                        } else {
                            sb.append(expr[i])
                            i++
                        }
                    }
                    sb.append(' ')
                    i++
                }
                else -> i++
            }
        }
        return sb.toString()
    }

    private fun isSingleRowScalarQuery(normalizedSql: String): Boolean {
        if (GROUP_BY_REGEX.containsMatchIn(normalizedSql)) return false
        return SCALAR_AGGREGATE_REGEX.containsMatchIn(normalizedSql) ||
            EXISTS_SELECT_REGEX.containsMatchIn(normalizedSql)
    }

    companion object {
        private val SELECT_START_REGEX = Regex("""^\s*SELECT\b""", RegexOption.IGNORE_CASE)
        private val FROM_MESSAGES_REGEX = Regex("""\bFROM\s+messages\b""", RegexOption.IGNORE_CASE)
        private val LIMIT_REGEX = Regex("""\bLIMIT\b""", RegexOption.IGNORE_CASE)
        private val GROUP_BY_REGEX = Regex("""\bGROUP\s+BY\b""", RegexOption.IGNORE_CASE)
        private val SCALAR_AGGREGATE_REGEX = Regex(
            """^\s*SELECT\s+(COUNT|MIN|MAX|SUM|AVG)\s*\(""",
            RegexOption.IGNORE_CASE
        )
        private val EXISTS_SELECT_REGEX = Regex(
            """^\s*SELECT\s+\(?\s*EXISTS\s*\(""",
            RegexOption.IGNORE_CASE
        )
    }
}
