package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.theme.LocalWaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

data class ChatWallpaperPreset(
    val id: String,
    @androidx.annotation.StringRes val labelRes: Int,
    val topColor: Color,
    val bottomColor: Color
) {
    val storageUri: String get() = "preset:$id"
    val label: String get() = appString(labelRes)
}

val ChatWallpaperPresets: List<ChatWallpaperPreset> = listOf(
    ChatWallpaperPreset("midnight_slate", R.string.doodle_background_preset_midnight_slate, Color(0xFF0D1520), Color(0xFF172638)),
    ChatWallpaperPreset("deep_emerald", R.string.theme_picker_emerald, Color(0xFF071B15), Color(0xFF0F3126)),
    ChatWallpaperPreset("obsidian", R.string.doodle_background_preset_obsidian, Color(0xFF050507), Color(0xFF111218)),
    ChatWallpaperPreset("ocean_teal", R.string.home_accent_style_ocean_label, Color(0xFF081D24), Color(0xFF103744)),
    ChatWallpaperPreset("lavender_dusk", R.string.doodle_background_preset_lavender_dusk, Color(0xFF1A1427), Color(0xFF2B2040)),
    ChatWallpaperPreset("warm_sand", R.string.doodle_background_preset_warm_sand, Color(0xFFEDE4D7), Color(0xFFDCD0BE))
)

fun describeChatWallpaper(uri: String): String = when {
    uri.isBlank() -> appString(R.string.doodle_background_default_doodle)
    uri.startsWith("file:") -> appString(R.string.doodle_background_custom_photo)
    uri.startsWith("preset:") -> {
        val id = uri.removePrefix("preset:")
        ChatWallpaperPresets.firstOrNull { it.id == id }?.label ?: appString(R.string.doodle_background_preset)
    }
    else -> appString(R.string.doodle_background_default_doodle)
}

fun copyCustomWallpaperImage(
    context: Context,
    sourceUri: Uri,
    keepFilePaths: Set<String> = emptySet()
): String? {
    return runCatching {
        val resolver = context.applicationContext.contentResolver
        val dir = File(context.applicationContext.filesDir, "wallpapers").apply { mkdirs() }
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, boundsOpts)
        }
        val maxDim = 1920
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = resolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: return null

        val orientation = resolver.openInputStream(sourceUri)?.use { input ->
            runCatching {
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }

        val scale = max(bitmap.width, bitmap.height).let { largest ->
            if (largest > maxDim) maxDim.toFloat() / largest.toFloat() else 1f
        }
        if (scale < 1f) {
            val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }

        val outFile = File(dir, "chat_bg_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()

        dir.listFiles()?.forEach { f ->
            if (f.name != outFile.name && f.name.startsWith("chat_bg_") && f.absolutePath !in keepFilePaths) {
                f.delete()
            }
        }
        "file:${outFile.absolutePath}"
    }.getOrNull()
}

/**
 * Renders either the built-in vector line-art wallpaper, a curated preset gradient,
 * or a user-chosen custom background photo with optional dimming overlay.
 */
@Composable
fun DoodleBackground(
    modifier: Modifier = Modifier,
    wallpaperUriOverride: String? = null,
    wallpaperDimOverride: Float? = null,
    showDoodleOverride: Boolean? = null,
    wallpaperScaleOverride: Float? = null,
    wallpaperOffsetXOverride: Float? = null,
    wallpaperOffsetYOverride: Float? = null,
    backdropState: WuppBackdropState? = null,
    content: @Composable () -> Unit
) {
    val colors = LocalWaColors.current
    val stealth by StealthMatrixManager.config.collectAsStateWithLifecycle()
    val wallpaperUri = wallpaperUriOverride ?: stealth.chatWallpaperUri
    val wallpaperDim = (wallpaperDimOverride ?: stealth.chatWallpaperDim).coerceIn(0f, 0.75f)
    val showDoodle = showDoodleOverride ?: stealth.chatWallpaperShowDoodle
    val wallpaperScale = (wallpaperScaleOverride ?: stealth.chatWallpaperScale).coerceIn(1f, 3f)
    val wallpaperOffsetX = (wallpaperOffsetXOverride ?: stealth.chatWallpaperOffsetX).coerceIn(-1f, 1f)
    val wallpaperOffsetY = (wallpaperOffsetYOverride ?: stealth.chatWallpaperOffsetY).coerceIn(-1f, 1f)
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val customFilePath = remember(wallpaperUri) {
        if (wallpaperUri.startsWith("file:")) wallpaperUri.removePrefix("file:") else ""
    }
    // The decoded photo is kept in memory, so opening the next chat shows it on the first
    // frame instead of a plain background that the photo pops into a moment later.
    val customBitmap by produceState(
        initialValue = WallpaperBitmapCache.get(customFilePath),
        key1 = customFilePath
    ) {
        if (customFilePath.isBlank()) {
            value = null
            return@produceState
        }
        WallpaperBitmapCache.get(customFilePath)?.let {
            value = it
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(customFilePath)
                if (f.exists() && f.length() > 0L) {
                    BitmapFactory.decodeFile(f.absolutePath)?.also { it.prepareToDraw() }?.asImageBitmap()
                } else null
            }.getOrNull()
        }
        if (decoded != null) WallpaperBitmapCache.put(customFilePath, decoded)
        value = decoded
    }

    val preset = remember(wallpaperUri) {
        if (wallpaperUri.startsWith("preset:")) {
            val id = wallpaperUri.removePrefix("preset:")
            ChatWallpaperPresets.firstOrNull { it.id == id }
        } else null
    }

    // The doodle tile is rendered once per screen density, off the main thread, and tinted here
    // for the theme (B6.1). Until it's ready (only the very first chat after launch) the plain
    // canvas color shows.
    val density = LocalDensity.current.density
    val doodleTile by produceState(initialValue = DoodleTiles.peek(density), key1 = density) {
        if (value == null) value = withContext(Dispatchers.Default) { DoodleTiles.get(density) }
    }
    val doodleArgb = colors.doodleColor.copy(alpha = colors.doodleTintAlpha.coerceIn(0f, 1f)).toArgb()
    val doodlePaint = remember(doodleTile, doodleArgb) {
        doodleTile?.let { DoodlePattern.paintFor(it, doodleArgb) }
    }
    val drawDoodle: DrawScope.() -> Unit = remember(doodlePaint) {
        {
            doodlePaint?.let { paint ->
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            }
        }
    }
    Box(modifier = modifier.background(colors.chatCanvas)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                // Its own layer (B6.3): scrolling the messages on top never redraws the wallpaper.
                .graphicsLayer()
                .onSizeChanged { canvasSize = it }
                .then(if (backdropState != null) Modifier.wuppBackdropSource(backdropState) else Modifier)
                .background(colors.chatCanvas)
        ) {
            when {
                customBitmap != null -> {
                    Image(
                        bitmap = customBitmap!!,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = wallpaperScale
                                scaleY = wallpaperScale
                                translationX = wallpaperOffsetX * canvasSize.width.toFloat()
                                translationY = wallpaperOffsetY * canvasSize.height.toFloat()
                            }
                    )
                    if (wallpaperDim > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = wallpaperDim))
                        )
                    }
                }
                preset != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(preset.topColor, preset.bottomColor)))
                    )
                    if (showDoodle) {
                        ComposeCanvas(modifier = Modifier.fillMaxSize(), onDraw = drawDoodle)
                    }
                }
                // A custom photo still loading: plain canvas, so the doodle never flashes under it.
                customFilePath.isNotBlank() -> Unit
                // The default: the doodle over the theme's chat canvas. A custom photo (above)
                // always shows on its own, with no doodle over it.
                else -> {
                    ComposeCanvas(modifier = Modifier.fillMaxSize(), onDraw = drawDoodle)
                }
            }
        }
        content()
    }
}

/** The last custom wallpaper photo, decoded. One entry: there's only one wallpaper at a time. */
private object WallpaperBitmapCache {
    private var path: String = ""
    private var bitmap: ImageBitmap? = null

    @Synchronized
    fun get(filePath: String): ImageBitmap? = if (filePath.isNotBlank() && filePath == path) bitmap else null

    @Synchronized
    fun put(filePath: String, bmp: ImageBitmap) {
        path = filePath
        bitmap = bmp
    }
}
