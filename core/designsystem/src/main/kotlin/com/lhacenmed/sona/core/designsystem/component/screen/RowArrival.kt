package com.lhacenmed.sona.core.designsystem.component.screen

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How long an arrived-at row's ripple is held before it fades - long enough to be seen spreading. */
private const val HIGHLIGHT_HOLD_MILLIS = 500L

/**
 * The longest a screen waits for each thing its arrival needs - its enter animation to report finishing, the
 * row to be laid out - before going on without it, so a device that never reports one, or a row that never
 * comes, cannot leave the screen's touches blocked.
 */
const val MAX_ARRIVAL_WAIT_MILLIS = 1_000L

/**
 * Ripples the row this answers to as if pressed at its centre - [size] being the row's - and holds the press
 * for [HIGHLIGHT_HOLD_MILLIS] before letting it go, so the eye lands on the row a screen has arrived at.
 */
suspend fun MutableInteractionSource.highlightArrival(size: IntSize) {
    val press = PressInteraction.Press(Offset(size.width / 2f, size.height / 2f))
    emit(press)
    delay(HIGHLIGHT_HOLD_MILLIS.milliseconds)
    emit(PressInteraction.Release(press))
}

/**
 * Takes the screen's list to the row it marks as playing as the list's scroll button would - see [screenList] - so
 * the header collapses on the way as it does there. The screen is opened under the full player, which hides all this,
 * so the list is at its playing row whenever the player is lowered. Once only: a screen recreated after it arrived
 * stays where it is. A list marking no row as playing in time is left as it is.
 *
 * Composed inside a [FloatingActionButtonStack][com.lhacenmed.sona.core.designsystem.component.fab.FloatingActionButtonStack],
 * whose lists it reads.
 */
@Composable
fun PlayingRowReveal() {
    val screenLists = LocalScreenLists.current ?: return
    var hasArrived by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(screenLists) {
        if (hasArrived) return@LaunchedEffect
        val target = withTimeoutOrNull(MAX_ARRIVAL_WAIT_MILLIS.milliseconds) {
            snapshotFlow { screenLists.current?.let { list -> list.playingRow()?.let { row -> list to row.index } } }
                .filterNotNull()
                .first()
        }
        target?.let { (list, index) -> list.scrollToRow(index) }
        hasArrived = true
    }
}
