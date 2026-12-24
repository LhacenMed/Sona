package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner

/** A page's own lifecycle: the window's, but never past the [max] it is given. */
private class PageLifecycle : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
    private var window = Lifecycle.State.INITIALIZED
    private var max = Lifecycle.State.INITIALIZED

    fun follow(window: Lifecycle.State = this.window, max: Lifecycle.State = this.max) {
        this.window = window
        this.max = max
        val state = minOf(window, max)
        // A lifecycle never begun cannot be ended.
        if (state == Lifecycle.State.DESTROYED && lifecycle.currentState == Lifecycle.State.INITIALIZED) return
        lifecycle.currentState = state
    }
}

/**
 * The lifecycle a page lives by, held to [max] in the very frame that changes it - where the library's own `rememberLifecycleOwner`
 * follows a moment later, and a page just covered would still take a back pressed meanwhile.
 */
@Composable
internal fun rememberPageLifecycle(max: Lifecycle.State): LifecycleOwner {
    val window = LocalLifecycleOwner.current.lifecycle
    val page = remember(window) { PageLifecycle() }
    DisposableEffect(page, window) {
        val observer = LifecycleEventObserver { _, event -> page.follow(window = event.targetState) }
        window.addObserver(observer)
        onDispose {
            window.removeObserver(observer)
            page.follow(window = Lifecycle.State.DESTROYED)
        }
    }
    SideEffect { page.follow(max = max) }
    return page
}
