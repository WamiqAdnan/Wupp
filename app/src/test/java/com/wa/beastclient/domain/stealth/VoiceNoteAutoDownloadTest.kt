package com.wa.beastclient.domain.stealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auto-download like WhatsApp's Storage and data screen (A6.2). */
class VoiceNoteAutoDownloadTest {

    private val noAudio = GlobalStealthConfig(
        autoDownloadWifiMask = StealthMatrixManager.MEDIA_PHOTO,
        autoDownloadMobileMask = StealthMatrixManager.MEDIA_NONE,
        autoDownloadRoamingMask = StealthMatrixManager.MEDIA_NONE
    )

    @Test
    fun voiceMessagesDownloadEvenWithAudioOff() {
        assertTrue(StealthMatrixManager.isAutoDownloadAllowed(msgType = "PTT", cfg = noAudio))
        assertFalse(StealthMatrixManager.isAutoDownloadAllowed(msgType = "AUDIO", cfg = noAudio))
    }

    @Test
    fun voiceMessagesDownloadWhenANetworkIsSetToNoMedia() {
        val nothing = noAudio.copy(autoDownloadWifiMask = StealthMatrixManager.MEDIA_NONE)
        assertTrue(StealthMatrixManager.isAutoDownloadAllowed(msgType = "PTT", cfg = nothing))
        assertFalse(StealthMatrixManager.isAutoDownloadAllowed(msgType = "IMAGE", cfg = nothing))
    }

    @Test
    fun turningAutoDownloadOffStopsVoiceMessagesToo() {
        assertFalse(
            StealthMatrixManager.isAutoDownloadAllowed(msgType = "PTT", cfg = noAudio.copy(autoDownloadEnabled = false))
        )
    }

    @Test
    fun aChatsOwnRuleStillWins() {
        val chat = "123@s.whatsapp.net"
        val cfg = noAudio.copy(perChatAutoDownload = mapOf(chat to StealthMatrixManager.MEDIA_NONE))
        assertFalse(StealthMatrixManager.isAutoDownloadAllowed(msgType = "PTT", cfg = cfg, chatJid = chat))
        val withAudio = noAudio.copy(perChatAutoDownload = mapOf(chat to StealthMatrixManager.MEDIA_AUDIO))
        assertTrue(StealthMatrixManager.isAutoDownloadAllowed(msgType = "PTT", cfg = withAudio, chatJid = chat))
    }

    @Test
    fun newAccountsGetPhotosOnlyOnMobileData() {
        assertEquals(StealthMatrixManager.MEDIA_PHOTO, StealthMatrixManager.NEW_ACCOUNT_MOBILE_AUTO_DL)
    }
}
