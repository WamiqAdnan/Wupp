package com.wa.beastclient.core.appicon

import android.content.ComponentName
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.wa.beastclient.R

/**
 * The launcher icons people can pick from (#675), in the order the picker shows them.
 *
 * Android only takes launcher icons that ship inside the APK, so each one is an
 * `<activity-alias>` in `AndroidManifest.xml` and exactly one of them is on at a time.
 *
 * Never rename or remove an [alias]: phones remember which one is on by that name.
 */
enum class AppIcon(
    private val alias: String,
    @StringRes val label: Int,
    @DrawableRes val background: Int,
    @DrawableRes val foreground: Int
) {
    /**
     * The default. It keeps the name of the old main activity, so Home screen icons and pinned
     * chats made before the picker existed still work.
     */
    CLASSIC(
        "com.wa.beastclient.MainActivity",
        R.string.app_icon_classic,
        R.drawable.ic_launcher_background,
        R.drawable.ic_launcher_foreground
    ),
    TALK(
        "com.wa.beastclient.launcher.Talk",
        R.string.app_icon_talk,
        R.drawable.ic_launcher_talk_background,
        R.drawable.ic_launcher_talk_foreground
    ),
    FEATHER(
        "com.wa.beastclient.launcher.Feather",
        R.string.app_icon_feather,
        R.drawable.ic_launcher_feather_background,
        R.drawable.ic_launcher_feather_foreground
    ),
    KITE(
        "com.wa.beastclient.launcher.Kite",
        R.string.app_icon_kite,
        R.drawable.ic_launcher_kite_background,
        R.drawable.ic_launcher_kite_foreground
    ),
    PARROT(
        "com.wa.beastclient.launcher.Parrot",
        R.string.app_icon_parrot,
        R.drawable.ic_launcher_parrot_background,
        R.drawable.ic_launcher_parrot_foreground
    ),
    PRIVATE(
        "com.wa.beastclient.launcher.Private",
        R.string.app_icon_private,
        R.drawable.ic_launcher_private_background,
        R.drawable.ic_launcher_private_foreground
    ),
    STEALTH(
        "com.wa.beastclient.launcher.Stealth",
        R.string.app_icon_stealth,
        R.drawable.ic_launcher_stealth_background,
        R.drawable.ic_launcher_stealth_foreground
    ),
    QUOTE(
        "com.wa.beastclient.launcher.Quote",
        R.string.app_icon_quote,
        R.drawable.ic_launcher_quote_background,
        R.drawable.ic_launcher_quote_foreground
    ),
    CRANE(
        "com.wa.beastclient.launcher.Crane",
        R.string.app_icon_crane,
        R.drawable.ic_launcher_crane_background,
        R.drawable.ic_launcher_crane_foreground
    ),
    LINE(
        "com.wa.beastclient.launcher.Line",
        R.string.app_icon_line,
        R.drawable.ic_launcher_line_background,
        R.drawable.ic_launcher_line_foreground
    );

    fun component(context: Context): ComponentName = ComponentName(context.packageName, alias)
}
