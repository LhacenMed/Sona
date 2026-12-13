package com.lhacenmed.sona.feature.playback

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lhacenmed.sona.core.common.lifecycle.UpdateHandover
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS = "playback_handover"
private const val KEY_VERSION = "plays_on_in_version"
private const val KEY_KEPT_AT = "kept_at"

/** How long after it is kept the music may still be played on - past it, the install it was kept for did not happen. */
private const val PLAYS_ON_WITHIN_MS = 10 * 60_000L

/** How long the new version waits for the music to start before letting go of it. */
private const val START_TIMEOUT_MS = 8_000L

/**
 * Keeps the music for the version an update installs: where it is, to the millisecond, and whether it was playing -
 * what [PlayOnAfterUpdateReceiver] plays on from once that version is in.
 */
@Singleton
internal class PlaybackHandover @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playbackController: PlaybackController,
) : UpdateHandover {
    override suspend fun keep(versionName: String) {
        val isPlaying = playbackController.keepForUpdate()
        handoverPrefs(context).edit(commit = true) {
            clear()
            if (isPlaying) putString(KEY_VERSION, versionName).putLong(KEY_KEPT_AT, System.currentTimeMillis())
        }
    }
}

/**
 * Plays on the music an update cut off, once Android says this version has replaced the last one - as a headset's play
 * button does while Sona is closed: the saved queue, from where it was kept - see [PlaybackService]'s
 * `onPlaybackResumption`.
 */
class PlayOnAfterUpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || !takePlaysOn(context)) return
        val pending = goAsync()
        // Connected through the application: the context a receiver is handed may not bind to a service - Android throws
        // ReceiverCallNotAllowedException - and the controller binds to PlaybackService to reach its session.
        val appContext = context.applicationContext
        val future =
            MediaController.Builder(appContext, SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java)))
                .buildAsync()
        future.addListener(
            {
                val controller = runCatching { future.get() }.getOrNull()
                if (controller == null) {
                    pending.finish()
                    return@addListener
                }
                val handler = Handler(Looper.getMainLooper())
                var isReleased = false
                val release = {
                    if (!isReleased) {
                        isReleased = true
                        handler.removeCallbacksAndMessages(null)
                        controller.release()
                        pending.finish()
                    }
                }
                controller.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) release()
                    }
                })
                controller.play()
                handler.postDelayed(release, START_TIMEOUT_MS)
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /** Whether the music was playing as this very version was installed, moments ago - forgotten once read. */
    private fun takePlaysOn(context: Context): Boolean {
        val prefs = handoverPrefs(context)
        val version = prefs.getString(KEY_VERSION, null) ?: return false
        val keptAt = prefs.getLong(KEY_KEPT_AT, 0L)
        prefs.edit(commit = true) { clear() }
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        return version == installed && System.currentTimeMillis() - keptAt in 0..PLAYS_ON_WITHIN_MS
    }
}

private fun handoverPrefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PlaybackHandoverModule {
    @Binds
    abstract fun bindUpdateHandover(handover: PlaybackHandover): UpdateHandover
}
