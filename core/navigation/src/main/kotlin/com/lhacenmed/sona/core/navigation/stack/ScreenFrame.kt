package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.LocalPlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.PlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.fab.FloatingActionButtonStack
import com.lhacenmed.sona.core.designsystem.component.screen.PlayingRowReveal
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen

/**
 * What every screen opened with `LocalNavigator.current.go(...)` is drawn in: its bar where it named a title, and its FABs,
 * which move with it - over the player, where the window [hasPlayer] and the screen has it over itself.
 */
@Composable
internal fun ScreenFrame(screen: Screen, arrivesAtPlaying: Boolean, hasPlayer: Boolean) {
    val navigator = LocalNavigator.current
    // Only screens that named a title get a bar from here; the rest draw their own, because a title alone cannot express a
    // selection or an action.
    val hostedTitle = screen.title(LocalContext.current)
    val content: @Composable () -> Unit = {
        FloatingActionButtonStack {
            if (arrivesAtPlaying) PlayingRowReveal()
            Scaffold(
                topBar = {
                    if (hostedTitle != null) SonaTopAppBar(title = hostedTitle, onNavigateBack = navigator::back)
                },
                // A screen drawing its own bar consumes the status bar inset there; letting the Scaffold add it as
                // well would inset the screen twice. The bottom is never inset here: the screen's lists end clear of
                // the navigation bar themselves, along with the mini player over it.
                contentWindowInsets = if (hostedTitle == null) {
                    WindowInsets(0, 0, 0, 0)
                } else {
                    ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                },
            ) { innerPadding ->
                // Clear of a cutout at the window's side as a whole, so its bar and its rows start on one line; a hosted bar's
                // screen has that from the Scaffold.
                val sides = if (hostedTitle == null) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)) else Modifier
                Box(modifier = Modifier.padding(innerPadding).then(sides)) { screen.Content() }
            }
        }
    }
    if (hasPlayer) {
        content()
    } else {
        // No mini player to stand clear of: the navigation bar alone.
        CompositionLocalProvider(
            LocalBottomContentPadding provides WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            LocalPlayerSheetHeight provides remember { PlayerSheetHeight(current = { 0.dp }, collapsed = 0.dp) },
            content = content,
        )
    }
}
