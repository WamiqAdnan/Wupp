package com.wa.beastclient.core.service

/**
 * While you keep typing or recording, the state is sent again this often (Part A5), so the
 * other phone never drops "typing…" in the middle of a long message.
 */
internal const val CHAT_STATE_RESEND_MS = 5_000L

/** "Typing" turns into "paused" this soon after your last keystroke, so it stops right away. */
internal const val CHAT_STATE_TYPING_IDLE_MS = 2_500L

/** What you're doing in the open chat, as the other person sees it. */
internal enum class ChatStateActivity { IDLE, TYPING, RECORDING }

/**
 * Decides when your typing / recording state goes to WhatsApp (Part A5), like WhatsApp does it:
 * "typing" on the first keystroke, again at most every [CHAT_STATE_RESEND_MS] while you keep
 * going, and "paused" once you stop. Recording works the same way. Nothing is sent twice for the
 * same state inside the window, so a chat sends at most one "typing" per 5 s.
 */
internal class ChatStatePacer {
    var lastSent: ChatStateActivity = ChatStateActivity.IDLE
        private set
    private var lastSentAtMs = 0L

    /**
     * You are now doing [activity]. Returns the state to send, or null when nothing needs to go out
     * (same state, still fresh; or idle when nothing was shown).
     */
    fun onActivity(activity: ChatStateActivity, nowMs: Long): ChatStateActivity? {
        if (activity == ChatStateActivity.IDLE) {
            if (lastSent == ChatStateActivity.IDLE) return null
            lastSent = ChatStateActivity.IDLE
            lastSentAtMs = nowMs
            return ChatStateActivity.IDLE
        }
        if (activity == lastSent && nowMs - lastSentAtMs < CHAT_STATE_RESEND_MS) return null
        lastSent = activity
        lastSentAtMs = nowMs
        return activity
    }

    /** Forget what was shown without sending anything (ghost mode or Offline mode turned on). */
    fun reset() {
        lastSent = ChatStateActivity.IDLE
        lastSentAtMs = 0L
    }
}
