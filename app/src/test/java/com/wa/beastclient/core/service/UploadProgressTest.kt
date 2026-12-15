package com.wa.beastclient.core.service

import com.wa.beastclient.data.media.EagerMediaVault
import com.wa.beastclient.data.media.OutboundQualityMode
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Part A6.5: the upload progress the bubbles show, and the photo sizes that are sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UploadProgressTest {

    @After
    fun tearDown() = UploadProgress.resetForTest()

    @Test
    fun readsEveryWaitingMessageAndTheFraction() {
        val report = parseUploadProgress(
            JSONObject("""{"uploadKey":"image:ab","ids":["A"," B ","A",""],"sent":250,"total":1000}""")
        )!!
        assertEquals(listOf("A", "B"), report.messageIds)
        assertEquals(0.25f, report.fraction, 0.0001f)
    }

    @Test
    fun ignoresReportsWithoutSizeOrMessages() {
        assertNull(parseUploadProgress(JSONObject("""{"ids":["A"],"sent":1,"total":0}""")))
        assertNull(parseUploadProgress(JSONObject("""{"ids":[],"sent":1,"total":5}""")))
        assertNull(parseUploadProgress(JSONObject("""{"sent":1,"total":5}""")))
    }

    @Test
    fun keepsTheFractionWithinZeroAndOne() {
        assertEquals(1f, parseUploadProgress(JSONObject("""{"ids":["A"],"sent":9,"total":5}"""))!!.fraction, 0f)
        assertEquals(0f, parseUploadProgress(JSONObject("""{"ids":["A"],"sent":-3,"total":5}"""))!!.fraction, 0f)
    }

    @Test
    fun sharedUploadMovesEveryBubbleAndClearsOneByOne() {
        UploadProgress.onBridgeEvent(JSONObject("""{"ids":["A","B"],"sent":1,"total":4}"""))
        UploadProgress.onBridgeEvent(JSONObject("""{"ids":["A","B"],"sent":3,"total":4}"""))
        assertEquals(mapOf("A" to 0.75f, "B" to 0.75f), UploadProgress.byMessageId.value)

        UploadProgress.clear("A")
        UploadProgress.clear("")
        assertEquals(mapOf("B" to 0.75f), UploadProgress.byMessageId.value)
        UploadProgress.clear("B")
        assertTrue(UploadProgress.byMessageId.value.isEmpty())
    }

    @Test
    fun photosAreSentAtWhatsAppSizes() {
        assertEquals(1600, EagerMediaVault.outboundPhotoMaxSide(OutboundQualityMode.STANDARD))
        assertEquals(4096, EagerMediaVault.outboundPhotoMaxSide(OutboundQualityMode.HD))
        assertEquals(4096, EagerMediaVault.outboundPhotoMaxSide(OutboundQualityMode.ORIGINAL))
    }
}
