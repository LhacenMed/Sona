package com.lhacenmed.sona.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How a screen opens another and is left, whichever window it is in - see [com.lhacenmed.sona.core.navigation.stack.ScreenStack].
 * Each screen has its own, which answers only while it is the one on top: going to the screen it is already on stays there, and
 * a second tap, landing after the first has opened something, opens nothing over it.
 */
interface AppNavigator {
    fun go(screen: Screen)
    fun back()

    /**
     * Leaves this screen outright, whatever it is showing - unlike [back], which an open search or a
     * selection answers first - and wherever it stands, another over it or not. For a screen whose work is done.
     */
    fun close()

    /** Calls [listener] each time [go] opens another screen, until it is removed. */
    fun addOnNavigateListener(listener: () -> Unit)

    fun removeOnNavigateListener(listener: () -> Unit)
}

val LocalNavigator = staticCompositionLocalOf<AppNavigator> {
    error("No AppNavigator provided")
}

/**
 * Runs [onNavigate] whenever this screen opens another one - Auxio's `DialogAwareNavigationListener`.
 * A sheet or dialog opening over the screen is not navigating; only [AppNavigator.go] is.
 */
@Composable
fun NavigateAwayEffect(onNavigate: () -> Unit) {
    val navigator = LocalNavigator.current
    val latestOnNavigate by rememberUpdatedState(onNavigate)
    DisposableEffect(navigator) {
        val listener = { latestOnNavigate() }
        navigator.addOnNavigateListener(listener)
        onDispose { navigator.removeOnNavigateListener(listener) }
    }
}
