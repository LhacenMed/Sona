package com.lhacenmed.sona.feature.library.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.data.stats.StatsMedia
import com.lhacenmed.sona.core.data.stats.StatsSpan
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaConnectedChoice
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.section.FoldingColumn
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.designsystem.theme.roundedShape
import com.lhacenmed.sona.core.model.BuiltInList
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.RecentlyPlayedScreen
import com.lhacenmed.sona.feature.library.uncounted.CountedCollectionsScreen
import java.time.LocalDate
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

internal val SectionSpacing = 32.dp
private val TwoColumnsFrom = 600.dp
private val ColumnSpacing = 48.dp
private val TwoColumnPadding = 32.dp
/** The most of its row the filter takes, the rest the period's name's. */
private const val FILTER_SHARE = 0.45f
private const val HERO_MAX_FONT_SCALE = 1.3f
private const val SKELETON_AFTER_MILLIS = 200L

/** Text at this screen's own sizes, in the app's own face. */
@Composable
internal fun statsStyle(size: TextUnit, lineHeight: TextUnit, weight: Int = 400): TextStyle =
    MaterialTheme.typography.bodyMedium.copy(
        fontSize = size,
        lineHeight = lineHeight,
        fontWeight = FontWeight(weight),
        fontFeatureSettings = "tnum",
        letterSpacing = 0.sp,
    )

@Composable
internal fun rememberStatsText(): StatsText {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { StatsText(context) }
}

/** Everything listened to, by period: how long, when, and what most. */
data object ListeningStatsScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel: ListeningStatsViewModel = hiltViewModel()
        val choice by viewModel.choice.collectAsStateWithLifecycle()
        val content by viewModel.content.collectAsStateWithLifecycle()
        val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
        var isClearing by rememberSaveable { mutableStateOf(false) }

        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = stringResource(DesignR.string.listening_stats_title),
                onNavigateBack = navigator::back,
                actions = listOf(
                    TopBarAction(BuiltInList.RECENTLY_PLAYED.title, SonaIcons.History) { navigator.go(RecentlyPlayedScreen) },
                    if (isPaused) {
                        TopBarAction(stringResource(R.string.stats_resume), SonaIcons.Play, staysInMenu = true) { viewModel.setPaused(false) }
                    } else {
                        TopBarAction(stringResource(DesignR.string.pause_listen_history_title), SonaIcons.PauseCircle, staysInMenu = true) { viewModel.setPaused(true) }
                    },
                    TopBarAction(stringResource(R.string.most_played_counted_title), SonaIcons.Tune, staysInMenu = true) { navigator.go(CountedCollectionsScreen) },
                    TopBarAction(stringResource(DesignR.string.clear_listen_history_title), SonaIcons.DeleteSweep, staysInMenu = true) { isClearing = true },
                ),
            )
            val scrollState = rememberScrollState()
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= TwoColumnsFrom
                FastScroller(scrollState, Modifier.fillMaxSize()) { overscrollEffect ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState, overscrollEffect = overscrollEffect)
                            .padding(horizontal = if (isWide) TwoColumnPadding else SonaComponentStyle.ContentHorizontalPadding)
                            .padding(bottom = LocalBottomContentPadding.current + SectionSpacing),
                        horizontalArrangement = Arrangement.spacedBy(ColumnSpacing),
                    ) {
                        val shown = content
                        Column(modifier = Modifier.weight(1f)) {
                            FoldingColumn(visible = isPaused) { PausedBanner(onResume = { viewModel.setPaused(false) }) }
                            PeriodPicker(choice, shown, viewModel)
                            Fading(shown, key = ::stateOf) { content ->
                                when {
                                    content == null -> StatsSkeleton()
                                    content.isFirst -> FirstState(onShuffleAll = viewModel::shuffleAll)
                                    content.isEmpty -> EmptyState(content, onGoToNow = viewModel::onNow)
                                    else -> Column {
                                        Summary(content)
                                        if (isWide) WhenYouListen(content) else Highlights(content, viewModel, hasHours = true)
                                    }
                                }
                            }
                        }
                        if (isWide) {
                            Column(modifier = Modifier.weight(1f)) {
                                Fading(shown, key = ::stateOf) { content ->
                                    if (content != null && !content.isFirst && !content.isEmpty) Column { Highlights(content, viewModel, hasHours = false) }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isClearing) {
            SonaConfirmationDialog(
                title = stringResource(DesignR.string.clear_listen_history_title),
                icon = SonaIcons.DeleteSweep,
                message = stringResource(DesignR.string.clear_listen_history_confirm),
                confirmLabel = stringResource(DesignR.string.action_clear),
                successMessage = stringResource(DesignR.string.clear_listen_history_done),
                failureMessage = stringResource(DesignR.string.clear_listen_history_failed),
                onDismiss = { isClearing = false },
                operation = viewModel::clearHistory,
            )
        }
    }
}

private enum class StatsState { LOADING, FIRST, EMPTY, DATA }

/** What the screen shows of [content], whatever is in it. */
private fun stateOf(content: StatsContent?): StatsState = when {
    content == null -> StatsState.LOADING
    content.isFirst -> StatsState.FIRST
    content.isEmpty -> StatsState.EMPTY
    else -> StatsState.DATA
}

/** What stands in [content]'s second part: Your top, then the hours where [hasHours], and what is new or back. */
@Composable
private fun Highlights(content: StatsContent, viewModel: ListeningStatsViewModel, hasHours: Boolean) {
    Appearing(content.takeIf { it.top.isNotEmpty() }) { YourTop(it, viewModel) }
    if (hasHours) WhenYouListen(content)
    NewAndBack(content, viewModel)
    Appearing(content.takeIf { it.stats.undatedPlays > 0 }) { UndatedNote(it) }
}

@Composable
private fun PausedBanner(onResume: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .background(colors.tertiaryContainer, roundedShape(20.dp))
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(SonaIcons.PauseCircle, contentDescription = null, tint = colors.onTertiaryContainer)
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(R.string.stats_paused_title), style = statsStyle(14.sp, 20.sp, 650), color = colors.onTertiaryContainer)
            Text(
                stringResource(R.string.stats_paused_summary),
                style = statsStyle(13.sp, 18.sp),
                color = colors.onTertiaryContainer.copy(alpha = 0.85f),
            )
        }
        TextButton(
            onClick = onResume,
            shapes = buttonPressShapes(),
            colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer),
        ) { Text(stringResource(R.string.stats_resume)) }
    }
}

@Composable
private fun PeriodPicker(choice: StatsChoice, content: StatsContent?, viewModel: ListeningStatsViewModel) {
    val text = rememberStatsText()
    val today = content?.today ?: remember { LocalDate.now() }
    val colors = MaterialTheme.colorScheme
    val periodLabel = stringResource(R.string.stats_period)
    SonaConnectedChoice(
        options = StatsSpan.entries,
        selected = choice.period.span,
        onSelect = viewModel::onSpan,
        label = { span ->
            stringResource(
                when (span) {
                    StatsSpan.WEEK -> R.string.stats_week
                    StatsSpan.MONTH -> R.string.stats_month
                    StatsSpan.YEAR -> R.string.stats_year
                    StatsSpan.ALL_TIME -> R.string.stats_all_time
                },
            )
        },
        modifier = Modifier.padding(top = 4.dp).fillMaxWidth().semantics { contentDescription = periodLabel },
        showsCheck = false,
    )
    val hasStarted = choice.period.span != StatsSpan.ALL_TIME
    val firstDay = content?.stats?.firstDay
    // Its arrows' glyphs, rather than their touch targets, stand on the screen's keyline.
    BoxWithConstraints(modifier = Modifier.padding(top = 8.dp).outdented(12.dp).fillMaxWidth()) {
        val filterWidth = maxWidth * FILTER_SHARE
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            SonaIconButton(
                onClick = viewModel::onEarlier,
                icon = SonaIcons.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.stats_earlier),
                enabled = hasStarted && firstDay != null && firstDay < choice.period.start,
            )
            val density = LocalDensity.current
            val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            AnimatedContent(
                targetState = choice.period,
                transitionSpec = {
                    // Another period of the same length comes from the side it is on.
                    val from = with(density) {
                        when {
                            targetState.span != initialState.span -> IntOffset(0, 8.dp.roundToPx())
                            (targetState.start > initialState.start) != isRtl -> IntOffset(16.dp.roundToPx(), 0)
                            else -> IntOffset(-16.dp.roundToPx(), 0)
                        }
                    }
                    changeFrom(from)
                },
                label = "statsPeriod",
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) { period ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(text.label(period, today), style = statsStyle(18.sp, 24.sp, 650), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val tag = text.tag(period, today)
                    if (tag.isNotEmpty()) Text(tag, style = statsStyle(12.sp, 16.sp), color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            SonaIconButton(
                onClick = viewModel::onLater,
                icon = SonaIcons.KeyboardArrowRight,
                contentDescription = stringResource(R.string.stats_later),
                enabled = hasStarted && today !in choice.period,
            )
            MediaFilter(choice.media, viewModel::onMedia, Modifier.widthIn(max = filterWidth))
        }
    }
}

@Composable
private fun MediaFilter(media: StatsMedia, onSelect: (StatsMedia) -> Unit, modifier: Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier.padding(end = 12.dp)) {
        val label = stringResource(media.labelRes)
        val description = stringResource(R.string.stats_show, label)
        FilterChip(
            selected = false,
            onClick = { isOpen = true },
            label = { Text(label, style = statsStyle(13.sp, 18.sp, 600), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(SonaIcons.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = description },
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            StatsMedia.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    leadingIcon = { if (option == media) Icon(SonaIcons.Check, contentDescription = null) },
                    onClick = {
                        isOpen = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

private val StatsMedia.labelRes: Int
    get() = when (this) {
        StatsMedia.ALL -> R.string.stats_songs_and_videos
        StatsMedia.SONGS -> R.string.library_tracks_title
        StatsMedia.VIDEOS -> R.string.library_videos_title
    }

/** The time itself, and the bars it came in. */
@Composable
private fun Summary(content: StatsContent) {
    val text = rememberStatsText()
    val stats = content.stats
    val period = content.choice.period
    val colors = MaterialTheme.colorScheme
    Column(modifier = Modifier.padding(top = 12.dp)) {
        val parts = if (content.isUndatedOnly) {
            listOf(text.number(stats.plays) to pluralStringResource(R.plurals.stats_plays_unit, stats.plays))
        } else {
            text.heroParts(stats.listenedMs)
        }
        FlowRow(modifier = Modifier.semantics(mergeDescendants = true) { }) {
            // Large as it is, it grows only so far with the user's text size, so a long time still fits.
            val fontScale = LocalDensity.current.fontScale
            val scale = minOf(fontScale, HERO_MAX_FONT_SCALE) / fontScale
            parts.forEach { (number, unit) ->
                // Kept together, so a time too wide breaks between its hours and minutes.
                key(unit) {
                    Row {
                        ChangingText(
                            number,
                            style = statsStyle(64.sp * scale, 72.sp * scale, 650).copy(letterSpacing = (-0.03).em),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Text(
                            unit,
                            style = statsStyle(24.sp * scale, 32.sp * scale, 550),
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.alignByBaseline().padding(start = 6.dp, end = 14.dp),
                        )
                    }
                }
            }
        }
        val firstDay = stats.firstDay ?: content.today
        val caption = if (content.isUndatedOnly) stringResource(R.string.stats_plays_before, text.day(firstDay)) else text.caption(period, content.today, stats)
        val plays = if (stats.plays > 0 && !content.isUndatedOnly) text.count(R.plurals.stats_plays, stats.plays) else null
        ChangingText(
            buildAnnotatedString {
                append(caption)
                if (plays != null) {
                    append(" · ")
                    withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.SemiBold)) { append(plays) }
                }
            },
            style = statsStyle(16.sp, 24.sp),
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        val comparison = text.comparison(period, content.today, stats)
        val isFirstOfMany = comparison == null && period.span != StatsSpan.ALL_TIME && !stats.hasEarlierListens
        val isMore = stats.listenedMs > (stats.earlierMs ?: 0L)
        Changing(Triple(comparison, isMore, isFirstOfMany)) { (shownComparison, showsMore, showsFirst) ->
            if (shownComparison != null) {
                Row(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .heightIn(min = 32.dp)
                        .background(colors.surfaceContainer, roundedShape(16.dp))
                        .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(if (showsMore) SonaIcons.TrendingUp else SonaIcons.TrendingDown, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text(shownComparison, style = statsStyle(13.sp, 18.sp, 600))
                }
            } else if (showsFirst) {
                Text(stringResource(R.string.stats_first_of_many), style = statsStyle(14.sp, 20.sp), color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
    // The same span's bars change height where they stand; another's take their place.
    Fading(content, key = { it.choice.period.span }) { shown ->
        if (shown.stats.bars.isNotEmpty()) TimeChart(shown, text, Modifier.padding(top = SectionSpacing))
    }
}

@Composable
internal fun SectionHeader(title: String, modifier: Modifier = Modifier, summary: String? = null, action: @Composable () -> Unit = {}) {
    // The action goes beneath where both do not fit: large text, or a long translation.
    FlowRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.padding(end = 12.dp)) {
            Text(title, style = statsStyle(22.sp, 28.sp, 650).copy(letterSpacing = (-0.01).em), modifier = Modifier.semantics { heading() })
            if (summary != null) {
                Text(summary, style = statsStyle(13.sp, 18.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
        }
        action()
    }
}

@Composable
private fun UndatedNote(content: StatsContent) {
    val text = rememberStatsText()
    val note = if (content.isUndatedOnly) {
        stringResource(R.string.stats_old_note)
    } else {
        val plays = content.stats.undatedPlays
        pluralStringResource(R.plurals.stats_note, plays, text.number(plays), text.day(content.stats.firstDay ?: content.today))
    }
    Row(
        modifier = Modifier
            .padding(top = 24.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, roundedShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(SonaIcons.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(note, style = statsStyle(13.sp, 18.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FirstState(onShuffleAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    StateColumn(
        title = stringResource(R.string.stats_first_title),
        summary = stringResource(R.string.stats_first_summary),
        picture = {
            Box(
                modifier = Modifier.size(120.dp).clip(MaterialShapes.Cookie12Sided.toShape()).background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(SonaIcons.Song, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(48.dp)) }
        },
    ) {
        Button(onClick = onShuffleAll, shapes = buttonPressShapes()) { IconAndLabel(SonaIcons.Shuffle, stringResource(R.string.stats_shuffle_all)) }
        GhostBars(Modifier.padding(top = SectionSpacing))
    }
}

@Composable
private fun EmptyState(content: StatsContent, onGoToNow: () -> Unit) {
    val span = content.choice.period.span
    StateColumn(
        title = stringResource(R.string.stats_empty_title),
        summary = stringResource(
            when {
                content.isCurrent -> R.string.stats_empty_now
                span == StatsSpan.WEEK -> R.string.stats_empty_week
                span == StatsSpan.MONTH -> R.string.stats_empty_month
                else -> R.string.stats_empty_year
            },
        ),
        picture = { Icon(SonaIcons.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp)) },
    ) {
        if (!content.isCurrent) {
            FilledTonalButton(onClick = onGoToNow, shapes = buttonPressShapes()) {
                Text(
                    stringResource(
                        when (span) {
                            StatsSpan.WEEK -> R.string.stats_go_week
                            StatsSpan.MONTH -> R.string.stats_go_month
                            else -> R.string.stats_go_year
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun StateColumn(title: String, summary: String, picture: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        picture()
        Text(title, style = statsStyle(24.sp, 32.sp, 650), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp).semantics { heading() })
        Text(
            summary,
            style = statsStyle(15.sp, 22.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp).widthIn(max = 300.dp),
        )
        content()
    }
}

@Composable
internal fun IconAndLabel(icon: ImageVector, label: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
    Text(label)
}

/** The shape of what is coming, once it has been a while coming. */
@Composable
private fun StatsSkeleton() {
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SKELETON_AFTER_MILLIS.milliseconds)
        isShown = true
    }
    if (!isShown) return
    Column(modifier = Modifier.clearAndSetSemantics { }) {
        SkeletonBlock(200.dp, 60.dp, Modifier.padding(top = 18.dp))
        SkeletonBlock(240.dp, 16.dp, Modifier.padding(top = 12.dp), radius = 8.dp)
        SkeletonBlock(220.dp, 32.dp, Modifier.padding(top = 12.dp), radius = 16.dp)
        Spacer(Modifier.height(SectionSpacing))
        SkeletonBlock(140.dp, 16.dp, radius = 8.dp)
        SkeletonBars(Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(SectionSpacing))
        SkeletonBlock(120.dp, 24.dp, Modifier.padding(bottom = 20.dp), radius = 8.dp)
        listOf(150.dp to 90.dp, 120.dp to 80.dp, 170.dp to 100.dp, 130.dp to 70.dp).forEach { (title, line) ->
            Row(modifier = Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBlock(20.dp, 16.dp, radius = 8.dp)
                SkeletonBlock(48.dp, 48.dp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(title, 14.dp, radius = 7.dp)
                    SkeletonBlock(line, 12.dp, radius = 6.dp)
                }
            }
        }
    }
}
