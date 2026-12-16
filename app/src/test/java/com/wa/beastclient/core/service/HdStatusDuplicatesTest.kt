package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #676: a status posted in HD comes as two messages, and must show once, whichever lands first. */
class HdStatusDuplicatesTest {

    private fun saved(vararg ids: String): (String) -> Boolean = { it in ids.toSet() }

    @Test
    fun bothCopiesInOneBatchKeepTheNormalCopy() {
        val dropped = hdStatusDuplicates(listOf("sd" to "", "hd" to "sd"), saved())
        assertEquals(mapOf("hd" to "sd"), dropped)
    }

    @Test
    fun theHdCopyAfterTheNormalCopyIsDropped() {
        val dropped = hdStatusDuplicates(listOf("hd" to "sd"), saved("sd"))
        assertEquals(mapOf("hd" to "sd"), dropped)
    }

    @Test
    fun anHdCopyWithNoNormalCopyYetIsKept() {
        assertTrue(hdStatusDuplicates(listOf("hd" to "sd"), saved()).isEmpty())
    }

    @Test
    fun theNormalCopyAfterAKeptHdCopyIsDropped() {
        val dropped = hdStatusDuplicates(listOf("sd" to ""), saved("hd"), { if (it == "sd") "hd" else null })
        assertEquals(mapOf("sd" to "hd"), dropped)
    }

    @Test
    fun aResyncOfBothKeepsTheHdCopyThatWasShownFirst() {
        val dropped = hdStatusDuplicates(listOf("sd" to "", "hd" to "sd"), saved("hd"))
        assertEquals(mapOf("sd" to "hd"), dropped)
    }

    @Test
    fun ordinaryStatusesAreNeverDropped() {
        val dropped = hdStatusDuplicates(listOf("a" to "", "b" to "", "c" to ""), saved("a"), { null })
        assertTrue(dropped.isEmpty())
    }

    @Test
    fun anAlreadySavedNormalCopyStaysEvenWithAKnownHdCopy() {
        val dropped = hdStatusDuplicates(listOf("sd" to ""), saved("sd", "hd"), { "hd" })
        assertTrue(dropped.isEmpty())
    }
}
