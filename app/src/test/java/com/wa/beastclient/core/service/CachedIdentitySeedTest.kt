package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CachedIdentitySeedTest {

    private val jid = "923001234567@s.whatsapp.net"

    @Test
    fun aLinkedAccountOpensStraightToItsChatsAsConnecting() {
        val seeded = seedBridgeStatusFromCache(BridgeStatus(), jid, offlineMode = false)
        assertTrue(seeded.isLoggedIn)
        assertTrue(seeded.identityFromCache)
        assertFalse(seeded.engineReady)
        assertEquals(jid, seeded.ownJid)
        assertEquals("CONNECTING", seeded.connectionState)
    }

    @Test
    fun offlineModeOpensAsOffline() {
        val seeded = seedBridgeStatusFromCache(BridgeStatus(), jid, offlineMode = true)
        assertEquals("OFFLINE_PAUSED", seeded.connectionState)
    }

    @Test
    fun anAccountThatWasNeverLinkedStillWaitsForTheEngine() {
        val current = BridgeStatus()
        assertSame(current, seedBridgeStatusFromCache(current, "  ", offlineMode = false))
    }

    @Test
    fun whatTheEngineAlreadyReportedWins() {
        val ready = BridgeStatus(engineReady = true, isLoggedIn = false, connectionState = "AWAITING_PAIR")
        assertSame(ready, seedBridgeStatusFromCache(ready, jid, offlineMode = false))
    }

    @Test
    fun theEngineConfirmsTheRememberedAccount() {
        val seeded = seedBridgeStatusFromCache(BridgeStatus(), jid, offlineMode = false)
        val status = resolveEngineReadyBridgeStatus(
            current = seeded,
            eventLoggedIn = true,
            eventOwnJid = jid,
            nativeLoggedIn = true,
            nativeOwnJid = jid,
            offlineMode = false
        )
        assertTrue(status.engineReady)
        assertTrue(status.isLoggedIn)
        assertFalse(status.identityFromCache)
        assertEquals(jid, status.ownJid)
    }

    @Test
    fun aSessionTheEngineNoLongerHasGoesToTheLinkScreen() {
        val seeded = seedBridgeStatusFromCache(BridgeStatus(), jid, offlineMode = false)
        val status = resolveEngineReadyBridgeStatus(
            current = seeded,
            eventLoggedIn = false,
            eventOwnJid = "",
            nativeLoggedIn = false,
            nativeOwnJid = "",
            offlineMode = false
        )
        assertTrue(status.engineReady)
        assertFalse(status.isLoggedIn)
        assertFalse(status.identityFromCache)
        assertEquals("", status.ownJid)
        assertEquals("AWAITING_PAIR", status.connectionState)
    }
}
