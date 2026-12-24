package com.wa.beastclient.ui.components

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import com.wa.beastclient.ui.theme.contrastingContentColor
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A chat's header and message bar over a busy wallpaper, with messages scrolled halfway under
 * both, in every look the glass has: live, Smooth mode and Classic, each in light and dark.
 *
 * Screenshots go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class LiquidGlassScreenshotTest(private val look: Look, private val theme: WuppThemeMode) {
    enum class Look { LIVE, SMOOTH, CLASSIC }

    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}")
        fun params(): List<Array<Any>> = Look.entries.flatMap { look ->
            listOf(WuppThemeMode.LIGHT, WuppThemeMode.DARK, WuppThemeMode.AMOLED).map { arrayOf(look, it) }
        }
    }

    private val name get() = "${look.name.lowercase()}_${theme.name.lowercase()}"
    private val classic get() = look == Look.CLASSIC

    @Before
    fun phone() {
        RuntimeEnvironment.setQualifiers("en-w392dp-h760dp-xhdpi")
    }

    private fun show(rtl: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setFontScale(fontScale)
        composeRule.setContent {
            WuppTheme(
                themeMode = theme,
                smoothMode = look == Look.SMOOTH,
                classicUi = classic,
                assetManager = LocalContext.current.assets
            ) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) { content() }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Bubble(text: String, mine: Boolean, photo: Brush? = null) {
        val colors = LocalWaColors.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(WuppRadius.Large))
                    .background(if (mine) colors.outgoingBubble else colors.incomingBubble)
                    .padding(if (photo != null) 3.dp else 0.dp)
            ) {
                if (photo != null) {
                    Box(
                        Modifier
                            .size(250.dp, 190.dp)
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(photo)
                    )
                }
                Text(
                    text,
                    color = colors.textPrimary,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                )
            }
        }
    }

    /** Header, messages and message bar put together the way ChatScreen does it. */
    @Composable
    private fun Chat(draft: String = "", badge: String = "12", menu: Boolean = false, scrolled: Boolean = false) {
        val colors = LocalWaColors.current
        val glass = rememberWuppBackdropState()
        // Scrolled: a photo under each bar, on a phone with a status bar and a gesture bar.
        val statusBar = if (scrolled) 32.dp else 0.dp
        val gestureBar = if (scrolled) 20.dp else 0.dp
        val headerEdge = statusBar + 56.dp
        val density = LocalDensity.current
        var barHeight by remember { mutableIntStateOf(0) }
        val barEdge = with(density) { barHeight.toDp() }
        val floating = glass.live && !classic
        val sunset = Brush.linearGradient(listOf(Color(0xFFFFE0A3), Color(0xFFF2765A), Color(0xFF5B3A8C)))
        val lake = Brush.linearGradient(listOf(Color(0xFF7FE3FF), Color(0xFF1E6BFF), Color(0xFF12B886)))
        val snow = Brush.verticalGradient(listOf(Color.White, Color(0xFFDDE9F5)))
        Box(Modifier.fillMaxSize().background(colors.chatCanvas)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (classic) Modifier else Modifier.wuppBackdropSource(glass))
                    .background(
                        Brush.linearGradient(
                            if (colors.isDark) listOf(Color(0xFF0B2B2A), Color(0xFF10131F), Color(0xFF3A1D3F))
                            else listOf(Color(0xFFBFE7DA), Color(0xFFF6EBD9), Color(0xFFF3C9C2))
                        )
                    )
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        // The chat's list ends at the phone's own navigation bar.
                        .padding(bottom = gestureBar)
                        .clipToBounds()
                        .then(
                            if (floating) {
                                Modifier
                            } else {
                                Modifier.scrollEdgeFade({ headerEdge }, { barEdge + gestureBar }, softEdges = look == Look.LIVE)
                            }
                        )
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .offset(y = if (scrolled) (-70).dp else 0.dp)
                ) {
                    Bubble("Sunset from the roof last night", mine = false, photo = sunset)
                    Bubble("That's unreal. Where was this?", mine = true)
                    Bubble("Top of the car park by the river, about ten minutes before it went dark", mine = false)
                    Bubble("Taking everyone there on Friday", mine = true)
                    Bubble("And this is the first snow", mine = true, photo = snow)
                    Bubble("Bring gloves this time, please", mine = false)
                    Bubble("I always do", mine = true, photo = if (scrolled) lake else null)
                }
            }
            if (floating) {
                SoftGlassHeaderEdge(glass, headerEdge)
                Box(Modifier.fillMaxSize().padding(bottom = gestureBar)) {
                    SoftGlassBarEdge(glass, barEdge, below = gestureBar, Modifier.align(Alignment.BottomCenter))
                }
            }
            WuppGlassTopBar(
                modifier = Modifier.padding(top = statusBar),
                backdropState = glass,
                classicMode = classic,
                showBottomDivider = false,
                floating = floating,
                height = 56.dp,
                leading = {
                    WuppGlassBackButton(
                        onClick = {},
                        contentDescription = "Back",
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        iconSize = 28.dp,
                        badge = badge,
                        backdropState = glass,
                        classicMode = classic
                    )
                    Column(Modifier.padding(start = 4.dp, end = 125.dp)) {
                        Text("Sara Malik", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("last seen today at 9:12", color = headerStatusColor(colors, onGlass = floating), fontSize = 13.sp, maxLines = 1)
                    }
                },
                trailing = {
                    WuppGlassCapsule(backdropState = glass, classicMode = classic) {
                        GlassCapsuleAction({}, "Video call", Icons.Rounded.Videocam, iconSize = 24.dp)
                        GlassCapsuleAction({}, "Voice call", Icons.Rounded.Call)
                        GlassCapsuleAction({}, "More", Icons.Rounded.MoreVert)
                    }
                }
            )
            if (menu) {
                // The menu's glass drawn in place: a popup can only be captured in software, which
                // can't run the glass shader.
                Column(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 62.dp, end = 12.dp)
                        .width(200.dp)
                        .glassMenuSurface(glass, RoundedCornerShape(WuppRadius.XLarge))
                        .padding(vertical = 8.dp)
                ) {
                    listOf(
                        "Search in chat" to Icons.Rounded.Search,
                        "Wallpaper" to Icons.Rounded.Wallpaper,
                        "Mentions" to Icons.Rounded.AlternateEmail,
                        "Clear chat" to Icons.Rounded.Delete
                    ).forEach { (label, icon) ->
                        DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = {})
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = gestureBar), horizontalAlignment = Alignment.End) {
                WuppGlassCircleButton(
                    onClick = {},
                    contentDescription = "Latest",
                    imageVector = Icons.Rounded.KeyboardDoubleArrowDown,
                    modifier = Modifier.padding(end = 12.dp, bottom = 12.dp),
                    size = GlassButtonSize,
                    backdropState = glass,
                    classicMode = classic
                )
                WuppGlassBottomBar(
                    modifier = Modifier.onSizeChanged { barHeight = it.height },
                    floating = floating,
                    backdropState = glass,
                    classicMode = classic
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (classic) {
                            Box(Modifier.size(GlassButtonSize), Alignment.Center) {
                                Icon(Icons.Rounded.Add, null, tint = colors.textPrimary, modifier = Modifier.size(28.dp))
                            }
                        } else {
                            WuppGlassCircleButton({}, "Attach", imageVector = Icons.Rounded.Add, size = GlassButtonSize, iconSize = 26.dp, backdropState = glass, classicMode = false)
                        }
                        WuppGlassField(
                            shape = RoundedCornerShape(WuppRadius.XXLarge),
                            flatColor = if (colors.isDark) colors.elevatedBar else Color(0xFFE9EDF0),
                            modifier = Modifier.weight(1f),
                            backdropState = glass,
                            classicMode = classic
                        ) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    draft.ifEmpty { "Message" },
                                    color = if (draft.isEmpty()) colors.textSecondary else colors.textPrimary,
                                    fontSize = 16.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Rounded.EmojiEmotions, null, tint = colors.textPrimary, modifier = Modifier.size(21.dp))
                            }
                        }
                        WuppGlassHoldButton({}, {}, backdropState = glass, classicMode = classic) {
                            Icon(Icons.Rounded.PhotoCamera, "Camera", tint = colors.textPrimary, modifier = Modifier.size(23.dp))
                        }
                        if (classic) {
                            Box(Modifier.size(GlassButtonSize), Alignment.Center) {
                                Icon(Icons.Rounded.Mic, null, tint = colors.textPrimary, modifier = Modifier.size(24.dp))
                            }
                        } else {
                            WuppGlassTintedCircle(colors.brightGreen, Modifier.size(GlassButtonSize), glass) {
                                Icon(Icons.Rounded.Mic, null, tint = colors.brightGreen.contrastingContentColor(), modifier = Modifier.size(23.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun chat() {
        show { Chat() }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/liquid_chat_$name.png")
    }

    @Test
    fun photosUnderBothBars() {
        assumeTrue(look == Look.LIVE)
        show { Chat(scrolled = true) }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/liquid_scrolled_$name.png")
    }

    @Test
    fun menuGlass() {
        assumeTrue(look == Look.LIVE)
        show { Chat(menu = true) }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/liquid_menu_$name.png")
    }

    @Test
    fun chatInArabicWithLargeTextAndALongDraft() {
        show(rtl = true, fontScale = 1.4f) {
            Chat(draft = "هل نلتقي عند النهر يوم الجمعة قبل الغروب بعشر دقائق؟", badge = "99+")
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/liquid_chat_ar_large_$name.png")
    }

    @Test
    fun switchesSlidersAndButtons() {
        show {
            val colors = LocalWaColors.current
            Column(
                Modifier.fillMaxSize().background(colors.appSurface).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                listOf(true to true, false to true, true to false, false to false).forEach { (on, enabled) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (on) "On" else "Off") + if (enabled) "" else ", can't change",
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        WuppSwitch(checked = on, onCheckedChange = {}, enabled = enabled)
                    }
                }
                WuppSlider(value = 0.35f, onValueChange = {})
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    WuppGlassCircleButton({}, "Edit", imageVector = Icons.Rounded.Edit, size = GlassButtonSize)
                    WuppGlassHoldButton({}, {}, fill = colors.accentGreen) {
                        Icon(Icons.Rounded.Add, null, tint = colors.accentGreen.contrastingContentColor())
                    }
                    WuppGlassCircleButton({}, "Call", imageVector = Icons.Rounded.Call, size = 54.dp, iconSize = 24.dp, tint = colors.accentGreen)
                }
                Row(
                    Modifier.fillMaxWidth().height(64.dp).background(Brush.horizontalGradient(listOf(Color.White, Color.Black))).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WuppGlassMediaButton({}) { Icon(Icons.Rounded.Close, null, tint = Color.White) }
                    WuppGlassMediaButton({}, fill = Color.White) { Icon(Icons.Rounded.Edit, null, tint = Color.Black) }
                    WuppGlassMediaButton({}, Modifier.width(150.dp), wide = true) {
                        Text("Reply…", color = Color.White, modifier = Modifier.padding(start = 16.dp))
                    }
                }
                Spacer(Modifier.height(1.dp))
            }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/liquid_controls_$name.png")
    }
}
