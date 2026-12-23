package com.wa.beastclient.core.service

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class UnstartedBotAnswersTest {
    private val answers = UnstartedBotAnswers()

    private fun opening(id: String) =
        JSONObject().put("id", id).put("msgType", "UNKNOWN").put("body", "").put("timestamp", 5L)

    @Test
    fun theFirstStepWithTextStartsTheAnswerOnce() {
        answers.hold("A", opening("A"))
        assertNull(answers.start("A", " "))

        val message = answers.start("A", "Hello")!!
        assertEquals("TEXT", message.getString("msgType"))
        assertEquals("Hello", message.getString("body"))
        assertEquals(5L, message.getLong("timestamp"))
        // Later steps are ordinary edits of a saved message. If it was deleted, it stays deleted.
        assertNull(answers.start("A", "Hello there"))
    }

    @Test
    fun onlyTheNewestAnswersAreKept() {
        repeat(17) { answers.hold("M$it", opening("M$it")) }
        assertNull(answers.start("M0", "late"))
        assertEquals("M1", answers.start("M1", "text")!!.getString("id"))
    }

    @Test
    fun anUnknownMessageIsNotStarted() {
        assertNull(answers.start("B", "Hello"))
    }
}
