package com.wa.beastclient.core.appicon

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.wa.beastclient.core.service.AppVisibilityTracker
import com.wa.beastclient.core.shortcuts.AppShortcutManager

/**
 * Reads and switches the launcher icon (#675). Android itself remembers the choice, across
 * restarts and updates, so nothing is saved in Wupp's own settings.
 *
 * Every call talks to the system, so keep them off the main thread.
 */
object AppIconManager {
    private const val TAG = "AppIconManager"

    fun current(context: Context): AppIcon = pick(enabledIcons(context.applicationContext))

    /** Switches the launcher icon. Returns false if Android refused, with one icon still on. */
    @Synchronized
    fun select(context: Context, icon: AppIcon): Boolean {
        val appCtx = context.applicationContext
        return runCatching { switchTo(appCtx, icon) }
            .onFailure { err ->
                Log.w(TAG, "Couldn't switch the app icon to $icon: ${err.message}")
                repair(appCtx)
            }
            .isSuccess
    }

    /**
     * Makes sure exactly one icon is on. A switch that was cut short can leave two in the app
     * list, and with none Wupp couldn't be opened from the launcher at all.
     */
    @Synchronized
    fun repair(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            val enabled = enabledIcons(appCtx)
            if (enabled.size != 1) switchTo(appCtx, pick(enabled))
        }.onFailure { err ->
            Log.w(TAG, "Couldn't repair the app icon: ${err.message}")
        }
    }

    /** The icon to go by when Android reports [enabled]: a picked one wins over the default. */
    internal fun pick(enabled: List<AppIcon>): AppIcon =
        enabled.firstOrNull { it != AppIcon.CLASSIC } ?: AppIcon.CLASSIC

    private fun switchTo(context: Context, icon: AppIcon) {
        // The order matters. The new icon comes on first so Wupp never drops out of the launcher,
        // and chat shortcuts move over before the old one goes, or Android would turn them off.
        setEnabled(context, icon, true)
        AppShortcutManager.moveShortcutsTo(context, icon.component(context))
        keepWindowOpen(context, icon)
        AppIcon.entries.filter { it != icon }.forEach { setEnabled(context, it, false) }
    }

    /**
     * Android closes a window a few seconds after the launcher entry it was opened from is turned
     * off, which would throw people out of Wupp right after they pick an icon. Opening the new
     * entry ties the same window to it: the activity is `singleTop`, so nothing restarts and the
     * screen stays as it is. Only the default needs this, since the others go back to their
     * manifest state, which Android doesn't count as turned off.
     */
    internal fun keepWindowOpen(
        context: Context,
        icon: AppIcon,
        isVisible: Boolean = AppVisibilityTracker.isAnyScreenVisible
    ) {
        // Never pull Wupp to the front if it isn't there already.
        if (icon == AppIcon.CLASSIC || !isVisible) return
        runCatching {
            val old = AppIcon.CLASSIC.component(context)
            val tasks = context.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
            if (tasks.none { it.taskInfo?.baseIntent?.component == old }) return
            context.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(icon.component(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { err ->
            Log.w(TAG, "Couldn't tie the open window to the new icon: ${err.message}")
        }
    }

    private fun enabledIcons(context: Context): List<AppIcon> =
        AppIcon.entries.filter { isEnabled(context, it) }

    private fun isEnabled(context: Context, icon: AppIcon): Boolean =
        when (context.packageManager.getComponentEnabledSetting(icon.component(context))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            // Untouched, so the manifest decides, and only the default is on there.
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.CLASSIC
            else -> false
        }

    private fun setEnabled(context: Context, icon: AppIcon, enabled: Boolean) {
        if (isEnabled(context, icon) == enabled) return
        val state = when {
            enabled == (icon == AppIcon.CLASSIC) -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            enabled -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        // DONT_KILL_APP keeps Wupp open, and connected, while the icon changes.
        context.packageManager.setComponentEnabledSetting(
            icon.component(context),
            state,
            PackageManager.DONT_KILL_APP
        )
    }
}
