package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.roundedShape

val TrackCoverSize = DpSize(CoverArtDefaults.ListSize, CoverArtDefaults.ListSize)
val CollectionCoverSize = DpSize(CoverArtDefaults.CollectionListSize, CoverArtDefaults.CollectionListSize)

/** How many skeleton rows stand in for a list still being read, each fainter than the one above it. */
private const val SKELETON_ROW_COUNT = 5

/** Each skeleton row's title and line, as wide as a real row's might be - varied, so they read as rows rather than a pattern. */
private val SkeletonTitleWidths = listOf(148.dp, 120.dp, 164.dp, 132.dp, 140.dp)
private val SkeletonLineWidths = listOf(96.dp, 84.dp, 108.dp, 72.dp, 90.dp)

/** How long a skeleton takes to brighten, and to dim again. */
private const val SKELETON_PULSE_MILLIS = 1400

/**
 * Rows of a track row's shape - its cover, its title and its line - standing where a list still being read will be, fading
 * toward the bottom and pulsing slowly. They take the real rows' places, so nothing moves as the list arrives.
 */
@Composable
fun ListSkeletonRows(modifier: Modifier = Modifier, cover: DpSize = TrackCoverSize) {
    val pulse by rememberInfiniteTransition(label = "skeletonPulse").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SKELETON_PULSE_MILLIS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "skeletonPulse",
    )
    val tone = MaterialTheme.colorScheme.surfaceContainerHigh
    // Spaced as the rows they stand in for, so nothing shifts as the real ones take their place.
    Column(modifier = modifier.fillMaxWidth().clearAndSetSemantics { }) {
        repeat(SKELETON_ROW_COUNT) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .revealedRow(index)
                    .padding(vertical = ListRowGap / 2)
                    .height(cover.height + 16.dp)
                    .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding)
                    .graphicsLayer { alpha = (1f - index * 0.2f).coerceAtLeast(0.12f) * pulse },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(modifier = Modifier.size(cover).background(tone, roundedShape(CoverArtDefaults.ListCornerRadius)))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(SkeletonTitleWidths[index], 12.dp).background(tone, roundedShape(6.dp)))
                    Box(modifier = Modifier.size(SkeletonLineWidths[index], 10.dp).background(tone, roundedShape(5.dp)))
                }
            }
        }
    }
}
