package com.lhacenmed.sona.feature.video.popup

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.playback.VideoPlayback
import com.lhacenmed.sona.feature.video.R
import com.lhacenmed.sona.feature.video.VideoPlayerViewModel
import com.lhacenmed.sona.feature.video.VideoPlayerWindow
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import com.lhacenmed.sona.core.common.R as CommonR
import com.lhacenmed.sona.core.designsystem.R as DesignR

/** The widest and the tallest the pop-up may be, as Android allows. */
private val WidestPopup = Rational(239, 100)
private val TallestPopup = Rational(100, 239)

/** Its shape before the picture's is known. */
private val DefaultPopup = Rational(16, 9)

/** How long the picture stands still before the pop-up is told where it would grow out of. */
private const val PICTURE_SETTLE_MILLIS = 200L

/**
 * Android's own pop-up of the video, as the picture and the playback stand: shaped as the picture and growing out of [picture],
 * where it lies in the window; with what closes it to be listened to, play and pause, and the next video on it - the three
 * Android always has room for, the last faded while nothing comes after - and, while [canFloat], gone into by itself as the
 * player is left.
 */
internal data class AndroidPopup(
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val isPlaying: Boolean = true,
    val canSkipNext: Boolean = false,
    val canFloat: Boolean = false,
    val picture: Rect? = null,
)

/** Whether this device has such pop-ups at all - some, such as many TVs and low-memory ones, have none. */
internal fun Context.hasAndroidPopups(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

internal fun Context.popupParams(popup: AndroidPopup): PictureInPictureParams =
    PictureInPictureParams.Builder()
        .setAspectRatio(popup.aspectRatio)
        .setActions(listOf(playAsAudioAction(), playPauseAction(popup.isPlaying), nextAction(popup.canSkipNext)))
        .setSourceRectHint(popup.picture)
        .apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setAutoEnterEnabled(popup.canFloat)
                setSeamlessResizeEnabled(true)
            }
        }
        .build()

/** The video's own window goes into the pop-up; the screens under it are there again from the first frame of that. */
internal fun ComponentActivity.enterAndroidPopup(window: VideoPlayerWindow, viewModel: VideoPlayerViewModel) {
    window.isInPopup = true
    // Not seen yet, it grows out of nothing: Android fades it in instead, rather than stretch a picture still on its way.
    val picture = window.placement.picture().takeUnless { window.awaitsPopup }?.let { Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
    window.isInPopup = enterPictureInPictureMode(popupParams(viewModel.popup(canFloat = !viewModel.playback.value.isPrivate, picture)))
}

private fun VideoPlayerViewModel.popup(canFloat: Boolean, picture: Rect?) =
    playback.value.let { AndroidPopup(it.videoWidth, it.videoHeight, it.isPlaying, it.canSkipNext, canFloat, picture) }

/**
 * Keeps Android told of the pop-up [activity] - the video's own window - would go into as it is left, and [window] of whether it
 * is in it. [floatsAtOnce]: the video was asked to float, where it could not open in the pop-up already.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun AndroidPopupEffects(window: VideoPlayerWindow, viewModel: VideoPlayerViewModel, activity: ComponentActivity, floatsAtOnce: Boolean) {
    if (!activity.hasAndroidPopups()) return
    LaunchedEffect(viewModel) {
        combine(
            viewModel.playback,
            viewModel.isShowing,
            viewModel.autoPopup,
            // Once it stands still: followed through every move, the system would be told each frame.
            snapshotFlow { window.placement.picture().takeUnless { window.isInPopup || window.awaitsPopup } }.debounce(PICTURE_SETTLE_MILLIS.milliseconds).onStart { emit(null) },
            snapshotFlow { window.isInPopup || !window.isLeftForScreen },
        ) { playback, isShowing, autoPopup, picture, isSeen ->
            AndroidPopup(
                videoWidth = playback.videoWidth,
                videoHeight = playback.videoHeight,
                isPlaying = playback.isPlaying,
                canSkipNext = playback.canSkipNext,
                // Never the Private Folder's, out over the app - nor any while the pop-up is turned off, or a screen lies over the video.
                canFloat = isShowing && !playback.isPrivate && autoPopup && isSeen,
                picture = picture?.run { Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt()) },
            )
        }.distinctUntilChanged().collect {
            window.androidPopup = it
            activity.setPictureInPictureParams(activity.popupParams(it))
        }
    }
    DisposableEffect(activity, viewModel) {
        window.isInPopup = activity.isInPictureInPictureMode
        window.awaitsPopup = floatsAtOnce && !window.isInPopup
        var isFloatDue = window.awaitsPopup
        val onModeChanged = Consumer<PictureInPictureModeChangedInfo> { info ->
            window.isInPopup = info.isInPictureInPictureMode
            window.awaitsPopup = false
            // Closed from the pop-up - not opened back out to full screen, which comes back started: the video is done.
            if (!info.isInPictureInPictureMode && activity.lifecycle.currentState == Lifecycle.State.CREATED) viewModel.onPlayerClosed()
        }
        // From Android 12, the window goes by itself - see AndroidPopup.canFloat.
        val onLeaving = Runnable {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && window.androidPopup.canFloat) activity.enterAndroidPopup(window, viewModel)
        }
        val onLifecycle = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (isFloatDue) {
                    isFloatDue = false
                    activity.enterAndroidPopup(window, viewModel)
                    if (!window.isInPopup) window.awaitsPopup = false
                }
                Lifecycle.Event.ON_STOP -> {
                    // The display turned off is not the player left: the video plays on, heard, until it is back.
                    val isScreenOn = activity.getSystemService(PowerManager::class.java).isInteractive
                    if (!activity.isFinishing && !activity.isChangingConfigurations && isScreenOn) viewModel.onScreenLeft()
                }
                // Whichever way the window was closed - taken away with its task, say.
                Lifecycle.Event.ON_DESTROY -> if (activity.isFinishing) viewModel.onPlayerClosed()
                else -> Unit
            }
        }
        activity.addOnPictureInPictureModeChangedListener(onModeChanged)
        activity.addOnUserLeaveHintListener(onLeaving)
        activity.lifecycle.addObserver(onLifecycle)
        onDispose {
            activity.removeOnPictureInPictureModeChangedListener(onModeChanged)
            activity.removeOnUserLeaveHintListener(onLeaving)
            activity.lifecycle.removeObserver(onLifecycle)
        }
    }
}

private val AndroidPopup.aspectRatio: Rational
    get() {
        if (videoWidth <= 0 || videoHeight <= 0) return DefaultPopup
        val ratio = Rational(videoWidth, videoHeight)
        return when {
            ratio > WidestPopup -> WidestPopup
            ratio < TallestPopup -> TallestPopup
            else -> ratio
        }
    }

private fun Context.playPauseAction(isPlaying: Boolean): RemoteAction {
    val label = getString(if (isPlaying) DesignR.string.action_pause else DesignR.string.action_play)
    return popupAction(if (isPlaying) CommonR.drawable.icon_pause else CommonR.drawable.icon_play, label, ACTION_PLAY_PAUSE)
}

private fun Context.playAsAudioAction(): RemoteAction =
    popupAction(CommonR.drawable.icon_play_as_audio, getString(R.string.video_play_as_audio), ACTION_PLAY_AS_AUDIO)

private fun Context.nextAction(canSkipNext: Boolean): RemoteAction =
    popupAction(CommonR.drawable.icon_skip_next, getString(DesignR.string.player_control_next), ACTION_NEXT).apply { isEnabled = canSkipNext }

private fun Context.popupAction(@DrawableRes icon: Int, label: String, action: String) = RemoteAction(
    Icon.createWithResource(this, icon),
    label,
    label,
    PendingIntent.getBroadcast(this, 0, Intent(this, AndroidPopupReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
)

private const val ACTION_PLAY_PAUSE = "PLAY_PAUSE"
private const val ACTION_PLAY_AS_AUDIO = "PLAY_AS_AUDIO"
private const val ACTION_NEXT = "NEXT"

/** What is pressed on Android's pop-up. */
class AndroidPopupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val entryPoint = EntryPointAccessors.fromApplication(context, AndroidPopupEntryPoint::class.java)
        when (intent.action) {
            ACTION_PLAY_PAUSE -> entryPoint.videoPlayback().togglePlayPause()
            ACTION_NEXT -> entryPoint.videoPlayback().skipToNext()
            // Closes the window with it, as whatever ends the video does - see VideoPlayerLayer.
            ACTION_PLAY_AS_AUDIO -> entryPoint.playbackController().listenToWatchedVideo(watchesOnReturn = true)
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AndroidPopupEntryPoint {
    fun videoPlayback(): VideoPlayback
    fun playbackController(): PlaybackController
}
