package com.lhacenmed.sona.feature.library.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.section.FoldingColumn
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle

internal val StatsEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** How long what is said takes to change, and a bar to reach its height. */
internal const val CHANGE_MILLIS = 260
internal const val BAR_MILLIS = 360
private const val LEAVE_MILLIS = 120
private const val FADE_MILLIS = 200
private val Rise = 8.dp

/** What is new fades in from [from], as what it replaces fades out - its room growing or shrinking to it. */
internal fun changeFrom(from: IntOffset): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(CHANGE_MILLIS, easing = StatsEasing)) + slideIn(tween(CHANGE_MILLIS, easing = StatsEasing)) { from },
    initialContentExit = fadeOut(tween(LEAVE_MILLIS)),
    sizeTransform = SizeTransform(clip = false) { _, _ -> tween(CHANGE_MILLIS, easing = StatsEasing) },
)

/** [state]'s content, the next rising in over it as it changes; the same [key] is the same content, updated in place. */
@Composable
internal fun <T> Changing(
    state: T,
    modifier: Modifier = Modifier,
    key: (T) -> Any? = { it },
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable (T) -> Unit,
) {
    val rise = with(LocalDensity.current) { Rise.roundToPx() }
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        transitionSpec = { changeFrom(IntOffset(0, rise)) },
        contentAlignment = contentAlignment,
        contentKey = key,
        label = "statsChange",
    ) { content(it) }
}

/** [Changing] without the rise, for a whole part of the screen. */
@Composable
internal fun <T> Fading(state: T, modifier: Modifier = Modifier, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    val fade: AnimatedContentTransitionScope<T>.() -> ContentTransform = {
        fadeIn(tween(FADE_MILLIS)) togetherWith fadeOut(tween(LEAVE_MILLIS)) using
            SizeTransform(clip = false) { _, _ -> tween(CHANGE_MILLIS, easing = StatsEasing) }
    }
    AnimatedContent(targetState = state, modifier = modifier, transitionSpec = fade, contentKey = key, label = "statsFade") { content(it) }
}

@Composable
internal fun ChangingText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
) = Changing(text, modifier, contentAlignment = if (textAlign == TextAlign.End) Alignment.TopEnd else Alignment.TopStart) {
    Text(it, style = style, color = color, textAlign = textAlign, maxLines = maxLines, softWrap = softWrap, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun ChangingText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
) = ChangingText(AnnotatedString(text), style, modifier, color, textAlign, maxLines, softWrap)

private class LastShown<T>(var value: T?)

/** [content] of [value], folding away - still what it last was - once there is none. */
@Composable
internal fun <T : Any> Appearing(value: T?, content: @Composable (T) -> Unit) {
    val last = remember { LastShown(value) }
    if (value != null) last.value = value
    // As wide as the screen, so a fold's edge never cuts a pressed row's shape.
    FoldingColumn(visible = value != null, modifier = Modifier.outdented(SonaComponentStyle.ContentHorizontalPadding)) {
        Column(Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding)) {
            last.value?.let { content(it) }
        }
    }
}

/** Fades in as it first comes. */
@Composable
internal fun Modifier.fadesIn(): Modifier {
    val entered = remember { Animatable(0f) }
    LaunchedEffect(entered) { entered.animateTo(1f, tween(CHANGE_MILLIS, easing = StatsEasing)) }
    return graphicsLayer { alpha = entered.value }
}

/** [target], reached from [from] as it first comes, and from wherever it stands as it changes. */
@Composable
internal fun growingTo(target: Dp, from: Dp): Dp {
    val height = remember { Animatable(from.value) }
    LaunchedEffect(target) { height.animateTo(target.value, tween(BAR_MILLIS, easing = StatsEasing)) }
    return height.value.dp
}
