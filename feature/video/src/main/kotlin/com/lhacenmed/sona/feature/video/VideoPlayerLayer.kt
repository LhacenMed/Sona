package com.lhacenmed.sona.feature.video

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.theme.LocalFastScrollTouchArea
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.player.playerAccentColors
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.designsystem.theme.ThemeConfig
import com.lhacenmed.sona.core.model.ThemeMode
import com.lhacenmed.sona.core.designsystem.theme.colorScheme
import com.lhacenmed.sona.core.designsystem.theme.isDark
import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.core.navigation.stack.Layer
import com.lhacenmed.sona.core.navigation.stack.LayerBackHandler
import com.lhacenmed.sona.core.navigation.stack.LayerCallEffect
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.core.navigation.stack.rememberTopNavigator
import com.lhacenmed.sona.feature.equalizer.EqualizerScreen
import com.lhacenmed.sona.feature.playback.VideoScreenRequest
import com.lhacenmed.sona.feature.tageditor.TagEditorScreen
import com.lhacenmed.sona.feature.video.popup.AndroidPopupEffects
import com.lhacenmed.sona.feature.video.popup.PopupEffects
import com.lhacenmed.sona.feature.video.popup.PopupPermissionDialog
import com.lhacenmed.sona.feature.video.popup.VideoPopup
import com.lhacenmed.sona.feature.video.popup.enterAndroidPopup
import com.lhacenmed.sona.feature.video.popup.hasAndroidPopups
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How the player rises, floats and leaves: with no overshoot, which would show what is beneath its foot. */
private fun <T> placementSpec(): FiniteAnimationSpec<T> = spring(stiffness = Spring.StiffnessMediumLow)

/** Which window the video player is laid in. */
enum class VideoHost(internal val isOwn: Boolean) {
    /** The app's, over its screens. */
    APP(isOwn = false),

    /** One opened over another app, with nothing of Sona's own beneath to float over. */
    OVER_OTHER_APP(isOwn = false),

    /** The video's own over the app's, for it to float in Android's pop-up - see [VideoActivity]. */
    OWN(isOwn = true),

    /** The same over another app. */
    OWN_OVER_OTHER_APP(isOwn = true),
}

/**
 * The video player laid over [stack]'s screens - see [VideoPlayerWindow]. It opens as a video starts being watched, wherever
 * that was, while this window is in front; and leaves as the video ends, whatever ended it: closed here, the Private Folder
 * locked, music started, another opened elsewhere.
 *
 * A screen opened from it - the equalizer, the video's info - has it float over that, and open out again as it closes. Left
 * for another app, it floats on over that - see [VideoPopup], or [AndroidPopupEffects] in its [own window][VideoHost.OWN] -
 * while that is turned on or it was floating already; otherwise it pauses - nobody is watching the picture. The display turned
 * off, it plays on, as itself.
 *
 * Floating, it keeps clear of [floor], how high what stands at the window's foot reaches. In a [host] opened over another app it
 * floats over that, [floatsAtOnce] where it was asked to. [onGoToChannel] opens a channel's videos, which a feature of its own
 * shows; null in a window without them. [openOwnWindow] opens a video in its own window, where the user has it float in Android's
 * pop-up.
 */
@Composable
fun VideoPlayerLayer(
    window: VideoPlayerWindow,
    stack: ScreenStack,
    themeConfig: ThemeConfig,
    host: VideoHost,
    floatsAtOnce: Boolean = false,
    floor: () -> Dp = { 0.dp },
    onGoToChannel: ((AppNavigator, name: String) -> Unit)? = null,
    openOwnWindow: (VideoScreenRequest) -> Unit = {},
) {
    val activity = LocalActivity.current as ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOpenOwnWindow by rememberUpdatedState(openOwnWindow)
    LaunchedEffect(lifecycleOwner, window) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (host == VideoHost.APP) window.onInFront()
            window.openings.collect { if (!host.isOwn && window.opensOwnWindow) latestOpenOwnWindow(it) else window.open(it) }
        }
    }
    if (host == VideoHost.APP) {
        DisposableEffect(stack, onGoToChannel) {
            val screens = AppScreens(stack, onGoToChannel)
            window.own.app = screens
            onDispose { if (window.own.app === screens) window.own.app = null }
        }
    }
    if (!host.isOwn) LayerCallEffect(stack, Layer.VIDEO, onOpen = window::expand, onStepAside = window::float)
    val opening = window.opening
    if (opening == 0L) return

    key(opening) {
        // The player's own for as long as it shows this video, and gone with it.
        val owner = rememberViewModelStoreOwner()
        val viewModel = hiltViewModel<VideoPlayerViewModel, VideoPlayerViewModel.Factory>(owner, creationCallback = { it.create(opening) })

        LaunchedEffect(viewModel) {
            launch { viewModel.playback.collect { window.isPrivate = it.isPrivate } }
            viewModel.isShowing.first { !it }
            // Out over other apps, it leaves from there.
            if (window.isOut) return@LaunchedEffect
            if (window.isInPopup || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                window.placement.presence.snapTo(0f)
                window.onLeft(opening)
            } else {
                window.isLeaving = true
                window.placement.presence.animateTo(0f, placementSpec())
                window.onLeft(opening)
            }
        }
        val placement = window.placement
        LaunchedEffect(placement) {
            if (placement.presence.value == 0f) {
                placement.expansion.snapTo(if (window.isFloating) 0f else 1f)
                placement.stand()
            }
            placement.lastFrame = null
            placement.back.reset()
            // Opened in the pop-up, it is there with it.
            if (window.isInPopup) placement.presence.snapTo(1f) else placement.presence.animateTo(1f, placementSpec())
        }
        LaunchedEffect(window.isFloating) { placement.expansion.animateTo(if (window.isFloating) 0f else 1f, placementSpec()) }
        LayerBackHandler(placement.back, isEnabled = window.coversScreens, onBack = viewModel::onPlayerClosed)

        val coverStyle = LocalCoverStyle.current
        val context = LocalContext.current
        // The music player's accent as it shows it - in the app's own mode, light or dark - not the dark scheme around the picture.
        val isSystemDark = isSystemInDarkTheme()
        val accentColors = remember(themeConfig, isSystemDark) {
            themeConfig.colorScheme(context, themeConfig.isDark(isSystemDark)).playerAccentColors()
        }
        // Dark around the picture, but in the user's own colours - black surfaces only if they chose them.
        val videoTheme by rememberUpdatedState(themeConfig.copy(mode = ThemeMode.DARK))
        val latestCoverStyle by rememberUpdatedState(coverStyle)
        val touchArea = LocalFastScrollTouchArea.current
        val theme: @Composable (@Composable () -> Unit) -> Unit = remember(accentColors, touchArea) {
            { content ->
                SonaTheme(config = videoTheme, coverStyle = latestCoverStyle, fastScrollTouchArea = touchArea, isWholeWindow = false) {
                    // No Surface stands behind the player, and a button's ripple takes its colour from here: black otherwise.
                    CompositionLocalProvider(
                        LocalContentColor provides VideoPlayerTokens.ContentColor,
                        LocalVideoAccentColors provides accentColors,
                        content = content,
                    )
                }
            }
        }
        var size by remember { mutableStateOf(placement.window) }
        FloatingRoomEffect(window, size, floor)
        val latestTheme by rememberUpdatedState(theme)
        val isPrivate = window.isPrivate
        val canPopUp = remember(context) { context.hasAndroidPopups() }
        var missesPermission by remember { mutableStateOf(PopupPermissionAsked.NO) }
        val stackNavigator = rememberTopNavigator(stack, from = { Layer.VIDEO.takeIf { !window.isFloating } })
        val float: (() -> Unit)?
        var navigator = stackNavigator
        var goToChannel = onGoToChannel
        if (host.isOwn) {
            AndroidPopupEffects(window, viewModel, activity, floatsAtOnce)
            // Never the Private Folder's, out over the app.
            float = { activity.enterAndroidPopup(window, viewModel) }.takeIf { canPopUp && !isPrivate }
            val app = window.own.app
            if (host == VideoHost.OWN && app != null && float != null) {
                // A screen opened from the video opens in the app, the video floating over it - as it does within the app's window.
                val appNavigator = rememberTopNavigator(app.stack)
                navigator = remember(appNavigator, viewModel) {
                    object : AppNavigator by appNavigator {
                        override fun go(screen: Screen) {
                            activity.enterAndroidPopup(window, viewModel)
                            appNavigator.go(screen)
                        }
                    }
                }
                goToChannel = app.onGoToChannel
            }
        } else {
            val isOverOtherApp = host == VideoHost.OVER_OTHER_APP
            val popup = remember(viewModel) { VideoPopup(activity, window, viewModel, opening, isOverOtherApp) { content -> latestTheme(content) } }
            PopupEffects(popup, window, viewModel, activity, floatsAtOnce = isOverOtherApp, onPermissionNeeded = { missesPermission = PopupPermissionAsked.AS_LEFT })
            float = if (!isOverOtherApp) {
                window::float
            } else {
                {
                    popup.show()
                    if (window.isOut) activity.moveTaskToBack(true) else missesPermission = PopupPermissionAsked.TO_FLOAT
                }
            }
        }
        theme {
            CompositionLocalProvider(
                LocalNavigator provides navigator,
                // Nothing of the app's stands over the player's foot: its lists end where they end.
                LocalBottomContentPadding provides 0.dp,
            ) {
                Box(
                    Modifier.fillMaxSize().onSizeChanged {
                        size = it.toSize()
                        if (!window.isOut) placement.window = size
                    },
                ) {
                    VideoPlayerScreen(
                        viewModel = viewModel,
                        window = window,
                        onClose = viewModel::onPlayerClosed,
                        onFloat = float,
                        // The video plays on over it, for its sound to be heard as it is shaped.
                        onOpenEqualizer = { navigator.go(EqualizerScreen) },
                        onGoToChannel = goToChannel?.let { go -> { name -> go(navigator, name) } },
                        onEditInfo = { trackId ->
                            viewModel.onScreenLeft()
                            navigator.go(TagEditorScreen(trackId))
                        },
                    )
                }
                if (missesPermission != PopupPermissionAsked.NO) {
                    PopupPermissionDialog(
                        onDecline = {
                            // Asked as the app is left, it is not asked each time: turned back on in the settings, it is again.
                            if (missesPermission == PopupPermissionAsked.AS_LEFT) viewModel.onAutoPopupDeclined()
                            missesPermission = PopupPermissionAsked.NO
                        },
                        onDismiss = { missesPermission = PopupPermissionAsked.NO },
                    )
                }
            }
        }
    }
}

/** What the permission to float over other apps is asked for: the app left with a video on, or its floating window pressed. */
private enum class PopupPermissionAsked { NO, AS_LEFT, TO_FLOAT }

/**
 * The room the floating video has here: the window clear of its bars, its cutouts and the keyboard, and of what stands at its foot.
 * Out over other apps it has the display's, and comes back into this one from where it was - see [VideoPopup].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingRoomEffect(window: VideoPlayerWindow, size: Size, floor: () -> Dp) {
    val placement = window.placement
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).union(WindowInsets.ime)
    val latestFloor by rememberUpdatedState(floor)
    SideEffect {
        placement.isRtl = direction == LayoutDirection.Rtl
        placement.tuckedStrip = with(density) { TuckedStrip.toPx() }
        if (window.isOut) return@SideEffect
        placement.window = size
        placement.room = {
            with(density) {
                val margin = SonaComponentStyle.ContentHorizontalPadding.toPx()
                val foot = maxOf(insets.getBottom(this).toFloat(), latestFloor().toPx())
                Rect(
                    left = insets.getLeft(this, direction) + margin,
                    top = insets.getTop(this) + margin,
                    right = placement.window.width - insets.getRight(this, direction) - margin,
                    bottom = placement.window.height - foot - margin,
                )
            }
        }
    }
    LaunchedEffect(window.isOut) {
        if (window.isOut) return@LaunchedEffect
        window.cameFrom?.let { placement.glideFrom(it) }
        window.cameFrom = null
    }
}
