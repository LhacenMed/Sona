package com.lhacenmed.sona.feature.video

import android.app.Activity
import android.content.pm.ActivityInfo
import android.provider.Settings
import android.util.Log
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areStatusBarsVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lhacenmed.sona.core.datastore.VideoOrientation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** The brightest a screen setting stored as a number goes - Android's own scale, before any device's. */
private const val SYSTEM_BRIGHTNESS_MAX = 255f

/** How long the system bars stay once pulled in over the video, as Android leaves them over any full-screen app. */
private const val BARS_GLANCE_MS = 3_000L

/**
 * Puts the window as the player says while it [isWindowsOwn] - full, the window then being the video's: standing as
 * [orientation] holds it, and with the system bars only while [areControlsShown], unless it [isLocked]. Hidden, they stop none of
 * the system's gestures - going back begins with the first swipe - and pulled in from the top they are there to be
 * looked at over the video, without its controls, and go again by themselves. Floating or gone, the window is the screens' again, just as it was: standing as the device does, its bars shown
 * in the screens' own colours and its brightness the system's. [brightness] is the player's, kept for when it is full again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoWindowEffects(
    isWindowsOwn: Boolean,
    orientation: VideoOrientation,
    areControlsShown: Boolean,
    isLocked: Boolean,
    brightness: WindowBrightness,
) {
    if (!isWindowsOwn) return
    val activity = checkNotNull(LocalActivity.current)
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val bars = WindowCompat.getInsetsController(activity.window, view)
        val hadDarkStatusIcons = bars.isAppearanceLightStatusBars
        val hadDarkNavigationIcons = bars.isAppearanceLightNavigationBars
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        // Over the dark picture.
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        brightness.isApplied = true
        onDispose {
            brightness.isApplied = false
            bars.isAppearanceLightStatusBars = hadDarkStatusIcons
            bars.isAppearanceLightNavigationBars = hadDarkNavigationIcons
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.stand(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
        }
    }
    LaunchedEffect(activity, orientation) { activity.stand(orientation.activityOrientation) }
    val areBarsVisible by rememberUpdatedState(WindowInsets.areStatusBarsVisible)
    val showSystemBars = areControlsShown && !isLocked
    val latestShowSystemBars by rememberUpdatedState(showSystemBars)
    LaunchedEffect(view) {
        snapshotFlow { areBarsVisible }.drop(1).collectLatest { isVisible ->
            if (!isVisible || latestShowSystemBars) return@collectLatest
            delay(BARS_GLANCE_MS)
            if (!latestShowSystemBars) WindowCompat.getInsetsController(activity.window, view).hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(view, showSystemBars) {
        val bars = WindowCompat.getInsetsController(activity.window, view)
        if (showSystemBars) bars.show(WindowInsetsCompat.Type.systemBars()) else bars.hide(WindowInsetsCompat.Type.systemBars())
    }
}

/** Android 8.0, alone, refuses to turn a see-through window - the one over another app - by throwing: it is left to stand as it does. */
private fun Activity.stand(orientation: Int) {
    try {
        requestedOrientation = orientation
    } catch (refused: IllegalStateException) {
        Log.w("VideoWindow", "The window cannot be turned", refused)
    }
}

/** The way Android is asked to stand the player's window for each [VideoOrientation]. */
internal val VideoOrientation.activityOrientation: Int
    get() = when (this) {
        VideoOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
        VideoOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        VideoOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

/**
 * The player's own brightness - what the brightness gesture moves - starting from the system's. The window has it while it is the
 * player's, [isApplied], and no longer: the rest of the app, and of the device, stays as bright as it was.
 */
internal class WindowBrightness(private val window: Window) {
    private var chosen: Float? = null

    var isApplied = false
        set(value) {
            field = value
            window.setBrightness(chosen.takeIf { value } ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }

    var level: Float
        get() = chosen ?: systemLevel()
        set(value) {
            chosen = value.coerceIn(MIN_LEVEL, 1f).also { if (isApplied) window.setBrightness(it) }
        }

    private fun systemLevel(): Float =
        runCatching { Settings.System.getInt(window.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / SYSTEM_BRIGHTNESS_MAX }
            .getOrDefault(0.5f)
            .coerceIn(0f, 1f)

    private companion object {
        /** Never quite black, which some devices read as turning the screen off. */
        const val MIN_LEVEL = 0.01f
    }
}

private fun Window.setBrightness(level: Float) {
    attributes = attributes.apply { screenBrightness = level }
}

@Composable
internal fun rememberWindowBrightness(): WindowBrightness {
    val activity: Activity = checkNotNull(LocalActivity.current)
    return remember(activity) { WindowBrightness(activity.window) }
}
