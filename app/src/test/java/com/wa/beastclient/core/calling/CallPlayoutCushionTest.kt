package com.wa.beastclient.core.calling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #715: the speaker keeps a small cushion so late packets don't cut the call. */
class CallPlayoutCushionTest {

    @Test
    fun cushionIs80msAndBufferHolds240msAt16kHz() {
        assertEquals(1_280, NativeVoipAudioPipeline.PLAYOUT_CUSHION_SAMPLES)
        assertEquals(3_840, NativeVoipAudioPipeline.PLAYOUT_BUFFER_SAMPLES)
    }

    @Test
    fun bufferNeverBelowWhatThePhoneAsksFor() {
        assertEquals(7_680, NativeVoipAudioPipeline.playoutBufferBytes(640))
        assertEquals(16_000, NativeVoipAudioPipeline.playoutBufferBytes(16_000))
    }

    @Test
    fun refillsOnlyAfterANewUnderrunAndNotTooOften() {
        assertFalse(NativeVoipAudioPipeline.shouldRefillCushion(3, 3, 10_000L, 0L))
        assertTrue(NativeVoipAudioPipeline.shouldRefillCushion(4, 3, 10_000L, 0L))
        assertFalse(NativeVoipAudioPipeline.shouldRefillCushion(5, 4, 10_500L, 10_000L))
        assertTrue(NativeVoipAudioPipeline.shouldRefillCushion(5, 4, 11_000L, 10_000L))
    }

    @Test
    fun cushionFitsInsideTheBuffer() {
        assertTrue(NativeVoipAudioPipeline.PLAYOUT_CUSHION_SAMPLES < NativeVoipAudioPipeline.PLAYOUT_BUFFER_SAMPLES)
    }
}
