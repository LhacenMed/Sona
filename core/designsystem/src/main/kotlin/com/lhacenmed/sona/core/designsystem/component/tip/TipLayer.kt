package com.lhacenmed.sona.core.designsystem.component.tip

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How far the spotlight's hole reaches past its control, and its ring past the control at rest and pressed in. */
private val HoleMargin = 12.dp
private val RingRestMargin = 18.dp
private val RingPressedMargin = 10.dp
private val RingWidth = 2.dp

/** How soft the hole's edge is: the dim easing back in across this much, never a hard line. */
private val HoleFeather = 36.dp

/** How much the spotlight dims the window: darker than a dialog's scrim, so the lit control is all the eye finds. */
private const val SpotlightScrimAlpha = 0.62f

/**
 * The ring acting out a long press on the control, over and over: easing in onto it, held there, then let go - spreading
 * out past it as it fades, as the press's ripple does.
 */
private const val PressMillis = 2_000
private const val ReleasedRingScale = 1.35f
private val ReleaseEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** A tip's card: as wide as it may be, its corners round, lifted off what it lies over. */
private val CardWidth = 288.dp
private val CardShape = RoundedCornerShape(24.dp)
private val CardElevation = 6.dp

/** The card's least distance from the window's edges, and from what it points at. */
private val EdgeMargin = 16.dp
private val CardGap = 10.dp

/** The card's caret: a rounded square turned on its corner, half of it showing past the card's edge. */
private val CaretSize = 12.dp
private val CaretCornerRadius = 2.dp
private val CaretOverlap = 7.dp
private val CaretEdgeInset = 20.dp

/** A card springs in from its caret, a touch past its size, and is gone faster than it came. */
private const val EnterMillis = 320
private val EnterEasing = CubicBezierEasing(0.34f, 1.3f, 0.64f, 1f)
private const val ExitMillis = 150
private const val EnterScale = 0.92f

private val GlyphSize = 32.dp
private val GlyphDotRadius = 5.dp

/**
 * The tip [LocalTipGuide] shows, over the whole window: its card pointing at its control - and, for a spotlight, the window
 * dimmed but for a soft-edged hole the control shows through, a ring in it acting out the long press. Only the
 * hole takes touches then, so the control is the one thing to press. Everything follows the control as it moves, comes in
 * and goes out as one motion that turns back smoothly wherever it is caught, and keeps the last place it knew while it goes.
 */
@Composable
internal fun TipLayer() {
    val guide = LocalTipGuide.current ?: return
    val shown = guide.shown
    var displayed by remember { mutableStateOf<ShownTip?>(null) }
    LaunchedEffect(shown) { if (shown != null) displayed = shown }
    val showing = displayed ?: return
    val tip = showing.tip
    val isShowing = shown === showing

    val appear = remember(showing) { Animatable(0f) }
    LaunchedEffect(showing, isShowing) {
        if (isShowing) {
            appear.animateTo(1f, tween(EnterMillis, easing = EnterEasing))
        } else {
            appear.animateTo(0f, tween(ExitMillis, easing = FastOutLinearInEasing))
            if (displayed === showing) displayed = null
        }
    }
    // Acted out while the nudge shows, and stopped the moment it goes.
    LaunchedEffect(showing, isShowing) { if (isShowing && tip.style == TipStyle.POINTER) guide.anchors[tip]?.demo?.invoke() }

    val anchor = guide.anchors[tip]
    val lastBounds = remember(showing) { arrayOf(Rect.Zero) }
    val bounds = anchor?.bounds?.also { lastBounds[0] = it } ?: lastBounds[0]
    var origin by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPlaced {
                origin = it.positionInWindow()
                size = it.size
            },
    ) {
        if (bounds == Rect.Zero || size == IntSize.Zero) return@Box
        val control = bounds.translate(-origin)
        val density = LocalDensity.current
        val reach = with(density) { if (tip.style == TipStyle.SPOTLIGHT) control.maxDimension / 2f + HoleMargin.toPx() else control.height / 2f }
        if (tip.style == TipStyle.SPOTLIGHT) {
            Spotlight(control, holeRadius = reach, appear = appear::value, takesTouches = isShowing)
        }
        TipCard(
            tip = tip,
            control = control,
            reach = reach,
            window = size,
            appear = appear::value,
            onGotIt = guide::dismiss,
        )
    }
}

/**
 * The window dimmed but for a soft-edged hole around [control], and a ring in it acting out the long press. While it
 * [takesTouches], only the hole lets them through.
 */
@Composable
private fun Spotlight(control: Rect, holeRadius: Float, appear: () -> Float, takesTouches: Boolean) {
    val scrim = MaterialTheme.colorScheme.scrim.copy(alpha = SpotlightScrimAlpha)
    val ringColor = MaterialTheme.colorScheme.primary
    val press by rememberInfiniteTransition(label = "tipPress").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PressMillis, easing = LinearEasing)),
        label = "tipPressProgress",
    )
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = appear().coerceIn(0f, 1f)
                // Drawn apart, so cutting the hole cuts the scrim alone.
                compositingStrategy = CompositingStrategy.Offscreen
            },
    ) {
        val center = control.center
        val feather = HoleFeather.toPx()
        // Clear out to the hole's edge, then the dim easing back in past it - eased, so no line shows where it starts.
        val radius = holeRadius + feather
        val edge = (radius - feather) / radius
        drawRect(scrim)
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.Black,
                edge to Color.Black,
                lerp(edge, 1f, 0.25f) to Color.Black.copy(alpha = 0.84f),
                lerp(edge, 1f, 0.5f) to Color.Black.copy(alpha = 0.5f),
                lerp(edge, 1f, 0.75f) to Color.Black.copy(alpha = 0.16f),
                1f to Color.Transparent,
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
            blendMode = BlendMode.DstOut,
        )
        // Pressed in up to the control's corners, never across them; held as a long press is; then let go, spreading and fading.
        val half = control.maxDimension / 2f
        val pressedRadius = half + RingPressedMargin.toPx()
        val released = stage(press, 0.55f, 1f, ReleaseEasing)
        val ringRadius = if (press < 0.55f) {
            lerp(half + RingRestMargin.toPx(), pressedRadius, stage(press, 0f, 0.2f, FastOutSlowInEasing))
        } else {
            lerp(pressedRadius, pressedRadius * ReleasedRingScale, released)
        }
        val ring = RingWidth.toPx()
        drawCircle(ringColor.copy(alpha = stage(press, 0f, 0.12f) * (1f - released)), ringRadius - ring / 2f, center, style = Stroke(ring))
    }
    if (takesTouches) TouchesAroundHole(control.center, holeRadius)
}

/**
 * Takes every touch but those on the square around the hole, which reach whatever is beneath - the control through it. Four
 * plain blocks rather than one with a hole, as a touch on any one block is never handed to what lies under it.
 */
@Composable
private fun TouchesAroundHole(center: Offset, radius: Float) {
    Layout(content = { repeat(4) { Box(modifier = Modifier.takeTouches()) } }) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val left = (center.x - radius).roundToInt().coerceIn(0, width)
        val right = (center.x + radius).roundToInt().coerceIn(left, width)
        val top = (center.y - radius).roundToInt().coerceIn(0, height)
        val bottom = (center.y + radius).roundToInt().coerceIn(top, height)
        // Above, below, then either side of the hole - in the window's own left and right, as the hole is.
        val blocks = listOf(
            intArrayOf(0, 0, width, top),
            intArrayOf(0, bottom, width, height),
            intArrayOf(0, top, left, bottom),
            intArrayOf(right, top, width, bottom),
        )
        val placeables = measurables.mapIndexed { index, measurable ->
            val (x0, y0, x1, y1) = blocks[index]
            measurable.measure(Constraints.fixed(x1 - x0, y1 - y0))
        }
        layout(width, height) { placeables.forEachIndexed { index, it -> it.place(blocks[index][0], blocks[index][1]) } }
    }
}

private fun Modifier.takeTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

/**
 * [tip]'s card - its glyph, its line and its Got it - its caret pointing at [control] from [reach] away: above it while it is
 * in the window's lower half, below it otherwise, and as near over it as the window's edges allow. It springs out of its
 * caret's point as [appear] rises.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TipCard(tip: Tip, control: Rect, reach: Float, window: IntSize, appear: () -> Float, onGotIt: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isAbove = control.center.y > window.height / 2f
    val pointY = with(density) { if (isAbove) control.center.y - reach - CardGap.toPx() else control.center.y + reach + CardGap.toPx() }
    val pivot = TransformOrigin(control.center.x / window.width, pointY / window.height)

    Layout(
        content = {
            Surface(shape = CardShape, color = colors.inverseSurface, contentColor = colors.inverseOnSurface, shadowElevation = CardElevation) {
                Column(modifier = Modifier.padding(start = 14.dp, top = 14.dp, end = 12.dp, bottom = 8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TipGlyph(tip.glyph)
                        Text(
                            text = stringResource(tip.text),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    TextButton(
                        onClick = onGotIt,
                        shapes = buttonPressShapes(),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.inversePrimary),
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.tip_got_it), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .graphicsLayer { rotationZ = 45f }
                    .clip(RoundedCornerShape(CaretCornerRadius))
                    .background(colors.inverseSurface),
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val shown = appear()
                alpha = shown.coerceIn(0f, 1f)
                scaleX = lerp(EnterScale, 1f, shown)
                scaleY = scaleX
                transformOrigin = pivot
            },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = EdgeMargin.roundToPx()
        val card = measurables[0].measure(Constraints.fixedWidth(min(CardWidth.roundToPx(), max(0, width - 2 * margin))))
        val caretSize = CaretSize.roundToPx()
        val caret = measurables[1].measure(Constraints.fixed(caretSize, caretSize))
        // Placed in the window's own left and right, as the control is.
        val x = (control.center.x - card.width / 2f).roundToInt().coerceIn(margin, max(margin, width - margin - card.width))
        val y = if (isAbove) pointY.roundToInt() - card.height else pointY.roundToInt()
        val caretInset = CaretEdgeInset.roundToPx()
        val caretX = (control.center.x - caretSize / 2f).roundToInt()
            .coerceIn(x + caretInset - caretSize / 2, max(x + caretInset - caretSize / 2, x + card.width - caretInset - caretSize / 2))
        val overlap = CaretOverlap.roundToPx()
        val caretY = if (isAbove) y + card.height - overlap else y - caretSize + overlap
        layout(width, height) {
            card.place(x, y)
            caret.place(caretX, caretY)
        }
    }
}

/** [glyph]'s gesture, acted out over and over in the tip's accent: a press held as its ring fills, or a swipe and its trail. */
@Composable
private fun TipGlyph(glyph: TipGlyph) {
    val accent = MaterialTheme.colorScheme.inversePrimary
    val t by rememberInfiniteTransition(label = "tipGlyph").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (glyph == TipGlyph.HOLD) 1_800 else 1_600, easing = LinearEasing)),
        label = "tipGlyphProgress",
    )
    Canvas(modifier = Modifier.size(GlyphSize)) {
        drawCircle(accent.copy(alpha = 0.18f))
        val dot = GlyphDotRadius.toPx()
        when (glyph) {
            TipGlyph.HOLD -> {
                // The press sinks and the ring fills while it is held; full, the ring fades away as the press lets go, so the
                // next round starts from nothing rather than from a ring snatched away.
                val band = 2.5.dp.toPx()
                val radius = 13.dp.toPx() - band / 2f
                drawArc(
                    color = accent.copy(alpha = 1f - stage(t, 0.62f, 0.86f, FastOutSlowInEasing)),
                    startAngle = -90f,
                    sweepAngle = 360f * stage(t, 0.1f, 0.6f, FastOutSlowInEasing),
                    useCenter = false,
                    topLeft = center - Offset(radius, radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(band),
                )
                val press = lerp(1f, 0.8f, stage(t, 0.08f, 0.16f)) + 0.2f * stage(t, 0.62f, 0.76f)
                drawCircle(accent, dot * press)
            }
            TipGlyph.SWIPE -> {
                // A finger drawn across towards the start, fading in and out, a trail behind it - left to right in every
                // language, as the player it is about is.
                val travel = stage(t, 0f, 0.65f, FastOutSlowInEasing)
                val dotAlpha = stage(t, 0f, 0.15f) - stage(t, 0.65f, 0.85f)
                drawCircle(accent.copy(alpha = dotAlpha), dot, center + Offset(lerp(7f, -8f, travel).dp.toPx(), 0f))
                val trailAlpha = 0.7f * (stage(t, 0.15f, 0.4f) - stage(t, 0.4f, 0.65f))
                val trailLeft = (9f + lerp(6f, -2f, stage(t, 0.15f, 0.65f, FastOutSlowInEasing))).dp.toPx()
                val trailWidth = 16.dp.toPx()
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(accent, Color.Transparent), trailLeft, trailLeft + trailWidth),
                    topLeft = Offset(trailLeft, 14.dp.toPx()),
                    size = Size(trailWidth, 4.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    alpha = trailAlpha.coerceIn(0f, 1f),
                )
            }
        }
    }
}

/** How far [t] has gone through [start]..[end], eased: 0 before it, 1 after. */
private fun stage(t: Float, start: Float, end: Float, easing: Easing = LinearEasing): Float =
    easing.transform(((t - start) / (end - start)).coerceIn(0f, 1f))
