package com.lhacenmed.sona.core.designsystem.component.tip

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import com.lhacenmed.sona.core.designsystem.component.LocalLaunchEntrance
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenEntered

/**
 * Shows the window's tips while they are [isOn], one at a time and each once: the first not [seen] whose control is on
 * screen - see [tipAnchor] - in [Tip]'s order, at the first quiet moment there. The window must have the user's eye - nothing
 * over it, no dialog, sheet or permission asked of Android - its way in must be over, its control still, and the window
 * untouched a moment, with nothing open over it - see [HoldTips]. So a tip never cuts into anything, and one whose
 * control is not here waits, for as long as it takes, for a screen where it is.
 *
 * A tip stays until the user does what it tells or presses its Got it; then it is [onSeen]. So is one the user does before
 * it ever shows - see [rememberTipDone] - which is then never shown. One cut short - the window losing focus, its control
 * leaving - stays due.
 */
@Composable
fun TipCoach(isOn: Boolean, seen: Set<String>, onSeen: (Tip) -> Unit) {
    val guide = LocalTipGuide.current ?: return
    if (!isOn) return

    val isFocused = LocalWindowInfo.current.isWindowFocused
    val isHeld = guide.holds > 0
    val hasEntered by LocalScreenEntered.current
    val entrance = LocalLaunchEntrance.current
    // Seen here as well as in [seen], so one let go never shows again while the store is still writing it down.
    var seenHere by remember { mutableStateOf(emptySet<Tip>()) }
    LaunchedEffect(seen) { seenHere = seenHere.filterNot { it.name in seen }.toSet() }
    val due by remember(guide, seen, seenHere) {
        derivedStateOf { Tip.entries.firstOrNull { it.name !in seen && it !in seenHere && it in guide.anchors } }
    }
    val latestSeen by rememberUpdatedState(seen)
    val latestOnSeen by rememberUpdatedState(onSeen)
    val markSeen: (Tip) -> Unit = remember {
        { tip ->
            if (tip.name !in latestSeen && tip !in seenHere) {
                seenHere = seenHere + tip
                latestOnSeen(tip)
            }
        }
    }

    DisposableEffect(guide) {
        guide.onDoneUnseen = markSeen
        onDispose { if (guide.onDoneUnseen === markSeen) guide.onDoneUnseen = null }
    }

    LaunchedEffect(guide, due, isFocused, hasEntered, isHeld) {
        val tip = due ?: return@LaunchedEffect
        if (!isFocused || !hasEntered || isHeld) return@LaunchedEffect
        entrance?.awaitSettled()
        guide.awaitQuiet(tip)
        if (tip !in guide.anchors) return@LaunchedEffect
        guide.show(tip)
        markSeen(tip)
    }
}
