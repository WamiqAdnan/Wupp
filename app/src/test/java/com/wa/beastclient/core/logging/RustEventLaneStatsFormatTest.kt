package com.wa.beastclient.core.logging

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RustEventLaneStatsFormatTest {

    @Test
    fun formatsValidRustEventLaneStatsJson() {
        val json = """
            {
              "totalDropped": 0,
              "criticalDropped": 0,
              "normalDropped": 0,
              "mergeEvicted": 0,
              "bulkDropped": 0,
              "mergeCoalesced": 42,
              "backpressureWaits": 7,
              "criticalPreemptions": 3,
              "bulkBudgetYields": 5,
              "jniBatchesSent": 16,
              "jniEventsSent": 1000,
              "criticalLen": 1,
              "normalLen": 2,
              "mergeLen": 3,
              "bulkLen": 4
            }
        """.trimIndent()

        assertEquals(
            "Rust event lanes: dropped=0 (crit=0, norm=0, mergeEvict=0, bulk=0), " +
                "backpressureWaits=7, mergeCoalesced=42, preemptions=3, bulkYields=5, " +
                "jniBatches=16, jniEvents=1000, " +
                "depth=[crit=1, norm=2, merge=3, bulk=4], bulkPauses=0",
            AppLogManager.formatRustEventLaneStatsLine(json)
        )
    }

    @Test
    fun returnsNullForBlankOrInvalidJson() {
        assertNull(AppLogManager.formatRustEventLaneStatsLine(""))
        assertNull(AppLogManager.formatRustEventLaneStatsLine("not-json"))
    }
}
