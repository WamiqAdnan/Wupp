package com.wa.beastclient.core.appicon

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import com.wa.beastclient.WuppActivity
import com.wa.beastclient.core.shortcuts.AppShortcutManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppTask

/** The launcher icon picker (#675): whatever happens, exactly one icon opens Wupp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], application = Application::class)
class AppIconManagerTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()
    private val pm: PackageManager get() = context.packageManager

    private fun launcherEntries(flags: Int = 0) = pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName),
        flags
    ).map { it.activityInfo }

    private fun force(icon: AppIcon, state: Int) =
        pm.setComponentEnabledSetting(icon.component(context), state, PackageManager.DONT_KILL_APP)

    private fun enabled(): List<AppIcon> = AppIcon.entries.filter {
        val state = pm.getComponentEnabledSetting(it.component(context))
        state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && it == AppIcon.CLASSIC)
    }

    @Test
    fun manifestDeclaresEveryIconAndNothingElse() {
        val all = launcherEntries(PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_META_DATA)
        assertEquals(
            AppIcon.entries.map { it.component(context).className }.toSet(),
            all.map { it.name }.toSet()
        )
        all.forEach { entry ->
            assertEquals(entry.name, WuppActivity::class.java.name, entry.targetActivity)
            assertTrue("${entry.name} has no icon", entry.icon != 0)
            // Without this the Camera, New chat and Settings shortcuts vanish with that icon.
            assertNotNull("${entry.name} has no shortcuts", entry.metaData?.getInt("android.app.shortcuts")?.takeIf { it != 0 })
        }
        assertEquals("each icon has its own picture", all.size, all.map { it.icon }.toSet().size)
    }

    @Test
    fun startsWithTheClassicIconUnderTheOldActivityName() {
        assertEquals(AppIcon.CLASSIC, AppIconManager.current(context))
        assertEquals("com.wa.beastclient.MainActivity", AppIcon.CLASSIC.component(context).className)
        assertEquals(listOf("com.wa.beastclient.MainActivity"), launcherEntries().map { it.name })
    }

    @Test
    fun pickingAnIconLeavesOnlyThatOneOn() {
        (AppIcon.entries + AppIcon.CLASSIC).forEach { icon ->
            assertTrue(AppIconManager.select(context, icon))
            assertEquals(icon, AppIconManager.current(context))
            assertEquals(listOf(icon), enabled())
        }
        // Back on the default, nothing is left overridden.
        AppIcon.entries.forEach {
            assertEquals(
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                pm.getComponentEnabledSetting(it.component(context))
            )
        }
    }

    @Test
    fun repairBringsBackAnIconWhenNoneIsOn() {
        force(AppIcon.CLASSIC, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        assertTrue(enabled().isEmpty())
        AppIconManager.repair(context)
        assertEquals(listOf(AppIcon.CLASSIC), enabled())
    }

    @Test
    fun repairFinishesASwitchThatWasCutShort() {
        force(AppIcon.PARROT, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        assertEquals(listOf(AppIcon.CLASSIC, AppIcon.PARROT), enabled())
        AppIconManager.repair(context)
        assertEquals(listOf(AppIcon.PARROT), enabled())
    }

    @Test
    fun repairLeavesAHealthyPickAlone() {
        AppIconManager.select(context, AppIcon.CRANE)
        AppIconManager.repair(context)
        assertEquals(listOf(AppIcon.CRANE), enabled())
    }

    @Test
    fun chatShortcutsFollowTheIconAndOpenTheRealActivity() {
        val manager = context.getSystemService(ShortcutManager::class.java)
        val oldEntry = AppIcon.CLASSIC.component(context)
        manager.dynamicShortcuts = listOf(
            ShortcutInfo.Builder(context, "chat_default_111")
                .setShortLabel("Alice")
                .setActivity(oldEntry)
                .setIntent(
                    Intent(AppShortcutManager.ACTION_SHORTCUT_OPEN_CHAT)
                        .setComponent(oldEntry)
                        .putExtra("open_chat_jid", "111@s.whatsapp.net")
                )
                .build()
        )

        AppIconManager.select(context, AppIcon.KITE)

        val moved = manager.dynamicShortcuts.single()
        assertEquals(AppIcon.KITE.component(context), moved.activity)
        assertEquals(ComponentName(context, WuppActivity::class.java), moved.intent?.component)
        assertEquals("111@s.whatsapp.net", moved.intent?.getStringExtra("open_chat_jid"))
    }

    private fun openWindowFrom(component: ComponentName) {
        val task = ShadowAppTask.newInstance()
        shadowOf(task).setTaskInfo(
            ActivityManager.RecentTaskInfo().apply { baseIntent = Intent(Intent.ACTION_MAIN).setComponent(component) }
        )
        shadowOf(context.getSystemService(ActivityManager::class.java)).setAppTasks(listOf(task))
    }

    @Test
    fun aWindowOpenedFromTheDefaultIconIsTiedToTheNewOne() {
        openWindowFrom(AppIcon.CLASSIC.component(context))
        AppIconManager.keepWindowOpen(context, AppIcon.QUOTE, isVisible = true)
        val started = shadowOf(context).nextStartedActivity
        assertEquals(AppIcon.QUOTE.component(context), started.component)
        assertEquals("must reuse the open window", Intent.FLAG_ACTIVITY_NEW_TASK, started.flags)
    }

    @Test
    fun switchingNeverBringsWuppToTheFrontForNothing() {
        openWindowFrom(AppIcon.CLASSIC.component(context))
        AppIconManager.keepWindowOpen(context, AppIcon.QUOTE, isVisible = false)
        AppIconManager.keepWindowOpen(context, AppIcon.CLASSIC, isVisible = true)
        openWindowFrom(ComponentName(context, WuppActivity::class.java))
        AppIconManager.keepWindowOpen(context, AppIcon.QUOTE, isVisible = true)
        assertNull(shadowOf(context).nextStartedActivity)
    }
}
