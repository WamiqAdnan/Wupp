package com.wa.beastclient.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppBubbleRadiusDp
import com.wa.beastclient.ui.theme.LocalWuppChatFontScale
import com.wa.beastclient.ui.theme.LocalWuppEmojiFontFamily
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** One button on a business message. [value] is the link, code or phone digits, by [kind]. */
@Immutable
internal data class InteractiveButton(val kind: Kind, val label: String, val value: String = "") {
    enum class Kind { REPLY, URL, COPY, CALL, OTHER }
}

@Immutable
internal data class InteractiveListRow(val title: String, val description: String = "")

@Immutable
internal data class InteractiveListSection(val title: String, val rows: List<InteractiveListRow>)

/** A "View options" list: the button's text (may be empty) and its sections. */
@Immutable
internal data class InteractiveOptionList(val button: String, val sections: List<InteractiveListSection>)

/**
 * What a business message with buttons shows: text, buttons, an options list and side-scrolling
 * cards. The bridge reads it from the message and the app stores it in
 * [ChatMessage.interactiveJson]. [needsPhone] means some of it can only be seen on the phone.
 */
@Immutable
internal data class InteractiveCard(
    val header: String = "",
    val body: String = "",
    val footer: String = "",
    val buttons: List<InteractiveButton> = emptyList(),
    val list: InteractiveOptionList? = null,
    val cards: List<InteractiveCard> = emptyList(),
    val needsPhone: Boolean = false
) {
    val isEmpty: Boolean
        get() = header.isEmpty() && body.isEmpty() && footer.isEmpty() && buttons.isEmpty() &&
            list == null && cards.isEmpty()
}

private const val MAX_BUTTONS = 12
private const val MAX_CARDS = 10

/** Reads the card the bridge stored. Bad or missing data gives null instead of a crash. */
internal fun parseInteractiveCard(json: String): InteractiveCard? {
    if (json.isBlank()) return null
    return runCatching { readCard(JSONObject(json), depth = 0) }.getOrNull()
}

private fun readCard(o: JSONObject, depth: Int): InteractiveCard = InteractiveCard(
    header = o.optString("header").trim(),
    body = o.optString("body").trim(),
    footer = o.optString("footer").trim(),
    buttons = o.optJSONArray("buttons").objects().mapNotNull(::readButton).take(MAX_BUTTONS),
    list = o.optJSONObject("list")?.let(::readList),
    cards = if (depth == 0) {
        o.optJSONArray("cards").objects().take(MAX_CARDS).map { readCard(it, depth + 1) }
    } else {
        emptyList()
    },
    needsPhone = o.optBoolean("needsPhone", false)
)

private fun readButton(o: JSONObject): InteractiveButton? {
    val label = o.optString("label").trim()
    if (label.isEmpty()) return null
    val value = o.optString("value").trim()
    // Checked again here: only links, codes and numbers that look right can be used.
    val kind = when (o.optString("kind")) {
        "reply" -> InteractiveButton.Kind.REPLY
        "url" -> if (isSafeWebLink(value)) InteractiveButton.Kind.URL else InteractiveButton.Kind.OTHER
        "copy" -> if (value.isNotEmpty()) InteractiveButton.Kind.COPY else InteractiveButton.Kind.OTHER
        "call" -> if (value.length in 5..20 && value.all { it in '0'..'9' }) InteractiveButton.Kind.CALL else InteractiveButton.Kind.OTHER
        else -> InteractiveButton.Kind.OTHER
    }
    val kept = when (kind) {
        InteractiveButton.Kind.URL, InteractiveButton.Kind.COPY, InteractiveButton.Kind.CALL -> value
        else -> ""
    }
    return InteractiveButton(kind, label, kept)
}

private fun readList(o: JSONObject): InteractiveOptionList? {
    val sections = o.optJSONArray("sections").objects().map { s ->
        InteractiveListSection(
            title = s.optString("title").trim(),
            rows = s.optJSONArray("rows").objects().mapNotNull { r ->
                val title = r.optString("title").trim()
                if (title.isEmpty()) null else InteractiveListRow(title, r.optString("description").trim())
            }
        )
    }.filter { it.rows.isNotEmpty() }
    if (sections.isEmpty()) return null
    return InteractiveOptionList(o.optString("button").trim(), sections)
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Plain web links only: http or https, with a host and no user name or password in them. */
internal fun isSafeWebLink(url: String): Boolean {
    if (url.isEmpty() || url.length > 2048 || url.any { it.isWhitespace() || it.isISOControl() }) return false
    val lower = url.lowercase(Locale.ROOT)
    val rest = when {
        lower.startsWith("https://") -> lower.removePrefix("https://")
        lower.startsWith("http://") -> lower.removePrefix("http://")
        else -> return false
    }
    val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    return authority.isNotEmpty() && '@' !in authority
}

/**
 * A business message with buttons (banks, shops, airlines, delivery services): its picture,
 * text, side-scrolling cards and buttons. Link buttons open the link, "Copy code" copies the
 * code and call buttons offer to call; none of these send anything to WhatsApp. Replies and
 * options lists are shown, and answered from the phone.
 */
@Composable
internal fun InteractiveMessageCard(
    msg: ChatMessage,
    card: InteractiveCard,
    isSelectionMode: Boolean,
    isDownloading: Boolean,
    downloadError: String?,
    onRequestDownload: () -> Unit,
    onAutoRequestDownload: () -> Unit,
    onOpenPicture: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongClick: () -> Unit,
    metaCluster: @Composable () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val fontScale = LocalWuppChatFontScale.current
    var openList by remember(msg.id) { mutableStateOf<InteractiveOptionList?>(null) }

    val onButton: (InteractiveButton) -> Unit = { button ->
        if (isSelectionMode) {
            onToggleSelect()
        } else {
            when (button.kind) {
                InteractiveButton.Kind.URL -> openLinkInWuppFirst(context, uriHandler, button.value)
                InteractiveButton.Kind.COPY -> copyInteractiveCode(context, button.label, button.value)
                InteractiveButton.Kind.CALL -> showPhoneNumberActions(context, button.value)
                InteractiveButton.Kind.REPLY -> showShortToast(context, R.string.interactive_reply_on_phone)
                InteractiveButton.Kind.OTHER -> showShortToast(context, R.string.interactive_button_on_phone)
            }
        }
    }
    val onListButton: (InteractiveOptionList) -> Unit = { list ->
        if (isSelectionMode) onToggleSelect() else openList = list
    }

    Column(modifier = Modifier.widthIn(min = 220.dp, max = 320.dp)) {
        if (msg.mimeType.startsWith("image/")) {
            InteractivePicture(
                msg = msg,
                isSelectionMode = isSelectionMode,
                isDownloading = isDownloading,
                downloadError = downloadError,
                onRequestDownload = onRequestDownload,
                onAutoRequestDownload = onAutoRequestDownload,
                onOpenPicture = onOpenPicture,
                onToggleSelect = onToggleSelect,
                onLongClick = onLongClick
            )
        }
        Column(
            modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (card.header.isNotEmpty()) {
                Text(
                    text = card.header,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (15.5f * fontScale).sp,
                    lineHeight = (20.5f * fontScale).sp
                )
            }
            if (card.body.isNotEmpty()) {
                InteractiveBodyText(text = card.body, fontScale = fontScale)
            }
            if (card.footer.isNotEmpty()) {
                Text(
                    text = card.footer,
                    color = colors.textSecondary,
                    fontSize = (13f * fontScale).sp,
                    lineHeight = (17f * fontScale).sp
                )
            }
            if (card.needsPhone || card.isEmpty) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.interactive_open_on_phone_note),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .padding(start = 7.dp, end = 6.dp, top = 2.dp, bottom = 3.dp)
        ) {
            metaCluster()
        }
        if (card.cards.isNotEmpty()) {
            InteractiveCarousel(
                cards = card.cards,
                onButton = onButton,
                onListButton = onListButton,
                onLongClick = onLongClick
            )
        }
        InteractiveButtons(
            buttons = card.buttons,
            list = card.list,
            onButton = onButton,
            onListButton = onListButton,
            onLongClick = onLongClick
        )
    }

    openList?.let { list ->
        InteractiveListDialog(list = list, onDismiss = { openList = null })
    }
}

/** The text, with the same *bold*, _italic_ and tappable links as a normal message. */
@Composable
private fun InteractiveBodyText(text: String, fontScale: Float) {
    val colors = LocalWaColors.current
    val linkColor = colors.accentGreen
    val codeBg = colors.elevatedBar.copy(alpha = 0.65f)
    val emojiFamily = LocalWuppEmojiFontFamily.current
    val styled = remember(text, linkColor, codeBg, emojiFamily) {
        formatWhatsAppBody(text = text, linkColor = linkColor, codeBg = codeBg).withEmojiFont(emojiFamily)
    }
    // Kept across recompositions so a link tap never reads an old layout.
    val layout = remember { arrayOfNulls<TextLayoutResult>(1) }
    Text(
        text = styled,
        color = colors.textPrimary,
        fontSize = (15.5f * fontScale).sp,
        lineHeight = (20.5f * fontScale).sp,
        onTextLayout = { layout[0] = it },
        modifier = Modifier.messageLinks(text = styled, layout = { layout[0] })
    )
}

/** The picture at the top: blurred preview until it's downloaded, then the real picture. */
@Composable
private fun InteractivePicture(
    msg: ChatMessage,
    isSelectionMode: Boolean,
    isDownloading: Boolean,
    downloadError: String?,
    onRequestDownload: () -> Unit,
    onAutoRequestDownload: () -> Unit,
    onOpenPicture: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val path = msg.localMediaPath.orEmpty()
    val file by produceState<File?>(initialValue = null, path) {
        value = if (path.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { File(path).takeIf { it.isFile && it.length() > 0L } }
        }
    }
    val downloaded = file
    // Follows the photo auto-download setting, like a normal photo.
    LaunchedEffect(msg.id, path.isBlank()) {
        if (path.isBlank() && !isDownloading && downloadError == null) onAutoRequestDownload()
    }
    val preview by produceState(initialValue = MediaThumbs.cachedBlurred(msg.id), msg.id, downloaded == null) {
        if (downloaded == null && value == null) {
            value = withContext(Dispatchers.IO) { MediaThumbs.loadBlurred(context, msg.id) }
        }
    }
    val ratio = if (msg.mediaWidth > 0 && msg.mediaHeight > 0) {
        (msg.mediaWidth.toFloat() / msg.mediaHeight.toFloat()).coerceIn(0.8f, 1.91f)
    } else {
        1.91f
    }
    // Corners follow the bubble, inset by its thin edge, like a photo with a caption.
    val corner = (LocalWuppBubbleRadiusDp.current - 3).coerceAtLeast(4).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(corner))
            .background(colors.elevatedBar)
            .combinedClickable(
                role = Role.Image,
                onClick = {
                    when {
                        isSelectionMode -> onToggleSelect()
                        downloaded != null -> onOpenPicture()
                        else -> onRequestDownload()
                    }
                },
                onLongClick = onLongClick
            )
    ) {
        if (downloaded != null) {
            coil3.compose.AsyncImage(
                model = downloaded,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            preview?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.interactive_download_picture),
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/** The buttons under the text, one per row, then the options-list button. */
@Composable
private fun InteractiveButtons(
    buttons: List<InteractiveButton>,
    list: InteractiveOptionList?,
    onButton: (InteractiveButton) -> Unit,
    onListButton: (InteractiveOptionList) -> Unit,
    onLongClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val dividerColor = colors.textSecondary.copy(alpha = 0.2f)
    buttons.forEach { button ->
        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)
        InteractiveButtonRow(
            icon = button.kind.icon(),
            label = button.label,
            onClick = { onButton(button) },
            onLongClick = onLongClick
        )
    }
    if (list != null) {
        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)
        InteractiveButtonRow(
            icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
            label = list.button.ifEmpty { stringResource(R.string.interactive_view_options) },
            onClick = { onListButton(list) },
            onLongClick = onLongClick
        )
    }
}

private fun InteractiveButton.Kind.icon(): ImageVector = when (this) {
    InteractiveButton.Kind.URL -> Icons.AutoMirrored.Rounded.OpenInNew
    InteractiveButton.Kind.COPY -> Icons.Rounded.ContentCopy
    InteractiveButton.Kind.CALL -> Icons.Rounded.Call
    InteractiveButton.Kind.REPLY -> Icons.AutoMirrored.Rounded.Reply
    InteractiveButton.Kind.OTHER -> Icons.Rounded.PhoneAndroid
}

@Composable
private fun InteractiveButtonRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accentGreen,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = colors.accentGreen,
            fontSize = WuppTextSize.Body,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

/**
 * Side-scrolling cards. A plain scrolling row (not a lazy list): there are at most ten, and a
 * reply bubble measures its content's natural width, which lazy lists can't report.
 */
@Composable
private fun InteractiveCarousel(
    cards: List<InteractiveCard>,
    onButton: (InteractiveButton) -> Unit,
    onListButton: (InteractiveOptionList) -> Unit,
    onLongClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val shape = RoundedCornerShape(WuppRadius.Medium)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        cards.forEach { item ->
            Column(
                modifier = Modifier
                    .width(210.dp)
                    .clip(shape)
                    .border(0.8.dp, colors.textSecondary.copy(alpha = 0.25f), shape)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (item.header.isNotEmpty()) {
                        Text(
                            text = item.header,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = WuppTextSize.Body,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.body.isNotEmpty()) {
                        Text(
                            text = item.body,
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.footer.isNotEmpty()) {
                        Text(
                            text = item.footer,
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                InteractiveButtons(
                    buttons = item.buttons,
                    list = item.list,
                    onButton = onButton,
                    onListButton = onListButton,
                    onLongClick = onLongClick
                )
            }
        }
    }
}

/** The options of a list, to read. Picking one is done on the phone. */
@Composable
private fun InteractiveListDialog(list: InteractiveOptionList, onDismiss: () -> Unit) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = list.button.ifEmpty { stringResource(R.string.interactive_view_options) },
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                list.sections.forEach { section ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (section.title.isNotEmpty()) {
                            Text(
                                text = section.title,
                                color = colors.accentGreen,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = WuppTextSize.Label
                            )
                        }
                        section.rows.forEach { row ->
                            Column {
                                Text(text = row.title, color = colors.textPrimary, fontSize = WuppTextSize.Body)
                                if (row.description.isNotEmpty()) {
                                    Text(
                                        text = row.description,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.BodySmall
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.interactive_pick_on_phone),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.accentGreen)
            }
        },
        containerColor = colors.elevatedBar
    )
}

/**
 * Copies a code from a "Copy code" button. Marked as sensitive, so Android hides it in the
 * clipboard preview (these are often one-time passwords). Nothing is sent anywhere.
 */
private fun copyInteractiveCode(context: Context, label: String, code: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, code)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    runCatching { clipboard.setPrimaryClip(clip) }
    // Android 13 and newer show their own "copied" message.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        showShortToast(context, R.string.interactive_code_copied)
    }
}

private fun showShortToast(context: Context, @StringRes resId: Int) {
    Toast.makeText(context, appString(resId), Toast.LENGTH_SHORT).show()
}
