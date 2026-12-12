package com.wa.beastclient.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.wa.beastclient.core.perf.PerfTrace
import kotlin.math.roundToInt

/**
 * Longest side of a photo drawn on screen. Sharp enough full screen, small enough that a 200 MP
 * camera photo (about 800 MB as a bitmap) can't crash Android's drawing or run out of memory.
 */
internal const val SCREEN_BITMAP_MAX_SIDE = 2560

/** The power-of-two step that brings [width] x [height] down near [maxSide] while decoding. */
internal fun boundedSampleSize(width: Int, height: Int, maxSide: Int = SCREEN_BITMAP_MAX_SIDE): Int {
    if (width <= 0 || height <= 0 || maxSide <= 0) return 1
    val longest = maxOf(width, height)
    var sample = 1
    while (longest / (sample * 2) >= maxSide) sample *= 2
    return sample
}

/**
 * Decodes the photo at [path] for showing on screen, never larger than [maxSide] on its longest
 * side. Call it off the main thread. Null if the file isn't a readable image.
 */
internal fun decodeBoundedBitmap(path: String, maxSide: Int = SCREEN_BITMAP_MAX_SIDE): Bitmap? =
    PerfTrace.section("wupp:image_decode") {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@section null
        val options = BitmapFactory.Options().apply {
            inSampleSize = boundedSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
        }
        val decoded = BitmapFactory.decodeFile(path, options) ?: return@section null
        val longest = maxOf(decoded.width, decoded.height)
        if (longest <= maxSide) return@section decoded
        val scale = maxSide.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).roundToInt().coerceAtLeast(1),
            (decoded.height * scale).roundToInt().coerceAtLeast(1),
            true
        )
        if (scaled !== decoded) decoded.recycle()
        scaled
    }
