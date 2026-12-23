package com.wa.beastclient.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.ui.screens.cachedMediaPreviewBitmap
import com.wa.beastclient.ui.screens.prewarmMediaPreviewBitmap
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The GIFs already in your chats, newest first. Tapping one sends it again. */
@Composable
internal fun GifPanel(
    gifs: List<ChatMessage>,
    colors: WaColors,
    onGifSelected: (ChatMessage) -> Unit,
    modifier: Modifier = Modifier
) {
    if (gifs.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Text(
                text = stringResource(R.string.gif_panel_empty_title),
                color = colors.textPrimary,
                fontSize = WuppTextSize.BodyLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.gif_panel_empty_hint),
                color = colors.textSecondary,
                fontSize = WuppTextSize.BodySmall,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(gifs, key = { it.id }) { gif ->
            val path = gif.localMediaPath.orEmpty()
            val preview by produceState<ImageBitmap?>(cachedMediaPreviewBitmap(path, isVideo = true), path) {
                if (value == null) {
                    value = withContext(Dispatchers.IO) { prewarmMediaPreviewBitmap(path, isVideo = true) }
                }
            }
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(WuppRadius.Medium))
                    .background(colors.quotedBg)
                    .clickable(onClickLabel = stringResource(R.string.gif_panel_send)) { onGifSelected(gif) }
            ) {
                preview?.let {
                    Image(
                        bitmap = it,
                        contentDescription = "GIF",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
