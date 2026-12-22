package com.lhacenmed.sona.feature.video.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LeftToRight
import com.lhacenmed.sona.core.designsystem.component.SonaNumberStepper
import com.lhacenmed.sona.core.designsystem.component.SonaSlider
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.PlaybackSpeed
import com.lhacenmed.sona.feature.video.PlayerText
import com.lhacenmed.sona.feature.video.R
import com.lhacenmed.sona.feature.video.VideoPlayerTokens
import com.lhacenmed.sona.feature.video.VideoPlayerType
import com.lhacenmed.sona.feature.video.controls.VideoAction
import com.lhacenmed.sona.feature.video.controls.VideoBarButton
import com.lhacenmed.sona.feature.video.speedLabel
import kotlin.math.abs
import kotlin.math.roundToInt

/** The stepper's steps: a hundredth of normal speed each. */
private const val STEPS_PER_UNIT = 100
private val StepRange = (PlaybackSpeed.MIN * STEPS_PER_UNIT).roundToInt()..(PlaybackSpeed.MAX * STEPS_PER_UNIT).roundToInt()

/** How near normal speed, along the slider, it is drawn to it: little enough to leave the speeds either side in reach. */
private const val NORMAL_DETENT = 0.01f

/** The widest speed's room, so the buttons stay under the finger. */
private val SpeedWidth = 112.dp

/**
 * How fast the video plays, heard and seen as it is set: a slider from the slowest to the fastest there is, which catches at
 * normal speed, buttons beside the speed for an exact one, and the way back to normal.
 */
@Composable
internal fun ColumnScope.SpeedPanel(speed: Float, onSpeedChange: (Float) -> Unit, onClose: () -> Unit) {
    val name = stringResource(R.string.video_speed)
    val speedText = speedLabel(speed)
    val speedFormat = stringResource(R.string.video_speed_value)
    val haptics = LocalHapticFeedback.current
    // Where the finger holds the slider, between the speeds it sets.
    var heldPosition by remember { mutableStateOf<Float?>(null) }
    val change = { next: Float -> if (next != speed) onSpeedChange(next) }

    PanelHeader(name, onClose) {
        val reset = { onSpeedChange(PlaybackSpeed.NORMAL) }
        VideoBarButton(VideoAction(SonaIcons.RestartAlt, stringResource(DesignR.string.dialog_reset), reset.takeIf { speed != PlaybackSpeed.NORMAL }))
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(end = 6.dp),
    ) {
        LeftToRight {
            CompositionLocalProvider(LocalContentColor provides VideoPlayerTokens.ContentColor) {
                SonaNumberStepper(
                    value = (speed * STEPS_PER_UNIT).roundToInt(),
                    onValueChange = { change(it / STEPS_PER_UNIT.toFloat()) },
                    range = StepRange,
                    label = name,
                    numberWidth = SpeedWidth,
                    formatValue = { speedFormat.format(PlaybackSpeed.format(it / STEPS_PER_UNIT.toFloat())) },
                )
            }
            SonaSlider(
                value = heldPosition ?: PlaybackSpeed.positionOf(speed),
                onValueChange = { position ->
                    val normal = PlaybackSpeed.positionOf(PlaybackSpeed.NORMAL)
                    val isAtNormal = abs(position - normal) <= NORMAL_DETENT
                    heldPosition = if (isAtNormal) normal else position
                    val next = if (isAtNormal) PlaybackSpeed.NORMAL else PlaybackSpeed.at(position)
                    if (next == PlaybackSpeed.NORMAL && speed != next) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    change(next)
                },
                onValueChangeFinished = { heldPosition = null },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics {
                    contentDescription = name
                    stateDescription = speedText
                },
            )
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                listOf(PlaybackSpeed.MIN, PlaybackSpeed.MAX).forEach { end ->
                    PlayerText(speedLabel(end), VideoPlayerType.PanelLabel, color = VideoPlayerTokens.TertiaryContent)
                }
            }
        }
    }
}
