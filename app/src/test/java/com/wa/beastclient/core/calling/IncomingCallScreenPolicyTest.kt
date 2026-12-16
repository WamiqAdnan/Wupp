package com.wa.beastclient.core.calling

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #646: an incoming call only takes over the screen when Wupp is open, like WhatsApp. */
class IncomingCallScreenPolicyTest {

    @Test
    fun inAnotherAppTheCallStaysABanner() {
        assertFalse(shouldOpenIncomingCallScreen(appOnScreen = false, phoneLocked = false, fullScreenAllowed = true))
        assertFalse(shouldOpenIncomingCallScreen(appOnScreen = false, phoneLocked = false, fullScreenAllowed = false))
    }

    @Test
    fun withWuppOpenTheCallScreenOpens() {
        assertTrue(shouldOpenIncomingCallScreen(appOnScreen = true, phoneLocked = false, fullScreenAllowed = true))
    }

    @Test
    fun onALockedPhoneAndroidOpensItFromTheNotification() {
        assertFalse(shouldOpenIncomingCallScreen(appOnScreen = false, phoneLocked = true, fullScreenAllowed = true))
    }

    @Test
    fun onALockedPhoneWithoutFullScreenAccessWuppOpensItItself() {
        assertTrue(shouldOpenIncomingCallScreen(appOnScreen = false, phoneLocked = true, fullScreenAllowed = false))
    }
}
