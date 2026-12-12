package com.wa.bridge.whatsbridge

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BridgeEventBatchDecoderTest {

    @Test
    fun dispatchesEmptyAndBlankArraysSafely() {
        val seen = mutableListOf<Pair<String, String>>()
        assertEquals(0, BridgeEventBatchDecoder.dispatch("") { t, p -> seen.add(t to p) })
        assertEquals(0, BridgeEventBatchDecoder.dispatch("[]") { t, p -> seen.add(t to p) })
        assertEquals(0, BridgeEventBatchDecoder.dispatch("  [  ]  ") { t, p -> seen.add(t to p) })
        assertEquals(0, seen.size)
    }

    @Test
    fun dispatchesSingleAndFull64EventBatchesInOrder() {
        val single = mutableListOf<Pair<String, String>>()
        val singleCount = BridgeEventBatchDecoder.dispatch(
            """[{"t":"RECEIPT","p":{"id":"r1","status":"read"}}]"""
        ) { t, p -> single.add(t to p) }
        assertEquals(1, singleCount)
        assertEquals("RECEIPT" to """{"id":"r1","status":"read"}""", single.single())

        val batch64Json = buildString {
            append('[')
            for (i in 0 until 64) {
                if (i > 0) append(',')
                append("""{"t":"MESSAGE_UPSERT","p":{"id":"m_$i","seq":$i}}""")
            }
            append(']')
        }

        val delivered = mutableListOf<Pair<String, String>>()
        val count = BridgeEventBatchDecoder.dispatch(batch64Json) { t, p ->
            delivered.add(t to p)
        }
        assertEquals(64, count)
        assertEquals(64, delivered.size)
        assertEquals("MESSAGE_UPSERT", delivered[0].first)
        assertEquals("""{"id":"m_0","seq":0}""", delivered[0].second)
        assertEquals("MESSAGE_UPSERT", delivered[63].first)
        assertEquals("""{"id":"m_63","seq":63}""", delivered[63].second)
    }

    @Test
    fun preservesEscapedQuotesBackslashesBracesAndUnicodeInPayloads() {
        val payload0 =
            """{"id":"m1","body":"hello \"world\" \\ path } ] { [ مرحبا 🎉","nested":{"arr":[1,"a}b"]}}"""
        val payload1 = """{"chatJid":"123@s.whatsapp.net","state":"composing"}"""
        val batch = """[{"t":"MESSAGE_UPSERT","p":$payload0},{"t":"CHAT_PRESENCE","p":$payload1}]"""

        val delivered = mutableListOf<Pair<String, String>>()
        val count = BridgeEventBatchDecoder.dispatch(batch) { t, p ->
            delivered.add(t to p)
        }

        assertEquals(2, count)
        assertEquals("MESSAGE_UPSERT", delivered[0].first)
        assertEquals(payload0, delivered[0].second)
        val parsed = JSONObject(delivered[0].second)
        assertEquals("""hello "world" \ path } ] { [ مرحبا 🎉""", parsed.getString("body"))
        assertEquals("CHAT_PRESENCE", delivered[1].first)
        assertEquals(payload1, delivered[1].second)
    }

    @Test
    fun fallsBackToJsonArrayWhenKeysAreReordered() {
        val reordered =
            """[{"p":{"id":"m9"},"t":"MESSAGE_UPSERT"},{"p":{"ok":true},"t":"CONNECTION_STATE"}]"""
        val delivered = mutableListOf<Pair<String, String>>()
        val count = BridgeEventBatchDecoder.dispatch(reordered) { t, p ->
            delivered.add(t to p)
        }
        assertEquals(2, count)
        assertEquals("MESSAGE_UPSERT", delivered[0].first)
        assertEquals("m9", JSONObject(delivered[0].second).getString("id"))
        assertEquals("CONNECTION_STATE", delivered[1].first)
        assertEquals(true, JSONObject(delivered[1].second).getBoolean("ok"))
    }

    @Test
    fun continuesDeliveringRemainingEventsIfOneHandlerThrows() {
        val batch = """[{"t":"BAD","p":{"i":1}},{"t":"GOOD","p":{"i":2}}]"""
        val received = mutableListOf<String>()
        val count = BridgeEventBatchDecoder.dispatch(batch) { t, _ ->
            if (t == "BAD") throw IllegalStateException("boom")
            received.add(t)
        }
        assertEquals(2, count)
        assertEquals(listOf("GOOD"), received)
    }

    @Test
    fun ignoresMalformedJsonWithoutThrowing() {
        val seen = mutableListOf<Pair<String, String>>()
        assertEquals(0, BridgeEventBatchDecoder.dispatch("not-json") { t, p -> seen.add(t to p) })
        assertEquals(0, BridgeEventBatchDecoder.dispatch("""[{"t":"X","p":{""") { t, p -> seen.add(t to p) })
        assertEquals(0, seen.size)
    }

    @Test
    fun nativeBridgeCallbackAdapterExposesConcreteJniBatchMethod() {
        val method = NativeBridgeCallbackAdapter::class.java.getDeclaredMethod(
            "onJsonEventBatch",
            String::class.java
        )
        assertNotNull(method)

        val seen = mutableListOf<Pair<String, String>>()
        val samCallback = NativeBridgeCallback { t, p -> seen.add(t to p) }
        val adapter = NativeBridgeCallbackAdapter(samCallback)
        method.invoke(
            adapter,
            """[{"t":"MESSAGE_UPSERT","p":{"id":"a"}},{"t":"RECEIPT","p":{"id":"b"}}]"""
        )

        assertEquals(
            listOf(
                "MESSAGE_UPSERT" to """{"id":"a"}""",
                "RECEIPT" to """{"id":"b"}"""
            ),
            seen
        )
    }

    @Test
    fun oneBrokenElementDoesNotCostTheRestOfTheBatch() {
        // The middle element is missing the comma between "t" and "p": the fast path and
        // JSONArray both reject the whole batch, so the salvage path must split it.
        val json = "[" +
            """{"t":"MESSAGE_UPSERT","p":{"id":"a"}},""" +
            """{"t":"RECEIPT" "p":{"id":"b"}},""" +
            """{"t":"MESSAGE_UPSERT","p":{"id":"c","text":"hi, [there] {x}"}}""" +
            "]"
        val seen = mutableListOf<Pair<String, String>>()
        val delivered = BridgeEventBatchDecoder.dispatch(json) { t, p -> seen.add(t to p) }

        assertEquals(2, delivered)
        assertEquals(listOf("MESSAGE_UPSERT", "MESSAGE_UPSERT"), seen.map { it.first })
        assertEquals("a", JSONObject(seen[0].second).getString("id"))
        assertEquals("hi, [there] {x}", JSONObject(seen[1].second).getString("text"))
        val diag = BridgeEventBatchDecoder.diagnosticsLine()
        assertNotNull(diag)
        assertTrue(diag!!.startsWith("Bridge event batches: unreadable="))
    }

    @Test
    fun garbageInputDeliversNothingAndIsCounted() {
        val seen = mutableListOf<Pair<String, String>>()
        assertEquals(0, BridgeEventBatchDecoder.dispatch("not json at all") { t, p -> seen.add(t to p) })
        assertEquals(0, seen.size)
        assertNotNull(BridgeEventBatchDecoder.diagnosticsLine())
    }
}
