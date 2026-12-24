package com.lhacenmed.sona.feature.video.popup

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.roundToIntRect
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.designsystem.SonaOverlayWindow
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.roundedRadius
import com.lhacenmed.sona.feature.video.FloatingVideo
import com.lhacenmed.sona.feature.video.FloatingVideoCornerRadius
import com.lhacenmed.sona.feature.video.VideoPlayerViewModel
import com.lhacenmed.sona.feature.video.VideoPlayerWindow
import com.lhacenmed.sona.feature.video.subtitle.SubtitleLayer
import com.lhacenmed.sona.feature.video.surface.VideoTexture
import com.lhacenmed.sona.feature.video.touchedBounds
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The floating video, gone on over other apps as [activity] is left: the very one it is over the app's own screens - its corner,
 * its size, its gestures, its controls - in a window of Sona's own. Out and back in, the picture is handed from one window to
 * the other where it stands. [theme] draws it in the player's own. [isOverOtherApp]: [activity] was opened over another app, and
 * is kept out of Recents.
 */
internal class VideoPopup(
    private val activity: ComponentActivity,
    private val window: VideoPlayerWindow,
    private val viewModel: VideoPlayerViewModel,
    private val opening: Long,
    private val isOverOtherApp: Boolean,
    private val theme: @Composable (content: @Composable () -> Unit) -> Unit,
) {
    private val placement = window.placement
    private var overlay: SonaOverlayWindow? = null

    /** On its way out: the video over, or back in the app. */
    private var isLeaving by mutableStateOf(false)

    /** The picture as the app was left, shown until the video draws its own out there. */
    private var leftFrame by mutableStateOf<ImageBitmap?>(null)

    /** Whether the video may go on over other apps - never the Private Folder's, nor any while that is turned off, but for one floating already. */
    fun isWanted(isAutomatic: Boolean): Boolean = viewModel.isShowing.value && !viewModel.playback.value.isPrivate && (isAutomatic || window.isFloating)

    fun show() {
        if (window.isOut || !AppPermission.DISPLAY_OVER_APPS.isGranted(activity)) return
        // One still on its way out, the app left again at once.
        overlay?.remove()
        isLeaving = false
        val from = placement.floating().takeIf { window.isFloating }
        window.isOut = true
        leftFrame = null
        activity.lifecycleScope.launch { leftFrame = placement.captureFrame(placement.floating().size) }
        activity.lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // The app's own frames stop with it: a video still on its way in is there from now on.
            placement.presence.snapTo(1f)
            if (from == null) placement.stand()
        }
        overlay = SonaOverlayWindow(activity) { theme { Content(from) } }.also { it.show() }
        activity.startService(Intent(activity, VideoPopupService::class.java))
        // Android closes what is out of Recents once it is behind another app: listed there while the video floats, it is not.
        if (isOverOtherApp) task?.setExcludeFromRecents(false)
    }

    /** The app is in front again: the video is its own once more, taken over from where it floats. */
    fun comeBack() {
        if (!window.isOut) return
        window.cameFrom = placement.floating()
        window.isOut = false
        // Nothing of Sona's own lies under it there to float over.
        if (isOverOtherApp) window.expand()
        isLeaving = true
    }

    fun remove() {
        overlay?.remove() ?: return
        overlay = null
        if (isOverOtherApp) task?.setExcludeFromRecents(true)
        activity.stopService(Intent(activity, VideoPopupService::class.java))
        if (viewModel.isShowing.value) return
        // Gone from out there, for the next to come in from its beginning.
        activity.lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) { placement.presence.snapTo(0f) }
        window.isOut = false
        window.onLeft(opening)
    }

    /** Full, in the app, brought back to the front for it: the pop-up stays until it is there. */
    private fun expand() {
        window.expand()
        task?.moveToFront()
    }

    private val task: ActivityManager.AppTask?
        get() = activity.getSystemService(ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.runningId == activity.taskId }

    @Composable
    private fun Content(from: Rect?) {
        val density = LocalDensity.current
        val playback by viewModel.playback.collectAsStateWithLifecycle()
        DisplayRoomEffect()
        val current = playback.current
        val ratio = when {
            playback.videoWidth > 0 && playback.videoHeight > 0 -> playback.videoWidth.toFloat() / playback.videoHeight
            current != null && current.width > 0 && current.height > 0 -> current.width.toFloat() / current.height
            else -> CoverArtDefaults.VIDEO_ASPECT_RATIO
        }
        SideEffect { if (window.isOut) placement.picture = { placement.fitted(ratio) } }

        // Floating already, it is there at once, where it was, and moves on into the display's own corner.
        val shown = remember { Animatable(if (from != null) 1f else 0f) }
        val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        LaunchedEffect(Unit) { from?.let { placement.glideFrom(it) } }
        LaunchedEffect(isLeaving) {
            shown.animateTo(if (isLeaving) 0f else 1f, fade)
            if (isLeaving) remove()
        }
        LaunchedEffect(Unit) {
            viewModel.isShowing.first { !it }
            isLeaving = true
        }
        LaunchedEffect(density) {
            snapshotFlow { placement.touchedBounds(density) }.collect { overlay?.place(it) }
        }

        // Laid out in the whole display, as in the app's window, and seen through this one, which is only as large as it is touched.
        Box(
            Modifier.layout { measurable, constraints ->
                val at = placement.touchedBounds(this)
                val placeable = measurable.measure(Constraints.fixed(placement.window.width.roundToInt(), placement.window.height.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-at.left, -at.top) }
            }.graphicsLayer { alpha = shown.value }.then(if (playback.isPlaying) Modifier.keepScreenOn() else Modifier),
        ) {
            val corners = RoundedCornerShape(roundedRadius(FloatingVideoCornerRadius))
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val at = placement.floating().roundToIntRect()
                        val placeable = measurable.measure(Constraints.fixed(at.width.coerceAtLeast(0), at.height.coerceAtLeast(0)))
                        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(at.topLeft) }
                    }
                    .graphicsLayer {
                        shape = corners
                        clip = true
                    }
                    .background(Color.Black),
            ) {
                leftFrame?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                VideoTexture(onAvailable = viewModel::onSurfaceAvailable, onGone = viewModel::onSurfaceGone)
            }
            FloatingVideo(
                placement = placement,
                isPlaying = playback.isPlaying,
                onTogglePlayPause = viewModel::onTogglePlayPause,
                onListen = { viewModel.onPlayAsAudio(watchesOnReturn = true) },
                onSkipNext = viewModel::onSkipNext.takeIf { playback.canSkipNext },
                onExpand = ::expand,
                onClose = viewModel::onPlayerClosed,
            ) { Subtitles() }
        }
    }

    @Composable
    private fun Subtitles() {
        val subtitles by viewModel.subtitles.state.collectAsStateWithLifecycle()
        val style by viewModel.subtitleStyle.collectAsStateWithLifecycle()
        SubtitleLayer(
            source = subtitles.source,
            timeline = subtitles.timeline,
            offsetMs = subtitles.offsetMs,
            playerCues = viewModel.subtitleCues,
            currentPositionMs = viewModel::currentPositionMs,
            style = style,
            isFloating = true,
            areControlsUp = false,
            isResumePromptUp = false,
            openPanelWidth = null,
            pictureBottomPx = { 0f },
        )
    }

    /** The room out there: the display as it stands, clear of its bars and cutouts. */
    @Composable
    private fun DisplayRoomEffect() {
        val context = LocalContext.current
        val margin = with(LocalDensity.current) { SonaComponentStyle.ContentHorizontalPadding.toPx() }
        val configuration = LocalConfiguration.current
        val (size, insets) = remember(configuration) { context.display() }
        SideEffect {
            if (!window.isOut) return@SideEffect
            placement.window = size
            placement.room = { Rect(insets.left + margin, insets.top + margin, size.width - insets.right - margin, size.height - insets.bottom - margin) }
        }
    }

    /** The whole display's size, turned as it is now, and what its bars and cutouts take of its sides. */
    private fun Context.display(): Pair<Size, Insets> {
        val windowManager = applicationContext.getSystemService(WindowManager::class.java)
        val types = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.maximumWindowMetrics
            val size = Size(metrics.bounds.width().toFloat(), metrics.bounds.height().toFloat())
            return size to WindowInsetsCompat.toWindowInsetsCompat(metrics.windowInsets).getInsetsIgnoringVisibility(types)
        }
        // shortcut: the app's own insets, as they were as it was left; read the display's if turning it matters before Android 11.
        val size = Point()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(size)
        val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsetsIgnoringVisibility(types) ?: Insets.NONE
        return Size(size.x.toFloat(), size.y.toFloat()) to insets
    }
}

/**
 * [popup] for as long as [activity] is left: out as the user goes to another app, back in with the app in front. What cannot go
 * on over it pauses, a picture nobody is watching - and, where only the permission was missing, [onPermissionNeeded] hears so.
 * [floatsAtOnce]: a video asked to float does so over the app beneath, there being nothing of Sona's own to float over.
 */
@Composable
internal fun PopupEffects(
    popup: VideoPopup,
    window: VideoPlayerWindow,
    viewModel: VideoPlayerViewModel,
    activity: ComponentActivity,
    floatsAtOnce: Boolean,
    onPermissionNeeded: () -> Unit,
) {
    val isAutomatic by rememberUpdatedState(viewModel.autoPopup.collectAsStateWithLifecycle().value)
    val latestOnPermissionNeeded by rememberUpdatedState(onPermissionNeeded)
    LaunchedEffect(popup) {
        if (!floatsAtOnce || !window.isFloating) return@LaunchedEffect
        popup.show()
        if (window.isOut) activity.moveTaskToBack(true) else window.expand()
    }
    DisposableEffect(popup) {
        // As the user goes, before the app is off the screen, so the video never leaves it.
        val onUserLeaving = Runnable { if (popup.isWanted(isAutomatic)) popup.show() }
        val onLifecycle = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> popup.comeBack()
                Lifecycle.Event.ON_STOP -> {
                    // The display turned off is not the player left: the video plays on, heard, until it is back.
                    val isScreenOn = activity.getSystemService(PowerManager::class.java).isInteractive
                    if (activity.isFinishing || activity.isChangingConfigurations || !isScreenOn) return@LifecycleEventObserver
                    if (popup.isWanted(isAutomatic)) popup.show()
                    if (window.isOut) return@LifecycleEventObserver
                    if (popup.isWanted(isAutomatic) && isAutomatic) latestOnPermissionNeeded()
                    viewModel.onScreenLeft()
                }
                // Whichever way the app was closed - taken away with its task, say.
                Lifecycle.Event.ON_DESTROY -> if (activity.isFinishing) viewModel.onPlayerClosed()
                else -> Unit
            }
        }
        activity.addOnUserLeaveHintListener(onUserLeaving)
        activity.lifecycle.addObserver(onLifecycle)
        onDispose {
            activity.removeOnUserLeaveHintListener(onUserLeaving)
            activity.lifecycle.removeObserver(onLifecycle)
            popup.remove()
        }
    }
}

private val ActivityManager.RecentTaskInfo.runningId: Int
    @Suppress("DEPRECATION")
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) taskId else id
