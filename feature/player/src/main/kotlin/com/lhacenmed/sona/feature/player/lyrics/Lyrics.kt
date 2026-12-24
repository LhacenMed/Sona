@file:OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenCovered
import com.lhacenmed.sona.feature.playback.Playhead
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.title
import java.text.BreakIterator
import java.util.Locale
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloatAsState
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.component.SELECTED_ROW_TINT_ALPHA
import com.lhacenmed.sona.core.designsystem.component.ListRowInset
import com.lhacenmed.sona.core.designsystem.component.listRowBounds
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogOption
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.SonaActionButtonGroup
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaColumnBottomSheet
import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.data.lyrics.LyricsEntry
import com.lhacenmed.sona.core.data.lyrics.WordTimestamp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.readingDirectionOf
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.player.lyrics.share.LyricsShareImageDialog
import com.lhacenmed.sona.feature.player.lyrics.share.LyricsSharePayload
import com.lhacenmed.sona.feature.player.lyrics.share.shareLyricsAsText
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.mocharealm.accompanist.lyrics.ui.composable.list.rememberLyricsLazyListState
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLyricsView
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsAnchor
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsScrollChain
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOf

private const val MIN_KARAOKE_SYLLABLE_DURATION_MS = 1

/** How many lines a shared image holds at most: more would not fit its card. Any number can be shared as text. */
private const val MAX_IMAGE_LINES = 5

/** How long romanizations are let arrive before the view is laid out with them. */
private const val ROMANIZATION_SETTLE_MS = 300L

private val LyricsItemSpacing = 16.dp
internal val LyricsScrollAnimationSpec =
    tween<Float>(
        durationMillis = 700,
        easing = CubicBezierEasing(0.2f, 0f, 0f, 1f),
    )

/** The line playing held a third of the way down, the lines sung above it and those to come beneath. */
private val LyricsLineAnchor = LyricsAnchor.Fraction(0.35f)

/** How far [KaraokeLyricsView] sets a line's text in from its sides. */
internal val LyricsTextInset = 16.dp

/**
 * A track's lyrics as they are drawn, built once for its whole view and its line beneath the title: [syncedLyrics] for
 * [KaraokeLyricsView].
 */
@Immutable
internal class LyricsContent(
    val syncedLyrics: SyncedLyrics,
    val showsTranslation: Boolean,
    val showsPhonetic: Boolean,
    val layoutDirection: LayoutDirection,
)

/**
 * [timeline] as it is drawn, each line's romanization above it. Romanizations arrive line by line, and each new set
 * lays the whole view out again - so they are taken together, once they stop arriving.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun rememberLyricsContent(timeline: LyricsTimeline): LyricsContent {
    val entries = timeline.entries
    val romanizedTexts by remember(entries) {
        if (entries.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(entries.map { it.romanizedTextFlow }) { it.toList() }.debounce(ROMANIZATION_SETTLE_MS.milliseconds)
        }
    }.collectAsStateWithLifecycle(initialValue = entries.map { it.romanizedTextFlow.value })
    val baseLayoutDirection = LocalLayoutDirection.current
    return remember(timeline, romanizedTexts, baseLayoutDirection) {
        val isWordSyncedFormat = timeline.isWordSynced || entries.any { !it.words.isNullOrEmpty() }
        val romanizationMap = romanizedTexts.mapIndexed { index, romanized -> index to listOf(romanized) }.toMap()
        LyricsContent(
            syncedLyrics = buildSyncedLyrics(entries, isWordSyncedFormat, romanizationMap),
            showsTranslation = entries.any { translationOf(it) != null },
            showsPhonetic = romanizedTexts.any { it != null },
            layoutDirection =
                if (readingDirectionOf(entries.firstOrNull { it.text.isNotBlank() }?.text.orEmpty()) == LayoutDirection.Rtl) {
                    LayoutDirection.Rtl
                } else {
                    baseLayoutDirection
                },
        )
    }
}

/**
 * Where the lyrics are at [positionMs], moved only by the user's [syncOffsetMs]: every view draws them at the time heard,
 * so a line lights and a word fills as it is sung, never before.
 */
internal fun syncPositionMs(positionMs: Long, syncOffsetMs: Int): Int =
    (positionMs + syncOffsetMs.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

/**
 * The full lyrics - in the player and in their own sheet alike - in ArchiveTune's karaoke view, its `LyricsEnhanced`:
 * [KaraokeLyricsView] follows, scrolls, blurs and fills them word by word, their text starting [keyline] in from the
 * pane's sides. Holding a line opens a sheet to pick up to five to share, as text or as an image.
 *
 * Laid out ahead, it can be composed while not [isShown] - its lines ready, at the line playing, the moment it is: it
 * then follows playback only as often as lines change, and leaves the screen to sleep.
 */
@Composable
internal fun Lyrics(
    track: Track,
    lyrics: TrackLyrics,
    playhead: () -> Playhead,
    sliderPositionProvider: () -> Long?,
    lyricsSyncOffset: Int,
    onSeek: (Long) -> Unit,
    textColor: Color,
    keyline: Dp,
    lyricsViewModel: LyricsViewModel,
    modifier: Modifier = Modifier,
    isShown: Boolean = true,
) {
    val context = LocalContext.current
    // Null while the track's file is being read; no lines where it holds none.
    val timeline = lyrics.timeline
    val isFindingLyrics = lyrics.isFinding

    val lyricsClick by lyricsViewModel.lyricsClick.collectAsStateWithLifecycle()
    val lyricsTextSize by lyricsViewModel.lyricsTextSize.collectAsStateWithLifecycle()
    val lyricsLineBlur by lyricsViewModel.lyricsLineBlur.collectAsStateWithLifecycle()
    val staggeredScroll by lyricsViewModel.staggeredLyricsScroll.collectAsStateWithLifecycle()

    var isSelectionModeActive by rememberSaveable { mutableStateOf(false) }
    val selectedLineKeys = remember { mutableStateListOf<String>() }
    var showShareDialog by remember { mutableStateOf(false) }
    var shareDialogData by remember { mutableStateOf<LyricsSharePayload?>(null) }
    var showShareImageDialog by remember { mutableStateOf(false) }

    val entries = timeline?.entries.orEmpty()
    val isSynced = timeline?.isSynced == true
    // The track, not its lines: those are read again as its duration or translation arrives, the view kept where it is.
    val lyricsSessionKey = track.id

    val content = timeline?.let { rememberLyricsContent(it) }
    val syncedLyrics = content?.syncedLyrics ?: SyncedLyrics(emptyList())
    val latestLyricsSyncOffset = rememberUpdatedState(lyricsSyncOffset)

    val playbackPositionMs =
        rememberLyricsPlaybackPosition(
            isFollowing = isSynced,
            isShown = isShown,
            playhead = playhead,
            sliderPositionProvider = sliderPositionProvider,
        )
    val plainLyricsListState = key(lyricsSessionKey) { rememberLazyListState() }

    LaunchedEffect(lyricsSessionKey) {
        isSelectionModeActive = false
        selectedLineKeys.clear()
    }

    val playbackSyncPosition: () -> Int =
        remember(playbackPositionMs, content) {
            { syncPositionMs(playbackPositionMs.value, latestLyricsSyncOffset.value) }
        }

    BackHandler(enabled = isSelectionModeActive) {
        isSelectionModeActive = false
        selectedLineKeys.clear()
    }

    val activity = context as? Activity
    // Not from under another screen: the window is that one's too.
    val isCovered by LocalScreenCovered.current
    val keepsScreenOn = isShown && !isCovered
    DisposableEffect(keepsScreenOn) {
        if (keepsScreenOn) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (keepsScreenOn) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val normalTextStyle = lyricsLineTextStyle(lyricsTextSize)
    val accompanimentTextStyle = normalTextStyle.copy(fontSize = (lyricsTextSize * 0.6f).sp)
    val translationTextStyle = normalTextStyle.copy(fontSize = (lyricsTextSize * 0.55f).sp)
    val phoneticTextStyle =
        normalTextStyle.copy(
            fontSize = (lyricsTextSize * 0.55f).sp,
            fontWeight = FontWeight.SemiBold,
            textMotion = TextMotion.Static,
        )
    val lyricsBlendMode = if (textColor.luminance() > 0.5f) BlendMode.Plus else BlendMode.SrcOver
    val breathingDotsDefaults =
        remember(textColor) { KaraokeBreathingDotsDefaults(breathingDotsColor = textColor) }
    val plainLyrics =
        remember(entries, isSynced) {
            PlainLyrics(
                items =
                    if (isSynced) {
                        emptyList()
                    } else {
                        entries.mapIndexedNotNull { index, entry ->
                            val text = entry.text.trim()
                            if (text.isBlank()) {
                                null
                            } else {
                                val selectionId = "plain:$index:${text.hashCode()}"
                                PlainLyricLine(
                                    itemId = "$selectionId#$index",
                                    selectionId = selectionId,
                                    text = text,
                                )
                            }
                        }
                    },
            )
        }
    val selectionLines =
        remember(isSynced, syncedLyrics, plainLyrics) {
            if (isSynced) {
                syncedLyrics.lines.mapIndexedNotNull { index, line ->
                    val text = line.lineText()
                    if (text.isBlank()) {
                        null
                    } else {
                        val selectionId = line.selectionKey(text)
                        LyricSelectionLine(
                            itemId = "$selectionId#$index",
                            selectionId = selectionId,
                            text = text,
                        )
                    }
                }
            } else {
                plainLyrics.items.map { line ->
                    LyricSelectionLine(
                        itemId = line.itemId,
                        selectionId = line.selectionId,
                        text = line.text,
                    )
                }
            }
        }
    val selectedLineKeySnapshot = selectedLineKeys.toList()
    val selectedLineKeySet = remember(selectedLineKeySnapshot) { selectedLineKeySnapshot.toSet() }
    val dismissSelection = {
        isSelectionModeActive = false
        selectedLineKeys.clear()
    }
    val toggleSelectedLine: (String) -> Unit = { lineKey ->
        if (selectedLineKeys.contains(lineKey)) {
            selectedLineKeys.remove(lineKey)
            if (selectedLineKeys.isEmpty()) isSelectionModeActive = false
        } else {
            selectedLineKeys.add(lineKey)
        }
    }
    val pressLine: (String) -> Unit = { lineKey ->
        if (!isSelectionModeActive) {
            isSelectionModeActive = true
            if (!selectedLineKeys.contains(lineKey)) {
                selectedLineKeys.add(lineKey)
            }
        } else if (!selectedLineKeys.contains(lineKey)) {
            toggleSelectedLine(lineKey)
        }
    }
    val shareSelectedLyrics: () -> Unit = {
        val selectedLyricsText =
            selectionLines
                .filter { line -> line.selectionId in selectedLineKeySet }
                .joinToString("\n") { line -> line.text }
        if (selectedLyricsText.isNotBlank()) {
            shareDialogData = LyricsSharePayload(selectedLyricsText, track.title, track.artist)
            showShareDialog = true
        }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier =
            modifier
                .padding(horizontal = keyline - LyricsTextInset)
                .fillMaxSize()
                .padding(bottom = 12.dp),
    ) {
        when {
            timeline == null || content == null -> {
                ShimmerHost {
                    repeat(6) {
                        TextPlaceholder()
                    }
                }
            }

            (isSynced && syncedLyrics.lines.isEmpty()) || (!isSynced && plainLyrics.items.isEmpty()) -> {
                LyricsNotFound(track = track, isFindingLyrics = isFindingLyrics, textColor = textColor, lyricsViewModel = lyricsViewModel)
            }

            !isSynced -> {
                PlainLyricsView(
                    lines = plainLyrics,
                    listState = plainLyricsListState,
                    selectedLineKeys = selectedLineKeySet,
                    textColor = textColor,
                    textStyle = normalTextStyle,
                    onLineClicked = { lineKey ->
                        if (isSelectionModeActive) toggleSelectedLine(lineKey)
                    },
                    onLinePressed = pressLine,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            else -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Opened on the line playing, where following it would scroll - not scrolled to from the top.
                    val karaokeLyricsListState =
                        key(lyricsSessionKey) {
                            rememberLyricsLazyListState(
                                initialFirstVisibleItemIndex =
                                    Snapshot.withoutReadObservation { syncedLyrics.lineIndexAt(playbackSyncPosition()) },
                            )
                        }

                    CompositionLocalProvider(LocalLayoutDirection provides content.layoutDirection) {
                        key(lyricsSessionKey) {
                            KaraokeLyricsView(
                                listState = karaokeLyricsListState,
                                lyrics = syncedLyrics,
                                currentPosition = playbackSyncPosition,
                                onLineClicked = { line ->
                                    if (isSelectionModeActive) {
                                        toggleSelectedLine(line.selectionKey())
                                    } else if (lyricsClick && line.start > 0) {
                                        onSeek((line.start.toLong() - latestLyricsSyncOffset.value).coerceAtLeast(0L))
                                    }
                                },
                                onLinePressed = { line -> pressLine(line.selectionKey()) },
                                textColor = textColor,
                                normalLineTextStyle = normalTextStyle,
                                accompanimentLineTextStyle = accompanimentTextStyle,
                                translationTextStyle = translationTextStyle,
                                phoneticTextStyle = phoneticTextStyle,
                                breathingDotsDefaults = breathingDotsDefaults,
                                blendMode = lyricsBlendMode,
                                useBlurEffect = lyricsLineBlur,
                                showTranslation = content.showsTranslation,
                                showPhonetic = content.showsPhonetic,
                                anchor = LyricsLineAnchor,
                                keepAliveZone = 72.dp,
                                itemSpacing = LyricsItemSpacing,
                                scrollAnimationSpec = LyricsScrollAnimationSpec,
                                // Each line a moment behind the one before as they scroll - or all moving together.
                                scrollChain = remember(staggeredScroll) { if (staggeredScroll) LyricsScrollChain() else null },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (isSelectionModeActive && selectionLines.isNotEmpty()) {
        LyricsSelectionSheet(
            lines = selectionLines,
            selectedLineKeys = selectedLineKeySet,
            onToggleLine = toggleSelectedLine,
            onDismissRequest = dismissSelection,
            onShareSelected = shareSelectedLyrics,
        )
    }

    val shareData = shareDialogData
    if (showShareDialog && shareData != null) {
        LyricsShareDialog(
            canShareAsImage = shareData.lyricsText.lines().size <= MAX_IMAGE_LINES,
            onDismissRequest = { showShareDialog = false },
            onShareAsText = {
                shareLyricsAsText(context = context, payload = shareData)
                showShareDialog = false
            },
            onShareAsImage = {
                showShareImageDialog = true
                showShareDialog = false
            },
        )
    }

    if (showShareImageDialog && shareData != null) {
        LyricsShareImageDialog(
            track = track,
            payload = shareData,
            onDismissRequest = { showShareImageDialog = false },
        )
    }
}

@Immutable
private data class PlainLyrics(
    val items: List<PlainLyricLine>,
)

@Immutable
private data class PlainLyricLine(
    val itemId: String,
    val selectionId: String,
    val text: String,
)

@Immutable
private data class LyricSelectionLine(
    val itemId: String,
    val selectionId: String,
    val text: String,
)

@Composable
private fun PlainLyricsView(
    lines: PlainLyrics,
    listState: LazyListState,
    selectedLineKeys: Set<String>,
    textColor: Color,
    textStyle: TextStyle,
    onLineClicked: (String) -> Unit,
    onLinePressed: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentPadding =
        remember {
            PaddingValues(
                start = 4.dp,
                top = 16.dp,
                end = 4.dp,
                bottom = 96.dp,
            )
        }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(
            items = lines.items,
            key = { line -> line.itemId },
            contentType = { "plain_lyric_line" },
        ) { line ->
            PlainLyricLineItem(
                line = line,
                selected = line.selectionId in selectedLineKeys,
                textColor = textColor,
                textStyle = textStyle,
                onLineClicked = onLineClicked,
                onLinePressed = onLinePressed,
            )
        }
    }
}


@Composable
private fun PlainLyricLineItem(
    line: PlainLyricLine,
    selected: Boolean,
    textColor: Color,
    textStyle: TextStyle,
    onLineClicked: (String) -> Unit,
    onLinePressed: (String) -> Unit,
) {
    val contentColor =
        if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            textColor
        }

    Text(
        text = line.text,
        style = textStyle,
        color = contentColor,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .combinedClickable(
                    onClick = { onLineClicked(line.selectionId) },
                    onLongClick = { onLinePressed(line.selectionId) },
                ).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/**
 * The lines to share, picked: [lines] in a sheet titled by how many are, each tinted while picked as a list's rows
 * are - opened on the first picked. Cancel first, then Share.
 */
@Composable
private fun LyricsSelectionSheet(
    lines: List<LyricSelectionLine>,
    selectedLineKeys: Set<String>,
    onToggleLine: (String) -> Unit,
    onDismissRequest: () -> Unit,
    onShareSelected: () -> Unit,
) {
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = remember(lines) { lines.indexOfFirst { it.selectionId in selectedLineKeys }.coerceAtLeast(0) },
        )
    val selectedCount = selectedLineKeys.size
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val shareLabel = stringResource(DesignR.string.action_share)

    SonaColumnBottomSheet(
        title = pluralStringResource(R.plurals.player_lyrics_selected_lines, selectedCount, selectedCount),
        onDismissRequest = onDismissRequest,
    ) { sheet ->
        LazyColumn(state = listState, modifier = Modifier.weight(1f, fill = false)) {
            items(items = lines, key = { line -> line.itemId }) { line ->
                LyricsSelectionRow(
                    text = line.text,
                    selected = line.selectionId in selectedLineKeys,
                    onClick = { onToggleLine(line.selectionId) },
                )
            }
        }
        SonaActionButtonGroup(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 16.dp),
        ) {
            actionButton(label = cancelLabel, onClick = sheet::dismiss)
            actionButton(
                label = shareLabel,
                enabled = selectedCount > 0,
                onClick = {
                    onShareSelected()
                    sheet.dismiss()
                },
            )
        }
    }
}

/** A lyric line to pick, tinted while [selected] as a list's selected row is. */
@Composable
private fun LyricsSelectionRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val selectedTint = MaterialTheme.colorScheme.primary
    val selectedFraction by animateFloatAsState(targetValue = if (selected) 1f else 0f, label = "lyricsSelectionRow")
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier =
            Modifier
                .fillMaxWidth()
                .listRowBounds()
                .drawBehind { drawRect(selectedTint.copy(alpha = SELECTED_ROW_TINT_ALPHA * selectedFraction)) }
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
                .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding - ListRowInset, vertical = 12.dp),
    )
}

/** How the picked [payload] is shared - as text or as an image - then Share. Cancel first. */
@Composable
private fun LyricsShareDialog(
    canShareAsImage: Boolean,
    onDismissRequest: () -> Unit,
    onShareAsText: () -> Unit,
    onShareAsImage: () -> Unit,
) {
    var asImage by rememberSaveable { mutableStateOf(false) }
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val shareLabel = stringResource(DesignR.string.action_share)
    SonaDialog(
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.player_share_lyrics),
        icon = SonaIcons.Share,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismissRequest)
            actionButton(
                label = shareLabel,
                onClick = { if (asImage && canShareAsImage) onShareAsImage() else onShareAsText() },
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            SonaDialogOption(
                label = stringResource(R.string.player_share_as_text),
                selected = !asImage || !canShareAsImage,
                onClick = { asImage = false },
            )
            SonaDialogOption(
                label = stringResource(R.string.player_share_as_image),
                selected = asImage && canShareAsImage,
                onClick = { asImage = true },
                summary = if (canShareAsImage) null else pluralStringResource(R.plurals.player_share_as_image_limit, MAX_IMAGE_LINES, MAX_IMAGE_LINES),
                enabled = canShareAsImage,
            )
        }
    }
}

internal fun ISyncedLine.lineText(): String =
    when (this) {
        is KaraokeLine -> syllables.joinToString("") { it.content }
        is SyncedLine -> content
        else -> ""
    }

private fun ISyncedLine.selectionKey(text: String = lineText()): String = "$start:$end:${text.hashCode()}"

/** The line sung at [positionMs] - the last begun - or the first, before any is. */
internal fun SyncedLyrics.lineIndexAt(positionMs: Int): Int = lines.indexOfLast { it.start <= positionMs }.coerceAtLeast(0)

/**
 * What [KaraokeLyricsView] shows in turn, as its own timeline decides it: breathing dots before a first line long in
 * coming, each line from its start, and dots again wherever the song pauses long between one line's end and the next's
 * start. Every other view of the lyrics - the line beneath the title - walks the same steps, so all show the same thing.
 */
internal fun SyncedLyrics.steps(): List<LyricsStep> = buildList {
    var previousEnd = 0
    lines.forEachIndexed { index, line ->
        if (line.start - previousEnd > LYRICS_PAUSE_MIN_MS) {
            add(LyricsStep.Pause(start = previousEnd, end = line.start, isRightAligned = line.isRightAligned()))
        }
        add(LyricsStep.Line(index, line))
        previousEnd = maxOf(previousEnd, line.sungEnd())
    }
}

/** The step showing at [positionMs]: the last begun, or the first before any is. */
internal fun List<LyricsStep>.indexAt(positionMs: Int): Int = indexOfLast { it.start <= positionMs }.coerceAtLeast(0)

/** One thing the lyrics show in turn, from [start]. */
@Immutable
internal sealed interface LyricsStep {
    val start: Int

    data class Line(val index: Int, val line: ISyncedLine) : LyricsStep {
        override val start: Int get() = line.start
    }

    /**
     * No one singing, from [start] to [end]: the breathing dots, filling it - against the right edge where
     * [isRightAligned], as the line they lead into is drawn.
     */
    data class Pause(override val start: Int, val end: Int, val isRightAligned: Boolean) : LyricsStep
}

/**
 * Whether the karaoke view draws [this] line against the right edge - whatever the screen's own direction: right-to-left
 * text, unless the line is set to its end, which turns it over. Its breathing dots before it stand on the same side.
 */
private fun ISyncedLine.isRightAligned(): Boolean {
    val isRtl = readingDirectionOf(lineText()) == LayoutDirection.Rtl
    return if ((this as? KaraokeLine)?.alignment == KaraokeAlignment.End) !isRtl else isRtl
}

/** When a line is done with, its background vocals' too - as the karaoke view counts a pause from it. */
private fun ISyncedLine.sungEnd(): Int =
    (this as? KaraokeLine.MainKaraokeLine)?.accompanimentLines.orEmpty().maxOfOrNull { it.end }?.let { maxOf(end, it) } ?: end

/** A pause longer than this is shown with the breathing dots - the karaoke view's own measure, matched. */
private const val LYRICS_PAUSE_MIN_MS = 5_000

/** The line in the language the user had the lyrics translated into, where it says more than the line itself. */
private fun translationOf(entry: LyricsEntry): String? =
    entry.translatedText
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(entry.text.trim(), ignoreCase = true) }

private fun List<WordTimestamp>.toKaraokeSyllables(phonetics: List<String?>): List<KaraokeSyllable> =
    mapIndexed { index, word ->
        val start = word.startTime.toMilliseconds()
        val end = word.endTime.toMilliseconds()

        KaraokeSyllable(
            content = word.text,
            start = start,
            end = end.coerceAtLeast(start + MIN_KARAOKE_SYLLABLE_DURATION_MS),
            phonetic = phonetics.getOrNull(index),
        )
    }

private fun Double.toMilliseconds(): Int = (this * 1000.0).roundToInt().coerceAtLeast(0)

private fun buildSyncedLyrics(
    entries: List<LyricsEntry>,
    isWordSynced: Boolean,
    romanizationMap: Map<Int, List<String?>>,
): SyncedLyrics {
    if (entries.isEmpty()) return SyncedLyrics(emptyList())
    val lines = mutableListOf<ISyncedLine>()

    entries.forEachIndexed { index, entry ->
        if (entry.time < 0L) return@forEachIndexed
        if (entry.isInstrumental) return@forEachIndexed
        if (entry.text.isBlank() && entry.words.isNullOrEmpty()) return@forEachIndexed

        val words = entry.words
        if (isWordSynced && !words.isNullOrEmpty()) {
            val translation = translationOf(entry)
            val mainWords = words.filter { !it.isBackground }
            val bgWords = words.filter { it.isBackground }
            val alignment =
                when (entry.agent?.lowercase()) {
                    "v2" -> KaraokeAlignment.End
                    else -> KaraokeAlignment.Start
                }

            val wordsForMain = if (mainWords.isNotEmpty()) mainWords else words
            val wordPhonetics = romanizationMap[index] ?: emptyList()
            val mainSyllables = wordsForMain.toKaraokeSyllables(wordPhonetics)

            val lineStart = entry.time.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            val lineEnd =
                if (entry.durationMs > 0L) {
                    (entry.time + entry.durationMs).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                } else {
                    mainSyllables.maxOf(KaraokeSyllable::end)
                }
            if (lineEnd <= lineStart) return@forEachIndexed

            val accompanimentLines =
                if (mainWords.isNotEmpty() && bgWords.isNotEmpty()) {
                    val bgSyllables = bgWords.toKaraokeSyllables(emptyList())
                    val bgStart = bgSyllables.minOf(KaraokeSyllable::start)
                    val bgEnd = bgSyllables.maxOf(KaraokeSyllable::end)
                    if (bgEnd > bgStart) {
                        listOf(
                            KaraokeLine.AccompanimentKaraokeLine(
                                syllables = bgSyllables,
                                translation = null,
                                alignment = alignment,
                                start = bgStart,
                                end = bgEnd,
                                phonetic = null,
                            ),
                        )
                    } else {
                        null
                    }
                } else {
                    null
                }

            lines.add(
                KaraokeLine.MainKaraokeLine(
                    syllables = mainSyllables,
                    translation = translation,
                    alignment = alignment,
                    start = lineStart,
                    end = lineEnd,
                    phonetic = null,
                    accompanimentLines = accompanimentLines,
                ),
            )
        } else {
            val nextEntry = entries.getOrNull(index + 1)
            val lineEnd =
                if (entry.durationMs > 0L) {
                    (entry.time + entry.durationMs).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                } else if (nextEntry != null && nextEntry.time > entry.time) {
                    val gap = nextEntry.time - entry.time
                    if (gap > 3000L) {
                        minOf((nextEntry.time - 1L).toInt(), (entry.time + 4000L).toInt())
                            .coerceAtLeast(entry.time.toInt() + 1)
                    } else {
                        (nextEntry.time - 1L).coerceAtLeast(entry.time + 1L).toInt()
                    }
                } else {
                    (entry.time + 4000L).toInt()
                }
            lines.add(
                buildLineSyncedLrcLine(
                    entry = entry,
                    romanizedText = romanizationMap[index]?.firstOrNull(),
                    start = entry.time.toInt(),
                    end = lineEnd,
                ),
            )
        }
    }

    return SyncedLyrics(lines = lines.heldUntilNext())
}

/**
 * Each line held until the next begins, where the song does not pause long enough for the breathing dots between them:
 * the karaoke view moves on from a line as it ends, and would light the next one early, before a word of it is sung.
 * Its words keep their own times, so it is sung through as before and simply stays lit.
 */
private fun List<ISyncedLine>.heldUntilNext(): List<ISyncedLine> =
    mapIndexed { index, line ->
        val nextStart = getOrNull(index + 1)?.start ?: return@mapIndexed line
        if (line.end >= nextStart || nextStart - line.sungEnd() > LYRICS_PAUSE_MIN_MS) return@mapIndexed line
        when (line) {
            is KaraokeLine.MainKaraokeLine -> line.copy(end = nextStart)
            is SyncedLine -> line.copy(end = nextStart)
            else -> line
        }
    }

private fun buildLineSyncedLrcLine(
    entry: LyricsEntry,
    romanizedText: String?,
    start: Int,
    end: Int,
): ISyncedLine {
    val translation = translationOf(entry)
    val normalizedRomanizedText = romanizedText?.trim()?.takeIf { it.isNotEmpty() }

    if (normalizedRomanizedText == null) {
        return SyncedLine(
            content = entry.text,
            translation = translation,
            start = start,
            end = end,
        )
    }

    val syllables =
        buildWrappingKaraokeSyllables(
            content = entry.text,
            romanizedText = normalizedRomanizedText,
            start = start,
            end = end,
        )

    return KaraokeLine.MainKaraokeLine(
        syllables = syllables,
        translation = translation,
        alignment = KaraokeAlignment.Start,
        start = start,
        end = end,
    )
}

private fun buildWrappingKaraokeSyllables(
    content: String,
    romanizedText: String,
    start: Int,
    end: Int,
): List<KaraokeSyllable> {
    val contentUnits = content.toLyricsWrappingUnits().ifEmpty { listOf(content) }
    val phoneticWords = romanizedText.split(Regex("\\s+")).filter(String::isNotEmpty)
    val phoneticAnchorIndices =
        contentUnits.indices.filter { index ->
            contentUnits[index].any(Char::isLetterOrDigit)
        }
    val phoneticsByUnit = MutableList<String?>(contentUnits.size) { null }

    if (phoneticAnchorIndices.isNotEmpty()) {
        phoneticWords.forEachIndexed { wordIndex, word ->
            val anchorIndex = wordIndex * phoneticAnchorIndices.size / phoneticWords.size
            val unitIndex = phoneticAnchorIndices[anchorIndex]
            phoneticsByUnit[unitIndex] = listOfNotNull(phoneticsByUnit[unitIndex], word).joinToString(" ")
        }
    }

    val duration = (end - start).coerceAtLeast(contentUnits.size)
    return contentUnits.mapIndexed { index, unit ->
        val unitStart = start + (duration.toLong() * index / contentUnits.size).toInt()
        val unitEnd = start + (duration.toLong() * (index + 1) / contentUnits.size).toInt()
        KaraokeSyllable(
            content = unit,
            start = unitStart,
            end = unitEnd.coerceAtLeast(unitStart + MIN_KARAOKE_SYLLABLE_DURATION_MS),
            phonetic = phoneticsByUnit[index],
        )
    }
}

/** Splits a line into the units it may wrap between: whole words, and single CJK characters. */
internal fun String.toLyricsWrappingUnits(): List<String> {
    if (isEmpty()) return emptyList()

    val units = mutableListOf<String>()
    val currentWord = StringBuilder()
    val characterIterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    characterIterator.setText(this)

    fun flushCurrentWord() {
        if (currentWord.isNotEmpty()) {
            units += currentWord.toString()
            currentWord.clear()
        }
    }

    var start = characterIterator.first()
    var end = characterIterator.next()
    while (end != BreakIterator.DONE) {
        val grapheme = substring(start, end)
        val codePoint = grapheme.codePointAt(0)
        when {
            grapheme.all(Char::isWhitespace) -> {
                currentWord.append(grapheme)
                flushCurrentWord()
            }

            codePoint.isCjkCodePoint() -> {
                flushCurrentWord()
                units += grapheme
            }

            else -> {
                currentWord.append(grapheme)
            }
        }
        start = end
        end = characterIterator.next()
    }
    flushCurrentWord()

    return units
}

private fun Int.isCjkCodePoint(): Boolean =
    when (Character.UnicodeScript.of(this)) {
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HANGUL,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        -> true

        else -> false
    }

/** A lyric line's text at [textSize] sp - in the full lyrics and in the line beneath the title alike. */
@Composable
internal fun lyricsLineTextStyle(textSize: Float): TextStyle =
    MaterialTheme.typography.headlineMedium.copy(
        fontSize = textSize.sp,
        lineHeight = TextUnit.Unspecified,
        letterSpacing = 0.sp,
        fontWeight = FontWeight.Bold,
        textMotion = TextMotion.Animated,
    )

/**
 * Laid out, but neither drawn, touched nor read out until [isPlaced]: lyrics kept so while closed are ready, on the line
 * playing, the moment they open.
 */
internal fun Modifier.placedWhen(isPlaced: Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { if (isPlaced) placeable.place(0, 0) }
    }
