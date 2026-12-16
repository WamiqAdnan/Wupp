package com.wa.beastclient.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Wupp's chat doodle (B6.1): our own line drawings of everyday things, packed densely with small
 * marks in the gaps and tiled seamlessly. It follows the feel of a messenger doodle wallpaper
 * (thin even lines, one quiet tint, many small mixed-size drawings at random angles) but every
 * drawing here is drawn in code for Wupp. Nothing is traced or copied from another app.
 *
 * The layout is in dp and comes from a fixed seed, so the pattern is the same on every phone and
 * on every run. The tile is rendered once per screen density into an alpha-only bitmap (a quarter
 * of the memory of a color one) and tinted at draw time, so one tile serves every theme.
 */
internal object DoodlePattern {
    /** Side of the repeating square, in dp. Big enough that the repeat isn't noticeable. */
    const val TILE_DP = 300f

    /** Line width, in dp, the same for every drawing whatever its size. */
    const val STROKE_DP = 1.15f

    private const val SEED = 0x57A11E
    private const val MAIN_MIN_DP = 21f
    private const val MAIN_MAX_DP = 29f
    const val MAIN_GAP_DP = 6f
    private const val MAIN_ATTEMPTS = 12_000
    private const val FILLER_MIN_DP = 5f
    private const val FILLER_MAX_DP = 8.5f
    const val FILLER_GAP_DP = 4.5f
    private const val FILLER_ATTEMPTS = 9_000
    private const val MAX_TILT_DEG = 32f
    /** The same drawing isn't placed again within this distance, so neighbours differ. */
    private const val SAME_GLYPH_SPACING_DP = 85f

    /** One drawing on the tile: which one, where (dp, centre), how big (dp) and its tilt. */
    data class Stamp(val glyph: Int, val filler: Boolean, val x: Float, val y: Float, val sizeDp: Float, val rotation: Float) {
        val radiusDp: Float get() = sizeDp / 2f
    }

    val mainGlyphCount: Int get() = MAIN_GLYPHS.size
    val fillerGlyphCount: Int get() = FILLER_GLYPHS.size

    /** The tile layout, in dp. Built once, the same everywhere. */
    val stamps: List<Stamp> by lazy { layout() }

    /** Distance between two points on the tile, wrapping around its edges. */
    fun wrappedDistance(ax: Float, ay: Float, bx: Float, by: Float): Float {
        var dx = abs(ax - bx)
        var dy = abs(ay - by)
        if (dx > TILE_DP / 2f) dx = TILE_DP - dx
        if (dy > TILE_DP / 2f) dy = TILE_DP - dy
        return sqrt(dx * dx + dy * dy)
    }

    /** Builds the layout from the fixed seed. [stamps] keeps the one result; tests call this. */
    internal fun layout(): List<Stamp> {
        val rnd = Random(SEED)
        val placed = ArrayList<Stamp>(160)

        fun fits(x: Float, y: Float, r: Float, gap: Float): Boolean =
            placed.none { wrappedDistance(x, y, it.x, it.y) < r + it.radiusDp + gap }

        // Big drawings first, then small marks in what's left, the way a hand-drawn sheet fills up.
        val bag = ArrayDeque<Int>()
        fun refillBag() {
            MAIN_GLYPHS.indices.shuffled(rnd).forEach { bag.addLast(it) }
        }
        repeat(MAIN_ATTEMPTS) {
            val size = MAIN_MIN_DP + rnd.nextFloat() * (MAIN_MAX_DP - MAIN_MIN_DP)
            val x = rnd.nextFloat() * TILE_DP
            val y = rnd.nextFloat() * TILE_DP
            val tilt = (rnd.nextFloat() * 2f - 1f) * MAX_TILT_DEG
            if (!fits(x, y, size / 2f, MAIN_GAP_DP)) return@repeat
            if (bag.isEmpty()) refillBag()
            // Take the next drawing that no close neighbour already uses.
            var glyph = bag.first()
            for (i in 0 until bag.size) {
                val candidate = bag.elementAt(i)
                val clash = placed.any {
                    !it.filler && it.glyph == candidate && wrappedDistance(x, y, it.x, it.y) < SAME_GLYPH_SPACING_DP
                }
                if (!clash) {
                    glyph = candidate
                    break
                }
            }
            bag.remove(glyph)
            placed += Stamp(glyph, filler = false, x = x, y = y, sizeDp = size, rotation = tilt)
        }
        repeat(FILLER_ATTEMPTS) {
            val size = FILLER_MIN_DP + rnd.nextFloat() * (FILLER_MAX_DP - FILLER_MIN_DP)
            val x = rnd.nextFloat() * TILE_DP
            val y = rnd.nextFloat() * TILE_DP
            val tilt = (rnd.nextFloat() * 2f - 1f) * 45f
            val glyph = rnd.nextInt(FILLER_GLYPHS.size)
            if (!fits(x, y, size / 2f, FILLER_GAP_DP)) return@repeat
            placed += Stamp(glyph, filler = true, x = x, y = y, sizeDp = size, rotation = tilt)
        }
        return placed
    }

    /**
     * Renders the tile for [density] into an alpha-only bitmap: strokes are opaque, the rest is
     * clear. Tint it with [paintFor]. About 0.8 MB at 3x; done once and cached by the caller.
     */
    fun renderTile(density: Float): Bitmap {
        val px = (TILE_DP * density).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ALPHA_8)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            alpha = 255
        }
        val tilePx = TILE_DP * density
        for (s in stamps) {
            val r = s.radiusDp * density + STROKE_DP * density
            val cx = s.x * density
            val cy = s.y * density
            // A drawing that crosses an edge is drawn again on the other side, so tiles join.
            val xs = wrapCopies(cx, r, tilePx)
            val ys = wrapCopies(cy, r, tilePx)
            for (x in xs) for (y in ys) drawStamp(c, p, s, x, y, density)
        }
        return bmp
    }

    /** A paint that repeats [tile] tinted with [argb] (alpha included). */
    fun paintFor(tile: Bitmap, argb: Int): Paint = Paint().apply {
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        color = argb
    }

    private fun wrapCopies(v: Float, r: Float, size: Float): List<Float> = buildList {
        add(v)
        if (v - r < 0f) add(v + size)
        if (v + r > size) add(v - size)
    }

    private fun drawStamp(c: Canvas, p: Paint, s: Stamp, x: Float, y: Float, density: Float) {
        // Drawings are authored in a 24 x 24 box centred on 0, like an icon.
        val k = s.sizeDp * density / 24f
        c.save()
        c.translate(x, y)
        c.rotate(s.rotation)
        c.scale(k, k)
        p.style = Paint.Style.STROKE
        p.strokeWidth = STROKE_DP * density / k
        if (s.filler) FILLER_GLYPHS[s.glyph](c, p) else MAIN_GLYPHS[s.glyph](c, p)
        c.restore()
    }
}

private typealias Glyph = (Canvas, Paint) -> Unit

private fun Canvas.dot(p: Paint, x: Float, y: Float, r: Float) {
    p.style = Paint.Style.FILL
    drawCircle(x, y, r, p)
    p.style = Paint.Style.STROKE
}

private fun Canvas.line(p: Paint, x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(x1, y1, x2, y2, p)

private fun Canvas.path(p: Paint, build: Path.() -> Unit) = drawPath(Path().apply(build), p)

private fun Canvas.round(p: Paint, l: Float, t: Float, r: Float, b: Float, radius: Float) =
    drawRoundRect(RectF(l, t, r, b), radius, radius, p)

private fun Canvas.arc(p: Paint, l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) =
    drawArc(RectF(l, t, r, b), start, sweep, false, p)

private fun Canvas.star(p: Paint, points: Int, outer: Float, inner: Float) = path(p) {
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) outer else inner
        val a = (-90.0 + i * 180.0 / points) * PI / 180.0
        val px = (r * cos(a)).toFloat()
        val py = (r * sin(a)).toFloat()
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}

private fun Canvas.sparkle(p: Paint, r: Float) = path(p) {
    moveTo(0f, -r)
    quadTo(0f, 0f, r, 0f)
    quadTo(0f, 0f, 0f, r)
    quadTo(0f, 0f, -r, 0f)
    quadTo(0f, 0f, 0f, -r)
}

/** The everyday things on the doodle. Each is drawn in a 24 x 24 box centred on 0. */
private val MAIN_GLYPHS: List<Glyph> = listOf(
    // Chat bubble with two lines of text
    { c, p ->
        c.round(p, -10f, -8f, 10f, 6f, 4f)
        c.path(p) { moveTo(-4f, 6f); lineTo(-7f, 10.5f); lineTo(0f, 6f) }
        c.line(p, -6f, -2.5f, 6f, -2.5f)
        c.line(p, -6f, 1.5f, 2f, 1.5f)
    },
    // Ringed planet
    { c, p ->
        c.drawCircle(0f, 0f, 6f, p)
        c.arc(p, -11.5f, -3.5f, 11.5f, 3.5f, 8f, 164f)
        c.arc(p, -11.5f, -3.5f, 11.5f, 3.5f, 182f, 26f)
        c.arc(p, -11.5f, -3.5f, 11.5f, 3.5f, 332f, 26f)
    },
    // Crescent moon with a tiny star
    { c, p ->
        c.arc(p, -9f, -9f, 9f, 9f, 70f, 220f)
        c.arc(p, -2.95f, -8.95f, 14.95f, 8.95f, 109f, 142f)
        c.sparkle(p, 2.5f)
    },
    // Mug with steam
    { c, p ->
        c.round(p, -8f, -4f, 5f, 10f, 2f)
        c.arc(p, 2f, -0.5f, 10f, 7.5f, -90f, 180f)
        c.path(p) { moveTo(-4.5f, -6.5f); quadTo(-6.5f, -8.5f, -4.5f, -11f) }
        c.path(p) { moveTo(0.5f, -6.5f); quadTo(-1.5f, -8.5f, 0.5f, -11f) }
    },
    // Camera
    { c, p ->
        c.round(p, -11f, -6f, 11f, 9f, 3f)
        c.path(p) { moveTo(-4.5f, -6f); lineTo(-3f, -9.5f); lineTo(3f, -9.5f); lineTo(4.5f, -6f) }
        c.drawCircle(0f, 1.5f, 4.5f, p)
        c.dot(p, 7.5f, -2.5f, 1f)
    },
    // Paper plane
    { c, p ->
        c.path(p) { moveTo(-11f, 1f); lineTo(11f, -8f); lineTo(3f, 10f); lineTo(-1f, 3f); close() }
        c.line(p, -1f, 3f, 11f, -8f)
    },
    // Phone handset
    { c, p ->
        c.round(p, -11f, -10f, -5f, -4f, 2f)
        c.round(p, 4f, 5f, 10f, 11f, 2f)
        c.path(p) { moveTo(-8f, -4f); cubicTo(-8f, 2f, -2f, 8f, 4f, 8f) }
    },
    // Smiley
    { c, p ->
        c.drawCircle(0f, 0f, 10f, p)
        c.dot(p, -3.5f, -3f, 1.2f)
        c.dot(p, 3.5f, -3f, 1.2f)
        c.arc(p, -5.5f, -2f, 5.5f, 6f, 20f, 140f)
    },
    // Two beamed music notes
    { c, p ->
        c.drawOval(RectF(-9f, 4f, -3f, 9f), p)
        c.drawOval(RectF(3f, 2f, 9f, 7f), p)
        c.line(p, -3f, 6.5f, -3f, -8f)
        c.line(p, 9f, 4.5f, 9f, -10f)
        c.line(p, -3f, -8f, 9f, -10f)
        c.line(p, -3f, -5f, 9f, -7f)
    },
    // Heart
    { c, p ->
        c.path(p) {
            moveTo(0f, 9f)
            cubicTo(-14f, 0f, -9f, -13f, 0f, -5f)
            cubicTo(9f, -13f, 14f, 0f, 0f, 9f)
        }
    },
    // Envelope
    { c, p ->
        c.round(p, -11f, -7f, 11f, 8f, 2f)
        c.path(p) { moveTo(-10f, -6f); lineTo(0f, 2f); lineTo(10f, -6f) }
    },
    // Microphone
    { c, p ->
        c.round(p, -4f, -11f, 4f, 3f, 4f)
        c.arc(p, -8f, -5f, 8f, 7f, 0f, 180f)
        c.line(p, 0f, 7f, 0f, 11f)
        c.line(p, -4f, 11f, 4f, 11f)
    },
    // Clock
    { c, p ->
        c.drawCircle(0f, 0f, 10f, p)
        c.line(p, 0f, 0f, 0f, -6f)
        c.line(p, 0f, 0f, 4f, 3f)
        c.dot(p, 0f, -7.5f, 0.8f)
        c.dot(p, 7.5f, 0f, 0.8f)
        c.dot(p, 0f, 7.5f, 0.8f)
        c.dot(p, -7.5f, 0f, 0.8f)
    },
    // Five-point star
    { c, p -> c.star(p, 5, 11f, 4.6f) },
    // Padlock
    { c, p ->
        c.round(p, -8f, -2f, 8f, 10f, 2.5f)
        c.arc(p, -5f, -11f, 5f, -1f, 180f, 180f)
        c.line(p, -5f, -6f, -5f, -2f)
        c.line(p, 5f, -6f, 5f, -2f)
        c.dot(p, 0f, 3f, 1.4f)
        c.line(p, 0f, 3f, 0f, 6f)
    },
    // Four-point sparkle
    { c, p -> c.sparkle(p, 11f) },
    // Cloud
    { c, p ->
        c.path(p) {
            moveTo(-9f, 6f)
            lineTo(8f, 6f)
            cubicTo(12f, 6f, 12f, 0f, 8f, -0.5f)
            cubicTo(8f, -6f, 1f, -8f, -2f, -3f)
            cubicTo(-6f, -5f, -10f, -2f, -9f, 2f)
            cubicTo(-12f, 3f, -11f, 6f, -9f, 6f)
            close()
        }
    },
    // Umbrella
    { c, p ->
        c.path(p) {
            moveTo(-11f, 0f)
            quadTo(0f, -15f, 11f, 0f)
            quadTo(8.25f, -2.5f, 5.5f, 0f)
            quadTo(2.75f, -2.5f, 0f, 0f)
            quadTo(-2.75f, -2.5f, -5.5f, 0f)
            quadTo(-8.25f, -2.5f, -11f, 0f)
        }
        c.line(p, 0f, 0f, 0f, 8f)
        c.arc(p, -4f, 6f, 0f, 10f, 0f, 180f)
    },
    // Light bulb
    { c, p ->
        c.arc(p, -7f, -11f, 7f, 3f, 135f, 270f)
        c.line(p, -4.95f, 0.95f, -3.5f, 5f)
        c.line(p, 4.95f, 0.95f, 3.5f, 5f)
        c.line(p, -3.5f, 5f, 3.5f, 5f)
        c.line(p, -3f, 7.5f, 3f, 7.5f)
        c.line(p, -1.8f, 10f, 1.8f, 10f)
        c.path(p) { moveTo(-2f, -2.5f); lineTo(-1f, -5f); lineTo(0f, -2.5f); lineTo(1f, -5f); lineTo(2f, -2.5f) }
    },
    // Ice cream cone
    { c, p ->
        c.arc(p, -7f, -12f, 7f, 2f, 160f, 220f)
        c.line(p, -7f, -3f, 7f, -3f)
        c.path(p) { moveTo(-6.5f, -3f); lineTo(0f, 11f); lineTo(6.5f, -3f) }
        c.line(p, -3f, -3f, 2.5f, 5f)
        c.line(p, 3f, -3f, -2f, 4f)
    },
    // Balloon on a string
    { c, p ->
        c.drawOval(RectF(-7f, -12f, 7f, 4f), p)
        c.path(p) { moveTo(-1.3f, 6f); lineTo(0f, 4f); lineTo(1.3f, 6f); close() }
        c.path(p) { moveTo(0f, 6f); quadTo(3f, 8f, 0f, 9.5f); quadTo(-3f, 11f, 0.5f, 12f) }
    },
    // Sun
    { c, p ->
        c.drawCircle(0f, 0f, 5f, p)
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            c.line(
                p,
                (7.5 * cos(a)).toFloat(), (7.5 * sin(a)).toFloat(),
                (10.5 * cos(a)).toFloat(), (10.5 * sin(a)).toFloat()
            )
        }
    },
    // Leaf
    { c, p ->
        c.path(p) { moveTo(-9f, 9f); quadTo(-9f, -9f, 9f, -9f); quadTo(9f, 9f, -9f, 9f) }
        c.line(p, -9f, 9f, 5f, -5f)
        c.line(p, -3f, 3f, -3f, -1.5f)
        c.line(p, -3f, 3f, 1.5f, 3f)
        c.line(p, 1f, -1f, 1f, -5f)
        c.line(p, 1f, -1f, 5f, -1f)
    },
    // Flower
    { c, p ->
        for (i in 0 until 5) {
            val a = (-90.0 + i * 72.0) * PI / 180.0
            c.drawCircle((5.6 * cos(a)).toFloat(), (5.6 * sin(a)).toFloat(), 3.6f, p)
        }
        c.drawCircle(0f, 0f, 2.1f, p)
    },
    // Pizza slice
    { c, p ->
        c.path(p) { moveTo(0f, 11f); lineTo(-9f, -7f); quadTo(0f, -12f, 9f, -7f); close() }
        c.path(p) { moveTo(-7.6f, -4.3f); quadTo(0f, -8.6f, 7.6f, -4.3f) }
        c.drawCircle(-1.5f, -1.5f, 1.7f, p)
        c.drawCircle(2.2f, 2.5f, 1.5f, p)
        c.drawCircle(-0.8f, 6f, 1.1f, p)
    },
    // Headphones
    { c, p ->
        c.arc(p, -9f, -10f, 9f, 8f, 180f, 180f)
        c.round(p, -11f, -1f, -6f, 9f, 2f)
        c.round(p, 6f, -1f, 11f, 9f, 2f)
    },
    // Gift box
    { c, p ->
        c.round(p, -9f, -2f, 9f, 10f, 1.5f)
        c.round(p, -10f, -6f, 10f, -2f, 1.5f)
        c.line(p, 0f, -6f, 0f, 10f)
        c.path(p) { moveTo(0f, -6f); cubicTo(-6f, -13f, -9f, -6f, 0f, -6f) }
        c.path(p) { moveTo(0f, -6f); cubicTo(6f, -13f, 9f, -6f, 0f, -6f) }
    },
    // Paperclip
    { c, p ->
        c.path(p) {
            moveTo(-5f, 8f)
            lineTo(-5f, -7f)
            arcTo(RectF(-5f, -11f, 3f, -3f), 180f, 180f)
            lineTo(3f, 6f)
            arcTo(RectF(-3f, 3f, 3f, 9f), 0f, 180f)
            lineTo(-3f, -5f)
            arcTo(RectF(-3f, -7f, 1f, -3f), 180f, 180f)
            lineTo(1f, 5f)
        }
    },
    // Pencil
    { c, p ->
        c.path(p) { moveTo(-3f, -11f); lineTo(3f, -11f); lineTo(3f, 6f); lineTo(0f, 11f); lineTo(-3f, 6f); close() }
        c.line(p, -3f, 6f, 3f, 6f)
        c.line(p, -3f, -7f, 3f, -7f)
    },
    // House
    { c, p ->
        c.path(p) { moveTo(-10f, -1f); lineTo(0f, -10f); lineTo(10f, -1f) }
        c.path(p) { moveTo(-7.5f, -3.2f); lineTo(-7.5f, 10f); lineTo(7.5f, 10f); lineTo(7.5f, -3.2f) }
        c.path(p) { moveTo(-2.5f, 10f); lineTo(-2.5f, 3.5f); lineTo(2.5f, 3.5f); lineTo(2.5f, 10f) }
    },
    // Cat face
    { c, p ->
        c.path(p) {
            moveTo(-9f, -3f)
            lineTo(-8f, -11f)
            lineTo(-3f, -7f)
            quadTo(0f, -8f, 3f, -7f)
            lineTo(8f, -11f)
            lineTo(9f, -3f)
            cubicTo(10f, 6f, 4f, 9f, 0f, 9f)
            cubicTo(-4f, 9f, -10f, 6f, -9f, -3f)
            close()
        }
        c.dot(p, -3.5f, -1f, 1.1f)
        c.dot(p, 3.5f, -1f, 1.1f)
        c.path(p) { moveTo(-1f, 2.5f); lineTo(1f, 2.5f); lineTo(0f, 3.7f); close() }
        c.line(p, -3f, 4.5f, -9f, 3.5f)
        c.line(p, 3f, 4.5f, 9f, 3.5f)
    },
    // Fish
    { c, p ->
        c.path(p) { moveTo(-7f, 0f); cubicTo(-3f, -8f, 6f, -7f, 9f, 0f); cubicTo(6f, 7f, -3f, 8f, -7f, 0f) }
        c.path(p) { moveTo(-7f, 0f); lineTo(-11f, -5f); lineTo(-11f, 5f); close() }
        c.dot(p, 4f, -1.5f, 1f)
        c.arc(p, -2f, -4f, 4f, 4f, 120f, 120f)
    },
    // Key
    { c, p ->
        c.drawCircle(-6f, 0f, 4.5f, p)
        c.drawCircle(-6f, 0f, 1.5f, p)
        c.line(p, -1.5f, 0f, 11f, 0f)
        c.line(p, 7f, 0f, 7f, 4f)
        c.line(p, 10f, 0f, 10f, 3f)
    },
    // Magnifying glass
    { c, p ->
        c.drawCircle(-2f, -2f, 7f, p)
        c.line(p, 3f, 3f, 10f, 10f)
        c.arc(p, -6f, -6f, 2f, 2f, 200f, 70f)
    },
    // Rocket
    { c, p ->
        c.path(p) { moveTo(0f, -12f); cubicTo(6f, -6f, 6f, 3f, 4f, 7f); lineTo(-4f, 7f); cubicTo(-6f, 3f, -6f, -6f, 0f, -12f); close() }
        c.drawCircle(0f, -3f, 2.3f, p)
        c.path(p) { moveTo(-4.5f, 2f); lineTo(-8f, 8f); lineTo(-4f, 7f) }
        c.path(p) { moveTo(4.5f, 2f); lineTo(8f, 8f); lineTo(4f, 7f) }
        c.path(p) { moveTo(-2f, 7f); quadTo(0f, 13f, 2f, 7f) }
    },
    // Doughnut with sprinkles
    { c, p ->
        c.drawCircle(0f, 0f, 10f, p)
        c.drawCircle(0f, 0f, 3.5f, p)
        c.line(p, -6f, -4f, -4.5f, -5.5f)
        c.line(p, 5f, -5f, 6.5f, -3.5f)
        c.line(p, -6f, 4f, -4f, 5f)
        c.line(p, 4f, 5.5f, 6f, 4.5f)
        c.line(p, -0.8f, -7.5f, 1f, -7.5f)
    },
    // Cherries
    { c, p ->
        c.drawCircle(-5f, 6f, 4f, p)
        c.drawCircle(5f, 5f, 4f, p)
        c.path(p) { moveTo(-4f, 2f); quadTo(-2f, -6f, 3f, -10f) }
        c.path(p) { moveTo(4f, 1f); quadTo(4f, -5f, 3f, -10f) }
        c.path(p) { moveTo(3f, -10f); quadTo(8f, -12f, 10f, -8f); quadTo(6f, -7f, 3f, -10f) }
    },
    // Map pin
    { c, p ->
        c.path(p) {
            moveTo(0f, 11f)
            cubicTo(-3f, 6f, -8f, 1f, -8f, -4f)
            cubicTo(-8f, -9f, -4f, -12f, 0f, -12f)
            cubicTo(4f, -12f, 8f, -9f, 8f, -4f)
            cubicTo(8f, 1f, 3f, 6f, 0f, 11f)
            close()
        }
        c.drawCircle(0f, -4f, 3f, p)
    },
    // Bell
    { c, p ->
        c.path(p) {
            moveTo(-8f, 6f)
            cubicTo(-6f, 4f, -7f, -2f, -6f, -4f)
            cubicTo(-5f, -9f, 5f, -9f, 6f, -4f)
            cubicTo(7f, -2f, 6f, 4f, 8f, 6f)
            close()
        }
        c.arc(p, -2.5f, 5f, 2.5f, 10f, 0f, 180f)
        c.drawCircle(0f, -9.6f, 1.3f, p)
    },
    // Open book
    { c, p ->
        c.path(p) {
            moveTo(0f, -6f)
            cubicTo(-4f, -9f, -8f, -8f, -11f, -6f)
            lineTo(-11f, 8f)
            cubicTo(-8f, 6f, -4f, 6f, 0f, 8f)
            cubicTo(4f, 6f, 8f, 6f, 11f, 8f)
            lineTo(11f, -6f)
            cubicTo(8f, -8f, 4f, -9f, 0f, -6f)
        }
        c.line(p, 0f, -6f, 0f, 8f)
        c.line(p, -8f, -2f, -3f, -3f)
        c.line(p, -8f, 1.5f, -3f, 0.5f)
        c.line(p, 3f, -3f, 8f, -2f)
        c.line(p, 3f, 0.5f, 8f, 1.5f)
    },
    // Glasses
    { c, p ->
        c.drawCircle(-5.5f, 1f, 4.5f, p)
        c.drawCircle(5.5f, 1f, 4.5f, p)
        c.arc(p, -1.5f, -0.5f, 1.5f, 2.5f, 180f, 180f)
        c.line(p, -10f, 0f, -11.5f, -3f)
        c.line(p, 10f, 0f, 11.5f, -3f)
    },
    // Cactus in a pot
    { c, p ->
        c.round(p, -3f, -11f, 3f, 7f, 3f)
        c.path(p) { moveTo(-3f, 2f); lineTo(-6f, 2f); quadTo(-8f, 2f, -8f, 0f); lineTo(-8f, -4f) }
        c.path(p) { moveTo(3f, -1f); lineTo(6f, -1f); quadTo(8f, -1f, 8f, -3f); lineTo(8f, -7f) }
        c.path(p) { moveTo(-6f, 7f); lineTo(6f, 7f); lineTo(5f, 11f); lineTo(-5f, 11f); close() }
    },
    // Lightning bolt
    { c, p ->
        c.path(p) { moveTo(2f, -12f); lineTo(-6f, 2f); lineTo(-1f, 2f); lineTo(-3f, 12f); lineTo(6f, -3f); lineTo(1f, -3f); close() }
    },
    // Anchor
    { c, p ->
        c.drawCircle(0f, -9f, 2.3f, p)
        c.line(p, 0f, -6.7f, 0f, 10f)
        c.line(p, -5f, -3f, 5f, -3f)
        c.arc(p, -9f, -8f, 9f, 10f, 20f, 140f)
        c.line(p, 8.46f, 4.08f, 10f, 1.2f)
        c.line(p, 8.46f, 4.08f, 5.6f, 2.6f)
        c.line(p, -8.46f, 4.08f, -10f, 1.2f)
        c.line(p, -8.46f, 4.08f, -5.6f, 2.6f)
    },
    // Cupcake
    { c, p ->
        c.path(p) { moveTo(-7f, 0f); lineTo(-5f, 10f); lineTo(5f, 10f); lineTo(7f, 0f); close() }
        c.line(p, -2.5f, 0f, -1.8f, 10f)
        c.line(p, 2.5f, 0f, 1.8f, 10f)
        c.path(p) {
            moveTo(-8f, 0f)
            cubicTo(-10f, -5f, -5f, -7f, -4f, -6f)
            cubicTo(-3f, -11f, 3f, -11f, 4f, -6f)
            cubicTo(5f, -7f, 10f, -5f, 8f, 0f)
            close()
        }
        c.drawCircle(0f, -10.5f, 1.6f, p)
    },
    // Hourglass
    { c, p ->
        c.line(p, -7f, -11f, 7f, -11f)
        c.line(p, -7f, 11f, 7f, 11f)
        c.path(p) { moveTo(-5.5f, -11f); cubicTo(-5.5f, -4f, -1f, -2f, -1f, 0f); cubicTo(-1f, 2f, -5.5f, 4f, -5.5f, 11f) }
        c.path(p) { moveTo(5.5f, -11f); cubicTo(5.5f, -4f, 1f, -2f, 1f, 0f); cubicTo(1f, 2f, 5.5f, 4f, 5.5f, 11f) }
        c.line(p, -2.5f, 8.5f, 2.5f, 8.5f)
    },
    // Battery
    { c, p ->
        c.round(p, -10f, -5f, 8f, 5f, 1.8f)
        c.round(p, 8f, -2f, 10.5f, 2f, 0.8f)
        c.line(p, -6.5f, -2f, -6.5f, 2f)
        c.line(p, -3.5f, -2f, -3.5f, 2f)
        c.line(p, -0.5f, -2f, -0.5f, 2f)
    },
    // Single music note
    { c, p ->
        c.drawOval(RectF(-7f, 4f, -1f, 9f), p)
        c.line(p, -1f, 6.5f, -1f, -10f)
        c.path(p) { moveTo(-1f, -10f); quadTo(5f, -8f, 6f, -3f) }
    },
    // Dice
    { c, p ->
        c.round(p, -9f, -9f, 9f, 9f, 3f)
        c.dot(p, -4f, -4f, 1.4f)
        c.dot(p, 0f, 0f, 1.4f)
        c.dot(p, 4f, 4f, 1.4f)
    },
    // Sailboat
    { c, p ->
        c.path(p) { moveTo(-10f, 5f); lineTo(10f, 5f); lineTo(7f, 10f); lineTo(-7f, 10f); close() }
        c.line(p, 0f, 5f, 0f, -11f)
        c.path(p) { moveTo(1.5f, -10f); lineTo(9f, 2f); lineTo(1.5f, 2f); close() }
        c.path(p) { moveTo(-1.5f, -7f); lineTo(-7f, 2f); lineTo(-1.5f, 2f); close() }
    },
    // Snowflake
    { c, p ->
        for (i in 0 until 6) {
            val a = (i * 60.0) * PI / 180.0
            val ex = (10 * cos(a)).toFloat()
            val ey = (10 * sin(a)).toFloat()
            c.line(p, 0f, 0f, ex, ey)
            val mx = (6.5 * cos(a)).toFloat()
            val my = (6.5 * sin(a)).toFloat()
            val l = a + PI / 4.0 * 3.0
            val r = a - PI / 4.0 * 3.0
            c.line(p, mx, my, mx + (3 * cos(l)).toFloat(), my + (3 * sin(l)).toFloat())
            c.line(p, mx, my, mx + (3 * cos(r)).toFloat(), my + (3 * sin(r)).toFloat())
        }
    }
)

/** Small marks that fill the gaps between the drawings. */
private val FILLER_GLYPHS: List<Glyph> = listOf(
    { c, p -> c.dot(p, 0f, 0f, 3.6f) },
    { c, p -> c.drawCircle(0f, 0f, 7f, p) },
    { c, p ->
        c.line(p, -8f, 0f, 8f, 0f)
        c.line(p, 0f, -8f, 0f, 8f)
    },
    { c, p -> c.sparkle(p, 10f) },
    { c, p -> c.path(p) { moveTo(-10f, 0f); quadTo(-5f, -7f, 0f, 0f); quadTo(5f, 7f, 10f, 0f) } },
    { c, p -> c.path(p) { moveTo(0f, -8f); lineTo(7f, 6f); lineTo(-7f, 6f); close() } },
    { c, p ->
        c.line(p, -6f, -6f, 6f, 6f)
        c.line(p, 6f, -6f, -6f, 6f)
    }
)

/** The rendered tile, one per screen density (that rarely changes while the app runs). */
internal object DoodleTiles {
    private class Entry(val density: Float, val tile: Bitmap)

    @Volatile
    private var entry: Entry? = null

    /** The tile if it's ready; never waits, so it's safe on the main thread. */
    fun peek(density: Float): Bitmap? = entry?.takeIf { it.density == density }?.tile

    /** Renders on first use for [density]; call off the main thread. */
    fun get(density: Float): Bitmap {
        peek(density)?.let { return it }
        synchronized(this) {
            peek(density)?.let { return it }
            return DoodlePattern.renderTile(density).also { entry = Entry(density, it) }
        }
    }
}
