package com.lhacenmed.sona.feature.video

import android.app.Activity
import android.content.pm.ActivityInfo
import android.provider.Settings
import android.util.Log
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lhacenmed.sona.core.datastore.VideoOrientation
import kotlinx.coroutines.flow.first

/** The brightest a screen setting stored as a number goes - Android's own scale, before any device's. */
private const val SYSTEM_BRIGHTNESS_MAX = 255f

/**
 * Android owns transient edge swipes. The player requests persistent bars only with unlocked controls. The screen is turned to
 * [orientation] once the player [isInPlace]: a turn lays out every window anew and holds the app up for it, its way in cut short.
 */
@Composable
internal fun VideoWindowEffects(
    isWindowsOwn: Boolean,
    orientation: VideoOrientation,
    isInPlace: () -> Boolean,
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
        val previousBehavior = bars.systemBarsBehavior
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Over the dark picture.
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        brightness.isApplied = true
        onDispose {
            brightness.isApplied = false
            bars.isAppearanceLightStatusBars = hadDarkStatusIcons
            bars.isAppearanceLightNavigationBars = hadDarkNavigationIcons
            bars.systemBarsBehavior = previousBehavior
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.stand(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
        }
    }
    LaunchedEffect(activity, orientation) {
        snapshotFlow(isInPlace).first { it }
        activity.stand(orientation.activityOrientation)
    }
    val showSystemBars = areControlsShown && !isLocked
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
