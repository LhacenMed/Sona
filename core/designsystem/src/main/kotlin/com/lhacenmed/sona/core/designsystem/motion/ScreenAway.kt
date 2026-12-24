package com.lhacenmed.sona.core.designsystem.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Whether this screen is away: from the moment it stops - another covers it, or the app goes to the background - until
 * the first frame it draws on its return.
 *
 * While it is stopped, it follows nothing; whatever changed meanwhile - the colours of
 * the next song, a mini player dismissed elsewhere - reaches it only as it comes back. Animated then, the change would
 * play out from how the screen was left, over what is already true. So an animation reads [isAway] where it starts and
 * jumps to its end instead while the screen is away: a screen comes back already as it is.
 */
@Stable
class ScreenAway internal constructor() {
    var isAway: Boolean by mutableStateOf(false)
        internal set
}

/** This screen's [ScreenAway], provided by the navigation for each screen, and by `SonaTheme` for a window as a whole. */
val LocalScreenAway = staticCompositionLocalOf { ScreenAway() }

/**
 * The [ScreenAway] of what this is composed in - an activity, or a screen of it: away once it stops, and back two frames after it starts again -
 * the first of them composes what changed while away, at once, and draws it.
 */
@Composable
fun rememberScreenAway(): ScreenAway {
    val screenAway = remember { ScreenAway() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycle) {
        var returning: Job? = null
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    returning?.cancel()
                    screenAway.isAway = true
                }
                Lifecycle.Event.ON_START -> if (screenAway.isAway) {
                    returning = scope.launch {
                        // The frame that composes and draws the screen as it now is, then the next, when it is back.
                        withFrameNanos {}
                        withFrameNanos {}
                        screenAway.isAway = false
                    }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            returning?.cancel()
            lifecycle.removeObserver(observer)
        }
    }
    return screenAway
}
