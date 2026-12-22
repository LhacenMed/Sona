package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.iconButtonPressShapes
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** How long a step button is held before it starts stepping on its own - the platform's long press, near enough. */
private const val REPEAT_DELAY_MS = 400L

/** How often a held step button steps at first, how much faster each step comes, and the fastest it goes. */
private const val FIRST_REPEAT_MS = 150L
private const val REPEAT_SPEED_UP = 0.85
private const val FASTEST_REPEAT_MS = 30L

/** The number's room between the buttons: three digits, so the buttons never move as it grows. */
private val NumberWidth = 64.dp

/**
 * A whole number to pick within [range] - the app's stepper: a − button, the number, a + button. A tap steps it by one; held,
 * a button keeps stepping, faster the longer it is held, and stops at the end of [range], where its button turns off. Each step
 * ticks. To a screen reader it is one adjustable control, named [label], which swipes up and down step.
 *
 * A number of finer steps than one is counted in those steps, and written as [formatValue] has it - in no less than [numberWidth].
 */
@Composable
fun SonaNumberStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    label: String,
    modifier: Modifier = Modifier,
    numberWidth: Dp = NumberWidth,
    formatValue: (Int) -> String = Int::toString,
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    // Whether it stepped: at the end of the range, nothing is left to step to.
    val step = { by: Int ->
        val next = (current + by).coerceIn(range)
        (next != current).also { if (it) change(next) }
    }
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = label
            stateDescription = formatValue(value)
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), range.last - range.first - 1)
            setProgress { target ->
                change(target.toInt().coerceIn(range))
                true
            }
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(SonaIcons.Remove, stringResource(R.string.stepper_decrease), enabled = value > range.first) { step(-1) }
        Text(
            text = formatValue(value),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = numberWidth).clearAndSetSemantics { },
        )
        StepButton(SonaIcons.Add, stringResource(R.string.stepper_increase), enabled = value < range.last) { step(1) }
    }
}

/**
 * One of a stepper's buttons: [onStep] once a tap, and over and over while held - see [SonaNumberStepper] - each step that
 * changed the number ticking. [onStep] says whether it did.
 */
@Composable
private fun StepButton(icon: ImageVector, label: String, enabled: Boolean, onStep: () -> Boolean) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val latestOnStep by rememberUpdatedState(onStep)
    // Whether the press under way already stepped on its own - so its lifting is not one more step.
    var hasRepeated by remember { mutableStateOf(false) }
    val stepWithTick = {
        latestOnStep().also { if (it) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    LaunchedEffect(isPressed) {
        if (!isPressed) return@LaunchedEffect
        hasRepeated = false
        delay(REPEAT_DELAY_MS.milliseconds)
        var intervalMs = FIRST_REPEAT_MS
        hasRepeated = true
        while (stepWithTick()) {
            delay(intervalMs.milliseconds)
            intervalMs = (intervalMs * REPEAT_SPEED_UP).toLong().coerceAtLeast(FASTEST_REPEAT_MS)
        }
    }
    FilledTonalIconButton(
        onClick = { if (!hasRepeated) stepWithTick() },
        enabled = enabled,
        shapes = iconButtonPressShapes(),
        interactionSource = interactionSource,
    ) {
        Icon(icon, contentDescription = label)
    }
}
