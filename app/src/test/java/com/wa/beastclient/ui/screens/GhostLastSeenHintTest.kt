package com.wa.beastclient.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostLastSeenHintTest {

    private val me = "15550001111@s.whatsapp.net"

    @Test
    fun personChatsShowTheHintWhileGhostModeIsOn() {
        assertTrue(showsGhostLastSeenHint(ghostModeOn = true, chatJid = "15550002222@s.whatsapp.net", ownJid = me))
        assertTrue(showsGhostLastSeenHint(ghostModeOn = true, chatJid = "123456789@lid", ownJid = me))
    }

    @Test
    fun noHintWithGhostModeOff() {
        assertFalse(showsGhostLastSeenHint(ghostModeOn = false, chatJid = "15550002222@s.whatsapp.net", ownJid = me))
    }

    @Test
    fun noHintForGroupsChannelsOrYourOwnChat() {
        assertFalse(showsGhostLastSeenHint(ghostModeOn = true, chatJid = "120363000000000000@g.us", ownJid = me))
        assertFalse(showsGhostLastSeenHint(ghostModeOn = true, chatJid = "120363000000000000@newsletter", ownJid = me))
        assertFalse(showsGhostLastSeenHint(ghostModeOn = true, chatJid = me, ownJid = me))
    }
}
