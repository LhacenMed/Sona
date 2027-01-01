package com.lhacenmed.sona.feature.video

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.roundToIntRect
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.dialog.TranslateDialog
import com.lhacenmed.sona.core.designsystem.component.pressable
import com.lhacenmed.sona.core.designsystem.theme.roundedRadius
import com.lhacenmed.sona.core.model.channel
import com.lhacenmed.sona.feature.video.capture.copyFrame
import com.lhacenmed.sona.feature.video.panel.chapters.ChapterDialogs
import com.lhacenmed.sona.feature.video.panel.chapters.ChapterRequest
import com.lhacenmed.sona.feature.video.panel.chapters.ChaptersPanel
import com.lhacenmed.sona.feature.video.panel.chapters.chapterName
import com.lhacenmed.sona.feature.video.panel.AboutPanel
import com.lhacenmed.sona.core.model.indexAt
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.data.contentUri
import com.lhacenmed.sona.core.model.VideoChapter
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.effect.rememberDeviceMusicVolumeController
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.playback.StatsRefresh
import com.lhacenmed.sona.feature.playback.VideoPlaybackState
import com.lhacenmed.sona.feature.playback.bookmarkAt
import com.lhacenmed.sona.feature.video.capture.captureVideoFrame
import com.lhacenmed.sona.feature.video.capture.saveScreenshot
import com.lhacenmed.sona.feature.video.controls.AmbientProgress
import com.lhacenmed.sona.feature.video.controls.BatteryClock
import com.lhacenmed.sona.feature.video.controls.ResumePrompt
import com.lhacenmed.sona.feature.video.controls.VideoAction
import com.lhacenmed.sona.feature.video.controls.VideoBarButton
import com.lhacenmed.sona.feature.video.controls.VideoControlSlots
import com.lhacenmed.sona.feature.video.controls.VideoControlsLayout
import com.lhacenmed.sona.feature.video.controls.VideoControlsState
import com.lhacenmed.sona.feature.video.controls.VideoElapsedTime
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.player.LocalPlayerCheckedColors
import com.lhacenmed.sona.core.designsystem.player.PlayerButtonGroup
import com.lhacenmed.sona.core.designsystem.player.PlayerCheckedColors
import com.lhacenmed.sona.core.designsystem.player.playerTextButton
import com.lhacenmed.sona.feature.video.controls.VideoPosition
import com.lhacenmed.sona.feature.video.controls.VideoEndTime
import com.lhacenmed.sona.feature.video.controls.VideoTimes
import com.lhacenmed.sona.feature.video.controls.VideoSeekBar
import com.lhacenmed.sona.feature.video.controls.VideoTopBar
import com.lhacenmed.sona.feature.video.controls.VideoTransport
import com.lhacenmed.sona.feature.video.controls.rememberIsResumePromptDue
import com.lhacenmed.sona.feature.video.controls.rememberVideoPosition
import com.lhacenmed.sona.feature.video.controls.videoButton
import com.lhacenmed.sona.feature.video.gesture.GestureFeedback
import com.lhacenmed.sona.feature.video.gesture.GestureFeedbackLayer
import com.lhacenmed.sona.feature.video.gesture.GestureFeedbackState
import com.lhacenmed.sona.feature.video.gesture.MAX_VOLUME_LEVEL
import com.lhacenmed.sona.feature.video.gesture.ScreenHalf
import com.lhacenmed.sona.feature.video.gesture.TapZone
import com.lhacenmed.sona.feature.video.gesture.VideoGestureActions
import com.lhacenmed.sona.feature.video.gesture.videoGestures
import com.lhacenmed.sona.feature.video.panel.MorePanel
import com.lhacenmed.sona.feature.video.panel.PlayerPanelHost
import com.lhacenmed.sona.feature.video.panel.QueuePanel
import com.lhacenmed.sona.feature.video.panel.SpeedPanel
import com.lhacenmed.sona.feature.video.panel.TracksPanel
import com.lhacenmed.sona.feature.video.panel.VideoPanel
import com.lhacenmed.sona.feature.video.scrub.ScrubFrames
import com.lhacenmed.sona.feature.video.scrub.ScrubPill
import com.lhacenmed.sona.feature.video.scrub.ScrubPreview
import com.lhacenmed.sona.feature.video.scrub.VideoScrubState
import com.lhacenmed.sona.feature.video.subtitle.SubtitleLayer
import com.lhacenmed.sona.feature.video.subtitle.SubtitleSource
import com.lhacenmed.sona.feature.video.surface.VideoFrame
import com.lhacenmed.sona.feature.video.surface.VideoSurface
import com.lhacenmed.sona.feature.video.surface.VideoZoomState
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What of the player is shown, rounded as it is on the screen. */
private class PlacedShape(private val placed: Placed) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(placed.clip, CornerRadius(placed.corner / placed.scale.coerceAtLeast(0.01f))))
}

/** The level the drag under way has reached - kept across its reports and recompositions. */
private class DragProgress {
    var volumeTarget: Float? = null
}

/**
 * The video player: the picture, the subtitles over it, the gestures' feedback over those, then the controls, which a
 * tap shows and hides, and any panel over all of it.
 *
 * Built so nothing that moves composes this screen: a finger's scrub, a level's drag, the position's tick and the
 * subtitles are each followed by state read only where they are drawn or laid out. This composes again only as
 * playback itself changes - a new video, play or pause - or a control comes or goes.
 *
 * Locking the controls swaps them for the way to unlock alone. It stands as [window] says: full; floating over the screens,
 * the same picture drawn small with controls of its own - see [FloatingVideo]. [onFloat], where it can, has it float.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VideoPlayerScreen(
    viewModel: VideoPlayerViewModel,
    window: VideoPlayerWindow,
    onClose: () -> Unit,
    onFloat: (() -> Unit)?,
    onOpenEqualizer: () -> Unit,
    onEditInfo: (trackId: Long) -> Unit,
    /** Opens the screen of a channel's videos; null where there is none of the app's screens to open. */
    onGoToChannel: ((name: String) -> Unit)?,
) {
    val placement = window.placement
    // Small, wherever it floats: the picture and its subtitles are all there is of the player.
    val isFloating = window.isFloating || window.isInPopup
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val gestureSettings by viewModel.gestureSettings.collectAsStateWithLifecycle()
    val showClock by viewModel.showClock.collectAsStateWithLifecycle()
    val showProgressLine by viewModel.showProgressLine.collectAsStateWithLifecycle()
    val showsTotalDuration by viewModel.showsTotalDuration.collectAsStateWithLifecycle()
    val subtitles by viewModel.subtitles.state.collectAsStateWithLifecycle()
    val soundDelayMs by viewModel.soundDelayMs.collectAsStateWithLifecycle()
    val subtitleStyle by viewModel.subtitleStyle.collectAsStateWithLifecycle()
    // This opening's own, as the rest of what shows: kept as they last were while the screen leaves.
    val replayHeights = playback.replayHeights
    val chapters = playback.chapters
    val downloadedFraction = playback.downloadedFraction
    val current = playback.current
    // Not a Private Folder video's: its channel's screen lists the library's.
    val openChannel = current?.channel?.takeUnless { playback.isPrivate }?.let { name -> onGoToChannel?.let { go -> { go(name) } } }
    val windowSize = LocalWindowInfo.current.containerSize
    val isLandscape = windowSize.width > windowSize.height

    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val controls = remember { VideoControlsState() }
    val zoom = remember { VideoZoomState() }
    val feedback = remember(scope) { GestureFeedbackState(scope) }
    val scrub = remember(viewModel) {
        VideoScrubState(
            onSeek = viewModel::onScrubSeek,
            onSnapped = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            onSeekExactly = viewModel::onSeek,
        )
    }
    val brightness = rememberWindowBrightness()
    val volume = rememberDeviceMusicVolumeController()
    var panel by remember { mutableStateOf<VideoPanel?>(null) }
    // Which language to add subtitles in is being asked - see TranslateDialog.
    var isAddingLanguage by remember { mutableStateOf(false) }
    // What is asked of this video's chapters - another's are not the ones it was asked of. See ChapterDialogs.
    var chapterRequest by remember(current?.id) { mutableStateOf<ChapterRequest?>(null) }
    val drag = remember { DragProgress() }
    // Held for the screenshot button and the scrubbing preview, which read the frame straight off it.
    val surface = remember { arrayOfNulls<SurfaceView>(1) }
    // Any file: a subtitle's type is rarely one the system knows, so it is told by its extension once picked.
    val subtitleFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::onAttachSubtitle)
    }
    LaunchedEffect(scrub) {
        snapshotFlow { scrub.isActive }.collect(viewModel::onScrubbingChange)
    }
    // A scrub is through one video: another under the finger - skipped to by a headset, after one failing, or the queue
    // changed - calls it off. One running to its end waits for the scrub instead - see VideoPlayback.setScrubbing.
    LaunchedEffect(playback.watchedAs, playback.currentQueueIndex) { scrub.cancel() }
    LaunchedEffect(viewModel) {
        viewModel.subtitles.readFailures.collect { context.toast(R.string.video_subtitle_failed) }
    }
    LaunchedEffect(viewModel) {
        viewModel.statsRefreshes.collect { refresh ->
            when (refresh) {
                StatsRefresh.Read -> context.toast(R.string.video_about_refreshed)
                // Why, in its site's or reader's words, so what went wrong can be told apart - and reported.
                is StatsRefresh.Failed -> Toast.makeText(
                    context,
                    refresh.reason?.take(160)?.let { context.getString(R.string.video_about_refresh_failed_because, it) }
                        ?: context.getString(R.string.video_about_refresh_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    // A new video, or a new fitting, starts unzoomed - and one floating shows all of its picture.
    LaunchedEffect(playback.watchedAs, session.aspect, isFloating) { zoom.reset() }

    // The picture's size as last known for this video - a plain holder, kept through a moment of not knowing it,
    // as when the surface comes back from the background, so the frame never falls back to filling the screen.
    val pictureSize = remember(playback.watchedAs) { IntArray(2) }
    if (playback.videoWidth > 0 && playback.videoHeight > 0) {
        pictureSize[0] = playback.videoWidth
        pictureSize[1] = playback.videoHeight
    }
    // Floating, the player is no larger than its picture: told by the library before the player knows it, or taken as a video's
    // usual shape, so it hardly ever changes shape once it is there.
    SideEffect {
        // Out over other apps, it is placed there.
        if (window.isOut) return@SideEffect
        val isKnown = pictureSize[0] > 0
        val ratio = current?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toFloat() / it.height } ?: CoverArtDefaults.VIDEO_ASPECT_RATIO
        placement.picture = { if (isKnown) zoom.shownFrame else placement.fitted(ratio) }
        placement.captureFrame = { size -> surface[0]?.copyFrame(size.width.roundToInt(), size.height.roundToInt())?.asImageBitmap() }
    }
    // Back from over other apps, the picture is drawn here again.
    LaunchedEffect(window.isOut) { if (!window.isOut) surface[0]?.let(viewModel::onSurfaceAvailable) }
    // Shown only once this video's first frame is drawn at its own size - never a frame of another shape first.
    val isPictureShown = playback.hasPicture && pictureSize[0] > 0

    val areControlsUp = controls.isVisible && panel == null
    val isResumePromptDue = rememberIsResumePromptDue(
        resumedFromMs = playback.resumedFromMs,
        isPlaying = playback.isPlaying && playback.hasPicture,
        isScrubbing = scrub.isActive,
        areControlsVisible = controls.isVisible,
    )
    val isResumePromptUp = isResumePromptDue && playback.hasPicture && panel == null && !session.isLocked && !isFloating

    VideoWindowEffects(
        isWindowsOwn = window.ownsWindow,
        orientation = session.orientation,
        isInPlace = { window.placement.presence.value == 1f },
        areControlsShown = controls.isVisible,
        isLocked = session.isLocked,
        brightness = brightness,
    )
    controls.HideAfterTimeout(
        when {
            session.isLocked -> VideoPlayerTokens.LOCKED_HINT_TIMEOUT_MS
            panel != null || !playback.isPlaying || scrub.isHeld -> null
            else -> VideoPlayerTokens.CONTROLS_TIMEOUT_MS
        },
    )
    // Locked, back does nothing but show the way to unlock, so the player is not left by accident either.
    BackHandler(enabled = session.isLocked && !isFloating) { controls.show() }
    BackHandler(enabled = panel != null && !isFloating) { panel = null }
    // A panel has no room in the floating window: it is closed as the player floats.
    LaunchedEffect(isFloating) { if (isFloating) panel = null }

    val position = rememberVideoPosition(viewModel::currentPositionMs, isFollowing = !session.isLocked && !isFloating, isPlaying = playback.isPlaying)
    val isLoaderShown by produceState(false, playback.isBuffering) {
        if (playback.isBuffering) delay(VideoPlayerTokens.LOADER_DELAY_MS.milliseconds)
        value = playback.isBuffering
    }

    val screenshot = rememberScreenshotAction(
        surface = { surface[0] },
        video = current,
        videoWidth = pictureSize[0],
        videoHeight = pictureSize[1],
        positionMs = viewModel::currentPositionMs,
    )

    val gestureActions = rememberUpdatedState(
        videoGestureActions(
            playback = playback,
            settings = gestureSettings,
            isAnswering = !session.isLocked && panel == null,
            onTap = { if (panel != null) panel = null else controls.toggle() },
            controls = controls,
            feedback = feedback,
            scrub = scrub,
            drag = drag,
            viewModel = viewModel,
            onHoldStarted = { if (gestureSettings.longPressVibration) haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            brightness = brightness::level,
            setBrightness = { brightness.level = it },
            // A volume of 0 to MAX_VOLUME_LEVEL: the device's own up to its loudest, then the boost past it.
            volume = { volume.volumeFraction + viewModel.volumeBoost },
            setVolume = { level ->
                volume.setVolumeFraction(level.coerceAtMost(1f))
                viewModel.onVolumeBoostChange((level - 1f).coerceAtLeast(0f))
            },
            zoom = zoom,
        ),
    )

    val floatingCorner = with(LocalDensity.current) { roundedRadius(FloatingVideoCornerRadius).toPx() }
    val subtitleAlpha by animateFloatAsState(if (scrub.isActive) 0f else 1f, tween(VideoPlayerTokens.SCRUB_CHROME_FADE_MS), label = "subtitles")
    val subtitleLayer: @Composable () -> Unit = {
        SubtitleLayer(
            source = subtitles.source,
            timeline = subtitles.timeline,
            offsetMs = subtitles.offsetMs,
            playerCues = viewModel.subtitleCues,
            currentPositionMs = viewModel::currentPositionMs,
            style = subtitleStyle,
            isFloating = isFloating,
            areControlsUp = areControlsUp,
            isResumePromptUp = isResumePromptUp,
            openPanelWidth = panel?.width?.takeIf { isLandscape },
            pictureBottomPx = { zoom.frameBottomPx },
            // Out of the way of the scrub's frame under a scrub.
            modifier = Modifier.graphicsLayer { alpha = subtitleAlpha },
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (playback.isPlaying) Modifier.keepScreenOn() else Modifier)
            .graphicsLayer {
                // Android's pop-up is the whole window.
                if (window.awaitsPopup) alpha = 0f
                if (window.isInPopup || placement.isFull) return@graphicsLayer
                val placed = placement.placed(this, floatingCorner)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = placed.scale
                scaleY = placed.scale
                translationX = placed.offset.x - placed.clip.left * placed.scale
                translationY = placed.offset.y - placed.clip.top * placed.scale
                alpha = placed.alpha
                shape = PlacedShape(placed)
                clip = true
            }
            .background(Color.Black)
            .then(if (isFloating) Modifier else Modifier.videoGestures(gestureActions, WindowInsets.systemGestures.union(videoSafeArea.only(WindowInsetsSides.Vertical)))),
    ) {
        // Its layer shows through whatever fades over it, so the floating video leaves as its last frame alone.
        if (!(window.isLeaving && window.isFloating)) {
            VideoFrame(
                aspect = session.aspect,
                videoWidth = pictureSize[0],
                videoHeight = pictureSize[1],
                zoom = zoom,
                modifier = Modifier.fillMaxSize(),
            ) {
                VideoSurface(
                    onAvailable = { view ->
                        surface[0] = view
                        viewModel.onSurfaceAvailable(view)
                    },
                    onGone = { view ->
                        surface[0] = null
                        viewModel.onSurfaceGone(view)
                    },
                )
            }
        }
        placement.lastFrame?.let { frame ->
            Canvas(Modifier.fillMaxSize()) {
                val picture = placement.picture().roundToIntRect()
                drawImage(frame, dstOffset = picture.topLeft, dstSize = picture.size)
            }
        }
        if (panel != null) Box(Modifier.fillMaxSize().background(VideoPlayerTokens.PanelDim))
        if (!isPictureShown) {
            Box(Modifier.fillMaxSize().background(Color.Black))
        } else if (!window.isFloating) {
            subtitleLayer()
        }

        // Floating, the picture is all there is.
        if (isFloating) return@Box

        val showsLoader = isLoaderShown
        // In landscape the play button, in the middle of the picture, shows it while the controls are up.
        val isLoaderInTransport = isLandscape && areControlsUp
        if (showsLoader && !isLoaderInTransport) {
            // In the middle of the picture: in landscape exactly where the play button stands.
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                ContainedLoadingIndicator(containerColor = VideoPlayerTokens.Ground, indicatorColor = VideoPlayerTokens.ContentColor)
            }
        }

        if (playback.hasFailed) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().windowInsetsPadding(videoSafeArea),
            ) {
                PlayerText(stringResource(R.string.video_cannot_play), VideoPlayerType.Pill, modifier = Modifier.padding(bottom = 96.dp))
            }
        }

        if (showClock && !controls.isVisible) {
            BatteryClock(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(
                        WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.End),
                    )
                    .padding(12.dp),
            )
        }
        if (showProgressLine && !areControlsUp && !session.isLocked && panel == null) {
            AmbientProgress(position, playback.durationMs, Modifier.align(Alignment.BottomCenter))
        }

        GestureFeedbackLayer(feedback)

        AnimatedVisibility(
            visible = if (session.isLocked) controls.isVisible else areControlsUp,
            enter = VideoPlayerTokens.ControlsEnter,
            exit = VideoPlayerTokens.ControlsExit,
        ) {
            if (session.isLocked) {
                LockedControls(
                    onUnlock = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onLockedChange(false)
                        controls.show()
                    },
                    onHint = controls::show,
                )
            } else {
                PlayerControls(
                    title = current?.title.orEmpty(),
                    playback = playback,
                    position = position,
                    isLandscape = isLandscape,
                    isShowingSubtitles = subtitles.source is SubtitleSource.FromFile || subtitles.source is SubtitleSource.Embedded,
                    isLoading = showsLoader && isLoaderInTransport,
                    showsTotalDuration = showsTotalDuration,
                    session = session,
                    scrub = scrub,
                    replayHeights = replayHeights,
                    chapters = chapters,
                    downloadedFraction = downloadedFraction,
                    viewModel = viewModel,
                    onClose = onClose,
                    onLock = {
                        viewModel.onLockedChange(true)
                        controls.show()
                    },
                    onCycleOrientation = { viewModel.onCycleOrientation(isLandscape) },
                    onCycleAspect = viewModel::onCycleAspect,
                    onFloat = onFloat,
                    onOpenPanel = { panel = it },
                )
            }
        }

        ResumePrompt(playback.resumedFromMs, isResumePromptUp, isLandscape, viewModel::onStartOver)

        ScrubPill(scrub, isVisible = scrub.isActive && !areControlsUp, playback.durationMs, chapters, Modifier.align(Alignment.TopCenter))
        ScrubPreview(
            scrub = scrub,
            frames = remember(viewModel) { ScrubFrames(viewModel::onScrubPreviewStart, viewModel::onScrubPreviewMove) },
            isVisible = scrub.isActive && areControlsUp,
            isAboveHeatmap = replayHeights != null,
            videoWidth = pictureSize[0],
            videoHeight = pictureSize[1],
            durationMs = playback.durationMs,
            chapters = chapters,
        )

        // Over the panel, in the app's own colours rather than the panel's.
        if (isAddingLanguage) {
            TranslateDialog(
                title = stringResource(DesignR.string.action_add_language),
                excluded = subtitles.translations.mapNotNullTo(HashSet()) { it.language },
                onTranslate = viewModel.subtitles::addLanguage,
                onDismiss = { isAddingLanguage = false },
            )
        }

        chapterRequest?.let { request ->
            ChapterDialogs(
                request = request,
                chapters = chapters,
                durationMs = playback.durationMs,
                currentPositionMs = viewModel::currentPositionMs,
                onChange = viewModel::onChaptersChange,
                onDismiss = { chapterRequest = null },
            )
        }

        LaunchedEffect(panel) { if (panel == VideoPanel.TRACKS) viewModel.onSoundDelayShown() }
        PlayerPanelHost(panel, isLandscape) { shown ->
            val close = { panel = null }
            when (shown) {
                VideoPanel.TRACKS -> TracksPanel(
                    audioTracks = playback.audioTracks,
                    subtitles = subtitles,
                    textSize = subtitleStyle.textSize,
                    onSelectAudio = viewModel::onSelectAudioTrack,
                    onSelectSubtitle = viewModel.subtitles::choose,
                    onCopySubtitle = viewModel.subtitles::copy,
                    onAddFile = { subtitleFilePicker.launch(arrayOf("*/*")) },
                    // Something to get them from: the page the video came from, or a subtitle of its own.
                    onAddLanguage = { isAddingLanguage = true }.takeIf {
                        subtitles.canAddLanguage && (playback.sourceUrl != null || subtitles.attached != null || subtitles.sideFiles.isNotEmpty() || subtitles.tracks.isNotEmpty())
                    },
                    soundDelayMs = soundDelayMs,
                    onSoundDelayChange = viewModel::onSoundDelayChange,
                    onTextSizeChange = viewModel::onSubtitleTextSizeChange,
                    onOffsetChange = viewModel.subtitles::setOffset,
                    onClose = close,
                )

                VideoPanel.QUEUE -> {
                    val currentItem = playback.queue.getOrNull(playback.currentQueueIndex)
                    val libraryPositions = viewModel.libraryResumePositions.collectAsStateWithLifecycle()
                    val watchedIds = viewModel.watchedVideoIds.collectAsStateWithLifecycle()
                    val privatePositions = if (remember(playback.queue) { playback.queue.any { it.isPrivate } }) {
                        viewModel.privateResumePositions.collectAsStateWithLifecycle(emptyMap())
                    } else null
                    QueuePanel(
                        queue = playback.queue,
                        currentIndex = playback.currentQueueIndex,
                        isPlaying = playback.isPlaying,
                        isShuffled = playback.isShuffled,
                        repeatMode = playback.repeatMode,
                        resumePositionMs = { item ->
                            when {
                                item == currentItem -> position.positionMs
                                item.isPrivate -> privatePositions?.value?.get(item.video.id) ?: 0L
                                else -> libraryPositions.value[item.video.id] ?: 0L
                            }
                        },
                        isWatched = { !it.isPrivate && it.video.id in watchedIds.value },
                        onPlay = viewModel::onPlayQueueItem,
                        onPlayNext = viewModel::onPlayQueueItemNext,
                        onRemove = viewModel::onRemoveQueueItem,
                        onToggleShuffle = viewModel::onToggleShuffle,
                        onCycleRepeatMode = viewModel::onCycleRepeatMode,
                        onClose = close,
                    )
                }

                VideoPanel.SPEED -> SpeedPanel(playback.playbackSpeed, viewModel::onSpeedChange, close)

                VideoPanel.CHAPTERS -> ChaptersPanel(
                    chapters = chapters,
                    currentIndex = chapters.indexAt(viewModel.currentPositionMs()),
                    canEdit = playback.canEditChapters,
                    onSelect = { viewModel.onSeek(it.startMs) },
                    onRequest = { chapterRequest = it },
                    onClose = close,
                )

                VideoPanel.MORE -> MorePanel(
                    actions = moreActions(playback, viewModel, screenshot, onOpenEqualizer, onEditInfo, openChannel) { panel = it },
                    onClose = close,
                )

                // Opened only where there is something to tell - see moreActions - and closed should the next video have nothing.
                VideoPanel.ABOUT -> if (playback.hasAbout) {
                    AboutPanel(
                        stats = playback.stats,
                        sourceUrl = playback.sourceUrl,
                        isRefreshing = playback.isRefreshingStats,
                        onRefresh = viewModel::onRefreshStats.takeIf { playback.sourceUrl != null },
                        onClose = close,
                    )
                } else {
                    LaunchedEffect(Unit) { close() }
                }
            }
        }
    }

    if (window.isFloating && placement.isFloatingStill) {
        FloatingVideo(
            placement = placement,
            isPlaying = playback.isPlaying,
            onTogglePlayPause = viewModel::onTogglePlayPause,
            onListen = { viewModel.onPlayAsAudio() },
            onSkipNext = viewModel::onSkipNext.takeIf { playback.canSkipNext },
            onExpand = window::expand,
            // Its last frame taken first, for it to leave as: closed, the player lets go of the picture there and then.
            onClose = {
                scope.launch {
                    placement.lastFrame = placement.captureFrame(placement.floating().size)
                    onClose()
                }
            },
        ) { if (isPictureShown) subtitleLayer() }
    }
}

/** Every control, unlocked: the same controls however the screen stands - see [VideoControlsLayout]. */
@Composable
private fun PlayerControls(
    title: String,
    playback: VideoPlaybackState,
    position: VideoPosition,
    isLandscape: Boolean,
    isShowingSubtitles: Boolean,
    isLoading: Boolean,
    showsTotalDuration: Boolean,
    session: VideoSession,
    scrub: VideoScrubState,
    replayHeights: FloatArray?,
    chapters: List<VideoChapter>,
    downloadedFraction: Float?,
    viewModel: VideoPlayerViewModel,
    onClose: () -> Unit,
    onLock: () -> Unit,
    onCycleOrientation: () -> Unit,
    onCycleAspect: () -> Unit,
    onFloat: (() -> Unit)?,
    onOpenPanel: (VideoPanel) -> Unit,
) {
    val durationMs = playback.durationMs
    // Read as the position moves, but changing only as another chapter starts: the bar composes once a chapter.
    val chapterIndex by remember(chapters, position) { derivedStateOf { chapters.indexAt(position.positionMs) } }
    // The same: changing only as the video comes to a bookmark, or leaves it.
    val bookmarksMs = playback.bookmarksMs
    val isAtBookmark by remember(bookmarksMs, position) { derivedStateOf { bookmarkAt(position.positionMs, bookmarksMs) != null } }
    val topActions = listOf(
        VideoAction(SonaIcons.PlayAsAudio, stringResource(R.string.video_play_as_audio), viewModel::onPlayAsAudio),
        VideoAction(
            icon = SonaIcons.Subtitles,
            label = stringResource(R.string.video_tracks),
            onClick = { onOpenPanel(VideoPanel.TRACKS) },
            checked = isShowingSubtitles,
        ),
        VideoAction(
            icon = if (isAtBookmark) SonaIcons.BookmarkAdded else SonaIcons.BookmarkAdd,
            label = stringResource(if (isAtBookmark) R.string.video_bookmark_remove else R.string.video_bookmark_add),
            onClick = viewModel::onToggleBookmark,
            checked = isAtBookmark,
        ),
        VideoAction(SonaIcons.MoreVert, stringResource(R.string.video_more), { onOpenPanel(VideoPanel.MORE) }),
    )
    val speed = speedLabel(playback.playbackSpeed)
    val speedName = stringResource(R.string.video_speed)
    val trailingActions = listOf(
        VideoAction(session.aspect.icon, stringResource(R.string.video_aspect), onCycleAspect),
        VideoAction(SonaIcons.PictureInPicture, stringResource(R.string.video_floating_window), onClick = onFloat),
        VideoAction(session.orientation.icon, stringResource(session.orientation.labelRes), onCycleOrientation),
        VideoAction(SonaIcons.QueueMusic, stringResource(R.string.video_queue), { onOpenPanel(VideoPanel.QUEUE) }),
    )
    // Every control within it that is on - the subtitles shown, play while paused - in the player's own second accent.
    val checkedContainer = VideoPlayerTokens.CheckedContainer
    val onCheckedContainer = VideoPlayerTokens.OnCheckedContainer
    val checkedColors = remember(checkedContainer, onCheckedContainer) { PlayerCheckedColors(checkedContainer, onCheckedContainer) }
    CompositionLocalProvider(LocalPlayerCheckedColors provides checkedColors) {
        VideoControlsLayout(
            isLandscape = isLandscape,
            isScrubbing = scrub.isActive,
            slots = VideoControlSlots(
                topBar = {
                    VideoTopBar(
                        title = title,
                        chapter = chapterIndex?.let { index ->
                            if (chapters[index].title.isBlank()) chapterName(chapters, index) else stringResource(R.string.video_chapter, index + 1, chapters[index].title)
                        },
                        onOpenChapters = { onOpenPanel(VideoPanel.CHAPTERS) },
                        onBack = onClose,
                        actions = topActions,
                    )
                },
                transport = { modifier ->
                    VideoTransport(
                        isPlaying = playback.isPlaying,
                        isLoading = isLoading,
                        isLandscape = isLandscape,
                        isShuffled = playback.isShuffled,
                        repeatMode = playback.repeatMode,
                        onTogglePlayPause = viewModel::onTogglePlayPause,
                        onSkipPrevious = { viewModel.onSkipPrevious() }.takeIf { playback.canSkipPrevious },
                        onSkipNext = { viewModel.onSkipNext() }.takeIf { playback.canSkipNext },
                        onToggleShuffle = viewModel::onToggleShuffle,
                        onCycleRepeatMode = viewModel::onCycleRepeatMode,
                        modifier = modifier,
                    )
                },
                seekBar = { modifier -> VideoSeekBar(position, durationMs, scrub, replayHeights, chapters, bookmarksMs, downloadedFraction, modifier) },
                times = { modifier -> VideoTimes(position, durationMs, scrub, showsTotalDuration, viewModel::onToggleEndTime, modifier) },
                elapsedTime = { modifier -> VideoElapsedTime(position, durationMs, scrub, modifier) },
                endTime = { modifier -> VideoEndTime(position, durationMs, scrub, showsTotalDuration, viewModel::onToggleEndTime, modifier) },
                leadingActions = { VideoBarButton(VideoAction(SonaIcons.LockOpen, stringResource(R.string.video_lock), onLock)) },
                trailingActions = {
                    PlayerButtonGroup {
                        playerTextButton(speed, speedName, VideoPlayerTokens.ContentColor) { onOpenPanel(VideoPanel.SPEED) }
                        trailingActions.forEach { videoButton(it) }
                    }
                },
            ),
        )
    }
}

/**
 * The controls locked away: only the way back, held so it is not pressed by accident, and a tap on it saying so by
 * keeping it up.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun LockedControls(onUnlock: () -> Unit, onHint: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout))
            .padding(start = 24.dp, top = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .height(VideoPlayerTokens.BarButtonSize)
                .shadow(12.dp, CircleShape)
                .clip(CircleShape)
                .background(VideoPlayerTokens.Ground)
                .pressable(onClick = onHint, onLongClick = onUnlock, role = Role.Button)
                .padding(start = 14.dp, end = 18.dp),
        ) {
            Icon(SonaIcons.Lock, contentDescription = null, tint = VideoPlayerTokens.ContentColor, modifier = Modifier.size(18.dp))
            PlayerText(stringResource(R.string.video_hold_to_unlock), VideoPlayerType.Pill)
        }
    }
}

/** What has no place of its own on the screen: silencing a video, shaping its sound, taking a frame, its chapters. */
@Composable
private fun moreActions(
    playback: VideoPlaybackState,
    viewModel: VideoPlayerViewModel,
    onScreenshot: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onEditInfo: (trackId: Long) -> Unit,
    onOpenChannel: (() -> Unit)?,
    onOpenPanel: (VideoPanel) -> Unit,
): List<VideoAction> = listOfNotNull(
    // Named and drawn as a video's options have it: a screen of the app's, never its page on the web.
    onOpenChannel?.let { VideoAction(SonaIcons.GoToArtist, stringResource(DesignR.string.options_channel_details), it) },
    VideoAction(
        icon = if (playback.isMuted) SonaIcons.Muted else SonaIcons.Volume,
        label = stringResource(if (playback.isMuted) R.string.video_unmute else R.string.video_mute),
        onClick = viewModel::onToggleMute,
    ),
    // The music's equalizer: a video plays on the same sound, so it is shaped by it just the same.
    VideoAction(SonaIcons.Equalizer, stringResource(R.string.video_equalizer), onOpenEqualizer),
    // A Private Folder video is never saved out to the gallery.
    VideoAction(SonaIcons.Screenshot, stringResource(R.string.video_screenshot), onScreenshot)
        .takeUnless { playback.isPrivate },
    // Its title, channel, date, thumbnail and link, edited in its file - a library video's: the Private Folder's are kept apart.
    playback.current?.takeUnless { playback.isPrivate }?.let { video ->
        VideoAction(SonaIcons.EditNote, stringResource(R.string.video_edit_info), onClick = { onEditInfo(video.id) })
    },
    // For a video without any too: they are made from there.
    VideoAction(SonaIcons.FormatListNumbered, stringResource(R.string.video_chapters), { onOpenPanel(VideoPanel.CHAPTERS) }),
    // What its site counted of it, for a video downloaded with any - or from a page they can be read from.
    VideoAction(SonaIcons.Info, stringResource(R.string.video_about), { onOpenPanel(VideoPanel.ABOUT) }).takeIf { playback.hasAbout },
)

/**
 * What each gesture does - none of them while not [isAnswering] but the tap, and the touch, which keeps the controls up.
 * A swipe across scrubs exactly as the seek bar's thumb does, through the one [scrub].
 */
private fun videoGestureActions(
    playback: VideoPlaybackState,
    settings: VideoGestureSettings,
    isAnswering: Boolean,
    onTap: () -> Unit,
    controls: VideoControlsState,
    feedback: GestureFeedbackState,
    scrub: VideoScrubState,
    drag: DragProgress,
    viewModel: VideoPlayerViewModel,
    onHoldStarted: () -> Unit,
    brightness: () -> Float,
    setBrightness: (Float) -> Unit,
    volume: () -> Float,
    setVolume: (Float) -> Unit,
    zoom: VideoZoomState,
): VideoGestureActions {
    val durationMs = playback.durationMs
    val canDrag = isAnswering && settings.dragsEnabled
    return VideoGestureActions(
        onTouch = controls::onTouch,
        onTap = onTap,
        // Either side seeks back or on; the middle pauses or plays.
        onDoubleTap = settings.doubleTapSeekSeconds?.takeIf { isAnswering }?.let { seconds ->
            { zone ->
                if (zone == TapZone.CENTER) {
                    viewModel.onTogglePlayPause()
                } else {
                    val deltaMs = (if (zone == TapZone.END) seconds else -seconds) * 1_000L
                    viewModel.onSeekBy(deltaMs)
                    feedback.flashDoubleTapSeek(deltaMs)
                }
            }
        },
        onHoldStart = settings.longPressSpeed?.takeIf { isAnswering }?.let { speed ->
            {
                viewModel.onSpeedHoldStart(speed)
                onHoldStarted()
                feedback.show(GestureFeedback.Speed(speed))
            }
        },
        onHoldEnd = {
            viewModel.onSpeedHoldEnd()
            feedback.release()
        },
        onSeekDrag = if (canDrag && durationMs > 0L) {
            { fraction ->
                scrub.begin(viewModel.currentPositionMs())
                val sweepMs = minOf(durationMs, VideoPlayerTokens.SEEK_DRAG_SWEEP_MS)
                scrub.moveTo((scrub.originMs + (fraction * sweepMs).toLong()).coerceIn(0L, durationMs))
            }
        } else {
            null
        },
        onSeekDragEnd = scrub::end,
        onLevelDrag = if (canDrag) {
            { half, fraction ->
                when (half) {
                    ScreenHalf.START -> {
                        setBrightness(brightness() + fraction)
                        feedback.show(GestureFeedback.Brightness(brightness()))
                    }
                    ScreenHalf.END -> {
                        // Followed from the drag rather than read back: the volume moves in steps, a drag smoothly.
                        val target = ((drag.volumeTarget ?: volume()) + fraction).coerceIn(0f, MAX_VOLUME_LEVEL)
                        drag.volumeTarget = target
                        setVolume(target)
                        feedback.show(GestureFeedback.Volume(target))
                    }
                }
            }
        } else {
            null
        },
        onLevelDragEnd = {
            drag.volumeTarget = null
            feedback.release()
        },
        onTransform = if (isAnswering && settings.zoomEnabled) zoom::transform else null,
    )
}

/** A frame taken, waiting for the storage permission it is saved with on Android 9 and earlier. */
private class PendingScreenshot(val frame: Bitmap, val videoName: String)

/**
 * The screenshot button's action: the frame on screen now, at the video's own size, saved among the device's
 * pictures - asking first for the storage permission Android 9 and earlier save with. Every press ends in a toast
 * saying whether it was saved.
 */
@Composable
private fun rememberScreenshotAction(
    surface: () -> SurfaceView?,
    video: Track?,
    videoWidth: Int,
    videoHeight: Int,
    positionMs: () -> Long,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<PendingScreenshot?>(null) }
    val save = { screenshot: PendingScreenshot ->
        scope.launch {
            val isSaved = context.saveScreenshot(screenshot.frame, screenshot.videoName)
            context.toast(if (isSaved) R.string.video_screenshot_saved else R.string.video_screenshot_failed)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val screenshot = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (granted) save(screenshot) else context.toast(R.string.video_screenshot_failed)
    }
    val latestVideo by rememberUpdatedState(video)
    val latestWidth by rememberUpdatedState(videoWidth)
    val latestHeight by rememberUpdatedState(videoHeight)
    val latestPositionMs by rememberUpdatedState(positionMs)
    return remember {
        {
            val shown = latestVideo
            if (shown == null) {
                context.toast(R.string.video_screenshot_failed)
            } else {
                // Read at once, so the frame saved is the one on screen when the button was pressed.
                val atMs = latestPositionMs()
                scope.launch {
                    val frame = context.captureVideoFrame(surface(), latestWidth, latestHeight, shown.contentUri, atMs)
                    when {
                        frame == null -> context.toast(R.string.video_screenshot_failed)
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !AppPermission.STORAGE.isGranted(context) -> {
                            pending = PendingScreenshot(frame, shown.title)
                            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                        else -> save(PendingScreenshot(frame, shown.title))
                    }
                }
            }
        }
    }
}

/** Whether the About panel has anything to tell: the site's counts, or the page they can be read from. */
private val VideoPlaybackState.hasAbout: Boolean get() = stats?.hasCounts == true || sourceUrl != null
