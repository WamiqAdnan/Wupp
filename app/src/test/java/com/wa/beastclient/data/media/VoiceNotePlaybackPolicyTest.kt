package com.wa.beastclient.data.media

import android.media.AudioDeviceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceNotePlaybackPolicyTest {

    // VoiceNotePlaybackManager builds a Dispatchers.Main scope when it loads. With
    // kotlinx-coroutines-test on the test classpath, Main must be set first.
    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun nextSpeedIndex_cyclesThrough1x_1_5x_2x() {
        assertEquals(1, VoiceNotePlaybackManager.nextSpeedIndex(0))
        assertEquals(2, VoiceNotePlaybackManager.nextSpeedIndex(1))
        assertEquals(0, VoiceNotePlaybackManager.nextSpeedIndex(2))
        assertEquals(1.0f, VoiceNotePlaybackManager.speedForIndex(0), 0.001f)
        assertEquals(1.5f, VoiceNotePlaybackManager.speedForIndex(1), 0.001f)
        assertEquals(2.0f, VoiceNotePlaybackManager.speedForIndex(2), 0.001f)
        assertEquals(1.0f, VoiceNotePlaybackManager.speedForIndex(99), 0.001f)
    }

    @Test
    fun computePlaybackFraction_handlesBoundsAndZeroDuration() {
        assertEquals(0f, VoiceNotePlaybackManager.computePlaybackFraction(500L, 0L), 0.001f)
        assertEquals(0f, VoiceNotePlaybackManager.computePlaybackFraction(-100L, 10_000L), 0.001f)
        assertEquals(0.5f, VoiceNotePlaybackManager.computePlaybackFraction(5_000L, 10_000L), 0.001f)
        assertEquals(1f, VoiceNotePlaybackManager.computePlaybackFraction(15_000L, 10_000L), 0.001f)
    }

    @Test
    fun computeSeekPositionMs_clampsFractionToValidRange() {
        assertEquals(0L, VoiceNotePlaybackManager.computeSeekPositionMs(0.5f, 0L))
        assertEquals(0L, VoiceNotePlaybackManager.computeSeekPositionMs(-0.2f, 10_000L))
        assertEquals(2_500L, VoiceNotePlaybackManager.computeSeekPositionMs(0.25f, 10_000L))
        assertEquals(10_000L, VoiceNotePlaybackManager.computeSeekPositionMs(1.4f, 10_000L))
    }

    @Test
    fun screenDarkCountsAsNearOnlyWhenTheProximityLockBlankedIt() {
        val off = android.view.Display.STATE_OFF
        val on = android.view.Display.STATE_ON
        // Covered at the ear: phone still awake, our lock held, screen off.
        assertTrue(VoiceNotePlaybackManager.isScreenDarkedByProximity(off, isInteractive = true, proximityLockHeld = true))
        // Power button: the phone is no longer interactive, so keep playing on the speaker.
        assertFalse(VoiceNotePlaybackManager.isScreenDarkedByProximity(off, isInteractive = false, proximityLockHeld = true))
        // Not our lock, or the screen is on: not at the ear.
        assertFalse(VoiceNotePlaybackManager.isScreenDarkedByProximity(off, isInteractive = true, proximityLockHeld = false))
        assertFalse(VoiceNotePlaybackManager.isScreenDarkedByProximity(on, isInteractive = true, proximityLockHeld = true))
    }

    @Test
    fun isProximityNear_handlesBinaryAndAnalogSensors() {
        assertTrue(VoiceNotePlaybackManager.isProximityNear(0.0f, 5.0f))
        assertFalse(VoiceNotePlaybackManager.isProximityNear(5.0f, 5.0f))
        assertTrue(VoiceNotePlaybackManager.isProximityNear(2.5f, 8.0f))
        assertFalse(VoiceNotePlaybackManager.isProximityNear(6.0f, 8.0f))
        assertFalse(VoiceNotePlaybackManager.isProximityNear(0.0f, 0.0f))
        assertFalse(VoiceNotePlaybackManager.isProximityNear(-1.0f, 5.0f))
    }

    @Test
    fun hasExternalAudioOutputDeviceTypes_detectsHeadsetsAndIgnoresBuiltIn() {
        assertFalse(
            VoiceNotePlaybackManager.hasExternalAudioOutputDeviceTypes(
                intArrayOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
            )
        )
        assertTrue(
            VoiceNotePlaybackManager.hasExternalAudioOutputDeviceTypes(
                intArrayOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            )
        )
        assertTrue(
            VoiceNotePlaybackManager.hasExternalAudioOutputDeviceTypes(
                intArrayOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            )
        )
        assertTrue(
            VoiceNotePlaybackManager.hasExternalAudioOutputDeviceTypes(
                intArrayOf(AudioDeviceInfo.TYPE_USB_HEADSET)
            )
        )
    }

    @Test
    fun keepsEarMode_survivesItsOwnRewindButNotAPause() {
        // The rewind at the ear buffers for a moment while still meant to play.
        assertTrue(VoiceNotePlaybackManager.keepsEarMode(true, androidx.media3.common.Player.STATE_BUFFERING))
        assertTrue(VoiceNotePlaybackManager.keepsEarMode(true, androidx.media3.common.Player.STATE_READY))
        assertFalse(VoiceNotePlaybackManager.keepsEarMode(false, androidx.media3.common.Player.STATE_READY))
        assertFalse(VoiceNotePlaybackManager.keepsEarMode(true, androidx.media3.common.Player.STATE_ENDED))
        assertFalse(VoiceNotePlaybackManager.keepsEarMode(true, androidx.media3.common.Player.STATE_IDLE))
    }

    @Test
    fun computeEarpieceRewindPositionMs_clampsAtZero() {
        assertEquals(0L, VoiceNotePlaybackManager.computeEarpieceRewindPositionMs(200L, 500L))
        assertEquals(1_500L, VoiceNotePlaybackManager.computeEarpieceRewindPositionMs(2_000L, 500L))
    }
}
