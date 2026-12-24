package com.lhacenmed.sona.feature.video

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.roundedRadius
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.lhacenmed.sona.core.designsystem.R as DesignR

/** The corners of the floating video, as rounded as everything that floats over a screen. */
internal val FloatingVideoCornerRadius = 16.dp

/** How dark the picture lies under the floating video's controls. */
private const val CONTROLS_SCRIM_ALPHA = 0.5f

/**
 * What lies over the video floating over the screens: [content] - its subtitles - and, tapped, its controls for a moment. It
 * is handled the same over the app's screens and over other apps - see [VideoPopup][com.lhacenmed.sona.feature.video.popup.VideoPopup] -
 * and as Android's own pop-ups are, so there is nothing to learn twice: dragged wherever it is wanted, it goes to the
 * nearest corner as it is let go; let go past a side, it is tucked away there until tapped; thrown out at the foot, it is
 * closed; pinched, or pulled by a side away from its corner, it is made larger or smaller; made small enough, it is mini, the
 * picture alone, until tapped; tapped twice, it opens out. As large as it stands on the screen, so nothing of it is scaled as
 * the picture is.
 */
@Composable
internal fun FloatingVideo(
    placement: VideoPlacement,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onListen: () -> Unit,
    onSkipNext: (() -> Unit)?,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var areControlsShown by remember { mutableStateOf(false) }
    // Each press starts the moment again, so nothing goes from under the finger.
    var presses by remember { mutableStateOf(0) }
    LaunchedEffect(areControlsShown, presses, isPlaying) {
        if (!areControlsShown || !isPlaying) return@LaunchedEffect
        delay(VideoPlayerTokens.CONTROLS_TIMEOUT_MS.milliseconds)
        areControlsShown = false
    }
    // Mini or tucked away, it is only opened back up: its controls are gone for as long as that, and not back by themselves.
    val isPutAway = placement.isMini || placement.isTucked
    LaunchedEffect(isPutAway) { if (isPutAway) areControlsShown = false }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestOnClose by rememberUpdatedState(onClose)
    val latestOnExpand by rememberUpdatedState(onExpand)
    val press = { if (isPutAway) scope.launch { placement.open() } else areControlsShown = !areControlsShown }
    val controlsLabel = stringResource(R.string.video_controls)
    val corners = RoundedCornerShape(roundedRadius(FloatingVideoCornerRadius))
    // Touched a little past where it is seen, and drawn within that.
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val at = placement.touchedBounds(this)
                val placeable = measurable.measure(Constraints.fixed(at.width.coerceAtLeast(0), at.height.coerceAtLeast(0)))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(at.topLeft) }
            }
            .pointerInput(placement) {
                detectWindowGestures(
                    placement = placement,
                    launch = { change -> scope.launch(start = CoroutineStart.UNDISPATCHED) { change() } },
                    onMiniChange = { isMini -> haptics.performHapticFeedback(if (isMini) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick) },
                    onLetGo = { velocity ->
                        if (placement.isThrownOut(velocity)) {
                            scope.launch { placement.fall(velocity) }
                            latestOnClose()
                        } else {
                            scope.launch { placement.settle(velocity) }
                        }
                    },
                )
            }
            .pointerInput(placement, isPutAway) {
                // Put away, a second tap means nothing, so the first is not kept waiting for it.
                detectTapGestures(onDoubleTap = { _: Offset -> latestOnExpand() }.takeUnless { isPutAway }, onTap = { press() })
            }
            .semantics { onClick(controlsLabel) { press(); true } },
    ) {
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val at = placement.floating().roundToIntRect()
                    val touched = placement.touchedBounds(this)
                    val placeable = measurable.measure(Constraints.fixed(at.width.coerceAtLeast(0), at.height.coerceAtLeast(0)))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(at.topLeft - touched.topLeft) }
                }
                .graphicsLayer {
                    alpha = placement.floatingAlpha
                    scaleX = placement.floatingGrowth
                    scaleY = placement.floatingGrowth
                    shape = corners
                    clip = true
                },
        ) {
            if (!isPutAway) content()
            AnimatedVisibility(
                visible = areControlsShown && !isPutAway,
                enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = CONTROLS_SCRIM_ALPHA))) {
                    SonaIconButton(onClick = onExpand, icon = SonaIcons.FullScreen, contentDescription = stringResource(R.string.video_full_screen), modifier = Modifier.align(Alignment.TopStart))
                    SonaIconButton(onClick = onClose, icon = SonaIcons.Close, contentDescription = stringResource(DesignR.string.fab_menu_close), modifier = Modifier.align(Alignment.TopEnd))
                    Row(Modifier.align(Alignment.BottomCenter)) {
                        SonaIconButton(onClick = onListen, icon = SonaIcons.PlayAsAudio, contentDescription = stringResource(R.string.video_play_as_audio))
                        SonaIconButton(
                            onClick = {
                                presses++
                                onTogglePlayPause()
                            },
                            icon = if (isPlaying) SonaIcons.Pause else SonaIcons.Play,
                            contentDescription = stringResource(if (isPlaying) DesignR.string.action_pause else DesignR.string.action_play),
                        )
                        SonaIconButton(
                            onClick = {
                                presses++
                                onSkipNext?.invoke()
                            },
                            icon = SonaIcons.SkipNext,
                            contentDescription = stringResource(DesignR.string.player_control_next),
                            enabled = onSkipNext != null,
                        )
                    }
                }
            }
        }
    }
}

/** How far either way of a side the floating video is pulled by it, rather than moved: Android's own, a finger's width across it. */
private val ResizeReach = 24.dp

/** Where the floating video is touched - see [VideoPlacement.touched]. */
internal fun VideoPlacement.touchedBounds(density: Density): IntRect = with(density) { touched(ResizeReach.toPx(), TuckedTouch.toPx()).roundToIntRect() }

/** How much of the floating video stays in sight, tucked away at a side - Android's own - and how wide that is to touch. */
internal val TuckedStrip = 32.dp
private val TuckedTouch = 48.dp

/**
 * One finger moves the video, or, begun at a side away from its corner, pulls that; two pinch it. Either way it keeps to its
 * corner. Turning mini under the fingers, and back, is told to [onMiniChange] as it does. What moves it is told by the window, not
 * by the video, which moves under the finger.
 */
private suspend fun PointerInputScope.detectWindowGestures(
    placement: VideoPlacement,
    launch: (suspend () -> Unit) -> Unit,
    onMiniChange: (isMini: Boolean) -> Unit,
    onLetGo: (Velocity) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val reach = ResizeReach.toPx()
    val sides = placement.pulledSides(placement.touched(reach, TuckedTouch.toPx()).topLeft + down.position, reach)
    val tracker = VelocityTracker()
    // How far the finger has gone, whether the video moves within its window or its window with it.
    var travelled = Offset.Zero
    var moved = Offset.Zero
    var spread = 1f
    var isMoving = false
    var isDragged = false
    var isResized = false
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.none { it.pressed }) break
        val pan = event.calculatePan()
        travelled += pan
        val zoom = event.calculateZoom()
        if (!isMoving) {
            moved += pan
            spread *= zoom
            isMoving = moved.getDistance() > viewConfiguration.touchSlop || abs(1 - spread) * size.width / 2 > viewConfiguration.touchSlop
            if (!isMoving) continue
        }
        val isPinched = event.changes.count { it.pressed } > 1
        // Tucked away there is nothing of it to pinch: it is only pulled back out.
        val isResizing = (isPinched && !placement.isTucked) || (sides != Offset.Zero && !isPinched)
        when {
            isResizing || isResized -> if (isResizing) {
                val by = if (isPinched) zoom else pulledBy(pan, sides, placement.floating().size)
                val begins = !isResized
                isResized = true
                launch {
                    if (begins) placement.beginResize(isMoved = isDragged)
                    if (placement.resize(by)) onMiniChange(placement.isMini)
                }
            }
            // The finger left of two moves nothing, so lifting them does not throw it.
            !isPinched -> {
                val change = event.changes.first { it.pressed }
                tracker.addPosition(change.uptimeMillis, travelled)
                isDragged = true
                launch { placement.drag(pan) }
            }
        }
        event.changes.forEach { if (it.positionChanged()) it.consume() }
    }
    when {
        isResized -> launch { placement.endResize() }
        isMoving -> onLetGo(tracker.calculateVelocity())
    }
}

/** How many times as large a video of [size] is, pulled out by [pan] at [sides]: as wide as either says, or both on average. */
internal fun pulledBy(pan: Offset, sides: Offset, size: Size): Float {
    val pulls = listOfNotNull((sides.x * pan.x / size.width).takeIf { sides.x != 0f }, (sides.y * pan.y / size.height).takeIf { sides.y != 0f })
    return 1 + pulls.average().toFloat()
}
