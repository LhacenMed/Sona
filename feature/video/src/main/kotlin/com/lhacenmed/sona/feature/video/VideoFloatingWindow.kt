package com.lhacenmed.sona.feature.video

import com.lhacenmed.sona.core.common.R as CommonR
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.annotation.DrawableRes
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.playback.VideoPlayback
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** The widest and the tallest a floating window may be, as Android allows. */
private val WidestFloatingWindow = Rational(239, 100)
private val TallestFloatingWindow = Rational(100, 239)

/** Its shape before the picture's is known. */
private val DefaultFloatingWindow = Rational(16, 9)

/**
 * The player's floating window, as the picture and the playback stand: shaped as the picture, with what closes it to be
 * listened to, and play and pause, on it - and, while [canFloat], gone into by itself as the user leaves the player for the rest
 * of the app.
 */
internal data class FloatingWindow(val videoWidth: Int, val videoHeight: Int, val isPlaying: Boolean, val canFloat: Boolean)

/** Whether this device has floating windows at all - some, such as many TVs and low-memory ones, have none. */
internal fun Context.hasFloatingWindows(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

internal fun Context.floatingWindowParams(window: FloatingWindow?): PictureInPictureParams =
    PictureInPictureParams.Builder()
        .setAspectRatio(window?.aspectRatio ?: DefaultFloatingWindow)
        .apply {
            window?.let { setActions(listOf(playAsAudioAction(), playPauseAction(it.isPlaying))) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setAutoEnterEnabled(window?.canFloat == true)
                setSeamlessResizeEnabled(true)
            }
        }
        .build()

private val FloatingWindow.aspectRatio: Rational
    get() {
        if (videoWidth <= 0 || videoHeight <= 0) return DefaultFloatingWindow
        val ratio = Rational(videoWidth, videoHeight)
        return when {
            ratio > WidestFloatingWindow -> WidestFloatingWindow
            ratio < TallestFloatingWindow -> TallestFloatingWindow
            else -> ratio
        }
    }

private fun Context.playPauseAction(isPlaying: Boolean): RemoteAction {
    val label = getString(if (isPlaying) DesignR.string.action_pause else DesignR.string.action_play)
    return windowAction(if (isPlaying) CommonR.drawable.icon_pause else CommonR.drawable.icon_play, label, ACTION_PLAY_PAUSE)
}

private fun Context.playAsAudioAction(): RemoteAction =
    windowAction(CommonR.drawable.icon_play_as_audio, getString(R.string.video_play_as_audio), ACTION_PLAY_AS_AUDIO)

private fun Context.windowAction(@DrawableRes icon: Int, label: String, action: String) = RemoteAction(
    Icon.createWithResource(this, icon),
    label,
    label,
    PendingIntent.getBroadcast(this, 0, Intent(this, VideoFloatingWindowReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
)

private const val ACTION_PLAY_PAUSE = "PLAY_PAUSE"
private const val ACTION_PLAY_AS_AUDIO = "PLAY_AS_AUDIO"

/** What is pressed on the floating window. */
class VideoFloatingWindowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val entryPoint = EntryPointAccessors.fromApplication(context, VideoFloatingWindowEntryPoint::class.java)
        when (intent.action) {
            ACTION_PLAY_PAUSE -> entryPoint.videoPlayback().togglePlayPause()
            // Closes the window with it, as whatever ends the video does - see VideoPlayerActivity.
            ACTION_PLAY_AS_AUDIO -> entryPoint.playbackController().listenToWatchedVideo(watchesOnReturn = true)
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface VideoFloatingWindowEntryPoint {
    fun videoPlayback(): VideoPlayback
    fun playbackController(): PlaybackController
}
