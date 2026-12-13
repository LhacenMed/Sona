package com.lhacenmed.sona.core.designsystem.component

import kotlin.math.exp
import kotlinx.coroutines.Job
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.theme.LocalIsRounded
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.pressedCornerRadius
import com.lhacenmed.sona.core.designsystem.theme.rememberPressFraction
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** A tab's height, and how far its label stands in from its sides. */
private val TabRowHeight = 36.dp
private val TabLabelPadding = 14.dp

/** A tab's corners at rest: a whole pill. */
private val TabCornerRadius = TabRowHeight / 2

/** The gap between tabs. */
private val TabGap = 4.dp

/** How quickly the row, scrolled away by hand, eases back to the pill: about two thirds of the way in this time. */
private const val CATCH_UP_NANOS = 90_000_000f

/** The gap between two groups of tabs, with the line standing in its middle - a hairline, a little over half the row's height. */
private val GroupGap = 20.dp
private val GroupLineWidth = 2.dp
private val GroupLineHeight = 20.dp

/**
 * A tab strip whose selected tab wears a pill. Every tab is a pill as wide as the widest label needs, laid [edgePadding] in
 * from the row's start; where they are more than the row holds it scrolls, following the pill as it moves. The row
 * runs to the window's edges - pass no padding around it - and its two edges fade across [edgePadding], always: at rest
 * the fades fall on the empty room beside the first and last tabs, and a tab scrolled toward an edge fades out there.
 *
 * The tabs fall into groups where [groupEnds] says - each the index of a group's last tab - with a line between one
 * group and the next: videos apart from the tabs of songs. The pill crosses the line as it crosses any gap.
 *
 * [selectedPosition] is a lambda returning a *continuous* position (e.g. a pager's
 * `currentPage + currentPageOffsetFraction`) rather than a discrete index, so the selected pill and
 * the label colors track a swipe under the finger instead of jumping once it settles. Passing it as
 * a lambda keeps the state read inside this component: the caller - which typically also hosts the
 * pager itself - never reads it, so a swipe recomposes only the few small nodes below rather than
 * the paged content.
 *
 * Holding a tab widens it and tightens its corners, the way an expressive button group answers a
 * press. The tabs and the pill are laid out by one layout from the same widths, so the pill stretches
 * and squares off with the tab beneath it in the very same frame - never a frame behind. The row's
 * own width and the gaps between tabs never change: a held tab's neighbours give up the width it takes.
 */
@Composable
fun SonaTabRow(
    tabTitles: List<String>,
    selectedPosition: () -> Float,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    edgePadding: Dp = 0.dp,
    groupEnds: Set<Int> = emptySet(),
) {
    if (tabTitles.isEmpty()) return

    val tabCount = tabTitles.size
    // Only between two tabs: an end past the last tab, or at it, draws no line.
    val lineAfter = remember(groupEnds, tabCount) { groupEnds.filterTo(HashSet()) { it in 0 until tabCount - 1 } }
    val interactionSources = remember(tabCount) { List(tabCount) { MutableInteractionSource() } }
    // Each tab's press as an animated 0..1 fraction, read only in the layout and draw phases below,
    // so a press animates without recomposing anything.
    val pressFractions = interactionSources.map { rememberPressFraction(it) }
    val thumbColor = MaterialTheme.colorScheme.secondaryContainer
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    // Read here for the draw phase below, which cannot read the composition: square while round mode is off.
    val isRounded = LocalIsRounded.current
    val pressOf = { tab: Int -> pressFractions[tab].value }

    // One width for every tab - the widest label's.
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val restingTabWidth = remember(tabTitles, labelStyle, density) {
        val widestLabel = tabTitles.maxOf { textMeasurer.measure(it, labelStyle, maxLines = 1).size.width }
        with(density) { widestLabel.toDp() } + TabLabelPadding * 2
    }
    val rowWidth = restingTabWidth * tabCount + TabGap * (tabCount - 1 - lineAfter.size) + GroupGap * lineAfter.size
    val scrollState = rememberScrollState()

    // Measured outside the scroll, whose content is given all the width it wants: this is the width the row shows.
    BoxWithConstraints(modifier = modifier.fillMaxWidth().height(TabRowHeight)) {
        val tabWidth = with(density) { restingTabWidth.toPx() }
        val gapPx = with(density) { TabGap.toPx() }
        val groupGapPx = with(density) { GroupGap.toPx() }
        val viewportWidth = with(density) { maxWidth.toPx() }
        val edgePx = with(density) { edgePadding.toPx() }
        // Where each tab starts at rest, from the row's start.
        val restingLefts = remember(tabCount, lineAfter, tabWidth, gapPx, groupGapPx) {
            FloatArray(tabCount).also { lefts ->
                for (tab in 1 until tabCount) lefts[tab] = lefts[tab - 1] + tabWidth + if (tab - 1 in lineAfter) groupGapPx else gapPx
            }
        }
        // The row follows the pill: locked on, it keeps the pill centred - as far as the row scrolls - in the very frame the
        // pill moves, under a swipe as under a tap's slide. Scrolled by hand it lets go, and stays where it was left until
        // the pill next moves; it then eases from where it stands toward the pill, moving as it is, and locks on again once
        // there - never a jump, nor a slide toward where the pill was.
        LaunchedEffect(restingLefts, viewportWidth, edgePx) {
            val scrollFor = { selected: Float ->
                val centre = edgePx + lerpAtPosition(selected, tabCount) { restingLefts[it] } + tabWidth / 2
                (centre - viewportWidth / 2).coerceIn(0f, scrollState.maxValue.toFloat())
            }
            var isLocked = true
            var catchUp: Job? = null
            launch {
                snapshotFlow { scrollState.isScrollInProgress }.collect { if (it) isLocked = false }
            }
            // Again as the row learns how far it scrolls - it cannot yet on its first frame.
            snapshotFlow { selectedPosition() to scrollState.maxValue }.collect {
                when {
                    scrollState.isScrollInProgress -> Unit
                    isLocked -> scrollState.dispatchRawDelta(scrollFor(selectedPosition()) - scrollState.value)
                    catchUp?.isActive != true -> catchUp = this@LaunchedEffect.launch {
                        var frame = withFrameNanos { it }
                        while (true) {
                            val now = withFrameNanos { it }
                            // Held by the finger again: it stays where the finger leaves it.
                            if (scrollState.isScrollInProgress) break
                            val distance = scrollFor(selectedPosition()) - scrollState.value
                            if (abs(distance) < 1f) {
                                scrollState.dispatchRawDelta(distance)
                                isLocked = true
                                break
                            }
                            // Eased by the time passed rather than per frame, so it catches up alike at any refresh rate.
                            scrollState.dispatchRawDelta(distance * (1f - exp(-(now - frame) / CATCH_UP_NANOS)))
                            frame = now
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize().fadingEdges(edgePadding).horizontalScroll(scrollState)) {
            Layout(
                modifier = Modifier.padding(horizontal = edgePadding).width(rowWidth).fillMaxHeight(),
                content = {
                    Box(
                        modifier = Modifier.drawBehind {
                            val cornerRadius = if (!isRounded) 0f else lerpAtPosition(selectedPosition(), tabCount) { tab ->
                                pressedCornerRadius(pressOf(tab), TabCornerRadius).toPx()
                            }
                            drawRoundRect(color = thumbColor, cornerRadius = CornerRadius(cornerRadius))
                        },
                    )
                    tabTitles.forEachIndexed { index, title ->
                        TabLabel(
                            title = title,
                            index = index,
                            selectedPosition = selectedPosition,
                            restingWidth = restingTabWidth,
                            interactionSource = interactionSources[index],
                            pressFraction = { pressOf(index) },
                            onClick = { onTabClick(index) },
                        )
                    }
                    lineAfter.sorted().forEach { _ ->
                        Box(modifier = Modifier.drawBehind { drawRoundRect(lineColor, cornerRadius = CornerRadius(size.width / 2)) })
                    }
                },
            ) { measurables, constraints ->
                val spacing = TabGap.toPx()
                val groupSpacing = GroupGap.toPx()
                val gapAfter = { tab: Int -> if (tab in lineAfter) groupSpacing else spacing }
                val gaps = (0 until tabCount - 1).sumOf { gapAfter(it).toDouble() }.toFloat()
                // Never below nothing: narrower than its gaps - as it can be measured while its window is resized - the
                // row is no wider than they are, rather than every tab and the pill a negative width.
                val restingWidth = ((constraints.maxWidth - gaps) / tabCount).coerceAtLeast(0f)
                val height = constraints.maxHeight

                // Every tab starts at its equal share; a held tab then takes its growth from its neighbours.
                val widths = FloatArray(tabCount) { restingWidth }
                for (tab in 0 until tabCount) {
                    val neighbours = listOf(tab - 1, tab + 1).filter { it in 0 until tabCount }
                    if (neighbours.isEmpty()) continue
                    val growth = restingWidth * SonaComponentStyle.PRESSED_EXPANDED_RATIO * pressOf(tab)
                    widths[tab] += growth
                    neighbours.forEach { widths[it] -= growth / neighbours.size }
                }
                val lefts = FloatArray(tabCount)
                for (tab in 1 until tabCount) lefts[tab] = lefts[tab - 1] + widths[tab - 1] + gapAfter(tab - 1)

                // Edges are rounded rather than widths, so the gaps stay even and the pill at rest covers
                // its tab exactly.
                val selected = selectedPosition()
                val thumbLeft = lerpAtPosition(selected, tabCount) { lefts[it] }.roundToInt()
                val thumbRight = lerpAtPosition(selected, tabCount) { lefts[it] + widths[it] }.roundToInt()
                val thumb = measurables.first().measure(Constraints.fixed(thumbRight - thumbLeft, height))

                val tabs = measurables.subList(1, 1 + tabCount).mapIndexed { tab, measurable ->
                    val left = lefts[tab].roundToInt()
                    val right = (lefts[tab] + widths[tab]).roundToInt()
                    left to measurable.measure(Constraints.fixed(right - left, height))
                }
                val lineWidth = GroupLineWidth.roundToPx()
                val lineHeight = GroupLineHeight.roundToPx().coerceAtMost(height)
                val lines = measurables.drop(1 + tabCount).zip(lineAfter.sorted()) { measurable, tab ->
                    // In the middle of the room between the group's last tab and the next group's first.
                    val left = ((lefts[tab] + widths[tab] + lefts[tab + 1]) / 2 - lineWidth / 2f).roundToInt()
                    left to measurable.measure(Constraints.fixed(lineWidth, lineHeight))
                }

                layout(constraints.maxWidth, height) {
                    thumb.placeRelative(x = thumbLeft, y = 0)
                    tabs.forEach { (left, placeable) -> placeable.placeRelative(x = left, y = 0) }
                    lines.forEach { (left, placeable) -> placeable.placeRelative(x = left, y = (height - lineHeight) / 2) }
                }
            }
        }
    }
}

@Composable
private fun TabLabel(
    title: String,
    index: Int,
    selectedPosition: () -> Float,
    restingWidth: Dp,
    interactionSource: MutableInteractionSource,
    pressFraction: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // How close the strip currently sits to this tab, as an alpha rather than a color: the active
    // label is laid over the inactive one and faded in, so a swipe changes one number in the draw
    // phase. Lerping a color instead would have to be read during composition, which meant every
    // label re-laying out its text on every frame of a swipe - the one per-frame cost in the strip.
    val activeFraction = { (1f - abs(index - selectedPosition())).coerceIn(0f, 1f) }
    val isRounded = LocalIsRounded.current

    Box(
        modifier = modifier
            // Clipped before `clickable` so the press ripple stays inside the tab's animated shape.
            .graphicsLayer {
                shape = RoundedCornerShape(if (isRounded) pressedCornerRadius(pressFraction(), TabCornerRadius) else 0.dp)
                clip = true
            }
            .clickable(interactionSource = interactionSource, indication = ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // The title keeps the width it has at rest while its tab grows or gives way, so a press never
        // re-lays out or ellipsizes it - it only stays centred in the tab.
        Box(
            modifier = Modifier
                .requiredWidth(restingWidth)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            TabLabelText(title = title, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TabLabelText(
                title = title,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                // The pair is one label wearing two colors, so only the layer underneath is described.
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .graphicsLayer { alpha = activeFraction() },
            )
        }
    }
}

/** One rendering of a tab's title. Two of these stacked are what let the pair cross-fade. */
@Composable
private fun TabLabelText(
    title: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier.padding(horizontal = TabLabelPadding),
    )
}

/** Fades the row's two edges to nothing across [width], so tabs scrolled toward an edge fade out there. */
private fun Modifier.fadingEdges(width: Dp): Modifier {
    if (width <= 0.dp) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fade = width.toPx()
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade),
                size = Size(fade, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                topLeft = Offset(size.width - fade, 0f),
                size = Size(fade, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
}

/**
 * A value of the pill between the two tabs [position] falls between - so while a swipe or a tap
 * carries it across, it takes on its neighbour's width and corners as smoothly as it moves.
 */
private inline fun lerpAtPosition(position: Float, tabCount: Int, valueAt: (tab: Int) -> Float): Float {
    val from = floor(position).toInt().coerceIn(0, tabCount - 1)
    val to = (from + 1).coerceAtMost(tabCount - 1)
    val fraction = (position - from).coerceIn(0f, 1f)
    return valueAt(from) + (valueAt(to) - valueAt(from)) * fraction
}
