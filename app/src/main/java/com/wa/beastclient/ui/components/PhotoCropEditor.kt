package com.wa.beastclient.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Crop frame in image fractions (0..1 on each axis). */
internal data class CropFrame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Aspect presets for the crop frame; null ratio = free. */
internal enum class CropAspect(val ratio: Float?, val label: String?) {
    FREE(null, null),
    SQUARE(1f, "1:1"),
    FOUR_THREE(4f / 3f, "4:3"),
    THREE_FOUR(3f / 4f, "3:4"),
    SIXTEEN_NINE(16f / 9f, "16:9")
}

private const val MIN_CROP_FRACTION = 0.08f

/**
 * Largest centred frame with the given width/height [ratio] on an image whose width/height is
 * [imageAspect]. A null ratio gives the whole image.
 */
internal fun defaultCropFrame(imageAspect: Float, ratio: Float?): CropFrame {
    if (ratio == null || imageAspect <= 0f || ratio <= 0f) return CropFrame(0f, 0f, 1f, 1f)
    // In image fractions, height = width * imageAspect / ratio.
    val k = imageAspect / ratio
    var w = 1f
    var h = w * k
    if (h > 1f) {
        h = 1f
        w = h / k
    }
    val left = (1f - w) / 2f
    val top = (1f - h) / 2f
    return CropFrame(left, top, left + w, top + h)
}

/** Moves the whole frame by a fraction of the image, keeping its size and staying inside. */
internal fun moveCropFrame(f: CropFrame, dx: Float, dy: Float): CropFrame {
    val nx = (f.left + dx).coerceIn(0f, 1f - f.width)
    val ny = (f.top + dy).coerceIn(0f, 1f - f.height)
    return CropFrame(nx, ny, nx + f.width, ny + f.height)
}

/**
 * Drags one corner (0 = top-left, 1 = top-right, 2 = bottom-left, 3 = bottom-right) to (x, y)
 * while the opposite corner stays put. With a [ratio], the frame keeps that shape.
 */
internal fun resizeCropFrame(
    f: CropFrame,
    corner: Int,
    x: Float,
    y: Float,
    ratio: Float?,
    imageAspect: Float
): CropFrame {
    val leftSide = corner == 0 || corner == 2
    val topSide = corner == 0 || corner == 1
    val ax = if (leftSide) f.right else f.left
    val ay = if (topSide) f.bottom else f.top
    val maxW = if (leftSide) ax else 1f - ax
    val maxH = if (topSide) ay else 1f - ay

    val w: Float
    val h: Float
    if (ratio == null || imageAspect <= 0f) {
        w = (if (leftSide) ax - x else x - ax).coerceIn(MIN_CROP_FRACTION.coerceAtMost(maxW), maxW)
        h = (if (topSide) ay - y else y - ay).coerceIn(MIN_CROP_FRACTION.coerceAtMost(maxH), maxH)
    } else {
        val k = imageAspect / ratio
        val wantW = if (leftSide) ax - x else x - ax
        val limitW = minOf(maxW, maxH / k)
        val minW = maxOf(MIN_CROP_FRACTION, MIN_CROP_FRACTION / k).coerceAtMost(limitW)
        w = wantW.coerceIn(minW, limitW)
        h = w * k
    }
    val left = if (leftSide) ax - w else ax
    val top = if (topSide) ay - h else ay
    return CropFrame(left, top, left + w, top + h)
}

private fun decodeForCrop(file: File): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

private fun rotateClockwise(src: Bitmap): Bitmap =
    runCatching {
        Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(90f) }, true)
    }.getOrDefault(src)

private suspend fun writeCroppedJpeg(context: Context, src: Bitmap, frame: CropFrame): File? =
    withContext(Dispatchers.Default) {
        runCatching {
            val x = (frame.left * src.width).toInt().coerceIn(0, src.width - 1)
            val y = (frame.top * src.height).toInt().coerceIn(0, src.height - 1)
            val w = (frame.width * src.width).toInt().coerceIn(1, src.width - x)
            val h = (frame.height * src.height).toInt().coerceIn(1, src.height - y)
            val cropped = Bitmap.createBitmap(src, x, y, w, h)
            val out = File(context.cacheDir, "wupp_crop_${System.currentTimeMillis()}.jpg")
            FileOutputStream(out).use { cropped.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            if (cropped !== src) cropped.recycle()
            out.takeIf { it.length() > 0L }
        }.getOrNull()
    }

/**
 * Full-screen crop and rotate step for a photo before sending (#348). Writes the result to a
 * new JPEG in the cache and hands it back; the original file is never changed.
 */
@Composable
fun PhotoCropDialog(
    sourceFile: File,
    onCancel: () -> Unit,
    onDone: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var bitmap by remember(sourceFile.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var imageBitmap by remember(sourceFile.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    var aspect by remember { mutableStateOf(CropAspect.FREE) }
    var frame by remember { mutableStateOf(CropFrame(0f, 0f, 1f, 1f)) }
    var saving by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(sourceFile.absolutePath) {
        val decoded = withContext(Dispatchers.IO) { decodeForCrop(sourceFile) }
        if (decoded == null) {
            onCancel()
        } else {
            bitmap = decoded
            imageBitmap = decoded.asImageBitmap()
        }
    }

    val bmp = bitmap
    val imageAspect = if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height else 1f

    // Where the image sits inside the editing area (fit, centred, with a margin for the handles).
    val marginPx = with(density) { 22.dp.toPx() }
    val imageRect: Rect = remember(boxSize, bmp?.width, bmp?.height) {
        if (bmp == null || boxSize.width <= 0 || boxSize.height <= 0) {
            Rect.Zero
        } else {
            val availW = boxSize.width - 2 * marginPx
            val availH = boxSize.height - 2 * marginPx
            val scale = minOf(availW / bmp.width, availH / bmp.height)
            val w = bmp.width * scale
            val h = bmp.height * scale
            val left = (boxSize.width - w) / 2f
            val top = (boxSize.height - h) / 2f
            Rect(left, top, left + w, top + h)
        }
    }
    val latestRect by rememberUpdatedState(imageRect)
    val latestAspect by rememberUpdatedState(aspect)
    val latestImageAspect by rememberUpdatedState(imageAspect)
    val touchSlopPx = with(density) { 28.dp.toPx() }

    Dialog(
        onDismissRequest = { if (!saving) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CropRoundButton(onClick = { if (!saving) onCancel() }) {
                    Icon(Icons.Rounded.Close, contentDescription = appString(R.string.common_cancel), tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = appString(R.string.crop_editor_title),
                    color = Color.White,
                    fontSize = WuppTextSize.Title,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                CropRoundButton(
                    onClick = {
                        val src = bitmap ?: return@CropRoundButton
                        if (saving) return@CropRoundButton
                        saving = true
                        scope.launch {
                            val out = writeCroppedJpeg(context, src, frame)
                            saving = false
                            if (out != null) onDone(out) else onCancel()
                        }
                    },
                    background = WuppFixedColors.Accent.copy(alpha = 0.9f)
                ) {
                    if (saving) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = appString(R.string.crop_editor_done), tint = Color.White)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { boxSize = it }
                    .pointerInput(bmp) {
                        if (bmp == null) return@pointerInput
                        var mode = -1 // 0..3 corner, 4 move, -1 nothing
                        detectDragGestures(
                            onDragStart = { start ->
                                val r = latestRect
                                val f = frame
                                val corners = listOf(
                                    Offset(r.left + f.left * r.width, r.top + f.top * r.height),
                                    Offset(r.left + f.right * r.width, r.top + f.top * r.height),
                                    Offset(r.left + f.left * r.width, r.top + f.bottom * r.height),
                                    Offset(r.left + f.right * r.width, r.top + f.bottom * r.height)
                                )
                                val nearest = corners.indices.minByOrNull { (corners[it] - start).getDistance() } ?: -1
                                mode = when {
                                    nearest >= 0 && (corners[nearest] - start).getDistance() <= touchSlopPx -> nearest
                                    Rect(corners[0], corners[3]).contains(start) -> 4
                                    else -> -1
                                }
                            },
                            onDragEnd = { mode = -1 },
                            onDragCancel = { mode = -1 },
                            onDrag = { change, drag ->
                                val r = latestRect
                                if (mode < 0 || r.width <= 0f || r.height <= 0f) return@detectDragGestures
                                change.consume()
                                frame = if (mode == 4) {
                                    moveCropFrame(frame, drag.x / r.width, drag.y / r.height)
                                } else {
                                    val p = change.position
                                    resizeCropFrame(
                                        frame,
                                        mode,
                                        ((p.x - r.left) / r.width).coerceIn(0f, 1f),
                                        ((p.y - r.top) / r.height).coerceIn(0f, 1f),
                                        latestAspect.ratio,
                                        latestImageAspect
                                    )
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val img = imageBitmap
                if (img == null) {
                    CircularProgressIndicator(color = Color.White)
                } else {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = imageRect
                        if (r.width <= 0f) return@Canvas
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(r.left.toInt(), r.top.toInt()),
                            dstSize = IntSize(r.width.toInt(), r.height.toInt())
                        )
                        val c = Rect(
                            r.left + frame.left * r.width,
                            r.top + frame.top * r.height,
                            r.left + frame.right * r.width,
                            r.top + frame.bottom * r.height
                        )
                        val shade = Color.Black.copy(alpha = 0.55f)
                        drawRect(shade, Offset(r.left, r.top), Size(r.width, c.top - r.top))
                        drawRect(shade, Offset(r.left, c.bottom), Size(r.width, r.bottom - c.bottom))
                        drawRect(shade, Offset(r.left, c.top), Size(c.left - r.left, c.height))
                        drawRect(shade, Offset(c.right, c.top), Size(r.right - c.right, c.height))
                        // Rule-of-thirds guides
                        val guide = Color.White.copy(alpha = 0.35f)
                        for (i in 1..2) {
                            val gx = c.left + c.width * i / 3f
                            val gy = c.top + c.height * i / 3f
                            drawLine(guide, Offset(gx, c.top), Offset(gx, c.bottom), strokeWidth = 1f)
                            drawLine(guide, Offset(c.left, gy), Offset(c.right, gy), strokeWidth = 1f)
                        }
                        drawRect(Color.White, c.topLeft, c.size, style = Stroke(width = 1.5.dp.toPx()))
                        // Corner handles
                        val len = 18.dp.toPx().coerceAtMost(minOf(c.width, c.height) / 2f)
                        val sw = 3.5.dp.toPx()
                        listOf(
                            Triple(c.topLeft, 1f, 1f),
                            Triple(Offset(c.right, c.top), -1f, 1f),
                            Triple(Offset(c.left, c.bottom), 1f, -1f),
                            Triple(c.bottomRight, -1f, -1f)
                        ).forEach { (o, sx, sy) ->
                            drawLine(Color.White, o, Offset(o.x + len * sx, o.y), strokeWidth = sw)
                            drawLine(Color.White, o, Offset(o.x, o.y + len * sy), strokeWidth = sw)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CropAspect.entries.forEach { option ->
                    val selected = option == aspect
                    Text(
                        text = option.label ?: appString(R.string.crop_editor_free),
                        color = if (selected) Color.Black else Color.White,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.12f))
                            .clickable {
                                aspect = option
                                frame = defaultCropFrame(imageAspect, option.ratio)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                CropRoundButton(
                    onClick = {
                        val src = bitmap ?: return@CropRoundButton
                        if (saving) return@CropRoundButton
                        val rotated = rotateClockwise(src)
                        bitmap = rotated
                        imageBitmap = rotated.asImageBitmap()
                        val newAspect = if (rotated.height > 0) rotated.width.toFloat() / rotated.height else 1f
                        frame = defaultCropFrame(newAspect, aspect.ratio)
                    }
                ) {
                    Icon(
                        Icons.Rounded.Rotate90DegreesCw,
                        contentDescription = appString(R.string.crop_editor_rotate),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun CropRoundButton(
    onClick: () -> Unit,
    background: Color = Color.White.copy(alpha = 0.12f),
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}
