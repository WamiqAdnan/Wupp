package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PairCodeErrorTest {

    @Test
    fun `the bridge's code picks the message`() {
        assertEquals(PairCodeError.PAIR_NO_CONNECTION, PairCodeError.of(RuntimeException("PAIR_NO_CONNECTION")))
        assertEquals(PairCodeError.PAIR_FAILED, PairCodeError.of(RuntimeException("something else")))
        assertEquals(PairCodeError.PAIR_FAILED, PairCodeError.of(null))
    }

    @Test
    fun `every code the bridge sends is known here`() {
        val bridge = listOf(File("../rustbridge/src/pair_code.rs"), File("rustbridge/src/pair_code.rs")).first { it.exists() }
        val sent = Regex("\"(PAIR_[A-Z_]+)\"").findAll(bridge.readText()).map { it.groupValues[1] }.toSet() - setOf("PAIR_CODE", "PAIR_CODE_WAIT")
        assertTrue(sent.isNotEmpty())
        assertEquals(emptySet<String>(), sent - PairCodeError.entries.map { it.name }.toSet())
    }
}
