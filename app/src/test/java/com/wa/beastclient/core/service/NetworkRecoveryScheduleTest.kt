package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkRecoveryScheduleTest {

    @Test
    fun checksAfterOneTwoFiveTenThenThirtySeconds() {
        val waits = (0 until WaRealtimeService.NETWORK_RECOVERY_MAX_CHECKS)
            .map { WaRealtimeService.networkRecoveryDelayMs(it) }
        assertEquals(listOf(1_000L, 2_000L, 5_000L, 10_000L), waits.take(4))
        assertEquals(List(WaRealtimeService.NETWORK_RECOVERY_MAX_CHECKS - 4) { 30_000L }, waits.drop(4))
    }

    @Test
    fun stopsAfterTheLastCheck() {
        assertNull(WaRealtimeService.networkRecoveryDelayMs(WaRealtimeService.NETWORK_RECOVERY_MAX_CHECKS))
        assertNull(WaRealtimeService.networkRecoveryDelayMs(-1))
    }

    @Test
    fun theWholeScheduleStaysUnderFourMinutes() {
        val total = (0 until WaRealtimeService.NETWORK_RECOVERY_MAX_CHECKS)
            .sumOf { WaRealtimeService.networkRecoveryDelayMs(it) ?: 0L }
        assertEquals(198_000L, total)
    }
}
