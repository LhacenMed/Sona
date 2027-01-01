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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.layout
import androidx.lifecycle.Lifecycle
import com.lhacenmed.sona.core.designsystem.component.screen.LocalPageBackdrop
import com.lhacenmed.sona.core.designsystem.component.screen.PageBackdrop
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
internal fun Page(stage: Stage, backdrop: Color, frame: PagePaint?, isTop: Boolean, isBelow: Boolean, overlays: WindowOverlays, content: @Composable () -> Unit) {
    val latestIsTop = rememberUpdatedState(isTop)
    val isWindowCovered = LocalScreenCovered.current
    val isCovered = remember(isWindowCovered) { derivedStateOf { !latestIsTop.value || isWindowCovered.value } }
    val hasEntered = remember(stage) { derivedStateOf { latestIsTop.value && stage.move?.kind != MoveKind.OPEN } }
    val state = when {
        isTop -> Lifecycle.State.RESUMED
        isBelow && stage.back.isHeld -> Lifecycle.State.STARTED
        else -> Lifecycle.State.CREATED
    }
    PageBox(
        backdrop,
        corner = { stage.back.corner },
        paint = frame,
        isTop = isTop,
        shade = if (isTop) stage.move?.kind == MoveKind.COMMIT else isBelow && stage.back.isActive,
    ) {
        ProvideCovered(state, isCovered) {
            CompositionLocalProvider(LocalScreenEntered provides hasEntered) { ProvideWindowOverlays(overlays, content) }
        }
    }
}

/** What the screen [key] lays over the window, over the player too, moving with the screen as if it were drawn on it. */
@Composable
internal fun PageOverlays(stage: Stage, key: Any, frame: PagePaint?, overlays: WindowOverlays) {
    Box(
        Modifier.fillMaxSize().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                if (frame != null) placeable.placeWithLayer(0, 0) {
                    val paint = frame(size.width, size.height)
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
internal fun PageBox(
    backdrop: Color,
    corner: () -> Float,
    paint: PagePaint?,
    isTop: Boolean = true,
    shade: Boolean = true,
    content: @Composable () -> Unit,
) {
    val background = remember { PageBackdrop() }
    if (isTop) LocalPageBackdrop.current?.FollowBar { background.topBar }
    Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                if (!shade || paint == null) return@drawWithCache onDrawWithContent { drawContent() }
                // Only content edges fade. The top bar continues into the exposed window at its live tint.
                val outline = Path()
                val depth = 16.dp.toPx()
                val colors = listOf(backdrop, backdrop.copy(alpha = 0f))
                val top = Brush.verticalGradient(colors, endY = depth)
                val bottom = Brush.verticalGradient(colors.reversed(), startY = size.height - depth, endY = size.height)
                val left = Brush.horizontalGradient(colors, endX = depth)
                val right = Brush.horizontalGradient(colors.reversed(), startX = size.width - depth, endX = size.width)
                onDrawWithContent {
                    val page = paint(size.width, size.height)
                    if (page.scrim <= 0f) return@onDrawWithContent drawContent()
                    val topY = center.y * (1 - page.scale) + page.y
                    val scrim = Color.Black.copy(alpha = page.scrim)
                    val artwork = background.artwork
                    if (artwork != null) {
                        drawContent()
                        val x = center.x * (1 - page.scale) + page.x
                        outline.reset()
                        outline.addRoundRect(RoundRect(x, topY, x + size.width * page.scale, topY + size.height * page.scale, CornerRadius(corner())))
                        clipPath(outline, ClipOp.Difference) { drawLayer(artwork) }
                        drawRect(scrim)
                        return@onDrawWithContent
                    }
                    val surface = background.topBar
                    val barHeight = surface?.height ?: 0f
                    if (surface != null && barHeight > 0f) {
                        drawRect(surface.color(), size = Size(size.width, topY + barHeight * page.scale))
                    }
                    drawContent()
                    val opacity = (page.scrim / SCRIM_ALPHA).coerceIn(0f, 1f)
                    withTransform({
                        translate(page.x, page.y)
                        scale(page.scale, page.scale, center)
                    }) {
                        val across = Size(size.width, depth)
                        val along = Size(depth, (size.height - barHeight).coerceAtLeast(0f))
                        if (barHeight == 0f) drawRect(top, size = across, alpha = opacity)
                        drawRect(bottom, Offset(0f, size.height - depth), across, opacity)
                        drawRect(left, Offset(0f, barHeight), along, opacity)
                        drawRect(right, Offset(size.width - depth, barHeight), along, opacity)
                    }
                    drawRect(scrim)
                }
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    // Not placed is not drawn: the screen below waits composed, unseen.
                    if (paint != null) placeable.placeWithLayer(0, 0) { draw(paint(size.width, size.height), corner()) }
                }
            },
    ) { CompositionLocalProvider(LocalPageBackdrop provides background, content = content) }
}
