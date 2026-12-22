package com.wa.beastclient.ui.navigation

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppRoutesTest {

    @Test
    fun homeToChatToContactInfoAndBackUnwindsCleanly() {
        val stack = mutableListOf<NavKey>(WuppRoute.Home)

        WuppBackStackOps.openChat(stack, "111@s.whatsapp.net")
        assertEquals(listOf(WuppRoute.Home, WuppRoute.Chat("111@s.whatsapp.net")), stack)
        assertEquals("111@s.whatsapp.net", WuppBackStackOps.activeChatJid(stack))
        assertTrue(WuppBackStackOps.hasActiveConversationRoute(stack))

        WuppBackStackOps.openContactInfo(stack, "111@s.whatsapp.net")
        assertEquals(
            listOf(
                WuppRoute.Home,
                WuppRoute.Chat("111@s.whatsapp.net"),
                WuppRoute.ContactInfo("111@s.whatsapp.net")
            ),
            stack
        )

        assertTrue(WuppBackStackOps.popBack(stack))
        assertEquals(listOf(WuppRoute.Home, WuppRoute.Chat("111@s.whatsapp.net")), stack)

        assertTrue(WuppBackStackOps.popBack(stack))
        assertEquals(listOf(WuppRoute.Home), stack)
        assertNull(WuppBackStackOps.activeChatJid(stack))
        assertFalse(WuppBackStackOps.hasActiveConversationRoute(stack))

        // Never pops root Home
        assertFalse(WuppBackStackOps.popBack(stack))
        assertEquals(listOf(WuppRoute.Home), stack)
    }

    @Test
    fun openChatReplacesPreviousChatAndContactInfoWithoutStackingDuplicates() {
        val stack = mutableListOf<NavKey>(
            WuppRoute.Home,
            WuppRoute.Chat("111@s.whatsapp.net"),
            WuppRoute.ContactInfo("111@s.whatsapp.net")
        )

        WuppBackStackOps.openChat(stack, "222@s.whatsapp.net")
        assertEquals(listOf(WuppRoute.Home, WuppRoute.Chat("222@s.whatsapp.net")), stack)

        WuppBackStackOps.openChat(stack, "222@s.whatsapp.net")
        assertEquals(listOf(WuppRoute.Home, WuppRoute.Chat("222@s.whatsapp.net")), stack)
    }

    @Test
    fun resetToHomeClearsDeepStack() {
        val stack = mutableListOf<NavKey>(
            WuppRoute.Home,
            WuppRoute.Chat("111@s.whatsapp.net"),
            WuppRoute.ContactInfo("111@s.whatsapp.net")
        )

        WuppBackStackOps.resetToHome(stack)
        assertEquals(listOf(WuppRoute.Home), stack)
    }

    @Test
    fun accountGenerationResetPreservesStackUntilAccountChanges() {
        val stack = mutableListOf<NavKey>(
            WuppRoute.Home,
            WuppRoute.Chat("111@s.whatsapp.net"),
            WuppRoute.ContactInfo("111@s.whatsapp.net")
        )

        assertFalse(WuppBackStackOps.resetToHomeOnAccountGenerationChange(stack, 4L, 4L))
        assertEquals(
            listOf(
                WuppRoute.Home,
                WuppRoute.Chat("111@s.whatsapp.net"),
                WuppRoute.ContactInfo("111@s.whatsapp.net")
            ),
            stack
        )

        assertTrue(WuppBackStackOps.resetToHomeOnAccountGenerationChange(stack, 4L, 5L))
        assertEquals(listOf(WuppRoute.Home), stack)
    }
}
