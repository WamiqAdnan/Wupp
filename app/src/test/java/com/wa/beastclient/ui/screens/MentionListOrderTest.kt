package com.wa.beastclient.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class MentionListOrderTest {

    private fun m(name: String, jid: String = "$name@lid") = MentionCandidate(jid, name, "", "")

    @Test
    fun namesGoAToZIgnoringCase() {
        val sorted = listOf(m("Maaz"), m("suhaib"), m("Abdullah"), m("Haris")).sortedWith(mentionCandidateOrder)
        assertEquals(listOf("Abdullah", "Haris", "Maaz", "suhaib"), sorted.map { it.display })
    }

    @Test
    fun bareNumbersComeAfterNamedPeople() {
        val sorted = listOf(m("+92 300 1234567"), m("Zara"), m("Ali")).sortedWith(mentionCandidateOrder)
        assertEquals(listOf("Ali", "Zara", "+92 300 1234567"), sorted.map { it.display })
    }

    @Test
    fun sameNameKeepsAStableOrder() {
        val sorted = listOf(m("Ali", "2@lid"), m("Ali", "1@lid")).sortedWith(mentionCandidateOrder)
        assertEquals(listOf("1@lid", "2@lid"), sorted.map { it.jid })
    }
}
