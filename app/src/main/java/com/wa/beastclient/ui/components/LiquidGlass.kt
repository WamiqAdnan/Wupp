package com.wa.beastclient.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.tanh

/** Size of the round glass buttons in a header or next to the message box. */
val GlassButtonSize = 40.dp

/**
 * How solid the small glass buttons are. The icon on them has to stay clear over anything that
 * scrolls past, from a white photo in dark mode to a black one in light mode. Without blur it's
 * solid, or sharp text would show through behind the icon.
 */
internal fun resolveGlassButtonAlpha(isDark: Boolean, liveBlur: Boolean): Float = when {
    !liveBlur -> 1f
    else -> if (isDark) 0.56f else 0.60f
}

/** The message box carries text you read while typing, so it has more body than a button. */
internal fun resolveGlassFieldAlpha(isDark: Boolean, liveBlur: Boolean): Float = when {
    !liveBlur -> 1f
    else -> if (isDark) 0.70f else 0.74f
}

/** The light along the edge of a small piece of glass. */
internal fun glassRimAlpha(isDark: Boolean): Float = if (isDark) 0.42f else 0.85f

/** Colored glass stays nearly solid, so the icon on it keeps its contrast. */
internal const val TINTED_GLASS_ALPHA = 0.90f

/** Dark glass over photos and videos: a white icon stays clear even on a white photo. */
internal const val MEDIA_GLASS_ALPHA = 0.60f
private const val MEDIA_GLASS_RIM = 0.34f

/** "Remove animations" on the phone, or Wupp's own setting for it. */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val appearance by HomeAppearanceManager.config.collectAsState()
    return remember(appearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, appearance)
    }
}

/**
 * How a piece of glass answers a finger: it swells a little, leans toward the finger and lights
 * up under it, then springs back. With reduced motion it only lights up.
 *
 * Adapted from the button sample in AndroidLiquidGlass (Apache-2.0).
 */
@Stable
class LiquidPress internal constructor(
    private val scope: CoroutineScope,
    private val moves: Boolean
) {
    private val press = Animatable(0f, PRESS_THRESHOLD)
    private val finger = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var start = Offset.Zero

    /** 0 at rest, 1 while held (it overshoots a little on the way). */
    val progress: Float get() = press.value

    internal val fingerAt: Offset get() = finger.value

    internal fun down(at: Offset) {
        start = at
        scope.launch { finger.snapTo(at) }
        scope.launch { press.animateTo(1f, WuppMotion.springLiquid()) }
    }

    internal fun move(to: Offset) {
        scope.launch { finger.snapTo(to) }
    }

    internal fun up() {
        scope.launch { finger.animateTo(start, WuppMotion.springLiquid()) }
        scope.launch { press.animateTo(0f, WuppMotion.springLiquid()) }
    }

    internal fun GraphicsLayerScope.applyTo() {
        if (!moves || size.minDimension <= 0f) return
        val swell = PRESS_SWELL.toPx() / size.height * press.value
        val pull = finger.value - start
        val limit = size.minDimension
        translationX = limit * tanh(PULL_SLOPE * pull.x / limit)
        translationY = limit * tanh(PULL_SLOPE * pull.y / limit)
        val stretch = PRESS_SWELL.toPx() / size.height
        scaleX = 1f + swell + stretch * (abs(pull.x) / size.maxDimension).coerceAtMost(1f)
        scaleY = 1f + swell + stretch * (abs(pull.y) / size.maxDimension).coerceAtMost(1f)
    }

    private companion object {
        const val PRESS_THRESHOLD = 0.001f
        const val PULL_SLOPE = 0.05f
        val PRESS_SWELL = 4.dp
    }
}

@Composable
internal fun rememberLiquidPress(): LiquidPress {
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()
    return remember(scope, reducedMotion) { LiquidPress(scope, moves = !reducedMotion) }
}

/**
 * Feeds touches to [press] and draws its glow. Only watches: clicks, long presses and drags on
 * the same element work as usual, and a scroll that takes over the finger lets the glass go.
 */
internal fun Modifier.liquidTouch(press: LiquidPress): Modifier = this
    .pointerInput(press) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            press.down(down.position)
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    if (change.position != change.previousPosition) {
                        if (change.isConsumed) break
                        press.move(change.position)
                    }
                }
            } finally {
                press.up()
            }
        }
    }
    .drawBehind {
        val glow = press.progress.coerceIn(0f, 1f)
        if (glow <= 0f || size.minDimension <= 0f) return@drawBehind
        drawRect(Color.White.copy(alpha = 0.06f * glow), blendMode = BlendMode.Plus)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.18f * glow), Color.Transparent),
                center = Offset(
                    press.fingerAt.x.coerceIn(0f, size.width),
                    press.fingerAt.y.coerceIn(0f, size.height)
                ),
                radius = size.minDimension * 1.4f
            ),
            blendMode = BlendMode.Plus
        )
    }

/**
 * Several actions sharing one piece of glass, like the call buttons in a chat's header. In
 * Classic mode it's a plain row of icons.
 */
@Composable
fun WuppGlassCapsule(
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    height: Dp = GlassButtonSize,
    content: @Composable RowScope.() -> Unit
) {
    if (classicMode) {
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, content = content)
        return
    }
    val press = rememberLiquidPress()
    GlassPiece(
        press = press,
        backdropState = backdropState,
        modifier = modifier.height(height)
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .clip(CircleShape)
                .liquidTouch(press)
                // With one action inside, this makes the glass an exact circle.
                .padding(horizontal = 1.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** One icon inside a [WuppGlassCapsule], or a bare icon in a Classic bar. */
@Composable
fun GlassCapsuleAction(
    onClick: () -> Unit,
    contentDescription: String,
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    iconSize: Dp = 22.dp,
    tint: Color = LocalWaColors.current.textPrimary
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = 37.dp, height = GlassButtonSize)
            .expressivePressScale(interactionSource, pressedScale = 0.92f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * The back button of a glass header, with an optional [badge] beside the arrow (unread chats).
 * In Classic mode it's a bare arrow.
 */
@Composable
fun WuppGlassBackButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    imageVector: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
    iconSize: Dp = 22.dp,
    badge: String = "",
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current
) {
    val colors = LocalWaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPress()
    val content: @Composable (Modifier) -> Unit = { inner ->
        Row(
            modifier = inner
                .defaultMinSize(minWidth = GlassButtonSize, minHeight = GlassButtonSize)
                .clip(CircleShape)
                .then(if (classicMode) Modifier else Modifier.liquidTouch(press))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(start = if (badge.isEmpty()) 0.dp else 5.dp, end = if (badge.isEmpty()) 0.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = colors.textPrimary,
                modifier = Modifier.size(iconSize)
            )
            if (badge.isNotEmpty()) {
                Text(
                    text = badge,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
    if (classicMode) {
        content(modifier.expressivePressScale(interactionSource, pressedScale = 0.90f))
    } else {
        GlassPiece(press = press, backdropState = backdropState, modifier = modifier) { content(Modifier) }
    }
}

/** The small-button glass shared by the round buttons, the capsule and the back button. */
@Composable
internal fun GlassPiece(
    press: LiquidPress,
    backdropState: WuppBackdropState?,
    modifier: Modifier = Modifier,
    fill: Color? = null,
    content: @Composable () -> Unit
) {
    val colors = LocalWaColors.current
    val live = backdropState?.live == true
    WuppGlassContainer(
        modifier = modifier,
        colors = colors,
        shape = CircleShape,
        elevation = 8.dp,
        backdropState = backdropState,
        blurRadius = 5.dp,
        refractionHeight = 10.dp,
        refractionAmount = 20.dp,
        surfaceTintOverride = fill,
        surfaceAlphaOverride = when {
            fill == null -> resolveGlassButtonAlpha(colors.isDark, live)
            live -> TINTED_GLASS_ALPHA
            else -> 1f
        },
        rimAlpha = glassRimAlpha(colors.isDark),
        press = press,
        classicMode = false,
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * A round glass button whose long press does something too (the camera: tap for a photo, hold
 * for a video). [WuppGlassCircleButton] is the plain one.
 */
@Composable
fun WuppGlassHoldButton(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = GlassButtonSize,
    /** Colors the glass (the green new-chat button). Null: clear. */
    fill: Color? = null,
    onLongClickLabel: String? = null,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPress()
    val inner: @Composable (Modifier) -> Unit = { m ->
        Box(
            modifier = m
                .size(size)
                .clip(CircleShape)
                .then(if (classicMode) Modifier else Modifier.liquidTouch(press))
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onLongClickLabel = onLongClickLabel,
                    onLongClick = onLongClick,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) { content() }
    }
    if (classicMode) {
        inner(
            modifier
                .expressivePressScale(interactionSource, pressedScale = 0.88f)
                .then(if (fill != null) Modifier.clip(CircleShape).background(fill) else Modifier)
        )
    } else {
        GlassPiece(press = press, backdropState = backdropState, modifier = modifier, fill = fill) { inner(Modifier) }
    }
}

/**
 * Round (or, with [wide], capsule) glass on top of photos and videos. Those screens are dark in
 * every theme, so this glass is dark with white icons in every theme too.
 */
@Composable
fun WuppGlassMediaButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = GlassButtonSize,
    wide: Boolean = false,
    fill: Color = WuppFixedColors.PreviewButton,
    /** False for a color that has to stay as it is, like the white disc of a tool that's on. */
    seeThrough: Boolean = true,
    /** A brighter edge, for a tool that has been used. */
    ring: Boolean = false,
    enabled: Boolean = true,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPress()
    val live = !classicMode && backdropState?.live == true
    val sized = if (wide) modifier.height(size) else modifier.size(size)
    WuppGlassContainer(
        modifier = if (classicMode) sized.expressivePressScale(interactionSource, pressedScale = 0.88f) else sized,
        shape = CircleShape,
        elevation = 6.dp,
        backdropState = if (classicMode) null else backdropState,
        blurRadius = 5.dp,
        refractionHeight = 10.dp,
        refractionAmount = 20.dp,
        surfaceTintOverride = fill,
        surfaceAlphaOverride = if (live && seeThrough) MEDIA_GLASS_ALPHA else 1f,
        showHighlight = !classicMode,
        rimAlpha = MEDIA_GLASS_RIM,
        press = press,
        classicMode = false
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .then(if (ring) Modifier.border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape) else Modifier)
                .then(if (classicMode) Modifier else Modifier.liquidTouch(press))
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = if (wide) Alignment.CenterStart else Alignment.Center,
            content = content
        )
    }
}

/**
 * The message box: glass with enough body to read what you type. In Classic mode it's a flat
 * box in [flatColor].
 */
@Composable
fun WuppGlassField(
    shape: Shape,
    flatColor: Color,
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    content: @Composable BoxScope.() -> Unit
) {
    if (classicMode) {
        Box(modifier = modifier.clip(shape).background(flatColor), content = content)
        return
    }
    val colors = LocalWaColors.current
    WuppGlassContainer(
        modifier = modifier,
        colors = colors,
        shape = shape,
        elevation = 8.dp,
        backdropState = backdropState,
        blurRadius = 9.dp,
        refractionHeight = 10.dp,
        refractionAmount = 20.dp,
        surfaceAlphaOverride = resolveGlassFieldAlpha(colors.isDark, backdropState?.live == true),
        rimAlpha = glassRimAlpha(colors.isDark),
        classicMode = false
    ) {
        Box(modifier = Modifier.clip(shape), content = content)
    }
}

/** A panel of rows floating over the chat (the @mention list, search in a chat). */
@Composable
fun WuppGlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(WuppRadius.XLarge),
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalWaColors.current
    WuppGlassContainer(
        modifier = modifier,
        colors = colors,
        shape = shape,
        elevation = 12.dp,
        backdropState = backdropState,
        blurRadius = 14.dp,
        refractionHeight = 12.dp,
        refractionAmount = 24.dp,
        surfaceTintOverride = colors.elevatedBar,
        surfaceAlphaOverride = resolvePopupGlassAlpha(colors.isDark, liveBlur = backdropState?.live == true, dense = true),
        rimAlpha = glassRimAlpha(colors.isDark),
        classicMode = classicMode
    ) {
        Box(modifier = Modifier.clip(shape), content = content)
    }
}

/** A round piece of glass in [color], for a button that handles its own touches (the mic). */
@Composable
fun WuppGlassTintedCircle(
    color: Color,
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalWaColors.current
    WuppGlassContainer(
        modifier = modifier,
        colors = colors,
        shape = CircleShape,
        elevation = 8.dp,
        backdropState = backdropState,
        blurRadius = 5.dp,
        refractionHeight = 10.dp,
        refractionAmount = 20.dp,
        surfaceTintOverride = color,
        surfaceAlphaOverride = if (backdropState?.live == true) TINTED_GLASS_ALPHA else 1f,
        rimAlpha = glassRimAlpha(colors.isDark),
        classicMode = false,
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * [source]'s recording, drawn from another window. A menu opens in a popup window with its own
 * coordinates, so both positions are taken on the screen.
 */
private class OtherWindowBackdrop(private val source: WuppBackdropState) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        val here = coordinates?.takeIf { it.isAttached } ?: return
        val there = source.coordinates?.takeIf { it.isAttached } ?: return
        val shift = there.positionOnScreen() - here.positionOnScreen()
        translate(shift.x, shift.y) { drawLayer(source.backdrop.graphicsLayer) }
    }
}

/**
 * A dropdown menu made of the same glass as the button that opens it. When the glass isn't live
 * (Smooth mode, older phones, Classic) it's the normal solid menu, so it can always be read (#485).
 */
@Composable
fun WuppGlassMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    content: @Composable ColumnScope.() -> Unit
) {
    if (classicMode) {
        DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier, content = content)
        return
    }
    val shape = RoundedCornerShape(WuppRadius.XLarge)
    if (backdropState?.live != true) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            shape = shape,
            content = content
        )
        return
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = shape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        modifier = Modifier.glassMenuSurface(backdropState, shape).then(modifier),
        content = content
    )
}

/** The glass a menu is made of. Works from inside the menu's own window. */
@Composable
internal fun Modifier.glassMenuSurface(backdropState: WuppBackdropState, shape: Shape): Modifier {
    val colors = LocalWaColors.current
    val backdrop = remember(backdropState) { OtherWindowBackdrop(backdropState) }
    val tint = colors.elevatedBar.copy(alpha = resolvePopupGlassAlpha(colors.isDark, liveBlur = true, dense = true))
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(14.dp.toPx())
            lens(refractionHeight = 12.dp.toPx(), refractionAmount = 24.dp.toPx(), depthEffect = true)
        },
        highlight = {
            Highlight(
                width = 0.6.dp,
                alpha = glassRimAlpha(colors.isDark),
                style = HighlightStyle.Default
            )
        },
        // The popup clips to its shape, so the menu's own elevation draws the shadow.
        shadow = { Shadow(radius = 0.dp, color = Color.Transparent) },
        onDrawSurface = { drawRect(tint) }
    )
}
