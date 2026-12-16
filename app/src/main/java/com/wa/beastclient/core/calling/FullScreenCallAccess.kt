package com.wa.beastclient.core.calling

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Whether Android lets Wupp open the call screen over the lock screen.
 *
 * From Android 14 this is a special permission ("Full screen notifications"). Without it Android
 * quietly turns an incoming call into a plain notification, so the lock-screen call screen never
 * shows. Older Android versions always allow it.
 */
object FullScreenCallAccess {
    private const val PREFS = "wupp_full_screen_call"
    private const val KEY_PROMPT_DISMISSED = "prompt_dismissed"

    fun isAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        return runCatching { nm.canUseFullScreenIntent() }.getOrDefault(true)
    }

    /** Opens Android's "Full screen notifications" page for Wupp, or the app info page as a fallback. */
    fun openSettings(context: Context) {
        val pkg = Uri.parse("package:${context.packageName}")
        val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
        } else {
            null
        }
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        for (intent in listOfNotNull(primary, fallback)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    fun isPromptDismissed(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PROMPT_DISMISSED, false)

    fun dismissPrompt(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PROMPT_DISMISSED, true)
            .apply()
    }
}

/**
 * Whether an incoming call opens the call screen straight away (#646). Like WhatsApp, only while
 * Wupp is on screen. While someone uses another app the call rings as a banner with Answer and
 * Decline, and on a locked phone Android opens the call screen from the call notification. Only
 * when Android won't do that ("Full screen notifications" off) does Wupp open it on a locked phone.
 */
internal fun shouldOpenIncomingCallScreen(
    appOnScreen: Boolean,
    phoneLocked: Boolean,
    fullScreenAllowed: Boolean
): Boolean = appOnScreen || (phoneLocked && !fullScreenAllowed)

/** Ask once, only when in-app calling is on and Android blocks the call screen. */
internal fun shouldAskForFullScreenCalls(
    callingEnabled: Boolean,
    allowed: Boolean,
    dismissed: Boolean
): Boolean = callingEnabled && !allowed && !dismissed
