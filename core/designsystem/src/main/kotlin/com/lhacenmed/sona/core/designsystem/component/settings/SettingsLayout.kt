package com.lhacenmed.sona.core.designsystem.component.settings

import com.lhacenmed.sona.core.designsystem.component.listRowClip
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.WindowTouchBlocker
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenEntered
import com.lhacenmed.sona.core.designsystem.component.screen.MAX_ARRIVAL_WAIT_MILLIS
import com.lhacenmed.sona.core.designsystem.component.screen.highlightArrival
import com.lhacenmed.sona.core.designsystem.component.section.ColumnSection
import com.lhacenmed.sona.core.designsystem.motion.RubberBandOverscroll
import com.lhacenmed.sona.core.designsystem.motion.rememberRubberBandOverscroll
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The row a [SettingsList] opens scrolled to - by its [key], as [settingsScrollTarget] marks it - and
 * where that row and the list are laid out, read once the screen is in.
 */
private class SettingsScrollTarget(val key: Any) {
    var list: LayoutCoordinates? = null
    var row: LayoutCoordinates? = null

    /** What the row's ripple answers to, as it would a finger's press. */
    val interactionSource = MutableInteractionSource()
}

private val LocalSettingsScrollTarget = staticCompositionLocalOf<SettingsScrollTarget?> { null }

/**
 * The title of the row a settings screen was opened at, from a search - what its [SettingsList] opens scrolled to
 * where the screen asks for no row of its own. Every row is marked by its title - see [settingsScrollTarget].
 */
val LocalSettingsArrival = staticCompositionLocalOf<String?> { null }

/**
 * The body every settings screen has: its rows, in order, scrolling as one.
 *
 * A plain scrolling [Column] rather than a `LazyColumn` - a settings screen's rows are a fixed,
 * short, hand-written list, and a lazy container would allocate scroll state and defer composition
 * for rows that are all going to exist anyway.
 *
 * Opened at one of its rows - [LocalSettingsArrival] - it opens scrolled to that row - see [settingsScrollTarget]: once
 * the screen has come in, it glides there, bringing the row to the middle, and the row ripples as if
 * pressed so the eye lands on it. Touches are kept from the screen until it arrives, so a stray one
 * cannot stop it short. Once only: a screen recreated after it arrived stays where it is.
 *
 * Given [overscrollReveal], pulling down past the list's top shows what it draws there, following the
 * list's own stretch - the Settings home's hidden way into the Private Folder.
 */
@Composable
fun SettingsList(
    overscrollReveal: (@Composable BoxScope.(RubberBandOverscroll) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val arrivesAt = LocalSettingsArrival.current
    val target = remember(arrivesAt) { arrivesAt?.let(::SettingsScrollTarget) }
    var hasArrived by rememberSaveable { mutableStateOf(arrivesAt == null) }
    val overscroll = rememberRubberBandOverscroll()

    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
        FastScroller(scrollState, Modifier.fillMaxSize(), overscroll = overscroll) { overscrollEffect ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onPlaced { target?.list = it }
                    .verticalScroll(scrollState, overscrollEffect = overscrollEffect)
                    .padding(bottom = LocalBottomContentPadding.current),
            ) {
                CompositionLocalProvider(LocalSettingsScrollTarget provides target) { content() }
            }
        }
        overscrollReveal?.invoke(this, overscroll)
    }

    if (target == null) return
    // Touches come back the moment it arrives; the row's ripple needs none of them held.
    if (!hasArrived) WindowTouchBlocker()
    val hasEntered = LocalScreenEntered.current
    val scrollSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(target) {
        if (hasArrived) return@LaunchedEffect
        withTimeoutOrNull(MAX_ARRIVAL_WAIT_MILLIS.milliseconds) { snapshotFlow { hasEntered.value }.first { it } }
        val list = target.list
        val row = target.row
        if (list == null || row == null || !list.isAttached || !row.isAttached) {
            hasArrived = true
            return@LaunchedEffect
        }
        val rowTop = list.localPositionOf(row, Offset.Zero).y
        scrollState.animateScrollBy(rowTop - (list.size.height - row.size.height) / 2f, scrollSpec)
        hasArrived = true
        target.interactionSource.highlightArrival(row.size)
    }
}

/**
 * Marks this row as the one its [SettingsList] opens scrolled to while it is asked for [key], and draws
 * the ripple it arrives with. Anything else, it leaves as it is.
 */
@Composable
fun Modifier.settingsScrollTarget(key: Any): Modifier {
    val target = LocalSettingsScrollTarget.current
    if (target?.key != key) return this
    return onPlaced { target.row = it }.listRowClip().indication(target.interactionSource, ripple())
}

/**
 * A named group of related settings, under the app's one section heading - see [ColumnSection].
 *
 * The rule the screens follow is one a reader can check at a glance: a screen either has no sections
 * at all, or every row belongs to one. Half-sectioned screens are what make a settings page feel
 * arbitrary.
 *
 * Its heading stays at the top of the list while its rows scroll under it, and folds the group down to
 * itself at a press, so the groups under it are one press from sight. What acts on the whole group sits on
 * that heading - its [actions].
 */
// The receiver keeps a section where it belongs: in a settings list's column.
@Suppress("UnusedReceiverParameter")
@Composable
fun ColumnScope.SettingsSection(
    title: String,
    actions: List<TopBarAction> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ColumnSection(
        title = title,
        actions = actions,
        content = content,
    )
}

/**
 * A [SettingsList] for rows that are data rather than written out - licenses, releases, commits: as many
 * as there are, so only those on screen are composed. The same rows, the same way down the screen.
 */
@Composable
fun SettingsLazyList(
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    FastScroller(listState, Modifier.fillMaxSize()) { overscrollEffect ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
            overscrollEffect = overscrollEffect,
            content = content,
        )
    }
}

/** The line between two [SettingsSection]s. */
@Composable
fun SettingsSectionDivider() {
    HorizontalDivider()
}
