package com.lhacenmed.sona.feature.player.controls

import com.lhacenmed.sona.feature.player.PlayerViewModel
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.title
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.SonaNumberStepper
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogOption
import com.lhacenmed.sona.core.model.RepeatCount
import com.lhacenmed.sona.core.model.RepeatCountEnd

/** What each choice of a count's end is called, and what it says of itself. */
private val RepeatCountEnd.labelRes: Int
    get() = when (this) {
        RepeatCountEnd.PAUSE -> R.string.player_repeat_count_end_pause
        RepeatCountEnd.PLAY_ON -> R.string.player_repeat_count_end_play_on
    }

private val RepeatCountEnd.summaryRes: Int
    get() = when (this) {
        RepeatCountEnd.PAUSE -> R.string.player_repeat_count_end_pause_summary
        RepeatCountEnd.PLAY_ON -> R.string.player_repeat_count_end_play_on_summary
    }

/**
 * The repeat button held: how many times the current song plays, this time among them - stepped, from the count under way or
 * the choices last made - and what it does after its last time. Repeat starts it, the button counting it down in its glyph's
 * place, the same whichever the end; while one runs, Stop ends it. Tapping the button moves the mode on, which ends it too.
 */
@Composable
internal fun RepeatCountDialog(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val opening = remember { viewModel.repeatCountChoice() }
    val isRunning = remember { viewModel.uiState.value.playback.repeatCount != null }
    var times by remember { mutableStateOf(opening.left) }
    var end by remember { mutableStateOf(opening.end) }
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val stopLabel = stringResource(DesignR.string.action_stop)
    val repeatLabel = stringResource(R.string.player_repeat)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.player_repeat_times_title),
        icon = SonaIcons.Repeat,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            if (isRunning) {
                actionButton(label = stopLabel, onClick = {
                    viewModel.onRepeatCount(null)
                    onDismiss()
                })
            }
            actionButton(label = repeatLabel, onClick = {
                viewModel.onRepeatCount(RepeatCount(times, end))
                onDismiss()
            })
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SonaNumberStepper(
                value = times,
                onValueChange = { times = it },
                range = 1..RepeatCount.MAX_TIMES,
                label = stringResource(R.string.player_repeat_times_field),
            )
            Text(
                text = pluralStringResource(R.plurals.player_repeat_times_more, times),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
        Text(text = stringResource(R.string.player_repeat_count_end_title), style = MaterialTheme.typography.titleSmall)
        Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            RepeatCountEnd.entries.forEach { choice ->
                SonaDialogOption(
                    label = stringResource(choice.labelRes),
                    summary = stringResource(choice.summaryRes),
                    selected = end == choice,
                    onClick = { end = choice },
                )
            }
        }
    }
}
