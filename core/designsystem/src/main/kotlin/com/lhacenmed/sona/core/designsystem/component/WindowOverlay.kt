@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.lhacenmed.sona.core.designsystem.component.tip.HoldTips

private typealias OverlayContent = @Composable BoxScope.() -> Unit

/**
 * What a screen lays over the whole window with [WindowOverlay]: held for the screen by the window, which draws it with
 * [WindowOverlayLayer] - over the player, which lies over every screen.
 */
@Stable
class WindowOverlays {
    internal val contents = mutableStateListOf<State<OverlayContent>>()

    /** What the screen is composed with, so what it lays here looks, navigates and lives as the screen itself does. */
    internal var locals: CompositionLocalContext? by mutableStateOf(null)
}

private val LocalWindowOverlays = staticCompositionLocalOf<WindowOverlays> {
    error("No WindowOverlays provided")
}

/** The screen [content], what it lays over the window kept in [overlays]. */
@Composable
fun ProvideWindowOverlays(overlays: WindowOverlays, content: @Composable () -> Unit) {
    overlays.locals = currentCompositionLocalContext
    CompositionLocalProvider(LocalWindowOverlays provides overlays, content = content)
}

/** Everything the screen of [overlays] lays over the window. */
@Composable
fun WindowOverlayLayer(overlays: WindowOverlays) {
    CompositionLocalProvider(overlays.locals ?: return) {
        Box(modifier = Modifier.fillMaxSize()) {
            overlays.contents.forEach { overlay -> key(overlay) { overlay.value(this) } }
        }
    }
}

/**
 * Lays [content] over the whole window, above everything the window shows, for as long as this is
 * composed - laid out against the window rather than where it is called from.
 *
 * It is composed by the window, apart from the caller: it sees the screen's composition locals, not the
 * caller's, and [content] is not run again just because the caller recomposed - Compose keeps one object
 * for a composable lambda and skips running it again when nothing it is given changed. So [content] reads
 * whatever changes from state, held by something it captures, rather than capturing the values
 * themselves, which would stay as they were when it was first drawn.
 */
@Composable
fun WindowOverlay(content: @Composable BoxScope.() -> Unit) {
    val overlays = LocalWindowOverlays.current
    val latestContent = rememberUpdatedState(content)
    DisposableEffect(overlays, latestContent) {
        overlays.contents += latestContent
        onDispose { overlays.contents -= latestContent }
    }
}

/**
 * Keeps every touch from the window for as long as this is composed - for motion the app is running on
 * the user's behalf, which a touch would otherwise interrupt. Back still works.
 */
@Composable
fun WindowTouchBlocker() {
    HoldTips()
    WindowOverlay {
        Box(modifier = Modifier.fillMaxSize().consumeEveryTouch())
    }
}

/** How much of the scrim [WindowBusyOverlay] dims the window with: Material's own for what it lays over a screen. */
private const val BUSY_SCRIM_ALPHA = 0.32f

/**
 * Holds the whole window while [isBusy] - work the user waits on and must not interrupt, such as a file being
 * written: a scrim over everything, the player included, with the loading indicator at its centre, fading in
 * and out, and every touch kept from the window. Back still works; a screen whose work must not be left
 * halfway holds that itself.
 */
@Composable
fun WindowBusyOverlay(isBusy: Boolean) {
    if (isBusy) HoldTips()
    val busy = rememberUpdatedState(isBusy)
    WindowOverlay {
        AnimatedVisibility(
            visible = busy.value,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = BUSY_SCRIM_ALPHA))
                    .consumeEveryTouch(),
                contentAlignment = Alignment.Center,
            ) {
                ContainedLoadingIndicator()
            }
        }
    }
}

/** Takes every touch that lands here, before anything beneath can see it. */
private fun Modifier.consumeEveryTouch(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
