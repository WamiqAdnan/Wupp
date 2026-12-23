package com.wa.beastclient.core.service

import android.content.Context
import android.content.SharedPreferences
import com.wa.beastclient.domain.accounts.AccountManager

/**
 * Ids of messages the user starred in WhatsApp. Wupp doesn't show stars; it remembers them so
 * clearing a chat on the phone with "keep starred" keeps those messages here too.
 * Phone-only: nothing here talks to WhatsApp.
 */
object StarredMessages {
    private const val PREFS_BASE = "wupp_starred_messages"

    private fun prefs(context: Context): SharedPreferences =
        AccountManager.getScopedPreferences(context, PREFS_BASE)

    fun set(context: Context, messageId: String, starred: Boolean) {
        if (messageId.isBlank()) return
        val edit = prefs(context).edit()
        if (starred) edit.putBoolean(messageId, true) else edit.remove(messageId)
        edit.apply()
    }

    fun ids(context: Context): Set<String> = prefs(context).all.keys.toSet()
}
