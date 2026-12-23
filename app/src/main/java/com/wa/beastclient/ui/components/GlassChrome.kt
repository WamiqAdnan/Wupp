package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.motion.projectGesturePosition
import com.wa.beastclient.ui.motion.settleGesture
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.wa.beastclient.ui.icons.LocalWuppIconPack
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.LocalWuppSmoothMode
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Tune
import com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder
import com.wa.beastclient.ui.motion.WuppMotion

internal enum class ChromeSurfaceStyle {
    LIQUID_GLASS,
    CLASSIC_FLAT
}

internal fun resolveChromeSurfaceStyle(classicMode: Boolean): ChromeSurfaceStyle =
    if (classicMode) ChromeSurfaceStyle.CLASSIC_FLAT else ChromeSurfaceStyle.LIQUID_GLASS

internal fun resolveLiquidGlassSurfaceAlpha(
    isDark: Boolean,
    renderEffectSupported: Boolean
): Float = if (renderEffectSupported) {
    if (isDark) 0.44f else 0.56f
} else {
    if (isDark) 0.88f else 0.94f
}

internal fun resolveChromeBarTintColor(colors: WaColors): Color = colors.appSurface

/** Popup opacity when nothing is blurred under it: solid enough that no text shows through. */
internal const val POPUP_SOLID_ALPHA_DARK = 0.97f
internal const val POPUP_SOLID_ALPHA_LIGHT = 0.98f

/**
 * How solid a floating popup is: the message menu, the reaction bar, the extra-emoji panel and
 * the long-press chat menu on Home.
 *
 * [liveBlur] must come from [WuppBackdropState.live], not from the Android version. With live blur
 * the blurred chat is drawn under the popup, so it can stay see-through. Without it (Smooth mode,
 * which turns on by itself on lower-end phones, or phones without blur) only the sharp messages
 * are under it, and a see-through popup over sharp text can't be read (#485). Then it's solid.
 *
 * [dense] is for bigger panels full of small items (the emoji grid), which need a bit more body.
 */
internal fun resolvePopupGlassAlpha(isDark: Boolean, liveBlur: Boolean, dense: Boolean = false): Float = when {
    !liveBlur -> if (isDark) POPUP_SOLID_ALPHA_DARK else POPUP_SOLID_ALPHA_LIGHT
    dense -> if (isDark) 0.62f else 0.76f
    else -> if (isDark) 0.52f else 0.68f
}

/** Dim over the chat behind a long-press menu, so the menu stands out from busy messages. */
internal fun resolvePopupScrimAlpha(isDark: Boolean): Float = if (isDark) 0.32f else 0.18f

/**
 * Dims everything except [hole] (the message or chat the menu belongs to), so that one stays in
 * focus. Only draws: taps and scrolls still reach the chat, so more items can be selected.
 * [hole] is read at draw time and is in this element's own coordinates.
 */
internal fun Modifier.popupFocusScrim(
    color: Color,
    holeCornerRadiusPx: Float,
    /** The hole's real outline (a message bubble's own shape, tail included). Null: a plain rounded rect. */
    holeShape: () -> androidx.compose.ui.graphics.Shape? = { null },
    hole: () -> androidx.compose.ui.geometry.Rect?
): Modifier = drawBehind {
    val h = hole()
    if (h == null || h.width <= 0f || h.height <= 0f) {
        drawRect(color)
        return@drawBehind
    }
    val outline = holeShape()?.createOutline(h.size, layoutDirection, this)
    val cutout = androidx.compose.ui.graphics.Path().apply {
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect.translate(h.topLeft))
            is androidx.compose.ui.graphics.Outline.Rounded -> {
                addRoundRect(outline.roundRect)
                translate(h.topLeft)
            }
            is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path, h.topLeft)
            null -> addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    rect = h,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(holeCornerRadiusPx)
                )
            )
        }
    }
    clipPath(cutout, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) {
        drawRect(color)
    }
}

internal fun resolveChromeBarSurfaceAlpha(
    isDark: Boolean,
    renderEffectSupported: Boolean,
    classicMode: Boolean
): Float = when {
    classicMode -> 1f
    renderEffectSupported -> if (isDark) 0.56f else 0.72f
    else -> if (isDark) 0.88f else 0.94f
}

/**
 * Shared live backdrop state powered by Kyant0/AndroidLiquidGlass ([LayerBackdrop]) so floating
 * glass surfaces capture, blur, and refract scrolled content directly beneath them.
 */
@Stable
class WuppBackdropState internal constructor(
    val backdrop: LayerBackdrop,
    /**
     * True when glass over this backdrop really blurs and refracts it live. False on phones
     * without RenderEffect and in Smooth mode: then the content isn't recorded at all and the
     * glass shows the frosted (more opaque) look instead.
     */
    val live: Boolean
) {
    /** Where the recorded content sits, for glass in another window (a menu's popup). */
    internal var coordinates: LayoutCoordinates? = null
}

@Composable
fun rememberWuppBackdropState(): WuppBackdropState {
    val layerBackdrop = rememberLayerBackdrop()
    val live = !LocalWuppSmoothMode.current && isRenderEffectSupported()
    return remember(layerBackdrop, live) { WuppBackdropState(layerBackdrop, live) }
}

/** The live backdrop to sample, or an empty one when [state] isn't live. */
internal fun liveBackdropOrEmpty(state: WuppBackdropState?): Backdrop =
    state?.takeIf { it.live }?.backdrop ?: emptyBackdrop()

/**
 * Records this content so glass above it can blur it. Skipped when the backdrop isn't live:
 * recording re-draws the whole content into an extra layer on every frame, which is wasted
 * work when nothing samples it.
 */
fun Modifier.wuppBackdropSource(state: WuppBackdropState): Modifier =
    if (state.live) this.onPlaced { state.coordinates = it }.layerBackdrop(state.backdrop) else this

/**
 * Where a scrolling list fades out under a header ([topEdgePx] from the top) and above a
 * bottom bar ([bottomEdgePx] from the bottom), as gradient stops over [heightPx]. The list is
 * fully visible between the two edges plus [fadePx], and gone past them. Stops are clamped and
 * kept in order so a tiny or keyboard-squashed list still gets a valid gradient.
 */
internal fun scrollEdgeFadeStops(
    heightPx: Float,
    topEdgePx: Float,
    bottomEdgePx: Float,
    fadePx: Float
): List<Pair<Float, Float>> {
    if (heightPx <= 0f) return listOf(0f to 1f, 1f to 1f)
    fun frac(y: Float) = (y / heightPx).coerceIn(0f, 1f)
    val topClear = frac(topEdgePx - fadePx * 0.15f)
    val topSolid = frac(topEdgePx + fadePx).coerceAtLeast(topClear)
    val bottomSolid = frac(heightPx - bottomEdgePx - fadePx * 0.15f).coerceAtLeast(topSolid)
    val bottomClear = frac(heightPx - bottomEdgePx + fadePx).coerceAtLeast(bottomSolid)
    return listOf(
        0f to 0f,
        topClear to 0f,
        topSolid to 1f,
        bottomSolid to 1f,
        bottomClear to 0f,
        1f to 0f
    )
}

/**
 * Keeps scrolling content from showing through a see-through header and bottom bar: the content
 * fades out right at [topEdge] (the header's bottom) and [bottomEdge] (the bottom bar's top,
 * measured from this element's bottom). With [softEdges] off (Smooth mode) it's a plain clip,
 * which costs nothing; the fade needs one extra offscreen layer.
 */
fun Modifier.scrollEdgeFade(
    topEdge: () -> Dp,
    bottomEdge: () -> Dp,
    softEdges: Boolean,
    fade: Dp = 14.dp
): Modifier = if (!softEdges) {
    drawWithContent {
        val top = topEdge().toPx().coerceIn(0f, size.height)
        val bottom = (size.height - bottomEdge().toPx()).coerceIn(top, size.height)
        clipRect(top = top, bottom = bottom) { this@drawWithContent.drawContent() }
    }
} else {
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val stops = scrollEdgeFadeStops(
                heightPx = size.height,
                topEdgePx = topEdge().toPx(),
                bottomEdgePx = bottomEdge().toPx(),
                fadePx = fade.toPx()
            ).map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray()
            drawRect(brush = Brush.verticalGradient(*stops), blendMode = BlendMode.DstIn)
        }
}

/**
 * How messages leave the screen under floating glass, as gradient stops over [heightPx]. They run
 * on under the header and the message bar, thinning out over [topRunPx] and [bottomRunPx], so the
 * glass has something to bend. The clear part is exactly the space between the two bars.
 */
internal fun scrollUnderGlassStops(
    heightPx: Float,
    topEdgePx: Float,
    bottomEdgePx: Float,
    topRunPx: Float,
    bottomRunPx: Float
): List<Pair<Float, Float>> {
    if (heightPx <= 0f) return listOf(0f to 1f, 1f to 1f)
    fun frac(y: Float) = (y / heightPx).coerceIn(0f, 1f)
    val topClear = frac(topEdgePx - topRunPx)
    val topSolid = frac(topEdgePx).coerceAtLeast(topClear)
    val bottomSolid = frac(heightPx - bottomEdgePx).coerceAtLeast(topSolid)
    val bottomClear = frac(heightPx - bottomEdgePx + bottomRunPx).coerceAtLeast(bottomSolid)
    return listOf(
        0f to 0f,
        topClear to 0f,
        topSolid to 1f,
        bottomSolid to 1f,
        bottomClear to 0f,
        1f to 0f
    )
}

/**
 * Lets scrolling content run on under a glass header and bottom bar, fading as it goes. For live
 * glass only: without blur the content would sit behind the header's text, so use
 * [scrollEdgeFade] there.
 */
fun Modifier.scrollUnderGlass(
    topEdge: () -> Dp,
    bottomEdge: () -> Dp,
    topRun: Dp = 64.dp,
    bottomRun: Dp = 44.dp
): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val stops = scrollUnderGlassStops(
            heightPx = size.height,
            topEdgePx = topEdge().toPx(),
            bottomEdgePx = bottomEdge().toPx(),
            topRunPx = topRun.toPx(),
            bottomRunPx = bottomRun.toPx()
        ).map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray()
        drawRect(brush = Brush.verticalGradient(*stops), blendMode = BlendMode.DstIn)
    }

/**
 * Fades a sideways-scrolling row out at whichever edge has more to scroll to, so its items
 * aren't cut mid-word against whatever sits next to it. Mirrors for right-to-left languages.
 */
fun Modifier.horizontalScrollEdgeFade(state: androidx.compose.foundation.ScrollState, fade: Dp = 24.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val towardStart = state.canScrollBackward
            val towardEnd = state.canScrollForward
            if (!towardStart && !towardEnd) return@drawWithContent
            val width = fade.toPx().coerceAtMost(size.width / 3f)
            val rtl = layoutDirection == LayoutDirection.Rtl
            val fadeLeft = if (rtl) towardEnd else towardStart
            val fadeRight = if (rtl) towardStart else towardEnd
            if (fadeLeft) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = width),
                    size = androidx.compose.ui.geometry.Size(width, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
            if (fadeRight) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Black, Color.Transparent),
                        startX = size.width - width,
                        endX = size.width
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(size.width - width, 0f),
                    size = androidx.compose.ui.geometry.Size(width, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
        }

/**
 * Apple-inspired Liquid Glass container backed by Kyant0/AndroidLiquidGlass (`drawBackdrop`)
 * with vibrancy, RenderEffect blur, AGSL edge refraction lens + specular highlight on Android 12+/13+,
 * clean high-contrast frosted fallback on Android 8–11, and flat Classic mode when enabled.
 */
@Composable
fun WuppGlassContainer(
    modifier: Modifier = Modifier,
    colors: WaColors = LocalWaColors.current,
    shape: Shape = CircleShape,
    elevation: Dp = 16.dp,
    backdropState: WuppBackdropState? = null,
    blurRadius: Dp = 9.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 22.dp,
    chromaticAberration: Boolean = false,
    surfaceTintOverride: Color? = null,
    surfaceAlphaOverride: Float? = null,
    showHighlight: Boolean = true,
    /** How bright the light on the glass's edge is. Null: the quiet rim of a large surface. */
    rimAlpha: Float? = null,
    /** Makes the glass swell and lean under a finger. The content has to use [liquidTouch]. */
    press: LiquidPress? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    if (resolveChromeSurfaceStyle(classicMode) == ChromeSurfaceStyle.CLASSIC_FLAT) {
        Box(
            modifier = modifier
                .shadow(
                    elevation = 1.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.08f),
                    spotColor = Color.Black.copy(alpha = 0.08f)
                )
                .clip(shape)
                .background(colors.elevatedBar)
                .border(
                    width = 0.75.dp,
                    color = colors.divider,
                    shape = shape
                ),
            contentAlignment = contentAlignment
        ) {
            content()
        }
        return
    }

    val backdrop: Backdrop = liveBackdropOrEmpty(backdropState)
    val hasLiveBackdrop = backdropState?.live == true
    val surfaceAlpha = surfaceAlphaOverride ?: resolveLiquidGlassSurfaceAlpha(
        isDark = colors.isDark,
        renderEffectSupported = hasLiveBackdrop
    )
    val surfaceTint = surfaceTintOverride ?: when {
        // WhatsApp's floating surfaces in dark mode (search bar, "Ask Meta AI" bubble).
        colors.themeMode == WuppThemeMode.DARK -> colors.elevatedBar
        colors.isDark -> Color(0xFF14181C)
        else -> Color(0xFFF7F9FC)
    }

    Box(
        modifier = modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    if (hasLiveBackdrop) {
                        vibrancy()
                        blur(blurRadius.toPx())
                        if (refractionHeight > 0.dp && refractionAmount > 0.dp) {
                            lens(
                                refractionHeight = refractionHeight.toPx(),
                                refractionAmount = refractionAmount.toPx(),
                                depthEffect = true,
                                chromaticAberration = chromaticAberration
                            )
                        }
                    }
                },
                highlight = {
                    if (showHighlight) {
                        Highlight(
                            width = if (rimAlpha != null) 0.6.dp else 0.45.dp,
                            alpha = rimAlpha ?: if (colors.isDark) 0.10f else 0.55f,
                            style = HighlightStyle.Default
                        )
                    } else {
                        Highlight(
                            width = 0.dp,
                            alpha = 0f,
                            style = HighlightStyle.Default
                        )
                    }
                },
                shadow = {
                    Shadow(
                        radius = elevation,
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
                    )
                },
                innerShadow = {
                    InnerShadow(
                        radius = 6.dp,
                        alpha = if (showHighlight) (if (colors.isDark) 0.08f else 0.06f) else 0f
                    )
                },
                layerBlock = press?.let { p -> { with(p) { applyTo() } } },
                onDrawSurface = {
                    drawRect(surfaceTint.copy(alpha = surfaceAlpha))
                }
            )
            .then(
                if (!hasLiveBackdrop && showHighlight) {
                    Modifier.border(
                        width = 0.5.dp,
                        color = if (colors.isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.36f),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = contentAlignment
    ) {
        content()
    }
}

/**
 * Round glass icon button that swells and leans under a finger, for floating headers, chat
 * actions, the scroll-to-latest button and the tab bar's side button. [accentFill] is the same
 * button in the app's green.
 */
@Composable
fun WuppGlassCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    imageVector: ImageVector? = null,
    drawableRes: Int? = null,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    tint: Color? = null,
    accentFill: Boolean = false,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    enabled: Boolean = true
) {
    val colors = LocalWaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPress()
    val resolvedTint = tint ?: if (accentFill) {
        colors.brightGreen.contrastingContentColor()
    } else {
        colors.textPrimary
    }
    val live = backdropState?.live == true

    WuppGlassContainer(
        modifier = modifier
            .size(size)
            .then(
                if (classicMode) Modifier.expressivePressScale(interactionSource, pressedScale = 0.90f) else Modifier
            ),
        colors = colors,
        shape = CircleShape,
        elevation = if (size >= 48.dp) 14.dp else 8.dp,
        backdropState = backdropState,
        blurRadius = if (size >= 48.dp) 8.dp else 5.dp,
        refractionHeight = if (size >= 48.dp) 14.dp else 10.dp,
        refractionAmount = if (size >= 48.dp) 28.dp else 20.dp,
        surfaceTintOverride = if (accentFill) colors.brightGreen else null,
        surfaceAlphaOverride = if (accentFill) {
            if (live && !classicMode) TINTED_GLASS_ALPHA else 1f
        } else {
            resolveGlassButtonAlpha(colors.isDark, live)
        },
        rimAlpha = glassRimAlpha(colors.isDark),
        press = press,
        classicMode = classicMode && !accentFill,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .then(if (classicMode) Modifier else Modifier.liquidTouch(press))
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (drawableRes != null) {
                Icon(
                    painter = painterResource(drawableRes),
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            } else if (imageVector != null) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

/** Tint over the blur of a feathered header: its name and status line sit right on this. */
internal const val FEATHERED_BAR_ALPHA_DARK = 0.74f
internal const val FEATHERED_BAR_ALPHA_LIGHT = 0.80f

/** Draws [extra] taller than the space it's given, past the bottom edge. */
private fun Modifier.runOnBelow(extra: Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val placeable = measurable.measure(Constraints.fixed(width, height + extra.roundToPx()))
    layout(width, height) { placeable.place(0, 0) }
}

/**
 * Floating translucent Liquid Glass top bar with live backdrop blur and a razor-thin bottom hairline.
 * Falls back cleanly to a flat elevated bar in Classic mode.
 */
@Composable
fun WuppGlassTopBar(
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    showBottomDivider: Boolean = true,
    /**
     * Runs the header's blur on below it by this much before it fades out. For content that
     * scrolls on under the header, so nothing sharp ever sits behind the header's text.
     */
    feather: Dp = 0.dp,
    height: Dp = 54.dp,
    leading: @Composable RowScope.() -> Unit = {},
    center: @Composable BoxScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val colors = LocalWaColors.current
    val hasLiveBackdrop = !classicMode && backdropState?.live == true
    val backdrop: Backdrop = liveBackdropOrEmpty(backdropState)
    val barTint = resolveChromeBarTintColor(colors)
    // Fading headers need a denser tint than a plain bar, otherwise busy content shows through as mud.
    val barAlpha = resolveChromeBarSurfaceAlpha(
        isDark = colors.isDark,
        renderEffectSupported = hasLiveBackdrop,
        classicMode = classicMode
    ).let { if (showBottomDivider) it else maxOf(it, if (colors.isDark) 0.84f else 0.88f) }

    val feathered = feather > 0.dp && hasLiveBackdrop && !showBottomDivider
    val glassBgModifier = if (classicMode) {
        Modifier.background(colors.appSurface)
    } else if (feathered) {
        val tint = barTint.copy(alpha = if (colors.isDark) FEATHERED_BAR_ALPHA_DARK else FEATHERED_BAR_ALPHA_LIGHT)
        Modifier
            .runOnBelow(feather)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // Starts just under the header's text, so there's no line where the header ends.
                val from = ((size.height - feather.toPx() - 8.dp.toPx()) / size.height).coerceIn(0f, 1f)
                fun at(part: Float) = from + (1f - from) * part
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        from to Color.Black,
                        at(0.25f) to Color.Black.copy(alpha = 0.84f),
                        at(0.5f) to Color.Black.copy(alpha = 0.5f),
                        at(0.75f) to Color.Black.copy(alpha = 0.16f),
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = { blur(18.dp.toPx()) },
                highlight = { Highlight(width = 0.dp, alpha = 0f, style = HighlightStyle.Default) },
                shadow = { Shadow(radius = 0.dp, color = Color.Transparent) },
                innerShadow = { InnerShadow(radius = 0.dp, alpha = 0f) },
                onDrawSurface = { drawRect(tint) }
            )
    } else {
        Modifier
            .then(
                if (!showBottomDivider) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Black,
                                    0.55f to Color.Black,
                                    0.78f to Color.Black.copy(alpha = 0.55f),
                                    1.0f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                } else {
                    Modifier
                }
            )
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = {
                    if (hasLiveBackdrop) {
                        blur(16.dp.toPx())
                    }
                },
                highlight = {
                    Highlight(
                        width = 0.dp,
                        alpha = 0f,
                        style = HighlightStyle.Default
                    )
                },
                shadow = {
                    Shadow(
                        radius = 0.dp,
                        color = Color.Transparent
                    )
                },
                innerShadow = {
                    InnerShadow(
                        radius = 0.dp,
                        alpha = 0f
                    )
                },
                onDrawSurface = {
                    if (showBottomDivider) {
                        drawRect(barTint.copy(alpha = barAlpha))
                    } else {
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to barTint.copy(alpha = barAlpha),
                                0.55f to barTint.copy(alpha = barAlpha * 0.92f),
                                0.78f to barTint.copy(alpha = barAlpha * 0.5f),
                                1.0f to Color.Transparent
                            )
                        )
                    }
                }
            )
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.matchParentSize().then(glassBgModifier))
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = leading
                )
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center,
                    content = center
                )
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = trailing
                )
            }
            if (showBottomDivider) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(
                            if (colors.isDark) Color.White.copy(alpha = 0.08f)
                            else colors.divider
                        )
                )
            }
        }
    }
}

/**
 * Unified translucent frosted glass bottom bar (e.g. chat composer dock) with smooth live backdrop
 * blur and soft top-edge feathering so there is no border line or boxy cutoff.
 */
@Composable
fun WuppGlassBottomBar(
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    fadeBottom: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalWaColors.current
    val hasLiveBackdrop = !classicMode && backdropState?.live == true
    val backdrop: Backdrop = liveBackdropOrEmpty(backdropState)
    val barTint = resolveChromeBarTintColor(colors)
    val barAlpha = resolveChromeBarSurfaceAlpha(
        isDark = colors.isDark,
        renderEffectSupported = hasLiveBackdrop,
        classicMode = classicMode
    )
    // A plain full-width gradient scrim. No blur here: a blurred rectangle behind the floating pill
    // showed up as a hard-edged dark band, so the fade goes smoothly to transparent instead.
    val glassBgModifier = if (classicMode) {
        Modifier.background(colors.appSurface)
    } else {
        val scrimAlpha = if (hasLiveBackdrop) barAlpha * 0.78f else barAlpha
        Modifier.drawBehind {
            val brush = if (fadeBottom) {
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.30f to barTint.copy(alpha = scrimAlpha * 0.6f),
                    0.55f to barTint.copy(alpha = scrimAlpha),
                    0.80f to barTint.copy(alpha = scrimAlpha * 0.6f),
                    1.0f to Color.Transparent
                )
            } else {
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.30f to barTint.copy(alpha = scrimAlpha * 0.6f),
                    0.60f to barTint.copy(alpha = scrimAlpha),
                    1.0f to barTint.copy(alpha = scrimAlpha)
                )
            }
            drawRect(brush = brush)
        }
    }
    Box(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.matchParentSize().then(glassBgModifier))
        Box(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

private data class GlassNavTab(
    val index: Int,
    val label: String,
    val drawableRes: Int? = null,
    val imageVector: ImageVector? = null,
    val outlinedImageVector: ImageVector? = null,
    val badgeCount: Int = 0
)

/**
 * Crossfades a bottom-bar icon between its outlined (idle) and filled (selected) variants on the
 * GPU without any layout jump (Part C3 N4), respecting the active [WuppIconPack].
 */
@Composable
private fun NavTabStateIcon(
    filled: ImageVector,
    outlined: ImageVector?,
    selectProgress: Float,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val pack = LocalWuppIconPack.current
    val idleVector = remember(filled, outlined, pack) {
        pack.resolveNavIcon(filled, outlined ?: filled, selected = false)
    }
    val activeVector = remember(filled, outlined, pack) {
        pack.resolveNavIcon(filled, outlined ?: filled, selected = true)
    }
    if (idleVector == activeVector) {
        androidx.compose.material3.Icon(
            imageVector = activeVector,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            if (selectProgress < 0.999f) {
                androidx.compose.material3.Icon(
                    imageVector = idleVector,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (1f - selectProgress).coerceIn(0f, 1f) }
                )
            }
            if (selectProgress > 0.001f) {
                androidx.compose.material3.Icon(
                    imageVector = activeVector,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = selectProgress.coerceIn(0f, 1f) }
                )
            }
        }
    }
}

/**
 * Turns a pager position (page index + offset fraction, pages in [pagerTabOrder]) into a position
 * in the nav bar's slots ([navTabIds]). Both lists are normally the same order; mapping through
 * the tab ids keeps the pill right even if they differ. Null when a page has no slot.
 */
internal fun mapPagerPositionToNavPosition(
    pagerPosition: Float,
    pagerTabOrder: List<Int>,
    navTabIds: List<Int>
): Float? {
    if (pagerTabOrder.isEmpty() || navTabIds.isEmpty()) return null
    val clamped = pagerPosition.coerceIn(0f, (pagerTabOrder.size - 1).toFloat())
    val lower = kotlin.math.floor(clamped).toInt()
    val upper = (lower + 1).coerceAtMost(pagerTabOrder.lastIndex)
    val fraction = clamped - lower
    val lowerSlot = navTabIds.indexOf(pagerTabOrder[lower])
    val upperSlot = navTabIds.indexOf(pagerTabOrder[upper])
    if (lowerSlot < 0 || upperSlot < 0) return null
    return lowerSlot + (upperSlot - lowerSlot) * fraction
}

internal const val NAV_PILL_BLUR_DP = 14f
internal const val NAV_SCRIM_MID_ALPHA = 0.5f
internal const val NAV_SCRIM_LOW_ALPHA = 0.88f
internal const val NAV_SCRIM_EDGE_ALPHA = 0.94f

/**
 * How solid the floating tab pill is. More solid than other glass, because its small labels sit
 * over whatever list is scrolling past. Without live blur (Smooth mode, older phones) the list
 * under it is sharp, so it's nearly opaque.
 */
internal fun resolveNavPillSurfaceAlpha(isDark: Boolean, liveBlur: Boolean): Float = when {
    liveBlur -> if (isDark) 0.70f else 0.80f
    else -> if (isDark) 0.95f else 0.97f
}

internal fun computeLiquidNavSpan(left: Float, right: Float): Float {
    return (right - left).coerceIn(0.85f, 2.5f)
}

internal fun computeLiquidNavSquash(span: Float): Float {
    val stretchFraction = (span - 1f).coerceIn(0f, 0.7f)
    return 1f - (stretchFraction * 0.16f)
}

/**
 * Widest a tab label can be and still sit inside the capsule-shaped active pill. With 5+ tabs
 * the pill is almost a circle, so a label as wide as the tab poked out of its round ends in
 * languages with long words. [distanceFromCenter] is how far below the pill's middle the label sits.
 */
internal fun computeLiquidNavLabelMaxWidth(tabWidth: Dp, tabHeight: Dp, distanceFromCenter: Dp, sidePadding: Dp = 3.dp): Dp {
    if (tabWidth <= 0.dp || tabHeight <= 0.dp) return 0.dp
    // Capsule = rounded ends of radius min(w, h) / 2 joined by straight sides: horizontal ones
    // on a wide pill, vertical ones on a tall pill (7 tabs).
    val radius = minOf(tabWidth.value, tabHeight.value) / 2f
    val straightX = (tabWidth.value / 2f - radius).coerceAtLeast(0f)
    val straightY = (tabHeight.value / 2f - radius).coerceAtLeast(0f)
    val d = (distanceFromCenter.value - straightY).coerceIn(0f, radius)
    val halfChord = straightX + kotlin.math.sqrt(radius * radius - d * d)
    return ((halfChord - sidePadding.value) * 2f).coerceIn(0f, tabWidth.value).dp
}

internal fun computeLiquidNavBounds(tabWidth: Dp, left: Float, right: Float, maxWidth: Dp): Pair<Dp, Dp> {
    val indicatorOffset = (tabWidth * left).coerceAtLeast(0.dp)
    val span = computeLiquidNavSpan(left, right)
    val indicatorWidth = (tabWidth * span).coerceAtMost(maxWidth - indicatorOffset)
    return Pair(indicatorOffset, indicatorWidth)
}

/**
 * Floating Liquid Glass bottom navigation pill inspired by Kyant0's LiquidBottomTabs:
 * - Outer refractive Capsule bar over live scrolled content
 * - Optical sliding active capsule with spring dynamics, velocity squeeze, and interactive scrub drag
 * - Automatic flat Classic mode when requested
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WuppGlassNavBar(
    currentTab: Int,
    unreadChatsCount: Int,
    onSelectTab: (Int) -> Unit,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = false,
    separateGroupsAndChats: Boolean = false,
    unreadGroupsCount: Int = 0,
    separateChannelsTab: Boolean = false,
    chatsLabel: String = appString(R.string.nav_chats),
    groupsLabel: String = appString(R.string.nav_groups),
    updatesLabel: String = appString(R.string.nav_updates),
    channelsLabel: String = appString(R.string.nav_channels),
    communitiesLabel: String = appString(R.string.glass_chrome_community),
    callsLabel: String = appString(R.string.nav_calls),
    youLabel: String = appString(R.string.nav_you),
    trailingActionIcon: ImageVector? = null,
    trailingActionDrawableRes: Int? = null,
    trailingActionDescription: String = "",
    trailingActionAccentFill: Boolean = false,
    onTrailingActionClick: (() -> Unit)? = null,
    showLabels: Boolean = true,
    compactIcons: Boolean = false,
    hiddenNavTabs: Set<Int> = emptySet(),
    navTabOrder: List<Int> = DEFAULT_NAV_TAB_ORDER,
    onMoveTab: ((tabId: Int, step: Int) -> Unit)? = null,
    onHideTab: ((tabId: Int) -> Unit)? = null,
    onEditTabs: (() -> Unit)? = null,
    /**
     * Where a finger swipe of the home pager is right now (page + offset fraction, in
     * [pagerTabOrder] order), or null when no swipe is running. The active pill follows it
     * frame by frame instead of jumping after the page settles.
     */
    livePagerPosition: (() -> Float?)? = null,
    pagerTabOrder: List<Int> = emptyList(),
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val navIsLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val tabEditingEnabled = onMoveTab != null || onHideTab != null || onEditTabs != null
    var menuTabId by remember { mutableStateOf<Int?>(null) }
    val editBarLabel = stringResource(R.string.nav_tab_edit_bar)
    val tabs = remember(
        separateGroupsAndChats,
        separateChannelsTab,
        hiddenNavTabs,
        navTabOrder,
        unreadChatsCount,
        unreadGroupsCount,
        chatsLabel,
        groupsLabel,
        updatesLabel,
        channelsLabel,
        communitiesLabel,
        callsLabel,
        youLabel
    ) {
        val visible = sanitizeNavTabOrder(navTabOrder).mapNotNull { id ->
            val available = when (id) {
                4 -> separateGroupsAndChats
                6 -> separateChannelsTab
                else -> true
            }
            if (!available || id in hiddenNavTabs) return@mapNotNull null
            val label = when (id) {
                4 -> groupsLabel
                1 -> updatesLabel
                6 -> channelsLabel
                2 -> communitiesLabel
                5 -> callsLabel
                3 -> youLabel
                else -> chatsLabel
            }
            val badge = when (id) {
                0 -> unreadChatsCount
                4 -> unreadGroupsCount
                else -> 0
            }
            GlassNavTab(
                index = id,
                label = label,
                imageVector = navTabIcon(id),
                outlinedImageVector = navTabOutlinedIcon(id),
                badgeCount = badge
            )
        }
        visible.ifEmpty {
            listOf(
                GlassNavTab(
                    index = 0,
                    label = chatsLabel,
                    imageVector = Icons.Rounded.ChatBubble,
                    outlinedImageVector = navTabOutlinedIcon(0),
                    badgeCount = unreadChatsCount
                )
            )
        }
    }
    val fiveTabs = tabs.size >= 5
    val sixTabs = tabs.size >= 6
    val sevenTabs = tabs.size >= 7
    val labelFontSize = when {
        sevenTabs -> 9.sp
        sixTabs -> 9.5.sp
        fiveTabs -> 10.sp
        else -> 11.sp
    }
    val classicLabelFontSize = when {
        sevenTabs -> 9.sp
        sixTabs -> 9.5.sp
        fiveTabs -> 10.sp
        else -> 11.sp
    }

    // Dark theme copies WhatsApp's bar: the same background as the screen, no top line, white
    // icons and labels, and the selected tab in a dark-green pill with a pale-green icon.
    val whatsAppDarkBar = colors.themeMode == WuppThemeMode.DARK
    if (classicMode) {
        androidx.compose.material3.Surface(
            color = if (whatsAppDarkBar) colors.appSurface else colors.elevatedBar,
            tonalElevation = 0.dp,
            modifier = modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                if (!whatsAppDarkBar) {
                    androidx.compose.material3.HorizontalDivider(color = colors.divider, thickness = 0.6.dp)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compactIcons) 54.dp else 64.dp)
                        .padding(horizontal = if (sevenTabs) 0.dp else if (sixTabs) 1.dp else if (fiveTabs) 2.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { tab ->
                        val isSelected = tab.index == currentTab
                        val selectProgress by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0f,
                            animationSpec = WuppMotion.orNone(WuppMotion.move(WuppMotion.MEDIUM_MS), reducedMotion),
                            label = "classic_nav_select_${tab.index}"
                        )
                        val iconTint by animateColorAsState(
                            targetValue = when {
                                isSelected -> colors.pillActiveText
                                whatsAppDarkBar -> colors.textPrimary
                                else -> colors.textSecondary
                            },
                            animationSpec = WuppMotion.orNone(WuppMotion.fade(WuppMotion.MEDIUM_MS), reducedMotion),
                            label = "classic_nav_icon_tint_${tab.index}"
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (isSelected || whatsAppDarkBar) colors.textPrimary else colors.textSecondary,
                            animationSpec = WuppMotion.orNone(WuppMotion.fade(WuppMotion.MEDIUM_MS), reducedMotion),
                            label = "classic_nav_label_tint_${tab.index}"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    contentDescription = tab.label
                                    selected = isSelected
                                }
                                .combinedClickable(
                                    onClick = { onSelectTab(tab.index) },
                                    onLongClick = if (tabEditingEnabled) {
                                        {
                                            menuTabId = tab.index
                                        }
                                    } else null,
                                    onLongClickLabel = if (tabEditingEnabled) editBarLabel else null
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            NavTabLongPressMenu(
                                expanded = menuTabId == tab.index,
                                tabId = tab.index,
                                visibleIds = tabs.map { it.index },
                                isLtr = navIsLtr,
                                backdropState = null,
                                onDismiss = { menuTabId = null },
                                onMoveTab = onMoveTab,
                                onHideTab = onHideTab,
                                onEditTabs = onEditTabs
                            )
                            val pillPadH = if (sixTabs) 10.dp else if (fiveTabs) 12.dp else 16.dp
                            Box(
                                contentAlignment = Alignment.Center
                            ) {
                                // Active indicator pill grows horizontally from the center (Part C3 N4)
                                // without clipping the unread badge layered on top.
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .graphicsLayer {
                                            scaleX = WuppMotion.tabIndicatorScaleX(selectProgress, reducedMotion)
                                            alpha = selectProgress
                                        }
                                        .background(colors.pillActiveBg, CircleShape)
                                )
                                Box(
                                    modifier = Modifier.padding(horizontal = pillPadH, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (tab.drawableRes != null) {
                                        Icon(
                                            painter = painterResource(tab.drawableRes),
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    } else if (tab.imageVector != null) {
                                        NavTabStateIcon(
                                            filled = tab.imageVector,
                                            outlined = tab.outlinedImageVector,
                                            selectProgress = selectProgress,
                                            tint = iconTint,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    if (tab.badgeCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 8.dp, y = (-3).dp)
                                                .clip(CircleShape)
                                                .background(colors.brightGreen)
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                                color = colors.brightGreen.contrastingContentColor(),
                                                fontSize = WuppTextSize.Micro,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                            if (showLabels) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = tab.label,
                                    color = labelColor,
                                    fontSize = classicLabelFontSize,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val outerBackdrop: Backdrop = liveBackdropOrEmpty(backdropState)
    val tabsBackdrop = rememberLayerBackdrop()
    val hasLiveBackdrop = backdropState?.live == true
    val homeWallpaperOn = LocalHomeWallpaperOn.current
    val barSurfaceTint = when {
        whatsAppDarkBar -> colors.appSurface
        colors.isDark -> Color(0xFF141E24)
        else -> Color(0xFFF6F9F7)
    }
    val barSurfaceAlpha = resolveNavPillSurfaceAlpha(
        isDark = colors.isDark,
        liveBlur = hasLiveBackdrop
    )

    val activePosition = tabs.indexOfFirst { it.index == currentTab }.coerceAtLeast(0)
    val scope = rememberCoroutineScope()
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val density = LocalDensity.current
    val navContext = LocalContext.current
    val navAppearance by HomeAppearanceManager.config.collectAsState()
    val navReducedMotion = remember(navAppearance.reducedMotion, navContext) {
        HomeAppearanceManager.isReducedMotionEffective(navContext, navAppearance)
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(activePosition.toFloat()) }
    var pendingScrubVelocity by remember { mutableStateOf<Float?>(null) }
    val leftEdge = remember { Animatable(activePosition.toFloat()) }
    val rightEdge = remember { Animatable((activePosition + 1).toFloat()) }

    val pressProgress by animateFloatAsState(
        targetValue = if (isScrubbing) 1f else 0f,
        animationSpec = WuppMotion.orNone(WuppMotion.springGesture(), reducedMotion),
        label = "liquid_nav_press_progress"
    )
    val lensScale by animateFloatAsState(
        targetValue = if (isScrubbing && !reducedMotion) 1.12f else 1f,
        animationSpec = WuppMotion.orNone(WuppMotion.springPop(), reducedMotion),
        label = "liquid_nav_lens_scale"
    )

    // Liquid stretch-and-settle animation (#67). The stretch comes from two different springs: the
    // leading edge uses WuppMotion's firm gesture spring, the trailing edge the softer no-bounce
    // layout spring, so the pill grows toward the new tab and then catches up.
    // When moving forward, the leading right edge springs ahead quickly while the trailing left edge follows with a softer spring.
    // When moving backward, the leading left edge springs ahead first while the trailing right edge follows.
    // This creates an organic jelly stretch in transit that cleanly contracts and settles back at the destination.
    LaunchedEffect(activePosition, isScrubbing, reducedMotion) {
        // Mid-swipe the active tab flips as soon as the swipe passes halfway. The pill is already
        // following the finger then (below), so springing ahead to the new tab would pull it away
        // from a finger that's holding still. The swipe follower settles it when the swipe ends.
        if (!isScrubbing && livePagerPosition?.invoke() != null) {
            scrubFraction = activePosition.toFloat()
            pendingScrubVelocity = null
            return@LaunchedEffect
        }
        if (!isScrubbing) {
            scrubFraction = activePosition.toFloat()
            val targetLeft = activePosition.toFloat()
            val targetRight = (activePosition + 1).toFloat()
            val releaseVelocity = pendingScrubVelocity
            pendingScrubVelocity = null
            if (releaseVelocity != null) {
                launch { leftEdge.settleGesture(targetLeft, releaseVelocity, navReducedMotion) }
                launch { rightEdge.settleGesture(targetRight, releaseVelocity, navReducedMotion) }
                return@LaunchedEffect
            }
            val currentLeft = leftEdge.value

            if (reducedMotion) {
                leftEdge.snapTo(targetLeft)
                rightEdge.snapTo(targetRight)
            } else if (targetLeft > currentLeft + 0.001f) {
                // Moving forward: right edge leads with brisk spring, left edge follows with softer spring
                launch {
                    rightEdge.animateTo(
                        targetValue = targetRight,
                        animationSpec = WuppMotion.springGesture()
                    )
                }
                launch {
                    leftEdge.animateTo(
                        targetValue = targetLeft,
                        animationSpec = WuppMotion.springLayout()
                    )
                }
            } else if (targetLeft < currentLeft - 0.001f) {
                // Moving backward: left edge leads with brisk spring, right edge follows with softer spring
                launch {
                    leftEdge.animateTo(
                        targetValue = targetLeft,
                        animationSpec = WuppMotion.springGesture()
                    )
                }
                launch {
                    rightEdge.animateTo(
                        targetValue = targetRight,
                        animationSpec = WuppMotion.springLayout()
                    )
                }
            } else {
                // Settle / rest at exact target
                launch {
                    leftEdge.animateTo(
                        targetValue = targetLeft,
                        animationSpec = WuppMotion.springLayout()
                    )
                }
                launch {
                    rightEdge.animateTo(
                        targetValue = targetRight,
                        animationSpec = WuppMotion.springLayout()
                    )
                }
            }
        }
    }

    // Follow a page swipe finger for finger. snapTo() also stops any spring that's running, and
    // the swipe always ends exactly on a whole page, so the pill lands on the right tab.
    if (livePagerPosition != null) {
        val latestNavIds by rememberUpdatedState(tabs.map { it.index })
        val latestPagerOrder by rememberUpdatedState(pagerTabOrder)
        val latestActivePosition by rememberUpdatedState(activePosition)
        LaunchedEffect(livePagerPosition, navReducedMotion) {
            var following = false
            snapshotFlow { livePagerPosition() }.collect { pagerPos ->
                if (isScrubbing) return@collect
                if (pagerPos == null) {
                    // The swipe ended. If its last frame wasn't seen, ease onto the tab it chose.
                    if (following) {
                        following = false
                        val target = latestActivePosition.toFloat()
                        launch { leftEdge.settleGesture(target, 0f, navReducedMotion) }
                        launch { rightEdge.settleGesture(target + 1f, 0f, navReducedMotion) }
                    }
                    return@collect
                }
                // Set before mapping: whatever happens, the end of this swipe settles the pill.
                following = true
                val navPos = mapPagerPositionToNavPosition(pagerPos, latestPagerOrder, latestNavIds)
                    ?: return@collect
                leftEdge.snapTo(navPos)
                rightEdge.snapTo(navPos + 1f)
            }
        }
    }

    val panelOffsetPx by remember(density, isScrubbing) {
        derivedStateOf {
            if (!isScrubbing) 0f
            else {
                val maxIdx = (tabs.size - 1).coerceAtLeast(1).toFloat()
                val delta = ((leftEdge.value - activePosition.toFloat()) / maxIdx).coerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * delta.sign * EaseOut.transform(abs(delta)) }
            }
        }
    }

    val hasTrailingOrb = !classicMode && onTrailingActionClick != null && (trailingActionIcon != null || trailingActionDrawableRes != null)
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Fades the list out behind and below the pill, down through the gesture bar, so
            // half-hidden rows don't peek out around the pill's edges.
            .background(
                if (homeWallpaperOn) {
                    // A Home wallpaper runs to the bottom edge (#461): only a light shade there,
                    // so the picture isn't covered by a dark band.
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.65f to Color.Transparent,
                        1.0f to colors.appSurface.copy(alpha = if (colors.isDark) 0.24f else 0.32f)
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.4f to colors.appSurface.copy(alpha = NAV_SCRIM_MID_ALPHA),
                        0.8f to colors.appSurface.copy(alpha = NAV_SCRIM_LOW_ALPHA),
                        1.0f to colors.appSurface.copy(alpha = NAV_SCRIM_EDGE_ALPHA)
                    )
                }
            )
            .navigationBarsPadding()
            .padding(
                horizontal = when {
                    sevenTabs -> 4.dp
                    sixTabs -> 6.dp
                    fiveTabs -> 10.dp
                    else -> 12.dp
                },
                vertical = 10.dp
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(if (compactIcons) 52.dp else 62.dp)
                .graphicsLayer { translationX = panelOffsetPx }
                .drawBackdrop(
                    backdrop = outerBackdrop,
                    shape = { Capsule() },
                    effects = {
                        if (hasLiveBackdrop) {
                            vibrancy()
                            // Strong enough that text under the pill turns into soft color, not
                            // readable words fighting with the tab labels.
                            blur(NAV_PILL_BLUR_DP.dp.toPx())
                            lens(
                                refractionHeight = 16.dp.toPx(),
                                refractionAmount = 28.dp.toPx(),
                                depthEffect = true
                            )
                        }
                    },
                    highlight = {
                        Highlight(
                            width = 0.65.dp,
                            alpha = if (colors.isDark) 0.72f else 0.94f,
                            style = HighlightStyle.Default
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 20.dp,
                            color = Color.Black.copy(alpha = if (colors.isDark) 0.42f else 0.16f)
                        )
                    },
                    onDrawSurface = {
                        drawRect(barSurfaceTint.copy(alpha = barSurfaceAlpha))
                    }
                )
                .pointerInput(tabs.size, isLtr) {
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isScrubbing = true
                            pendingScrubVelocity = null
                            velocityTracker.resetTracking()
                            scrubFraction = leftEdge.value
                            scope.launch {
                                leftEdge.stop()
                                rightEdge.stop()
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val stepWidth = (size.width.toFloat() - 8.dp.toPx()) / tabs.size.toFloat()
                            if (stepWidth > 0f) {
                                val signedDelta = if (isLtr) dragAmount else -dragAmount
                                scrubFraction = (scrubFraction + signedDelta / stepWidth)
                                    .coerceIn(0f, (tabs.size - 1).toFloat())
                                scope.launch {
                                    leftEdge.snapTo(scrubFraction)
                                    rightEdge.snapTo(scrubFraction + 1f)
                                }
                            }
                        },
                        onDragEnd = {
                            val stepWidth = ((size.width.toFloat() - 8.dp.toPx()) / tabs.size.toFloat())
                                .coerceAtLeast(1f)
                            val signedVelPx = velocityTracker.calculateVelocity().x * (if (isLtr) 1f else -1f)
                            val tabVelocity = signedVelPx / stepWidth
                            val projected = projectGesturePosition(scrubFraction, tabVelocity)
                            val snapped = projected.roundToInt().coerceIn(0, tabs.lastIndex)
                            pendingScrubVelocity = tabVelocity
                            isScrubbing = false
                            tabs.getOrNull(snapped)?.let { onSelectTab(it.index) }
                        },
                        onDragCancel = {
                            pendingScrubVelocity = 0f
                            isScrubbing = false
                        }
                    )
                }
                .padding(4.dp)
        ) {
            val tabWidth = maxWidth / tabs.size
            val currentLeft = leftEdge.value
            val currentRight = rightEdge.value
            val (indicatorOffset, indicatorWidth) = computeLiquidNavBounds(
                tabWidth = tabWidth,
                left = currentLeft,
                right = currentRight,
                maxWidth = maxWidth
            )
            val span = computeLiquidNavSpan(currentLeft, currentRight)
            val verticalSquash = computeLiquidNavSquash(span)
            // Icon box (24dp) + gap (2dp) + one label line, centred in the tab. Measure at the
            // label's lower glyph edge rather than the empty bottom of its line box.
            val labelLineHeight = with(density) { 12.sp.toDp() }
            val labelDistance = (24.dp + 2.dp + labelLineHeight) / 2 - labelLineHeight * 0.3f
            val labelMaxWidth = computeLiquidNavLabelMaxWidth(tabWidth, maxHeight, labelDistance)
            // One size for every tab: shrink all labels together (at most 1.5sp) until the
            // longest fits, then any still too long end in "…". Measured in bold, the widest weight.
            val labelBaseStyle = androidx.compose.material3.LocalTextStyle.current.merge(
                androidx.compose.ui.text.TextStyle(lineHeight = 12.sp, fontWeight = FontWeight.Bold)
            )
            val labelMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
            val sharedLabelFontSize = remember(tabs, labelMaxWidth, labelFontSize, labelBaseStyle, density) {
                val maxPx = with(density) { labelMaxWidth.toPx() }
                val floor = (labelFontSize.value - 1.5f).coerceAtLeast(8f)
                var size = labelFontSize.value
                while (size > floor && tabs.any { tab ->
                        labelMeasurer.measure(
                            text = tab.label,
                            style = labelBaseStyle.copy(fontSize = size.sp),
                            maxLines = 1,
                            softWrap = false
                        ).size.width > maxPx
                    }
                ) {
                    size -= 0.25f
                }
                size.coerceAtLeast(floor).sp
            }

            val lensBackdrop = rememberCombinedBackdrop(outerBackdrop, tabsBackdrop)
            // The lens tint is drawn on top of the magnified icons, so it has to stay see-through.
            // A solid color here buried the selected tab's icon and label.
            val pillSurfaceTint = if (colors.isDark) {
                Color.White.copy(alpha = (0.14f - 0.08f * pressProgress).coerceAtLeast(0.05f))
            } else {
                colors.accentGreen.copy(alpha = (0.12f - 0.05f * pressProgress).coerceAtLeast(0.05f))
            }

            // Tab labels/icons row recorded into tabsBackdrop for optical magnification by active pill
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(tabsBackdrop),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab.index == currentTab
                    val selectProgress by animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0f,
                        animationSpec = WuppMotion.orNone(WuppMotion.move(WuppMotion.MEDIUM_MS), reducedMotion),
                        label = "glass_nav_select_${tab.index}"
                    )
                    val tintColor by animateColorAsState(
                        targetValue = when {
                            isSelected && colors.isDark -> Color.White
                            isSelected -> colors.accentGreen
                            // WhatsApp's tab labels and icons are full white in dark mode.
                            whatsAppDarkBar -> colors.textPrimary
                            colors.isDark -> Color.White.copy(alpha = 0.86f)
                            else -> Color(0xFF202B32).copy(alpha = 0.78f)
                        },
                        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastEffectsSpec(), reducedMotion),
                        label = "glass_nav_tint_${tab.index}"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected && !reducedMotion) 1.09f else 1f,
                        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastSpatialSpec(), reducedMotion),
                        label = "glass_nav_scale_${tab.index}"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = tab.label
                                selected = isSelected
                            }
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab.index) },
                                onLongClick = if (tabEditingEnabled) {
                                    {
                                        menuTabId = tab.index
                                    }
                                } else null,
                                onLongClickLabel = if (tabEditingEnabled) editBarLabel else null
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        NavTabLongPressMenu(
                            expanded = menuTabId == tab.index,
                            tabId = tab.index,
                            visibleIds = tabs.map { it.index },
                            isLtr = navIsLtr,
                            backdropState = backdropState,
                            onDismiss = { menuTabId = null },
                            onMoveTab = onMoveTab,
                            onHideTab = onHideTab,
                            onEditTabs = onEditTabs
                        )
                        Box(
                            modifier = Modifier.size(width = 40.dp, height = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (tab.drawableRes != null) {
                                Icon(
                                    painter = painterResource(tab.drawableRes),
                                    contentDescription = null,
                                    tint = tintColor,
                                    modifier = Modifier
                                        .size(21.dp)
                                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale)
                                )
                            } else if (tab.imageVector != null) {
                                NavTabStateIcon(
                                    filled = tab.imageVector,
                                    outlined = tab.outlinedImageVector,
                                    selectProgress = selectProgress,
                                    tint = tintColor,
                                    modifier = Modifier
                                        .size(21.dp)
                                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale)
                                )
                            }

                            if (tab.badgeCount > 0) {
                                val badgeRing = when {
                                    whatsAppDarkBar -> colors.appSurface
                                    colors.isDark -> Color(0xFF1A2226)
                                    else -> Color.White
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 8.dp, y = (-3).dp)
                                        .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                                        .clip(CircleShape)
                                        .background(colors.brightGreen)
                                        .border(1.5.dp, badgeRing, CircleShape)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                        color = colors.brightGreen.contrastingContentColor(),
                                        fontSize = WuppTextSize.Micro,
                                        lineHeight = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        if (showLabels) {
                            Spacer(modifier = Modifier.height(2.dp))

                            // Capped so the label always stays inside the rounded pill.
                            Text(
                                text = tab.label,
                                modifier = Modifier.widthIn(max = labelMaxWidth),
                                color = tintColor,
                                fontSize = sharedLabelFontSize,
                                lineHeight = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Floating refractive Liquid Glass active tab pill with lens + chromatic aberration on scrub
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScale
                        scaleY = lensScale * verticalSquash
                    }
                    .drawBackdrop(
                        backdrop = lensBackdrop,
                        shape = { Capsule() },
                        effects = {
                            if (hasLiveBackdrop) {
                                lens(
                                    refractionHeight = (6.dp + 4.dp * pressProgress).toPx(),
                                    refractionAmount = (10.dp + 6.dp * pressProgress).toPx(),
                                    depthEffect = true,
                                    chromaticAberration = isScrubbing
                                )
                            }
                        },
                        highlight = {
                            Highlight(
                                width = 0.6.dp,
                                alpha = (0.35f + 0.55f * pressProgress).coerceIn(0f, 1f),
                                style = HighlightStyle.Default
                            )
                        },
                        innerShadow = {
                            InnerShadow(
                                radius = (4.dp + 4.dp * pressProgress),
                                alpha = if (colors.isDark) 0.14f + 0.16f * pressProgress else 0.06f + 0.10f * pressProgress
                            )
                        },
                        onDrawSurface = {
                            drawRect(pillSurfaceTint)
                        }
                    )
            )
        }
        if (hasTrailingOrb) {
            WuppGlassCircleButton(
                onClick = { onTrailingActionClick() },
                contentDescription = trailingActionDescription.ifBlank { appString(R.string.glass_chrome_quick_action) },
                imageVector = trailingActionIcon,
                drawableRes = trailingActionDrawableRes,
                size = 56.dp,
                iconSize = 23.dp,
                accentFill = trailingActionAccentFill,
                backdropState = backdropState,
                classicMode = false
            )
        }
        }
    }
}


/** Long-press menu on a bottom bar tab: move it, hide it, or open the full editor. */
@Composable
private fun NavTabLongPressMenu(
    expanded: Boolean,
    tabId: Int,
    visibleIds: List<Int>,
    isLtr: Boolean,
    backdropState: WuppBackdropState?,
    onDismiss: () -> Unit,
    onMoveTab: ((tabId: Int, step: Int) -> Unit)?,
    onHideTab: ((tabId: Int) -> Unit)?,
    onEditTabs: (() -> Unit)?
) {
    val position = visibleIds.indexOf(tabId)
    // Steps are in tab-list order; on right-to-left layouts the first tab sits on the right.
    val leftStep = if (isLtr) -1 else 1
    val canMoveLeft = position >= 0 && (position + leftStep) in visibleIds.indices
    val canMoveRight = position >= 0 && (position - leftStep) in visibleIds.indices
    WuppGlassMenu(expanded = expanded, onDismissRequest = onDismiss, backdropState = backdropState) {
        if (onMoveTab != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_move_left)) },
                leadingIcon = { Icon(Icons.Rounded.ChevronLeft, contentDescription = null) },
                enabled = canMoveLeft,
                onClick = {
                    onDismiss()
                    onMoveTab(tabId, leftStep)
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_move_right)) },
                leadingIcon = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                enabled = canMoveRight,
                onClick = {
                    onDismiss()
                    onMoveTab(tabId, -leftStep)
                }
            )
        }
        if (onHideTab != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_hide)) },
                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                enabled = visibleIds.size > 1,
                onClick = {
                    onDismiss()
                    onHideTab(tabId)
                }
            )
        }
        if (onEditTabs != null) {
            if (onMoveTab != null || onHideTab != null) HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_edit_bar)) },
                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onEditTabs()
                }
            )
        }
    }
}
