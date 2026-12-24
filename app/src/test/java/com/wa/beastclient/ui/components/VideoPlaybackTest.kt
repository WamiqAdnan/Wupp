package com.wa.beastclient.ui.components

import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.wa.beastclient.BubbleChatActivity
import com.wa.beastclient.WuppActivity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Watching videos and statuses without hitches. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class VideoPlaybackTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun theScreenStaysOnOnlyWhileAVideoPlays() {
        assertTrue(keepsScreenOn(true, Player.STATE_READY))
        assertTrue(keepsScreenOn(true, Player.STATE_BUFFERING))
        assertFalse("paused", keepsScreenOn(false, Player.STATE_READY))
        assertFalse("finished", keepsScreenOn(true, Player.STATE_ENDED))
        assertFalse("failed", keepsScreenOn(true, Player.STATE_IDLE))
    }

    @Test
    fun swipingToTheNextVideoKeepsTheScreenOn() {
        val holders = ScreenOnHolders()
        assertTrue(holders.set("first", true))
        assertTrue(holders.set("second", true))
        assertTrue("the first one stopping", holders.set("first", false))
        assertFalse(holders.set("second", false))
    }

    /** Turning the phone must not restart the screen: that closed an open video. */
    @Test
    fun turningThePhoneKeepsTheScreenAsItIs() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val wanted = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or ActivityInfo.CONFIG_SCREEN_LAYOUT
        for (activity in listOf(WuppActivity::class.java, BubbleChatActivity::class.java)) {
            val info = app.packageManager.getActivityInfo(ComponentName(app, activity), 0)
            assertEquals(activity.simpleName, wanted, info.configChanges and wanted)
        }
    }

    @Test
    fun theStatusBarFillsEvenlyInFiveAndAHalfSeconds() {
        var progress = 0f
        repeat(55) { progress = statusProgressAfter(progress, 100_000_000L) }
        assertEquals(1f, progress, 0.001f)
        assertEquals("never past the end", 1f, statusProgressAfter(0.99f, 5_000_000_000L), 0f)
        assertTrue("an hour in another app isn't watching", statusProgressAfter(0.2f, 3_600_000_000_000L) < 0.25f)
        assertEquals("a clock going back changes nothing", 0.5f, statusProgressAfter(0.5f, -10L), 0f)
    }

    @Test
    fun aStatusPhotoIsReadOnceAndThenKept() = runBlocking {
        val file = File(folder.root, "s.png").apply {
            val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertNull(StatusPhotos.cached(file.path))
        val first = StatusPhotos.load(file.path)
        assertNotNull(first)
        assertSame(first, StatusPhotos.cached(file.path))
        assertSame(first, StatusPhotos.load(file.path))
        assertNull("not a picture", StatusPhotos.load(File(folder.root, "x.txt").apply { writeText("no") }.path))
        StatusPhotos.clear()
    }
}
