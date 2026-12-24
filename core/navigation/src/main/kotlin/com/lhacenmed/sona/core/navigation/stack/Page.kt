package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import com.lhacenmed.sona.core.designsystem.component.ProvideWindowOverlays
import com.lhacenmed.sona.core.designsystem.component.WindowOverlayLayer
import com.lhacenmed.sona.core.designsystem.component.WindowOverlays
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenCovered
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenEntered

/**
 * One open screen, placed and drawn as [stage] says. Off the top it stays composed and unplaced - it costs nothing to draw and
 * takes no touch - with a lifecycle of its own that stops, as an activity's did: what it follows is let go of, and its back
 * handlers hear nothing. It starts again as a back gesture shows it, and resumes on top. What it lays over the window goes to
 * [overlays] - see [PageOverlays].
 */
@Composable
internal fun Page(stage: Stage, key: Any, isTop: Boolean, isBelow: Boolean, overlays: WindowOverlays, content: @Composable () -> Unit) {
    val latestIsTop = rememberUpdatedState(isTop)
    val isWindowCovered = LocalScreenCovered.current
    val isCovered = remember(isWindowCovered) { derivedStateOf { !latestIsTop.value || isWindowCovered.value } }
    val hasEntered = remember(stage) { derivedStateOf { latestIsTop.value && stage.move?.kind != MoveKind.OPEN } }
    val state = when {
        isTop -> Lifecycle.State.RESUMED
        isBelow && stage.back.isHeld -> Lifecycle.State.STARTED
        else -> Lifecycle.State.CREATED
    }
    PageBox(corner = { stage.back.corner }, paint = { width, height -> with(stage) { paint(key, width, height) } }) {
        ProvideCovered(state, isCovered) {
            CompositionLocalProvider(LocalScreenEntered provides hasEntered) { ProvideWindowOverlays(overlays, content) }
        }
    }
}

/** What the screen [key] lays over the window, over the player too, moving with the screen as if it were drawn on it. */
@Composable
internal fun PageOverlays(stage: Stage, key: Any, overlays: WindowOverlays) {
    Box(
        Modifier.fillMaxSize().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                val paint = with(stage) { paint(key, placeable.width.toFloat(), placeable.height.toFloat()) } ?: return@layout
                placeable.placeWithLayer(0, 0) {
                    draw(paint, stage.back.corner)
                    alpha *= stage.overlayAlpha(key)
                    // The scrim the screen lies under, on these alone rather than across the player between them.
                    colorFilter = if (paint.scrim > 0) ColorFilter.tint(Color.Black.copy(alpha = paint.scrim), BlendMode.SrcAtop) else null
                }
            }
        },
    ) { WindowOverlayLayer(overlays) }
}

private fun GraphicsLayerScope.draw(paint: Paint, corner: Float) {
    scaleX = paint.scale
    scaleY = paint.scale
    translationX = paint.x
    translationY = paint.y
    alpha = paint.alpha
    // The layer is scaled after it is clipped, so the corner is made larger to come out at the window's own.
    if (paint.shaped) shape = RoundedCornerShape(corner / paint.scale)
    clip = paint.shaped
}

/** [content], drawn each frame as [paint] says - not at all for null - with the window's [corner] where it is shaped. */
@Composable
internal fun PageBox(corner: () -> Float, paint: Density.(width: Float, height: Float) -> Paint?, content: @Composable () -> Unit) {
    val edges = rememberGraphicsLayer()
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                val paint = paint(size.width, size.height) ?: return@drawWithContent
                if (paint.around) {
                    // Its edges reach out to fill the window round it, so it lies there as one; inside its rounded corners,
                    // what it draws stays.
                    val (w, h) = size
                    val l = center.x - paint.scale * w / 2 + paint.x
                    val t = center.y - paint.scale * h / 2 + paint.y
                    val window = Path().apply { addRoundRect(RoundRect(l, t, l + paint.scale * w, t + paint.scale * h, CornerRadius(corner()))) }
                    clipPath(window, ClipOp.Difference) { surround(edges, paint) }
                }
                if (paint.scrim > 0) drawRect(Color.Black.copy(alpha = paint.scrim))
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    // Not placed is not drawn: the screen below waits composed, unseen.
                    val paint = paint(placeable.width.toFloat(), placeable.height.toFloat()) ?: return@layout
                    placeable.placeWithLayer(0, 0) { draw(paint, corner()) }
                }
            }
            .drawWithContent {
                if (paint(size.width, size.height)?.around != true) return@drawWithContent drawContent()
                edges.record { this@drawWithContent.drawContent() }
                drawLayer(edges)
            },
    ) { content() }
}

/**
 * Fills the window round a screen drawn as [paint] with its own edges, mirrored out from them: its top bar's colour goes
 * on above it, its bottom's below, its sides' beside it, whatever its colours. Its corners are drawn square under it.
 */
private fun DrawScope.surround(layer: GraphicsLayer, paint: Paint) {
    val (w, h) = size
    val left = center.x - paint.scale * w / 2 + paint.x
    val right = center.x + paint.scale * w / 2 + paint.x
    val top = center.y - paint.scale * h / 2 + paint.y
    val bottom = center.y + paint.scale * h / 2 + paint.y
    fun place(mx: Float, my: Float, pivot: Offset) = withTransform({
        translate(paint.x, paint.y)
        scale(paint.scale, paint.scale, center)
        scale(mx, my, pivot)
    }) { drawLayer(layer) }
    // Mirrored about the edge at [pivot] and stretched [MIRROR_STRETCH] times, so the outermost pixels fill the band.
    fun band(l: Float, t: Float, r: Float, b: Float, mx: Float, my: Float, pivot: Offset) {
        if (r > l && b > t) clipRect(l, t, r, b) { place(mx, my, pivot) }
    }
    place(1f, 1f, center)
    band(left, 0f, right, top, 1f, -MIRROR_STRETCH, Offset.Zero)
    band(left, bottom, right, h, 1f, -MIRROR_STRETCH, Offset(0f, h))
    band(0f, top, left, bottom, -MIRROR_STRETCH, 1f, Offset.Zero)
    band(right, top, w, bottom, -MIRROR_STRETCH, 1f, Offset(w, 0f))
    band(0f, 0f, left, top, -MIRROR_STRETCH, -MIRROR_STRETCH, Offset.Zero)
    band(right, 0f, w, top, -MIRROR_STRETCH, -MIRROR_STRETCH, Offset(w, 0f))
    band(0f, bottom, left, h, -MIRROR_STRETCH, -MIRROR_STRETCH, Offset(0f, h))
    band(right, bottom, w, h, -MIRROR_STRETCH, -MIRROR_STRETCH, Offset(w, h))
}

private const val MIRROR_STRETCH = 48f
