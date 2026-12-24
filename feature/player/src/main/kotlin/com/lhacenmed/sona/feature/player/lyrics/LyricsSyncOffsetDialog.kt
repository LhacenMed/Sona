package com.lhacenmed.sona.feature.player.lyrics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.SonaSlider
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogOption
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.title
import kotlin.math.roundToInt

/** How far the slider reaches either way, and the steps it moves in - fine enough to line lyrics up by ear. */
private const val SLIDER_LIMIT_MS = 1000
private const val SLIDER_STEP_MS = 25

/** How far a typed offset reaches either way: a minute, past which no lyrics belong to the track at all. */
private const val CUSTOM_LIMIT_MS = 60_000

/** The most a typed offset can hold: a sign, and as many digits as [CUSTOM_LIMIT_MS] has. */
private val CustomMaxLength = 1 + CUSTOM_LIMIT_MS.toString().length

/**
 * Shifts the lyrics against the audio: on the slider, by up to a second either way in 25 ms steps - or on
 * Custom, by exactly the milliseconds typed, up to a minute either way, with the slider held still. It opens
 * on Custom for an offset the slider cannot show, and switching carries the offset across, the slider taking
 * the nearest step it has. Only digits and a leading sign can be typed, and OK is offered only for an offset
 * that can be applied - out of range or half-typed, the field says what it takes instead.
 */
@Composable
internal fun LyricsSyncOffsetDialog(
    lyricsSyncOffset: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var isCustom by rememberSaveable { mutableStateOf(!lyricsSyncOffset.isSliderOffset()) }
    var sliderOffset by rememberSaveable { mutableIntStateOf(lyricsSyncOffset.toSliderOffset()) }
    val typedOffset = rememberTextFieldState(lyricsSyncOffset.toString())
    val customOffset = typedOffset.text.toString().toCustomOffsetOrNull()
    val offset = if (isCustom) customOffset else sliderOffset

    fun useCustom(custom: Boolean) {
        if (custom == isCustom) return
        if (custom) typedOffset.setTextAndPlaceCursorAtEnd(sliderOffset.toString()) else customOffset?.let { sliderOffset = it.toSliderOffset() }
        isCustom = custom
    }

    // Read here rather than inside the group: a group builds its items outside composition.
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val okLabel = stringResource(DesignR.string.dialog_ok)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.player_lyrics_sync_offset),
        icon = SonaIcons.Sync,
        onReset = {
            sliderOffset = 0
            typedOffset.setTextAndPlaceCursorAtEnd("0")
        },
        canReset = offset != 0,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = okLabel, enabled = offset != null, onClick = { offset?.let(onConfirm) })
        },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = offset?.let(::formatLyricsSyncOffset) ?: "–",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
                SonaDialogOption(
                    label = stringResource(R.string.player_lyrics_sync_offset_slider),
                    selected = !isCustom,
                    onClick = { useCustom(false) },
                )
                SonaSlider(
                    value = sliderOffset.toFloat(),
                    onValueChange = { sliderOffset = it.toSliderOffset() },
                    valueRange = -SLIDER_LIMIT_MS.toFloat()..SLIDER_LIMIT_MS.toFloat(),
                    steps = 2 * SLIDER_LIMIT_MS / SLIDER_STEP_MS - 1,
                    enabled = !isCustom,
                    modifier = Modifier.fillMaxWidth(),
                )
                SonaDialogOption(
                    label = stringResource(R.string.player_lyrics_sync_offset_custom),
                    selected = isCustom,
                    onClick = { useCustom(true) },
                )
            }
            OutlinedTextField(
                state = typedOffset,
                inputTransformation = OffsetInput,
                enabled = isCustom,
                lineLimits = TextFieldLineLimits.SingleLine,
                isError = isCustom && customOffset == null,
                label = { Text(stringResource(R.string.player_lyrics_sync_offset_milliseconds)) },
                suffix = { Text("ms") },
                supportingText = {
                    Text(stringResource(R.string.player_lyrics_sync_offset_custom_range, -CUSTOM_LIMIT_MS, CUSTOM_LIMIT_MS))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                onKeyboardAction = { customOffset?.let(onConfirm) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** "+250 ms", "-75 ms", "0 ms": an offset as the menu and the dialog show it. */
internal fun formatLyricsSyncOffset(offsetMs: Int): String = if (offsetMs > 0) "+$offsetMs ms" else "$offsetMs ms"

/** Whether the slider can show this offset exactly: within its reach, on one of its steps. */
private fun Int.isSliderOffset(): Boolean = this in -SLIDER_LIMIT_MS..SLIDER_LIMIT_MS && this % SLIDER_STEP_MS == 0

/** This offset on the slider: its nearest step, within its reach. */
private fun Int.toSliderOffset(): Int = toFloat().toSliderOffset()

private fun Float.toSliderOffset(): Int =
    (coerceIn(-SLIDER_LIMIT_MS.toFloat(), SLIDER_LIMIT_MS.toFloat()) / SLIDER_STEP_MS).roundToInt() * SLIDER_STEP_MS

/** What may be typed as an offset - see [asOffsetInput]: anything else is kept out as it is typed. */
private val OffsetInput = InputTransformation {
    val typed = asCharSequence().toString()
    val kept = typed.asOffsetInput()
    if (kept != typed) replace(0, length, kept)
}

/** What can be typed of an offset: digits, after a sign at the start, no longer than a minute's worth. */
private fun String.asOffsetInput(): String =
    filterIndexed { index, char -> char.isDigit() || index == 0 && (char == '-' || char == '+') }.take(CustomMaxLength)

/** The offset typed, or null while there is none to apply - nothing yet, a lone sign, or beyond a minute. */
private fun String.toCustomOffsetOrNull(): Int? = toIntOrNull()?.takeIf { it in -CUSTOM_LIMIT_MS..CUSTOM_LIMIT_MS }
