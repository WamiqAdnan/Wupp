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
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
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
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.components.WuppGlassTopBar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import com.wa.beastclient.R
import com.wa.beastclient.ui.components.DoodleBackground
import com.wa.beastclient.ui.components.DoodleTiles
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/**
 * Screenshots for posts about Wupp (LinkedIn and the like): the real chat rows, bubbles, bars
 * and doodle, filled with made-up people, in Light, Dark and AMOLED, plus a square cover with
 * three phones. No real account, chat or official branding ends up in them.
 *
 * Refresh them with:
 *   gradle :app:testDebugUnitTest --tests "*ShareShowcaseScreenshotTest" -Proborazzi.record=true
 * and pick up app/build/outputs/roborazzi/share_*.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ShareShowcaseScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private companion object {
        /** 4 Dec 2026, 14:00 UTC; every time on screen is relative to it. */
        const val NOW = 1_796_392_800_000L
        const val MIN = 60_000L
    }

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        // The doodle is drawn ahead of time, as the app does at start.
        DoodleTiles.get(3f)
    }

    private val typingByJid = HashMap<String, String>()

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

    private fun msg(
        id: String,
        body: String,
        minutesAgo: Long,
        fromMe: Boolean,
        status: String = "READ",
        edited: Boolean = false,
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
        quotedId = quoted?.let { "q_$id" },
        quotedSender = quoted?.let { "Sara Malik" },
        quotedBody = quoted
    )

    private val conversation by lazy {
        listOf(
            msg("1", "Hey! Are we still on for dinner tonight?", 40, fromMe = false),
            msg("2", "Yes! Booked a table at the new place downtown 🍜", 38, fromMe = true),
            msg("3", "Perfect. Can we make it 7 instead of 6:30?", 30, fromMe = false, edited = true),
            msg("4", "No problem, 7 works 👍", 20, fromMe = true, quoted = "Can we make it 7 instead of 6:30?"),
            msg("5", "You're the best", 6, fromMe = false),
            msg("6", "🎉", 3, fromMe = false),
            msg("7", "See you at 7 then", 2, fromMe = true, status = "DELIVERED")
        )
    }

    private val chatList by lazy {
        listOf(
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
    }

    /** An open chat: glass header, bubbles over the doodle, the message bar. */
    @Composable
    private fun ChatShot(mode: WuppThemeMode) {
        WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
            val colors = LocalWaColors.current
            DoodleBackground(
                modifier = Modifier.fillMaxSize(),
                wallpaperUriOverride = "",
                wallpaperDimOverride = 0f,
                showDoodleOverride = true
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(24.dp))
                        WuppGlassTopBar(
                            leading = {
                                ContactAvatar(jid = "sara.malik@s.whatsapp.net", avatarPath = null, isGroup = false, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Sara Malik", color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Text("online", color = colors.brightGreen, fontSize = 12.sp)
                                }
                            }
                        )
                        Spacer(Modifier.weight(1f))
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { DateHeaderPill(timestamp = NOW) }
                            conversation.forEachIndexed { i, m ->
                                val prev = conversation.getOrNull(i - 1)
                                val next = conversation.getOrNull(i + 1)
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
                        MessageBar()
                    }
                }
            }
        }
    }

    @Composable
    private fun MessageBar() {
        val colors = LocalWaColors.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Add, null, tint = colors.textPrimary, modifier = Modifier.padding(5.dp).size(28.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.incomingBubble)
                    .padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Message", color = colors.textSecondary, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.EmojiEmotions, null, tint = colors.textPrimary.copy(alpha = 0.86f), modifier = Modifier.size(21.dp))
            }
            Icon(Icons.Rounded.PhotoCamera, null, tint = colors.textPrimary, modifier = Modifier.padding(7.dp).size(24.dp))
            Icon(Icons.Rounded.Mic, null, tint = colors.textPrimary, modifier = Modifier.padding(7.dp).size(24.dp))
        }
    }

    /** The chat list with the glass bottom bar. */
    @Composable
    private fun ChatsShot(mode: WuppThemeMode) {
        WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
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
                    chatList.forEach {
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

    /** A phone outline with [content] drawn at real phone size, then shrunk by [scale]. */
    @Composable
    private fun Phone(scale: Float, content: @Composable () -> Unit) {
        val w = 380.dp
        val h = 800.dp
        Box(
            modifier = Modifier
                .size(w * scale + 10.dp, h * scale + 10.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF111316))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(30.dp))
                .padding(5.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(w * scale, h * scale)
                    .clip(RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(w, h)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                ) { content() }
            }
        }
    }

    private fun shot(name: String, qualifiers: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        composeRule.setContent(content)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/share_$name.png")
    }

    @Test fun chatLight() = shot("chat_light", PHONE) { ChatShot(WuppThemeMode.LIGHT) }
    @Test fun chatDark() = shot("chat_dark", PHONE) { ChatShot(WuppThemeMode.DARK) }
    @Test fun chatAmoled() = shot("chat_amoled", PHONE) { ChatShot(WuppThemeMode.AMOLED) }
    @Test fun chatsDark() = shot("chats_dark", PHONE) { ChatsShot(WuppThemeMode.DARK) }
    @Test fun chatsLight() = shot("chats_light", PHONE) { ChatsShot(WuppThemeMode.LIGHT) }

    /** A square cover for the feed: name, one line, and the three themes side by side. */
    @Test
    fun cover() = shot("cover", "en-w400dp-h400dp-xxhdpi") {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0E1A17), Color(0xFF07100E)))),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(R.drawable.wupp_logo),
                        contentDescription = null,
                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Text("Wupp", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Your chats on a second Android phone.\nFast, private, open source.",
                    color = Color(0xCCFFFFFF),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    Phone(0.28f) { ChatShot(WuppThemeMode.LIGHT) }
                    Phone(0.32f) { ChatShot(WuppThemeMode.DARK) }
                    Phone(0.28f) { ChatShot(WuppThemeMode.AMOLED) }
                }
            }
        }
    }
}

private const val PHONE = "en-w411dp-h891dp-xxhdpi"
