package com.wa.beastclient.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Loads a "file:" wallpaper picked in Wupp, off the main thread. Null when there is none. */
@Composable
fun rememberWallpaperBitmap(uri: String): ImageBitmap? {
    val path = uri.takeIf { it.startsWith("file:") }?.removePrefix("file:").orEmpty()
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = if (path.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val f = File(path)
                if (f.exists() && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
            }.getOrNull()
        }
    }
    return bitmap
}

/** True while a Home wallpaper is set, so the bars and rows above it turn see-through (#461). */
val LocalHomeWallpaperOn = staticCompositionLocalOf { false }

/** The Home wallpaper, darkened and blurred, filling its parent (#388). */
@Composable
fun BoxScope.HomeWallpaperLayer(uri: String, dim: Float, blurDp: Float) {
    val bitmap = rememberWallpaperBitmap(uri) ?: return
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .matchParentSize()
            .then(if (blurDp > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(blurDp.dp) else Modifier)
    )
    Box(modifier = Modifier.matchParentSize().background(Color.Black.copy(alpha = dim.coerceIn(0f, 0.8f))))
}

/** Pick, adjust or remove the Home wallpaper. */
@Composable
fun HomeWallpaperDialog(
    currentUri: String,
    dim: Float,
    blurDp: Float,
    onPick: (Uri) -> Unit,
    onRemove: () -> Unit,
    onDimChange: (Float) -> Unit,
    onBlurChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPick(uri)
    }
    val hasWallpaper = currentUri.startsWith("file:")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(stringResource(R.string.home_wallpaper_title), fontSize = WuppTextSize.TitleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(WuppRadius.Large))
                        .background(colors.appSurface)
                ) {
                    HomeWallpaperLayer(currentUri, dim, blurDp)
                    if (!hasWallpaper) {
                        Text(
                            text = stringResource(R.string.home_wallpaper_none),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall,
                            modifier = Modifier.align(androidx.compose.ui.Alignment.Center)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.home_wallpaper_choose), color = colors.accentGreen.contrastingContentColor(), maxLines = 1)
                    }
                    if (hasWallpaper) {
                        OutlinedButton(onClick = onRemove, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.home_wallpaper_remove), color = colors.textPrimary, maxLines = 1)
                        }
                    }
                }
                if (hasWallpaper) {
                    Text(stringResource(R.string.home_wallpaper_dim), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                    WuppSlider(value = dim, onValueChange = onDimChange, valueRange = 0f..0.8f)
                    Text(stringResource(R.string.home_wallpaper_blur), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        WuppSlider(value = blurDp, onValueChange = onBlurChange, valueRange = 0f..24f)
                    } else {
                        Text(stringResource(R.string.home_wallpaper_blur_unsupported), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_done), color = colors.accentGreen)
            }
        }
    )
}
