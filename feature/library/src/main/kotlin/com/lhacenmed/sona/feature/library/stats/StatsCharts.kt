package com.lhacenmed.sona.feature.library.stats

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lhacenmed.sona.core.designsystem.component.LeftToRight
import com.lhacenmed.sona.core.designsystem.component.pressable
import com.lhacenmed.sona.core.designsystem.theme.roundedShape
import com.lhacenmed.sona.feature.library.R

private val BarsHeight = 104.dp
private val HoursHeight = 72.dp
private val BarGap = 8.dp
private const val NONE_SELECTED = -1
private const val SMALLEST_BAR = 0.04f
private val LeastBar = 6.dp

/** Laid out [by] wider at either side than it is given. */
internal fun Modifier.outdented(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra))
    layout(constraints.constrainWidth(placeable.width - extra), constraints.constrainHeight(placeable.height)) { placeable.place(-extra / 2, 0) }
}

/** A line drawn in dashes just inside the edges - what is still to come. */
@Composable
private fun Modifier.dashedEdge(radius: Dp): Modifier {
    val color = MaterialTheme.colorScheme.outlineVariant
    return drawWithContent {
        val width = 1.5.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(width / 2, width / 2),
            size = Size(size.width - width, size.height - width),
            cornerRadius = CornerRadius(minOf(radius.toPx(), size.height / 2)),
            style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
        )
    }
}

/**
 * A text over the bar at [index] of [count], [gap] apart: centred, as wide as it takes - over the bar's neighbours, more often
 * than not - but kept within the chart.
 */
private fun Modifier.overBar(index: Int, count: Int, gap: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val barWidth = constraints.maxWidth
    val before = index * (barWidth + gap.roundToPx())
    val chartWidth = count * barWidth + (count - 1) * gap.roundToPx()
    val centred = (barWidth - placeable.width) / 2
    layout(barWidth, placeable.height) {
        placeable.place(centred.coerceAtMost(chartWidth - before - placeable.width).coerceAtLeast(-before), 0)
    }
}

/** Slanting lines over what is still filling up. */
private fun Modifier.hatched(color: Color): Modifier = drawWithContent {
    drawContent()
    val step = 7.dp.toPx() * 1.4142f
    var x = -size.height
    while (x < size.width) {
        drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 2.dp.toPx())
        x += step
    }
}

@Composable
private fun Saying(text: String, modifier: Modifier = Modifier) {
    ChangingText(text, style = statsStyle(15.sp, 20.sp, 600), modifier = modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
}

/** The period's time, bar by bar; tapping one tells it in full. */
@Composable
internal fun TimeChart(content: StatsContent, text: StatsText, modifier: Modifier = Modifier) {
    val bars = content.stats.bars
    val span = content.choice.period.span
    var selectedIndex by rememberSaveable(content.choice.toString()) { mutableIntStateOf(NONE_SELECTED) }
    val peak = bars.indices.maxBy { bars[it].listenedMs }
    val most = bars[peak].listenedMs
    val selected = selectedIndex.takeIf { it in bars.indices }
    val nothing = stringResource(R.string.stats_nothing)
    fun timeOf(index: Int) = if (bars[index].listenedMs > 0) text.duration(bars[index].listenedMs, BAR_HOURS_ONLY_FROM) else nothing
    val soFar = stringResource(R.string.stats_so_far)
    Column(modifier = modifier) {
        Saying(
            if (selected != null) {
                "${text.barName(span, bars[selected])} · ${timeOf(selected)}"
            } else {
                text.mostOn(span, bars[peak], isOnlyBar = bars.count { it.listenedMs > 0 } == 1)
            },
        )
        LeftToRight {
            val timeHeight = with(LocalDensity.current) { 16.sp.toDp() }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BarGap)) {
                bars.forEachIndexed { index, bar ->
                    val isOn = index == (selected ?: peak)
                    val name = "${text.barName(span, bar)}, ${timeOf(index)}" + if (bar.isNow) ", $soFar" else ""
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .pressable(onClick = { selectedIndex = if (index == selectedIndex) NONE_SELECTED else index }, role = Role.Button, indication = null)
                            .clearAndSetSemantics {
                                contentDescription = name
                                role = Role.Button
                                this.selected = isOn
                                onClick { selectedIndex = if (index == selectedIndex) NONE_SELECTED else index; true }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val height = growingTo(
                            if (bar.isFuture) LeastBar else maxOf(LeastBar, BarsHeight * (if (most > 0) bar.listenedMs.toFloat() / most else 0f)),
                            from = LeastBar,
                        )
                        val colors = MaterialTheme.colorScheme
                        val lit by animateFloatAsState(if (isOn && !bar.isFuture) 1f else 0f, tween(200), label = "barColor")
                        val color = lerp(colors.secondaryContainer, colors.primary, lit)
                        val labelAlpha by animateFloatAsState(if (isOn && bar.listenedMs > 0) 1f else 0f, tween(160), label = "barLabel")
                        Column(
                            modifier = Modifier.height(BarsHeight + 6.dp + timeHeight).fillMaxWidth(),
                            verticalArrangement = Arrangement.Bottom,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                timeOf(index),
                                style = statsStyle(12.sp, 16.sp, 650),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.overBar(index, bars.size, BarGap).graphicsLayer {
                                    alpha = labelAlpha
                                    translationY = (1f - labelAlpha) * 4.dp.toPx()
                                },
                            )
                            val shape = roundedShape(10.dp)
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .widthIn(max = 40.dp)
                                    .fillMaxWidth()
                                    .height(height)
                                    .then(if (bar.isFuture) Modifier.dashedEdge(10.dp) else Modifier.clip(shape).background(color))
                                    .then(if (bar.isNow && !bar.isFuture) Modifier.hatched(colors.onSurface.copy(alpha = 0.18f)) else Modifier),
                            )
                        }
                        Text(
                            text.barLabel(span, bar),
                            style = statsStyle(12.sp, 16.sp, 600),
                            color = if (isOn) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(top = 6.dp).wrapContentWidth(unbounded = true),
                        )
                    }
                }
            }
        }
    }
}

/** How many listens began in each hour of the day. */
@Composable
internal fun WhenYouListen(content: StatsContent) {
    Appearing(content.takeIf { it.stats.listenCount > 0 }) { Hours(it) }
}

@Composable
private fun Hours(content: StatsContent) {
    val hours = content.stats.hours
    val text = rememberStatsText()
    var selectedHour by rememberSaveable(content.choice.toString()) { mutableIntStateOf(NONE_SELECTED) }
    val most = hours.max()
    val shown = if (selectedHour == NONE_SELECTED) hours.indexOf(most) else selectedHour
    Column(modifier = Modifier.padding(top = SectionSpacing)) {
        SectionHeader(stringResource(R.string.stats_when), Modifier.padding(bottom = 4.dp))
        fun listensAt(hour: Int) = text.count(R.plurals.stats_listens, hours[hour])
        Saying(if (selectedHour == NONE_SELECTED) text.mostlyAt(hours) else "${text.hour(selectedHour)} · ${listensAt(selectedHour)}")
        LeftToRight {
            Row(modifier = Modifier.fillMaxWidth().height(HoursHeight)) {
                hours.forEachIndexed { hour, count ->
                    val isOn = hour == shown
                    val height by animateFloatAsState((count.toFloat() / most).coerceAtLeast(SMALLEST_BAR), tween(BAR_MILLIS, easing = StatsEasing), label = "hourHeight")
                    val colors = MaterialTheme.colorScheme
                    val lit by animateFloatAsState(if (isOn) 1f else 0f, tween(150), label = "hourColor")
                    val color = lerp(colors.secondaryContainer, colors.primary, lit)
                    val name = "${text.hour(hour)}, ${listensAt(hour)}"
                    Box(
                        // The whole height of the hour is touched, however short its bar.
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressable(onClick = { selectedHour = if (hour == selectedHour) NONE_SELECTED else hour }, role = Role.Button, indication = null)
                            .semantics {
                                contentDescription = name
                                selected = isOn
                            }
                            .padding(horizontal = 1.5.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(height).clip(roundedShape(4.dp)).background(color))
                    }
                }
            }
            Row(modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
                // Fewer where large text would run them together.
                val step = if (LocalDensity.current.fontScale > 1.4f) 12 else 6
                (0..24 step step).forEach { hour ->
                    Text(text.hour(hour), style = statsStyle(12.sp, 16.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The outline of a week not yet listened through. */
@Composable
internal fun GhostBars(modifier: Modifier = Modifier) {
    LeftToRight {
        Row(
            modifier = modifier.fillMaxWidth().height(HoursHeight).clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            listOf(0.4f, 0.25f, 0.6f, 0.8f, 0.5f, 0.45f, 0.1f).forEach { height ->
                Box(modifier = Modifier.weight(1f).fillMaxHeight(height).dashedEdge(8.dp))
            }
        }
    }
}

@Composable
private fun Modifier.skeleton(radius: Dp): Modifier {
    val pulse by rememberInfiniteTransition(label = "skeletonPulse").animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "skeletonPulse",
    )
    return graphicsLayer { alpha = pulse }.background(MaterialTheme.colorScheme.surfaceContainer, roundedShape(radius))
}

@Composable
internal fun SkeletonBlock(width: Dp, height: Dp, modifier: Modifier = Modifier, radius: Dp = 12.dp) {
    Box(modifier = modifier.size(width, height).skeleton(radius))
}

@Composable
internal fun SkeletonBars(modifier: Modifier = Modifier) {
    // As tall as the chart that takes its place, so nothing moves as it does.
    val textHeight = with(LocalDensity.current) { 32.sp.toDp() }
    Row(modifier = modifier.fillMaxWidth().height(BarsHeight + 12.dp + textHeight), horizontalArrangement = Arrangement.spacedBy(BarGap), verticalAlignment = Alignment.Bottom) {
        listOf(60, 44, 88, 104, 70, 70, 6).forEach { height ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.widthIn(max = 40.dp).fillMaxWidth().height(height.dp).skeleton(10.dp))
                SkeletonBlock(12.dp, 12.dp, Modifier.padding(top = 8.dp, bottom = 2.dp), radius = 6.dp)
            }
        }
    }
}
