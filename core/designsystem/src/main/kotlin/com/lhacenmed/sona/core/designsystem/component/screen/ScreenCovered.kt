package com.lhacenmed.sona.core.designsystem.component.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.isVisible

/**
 * Whether another screen lies over this one, or it is on its way out - for what a screen asks of the window they share: the
 * display kept on, the way it stands. The navigation provides each screen its own; anywhere else none is covered.
 */
val LocalScreenCovered = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/**
 * Keeps the dialog or sheet this is composed in out of sight while its screen is covered. It is a window of its own, over
 * every screen of the app: left up, it would stand over the one opened from it. It shows again as the screen is come back to.
 */
@Composable
fun HideWithScreen() {
    // Read here, not in the effect: only what composition reads runs it again.
    val isCovered = LocalScreenCovered.current.value
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect { window.decorView.isVisible = !isCovered }
}
