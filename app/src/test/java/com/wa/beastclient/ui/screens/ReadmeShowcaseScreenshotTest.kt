package com.wa.beastclient.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.components.GlassButtonSize
import com.wa.beastclient.ui.components.GlassCapsuleAction
import com.wa.beastclient.ui.components.WuppGlassBackButton
import com.wa.beastclient.ui.components.WuppGlassCapsule
import com.wa.beastclient.ui.components.WuppGlassCircleButton
import com.wa.beastclient.ui.components.WuppGlassField
import com.wa.beastclient.ui.components.WuppGlassHoldButton
import com.wa.beastclient.ui.components.WuppGlassTintedCircle
import com.wa.beastclient.ui.components.rememberWuppBackdropState
import com.wa.beastclient.ui.components.wuppBackdropSource
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.components.WuppGlassTopBar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/**
 * The README screenshots: real Wupp chat rows, bubbles and bars filled with made-up people,
 * so no real account or chat ever ends up in the repo. Rendered in dark and light.
 *
 * Refresh them with:
 *   gradle :app:testDebugUnitTest --tests "*ReadmeShowcaseScreenshotTest" -Proborazzi.record=true
 * then copy app/build/outputs/roborazzi/readme_*.png into assets/screenshots/.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ReadmeShowcaseScreenshotTest(private val dark: Boolean) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(true), arrayOf<Any>(false))

        /** 4 Dec 2026, 14:00 UTC; every time on screen is relative to it. */
        private const val NOW = 1_796_392_800_000L
        private const val MIN = 60_000L
    }

    private val theme get() = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT
    private val suffix get() = if (dark) "dark" else "light"

    @Before
    fun fixClock() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        RuntimeEnvironment.setQualifiers("en-w411dp-h891dp-xxhdpi")
    }

    private fun chat(
        name: String,
        preview: String,
        minutesAgo: Long,
        unread: Int = 0,
        group: Boolean = false,
        pinned: Boolean = false,
        muted: Boolean = false,
        fromMe: Boolean = false,
        status: String = "READ",
        sender: String = "",
        type: String = "TEXT",
        typing: String = ""
    ) = ChatEntity(
        jid = name.lowercase().replace(' ', '.') + if (group) "@g.us" else "@s.whatsapp.net",
        name = name,
        isGroup = group,
        isPinned = pinned,
        isMuted = muted,
        unreadCount = unread,
        lastMessagePreview = preview,
        lastMessageType = type,
        lastMessageStatus = status,
        lastMessageTimestamp = NOW - minutesAgo * MIN,
        lastMessageSenderName = sender,
        lastMessageFromMe = fromMe
    ).also { typingByJid[it.jid] = typing }

    /** Typing lives in memory since Part A3.6, so the rows get it passed in. */
    private val typingByJid = HashMap<String, String>()

    @Test
    fun chatsList() {
        val chats = listOf(
            chat("Sara Malik", "See you at 7 then 🎉", 2, unread = 2, pinned = true),
            chat("Weekend Hikers", "Trail map for Saturday 🗺️", 9, unread = 5, group = true, sender = "Omar"),
            chat("Leo", "", 14, typing = "composing"),
            chat("Mom", "Call me when you're free ❤️", 38),
            chat("Design Team", "New mockups are up", 61, group = true, muted = true, sender = "Priya"),
            chat("Daniel Kim", "Sounds good 👍", 120, fromMe = true),
            chat("Book Club", "Next pick: The Martian", 260, group = true, sender = "Ana"),
            chat("Aisha", "🎤 Voice message", 400, type = "PTT"),
            chat("Noah", "Thanks for the photos!", 900, fromMe = true, status = "DELIVERED")
        )
        composeRule.setContent {
            WuppTheme(themeMode = theme, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                Box(modifier = Modifier.fillMaxSize().background(colors.appSurface)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(36.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Chats", color = colors.textPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "● Live",
                                color = colors.brightGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.brightGreen.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        IosInlineSearchBar(query = "", onQueryChange = {}, placeholder = "Search chats or contacts…")
                        Spacer(Modifier.height(4.dp))
                        chats.forEach {
                            ChatListRow(
                                chat = it,
                                onAvatarClick = {},
                                onRowClick = {},
                                live = com.wa.beastclient.ui.components.ChatRowLive(typing = typingByJid[it.jid].orEmpty())
                            )
                        }
                    }
                    WuppGlassNavBar(
                        currentTab = 0,
                        unreadChatsCount = 3,
                        onSelectTab = {},
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/readme_chats_$suffix.png")
    }

    private fun msg(
        id: String,
        body: String,
        minutesAgo: Long,
        fromMe: Boolean,
        status: String = "READ",
        edited: Boolean = false,
        deleted: Boolean = false,
        quoted: String? = null
    ) = MessageEntity(
        id = id,
        chatJid = "sara.malik@s.whatsapp.net",
        senderJid = if (fromMe) "me@s.whatsapp.net" else "sara.malik@s.whatsapp.net",
        senderName = if (fromMe) "" else "Sara Malik",
        isFromMe = fromMe,
        timestamp = NOW - minutesAgo * MIN,
        body = body,
        deliveryStatus = status,
        isEdited = edited,
        isDeletedBySender = deleted,
        deletedAt = if (deleted) NOW - (minutesAgo - 1) * MIN else 0L,
        quotedId = quoted?.let { "q_$id" },
        quotedSender = quoted?.let { "Sara Malik" },
        quotedBody = quoted
    )

    @Test
    fun chatScreen() {
        val messages = listOf(
            msg("1", "Hey! Are we still on for dinner tonight?", 40, fromMe = false),
            msg("2", "Yes! Booked a table at the new place downtown 🍜", 38, fromMe = true),
            msg("3", "Perfect. Can we make it 7 instead of 6:30?", 30, fromMe = false, edited = true),
            msg("4", "Running a bit late from work, sorry", 29, fromMe = false, deleted = true),
            msg("5", "No problem, 7 works 👍", 20, fromMe = true, quoted = "Can we make it 7 instead of 6:30?"),
            msg("6", "🎉", 3, fromMe = false),
            msg("7", "See you at 7 then", 2, fromMe = true, status = "DELIVERED")
        )
        composeRule.setContent {
            WuppTheme(themeMode = theme, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                val glass = rememberWuppBackdropState()
                Box(modifier = Modifier.fillMaxSize().background(colors.chatCanvas)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        WuppGlassTopBar(
                            showBottomDivider = false,
                            height = 56.dp,
                            leading = {
                                WuppGlassBackButton({}, "Back", backdropState = glass)
                                Spacer(Modifier.width(8.dp))
                                ContactAvatar(jid = "sara.malik@s.whatsapp.net", avatarPath = null, isGroup = false, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Sara Malik", color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Text("online", color = colors.brightGreen, fontSize = 12.sp)
                                }
                            },
                            trailing = {
                                WuppGlassCapsule(backdropState = glass) {
                                    GlassCapsuleAction({}, "Video call", Icons.Rounded.Videocam, iconSize = 24.dp)
                                    GlassCapsuleAction({}, "Voice call", Icons.Rounded.Call)
                                    GlassCapsuleAction({}, "More", Icons.Rounded.MoreVert)
                                }
                            }
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth().wuppBackdropSource(glass).padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            DateHeaderPill(timestamp = NOW)
                            messages.forEachIndexed { i, m ->
                                val prev = messages.getOrNull(i - 1)
                                val next = messages.getOrNull(i + 1)
                                MessageBubbleRow(
                                    msg = m,
                                    isGroup = false,
                                    showTail = next == null || next.isFromMe != m.isFromMe,
                                    isFirstInCluster = prev == null || prev.isFromMe != m.isFromMe,
                                    ghostPlayedActive = false,
                                    reactionBadgeText = if (m.id == "2") "❤️ 1" else "",
                                    onClickEditBadge = {},
                                    onManualSendPlayedReceipt = {},
                                    onOpenMedia = {},
                                    onLongPress = {}
                                )
                            }
                        }
                    }
                    // Message bar, drawn like the real one: (+), message box with sticker, camera, mic.
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WuppGlassCircleButton({}, "Attach", imageVector = Icons.Rounded.Add, size = GlassButtonSize, iconSize = 26.dp, backdropState = glass)
                        WuppGlassField(
                            shape = RoundedCornerShape(22.dp),
                            flatColor = colors.elevatedBar,
                            modifier = Modifier.weight(1f),
                            backdropState = glass
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(40.dp).padding(start = 14.dp, end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Message", color = colors.textSecondary, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                Icon(Icons.Rounded.EmojiEmotions, null, tint = colors.textPrimary.copy(alpha = 0.86f), modifier = Modifier.size(21.dp))
                            }
                        }
                        WuppGlassHoldButton({}, {}, backdropState = glass) {
                            Icon(Icons.Rounded.PhotoCamera, null, tint = colors.textPrimary, modifier = Modifier.size(23.dp))
                        }
                        WuppGlassTintedCircle(colors.brightGreen, Modifier.size(GlassButtonSize), glass) {
                            Icon(Icons.Rounded.Mic, null, tint = colors.brightGreen.contrastingContentColor(), modifier = Modifier.size(23.dp))
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/readme_chat_$suffix.png")
    }
}
