package com.lhacenmed.sona.core.designsystem.component

import com.lhacenmed.sona.core.designsystem.theme.roundedShape
import com.lhacenmed.sona.core.designsystem.theme.roundedRadius
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lhacenmed.sona.core.common.format.formatFileSize
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.swipe.LocalSwipeActions
import com.lhacenmed.sona.core.designsystem.component.swipe.SwipeActionsBox
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons

/**
 * What parts the facts on one line - a track's artist and album, a count and a duration: a dot, which no
 * name is mistaken for, where a dash could be part of the name itself.
 */
const val INFO_SEPARATOR = " · "

/** How much of the selection colour washes over a selected row. */
const val SELECTED_ROW_TINT_ALPHA = 0.12f

/** How much lighter a row being moved is than the rows it passes over. */
private const val LIFTED_ROW_TINT_ALPHA = 0.08f

/** A row takes the selection colour faster than it lets it go, so selecting reads as the deliberate act. */
private const val SELECTED_ROW_FADE_IN_MILLIS = 200
private const val SELECTED_ROW_FADE_OUT_MILLIS = 100

/**
 * How far every row stands in from the list's sides, and how round its corners are: the shape the playing row's container,
 * a selected row's tint and a press's ripple all fill, so each row reads as one piece wherever it is listed.
 */
val ListRowInset = 8.dp
val ListRowCornerRadius = 16.dp

/** The shape every row is cut to, square while round mode is off. */
val ListRowShape: Shape
    @Composable get() = roundedShape(ListRowCornerRadius)

/** The space between one row's shape and the next, half of it above each row and half below. */
val ListRowGap = 4.dp

/** Brings what is drawn to a row's own inset, rounded shape - its tint, and whatever is laid over it, as a download's progress. */
@Composable
fun Modifier.listRowBounds(): Modifier = padding(horizontal = ListRowInset, vertical = ListRowGap / 2).clip(ListRowShape)

/**
 * Cuts what is drawn of a row laid out from side to side - a press's ripple - to the same shape as [listRowBounds], what it
 * holds staying where it is: for a setting, an option, a match, one of several things to press that is no [SonaListRow].
 * Not for what parts or frames them - a heading, a bar, a banner - whose press runs from side to side.
 */
@Composable
fun Modifier.listRowClip(): Modifier = clip(InsetRowShape(roundedRadius(ListRowCornerRadius)))

private data class InsetRowShape(val cornerRadius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val side = ListRowInset.toPx()
        val gap = ListRowGap.toPx() / 2
        val inset = Rect(side, gap, size.width - side, size.height - gap)
        Outline.Rounded(RoundRect(inset, CornerRadius(cornerRadius.toPx())))
    }
}

/** Marks a row, over its shape: the playing one on a container of its own, the selected ones tinted, the one being moved raised. */
@Composable
fun Modifier.listRowMarks(isCurrent: Boolean, isSelected: Boolean): Modifier {
    // The fade is animated rather than the colour, and read only when drawing: an animated colour would
    // trail behind every theme transition, and reading it here would recompose the row every frame.
    val selectedFraction = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isSelected) SELECTED_ROW_FADE_IN_MILLIS else SELECTED_ROW_FADE_OUT_MILLIS,
        ),
        label = "listRowSelection",
    )
    val selectedTint = MaterialTheme.colorScheme.primary
    val liftedTint = LocalContentColor.current
    val isLifted = LocalIsRowLifted.current
    return then(if (isCurrent) Modifier.background(MaterialTheme.colorScheme.surfaceContainer) else Modifier)
        .drawBehind {
            drawRect(selectedTint.copy(alpha = SELECTED_ROW_TINT_ALPHA * selectedFraction.value))
            if (isLifted) drawRect(liftedTint.copy(alpha = LIFTED_ROW_TINT_ALPHA))
        }
}

/** A row's title and its line beneath: a little smaller than a list's usual, so a row stays 64dp tall. */
private val RowTitleSize = 15.sp
private val RowTitleLineHeight = 20.sp
private val RowSubtitleSize = 13.sp
private val RowSubtitleLineHeight = 18.sp

/**
 * The slot a row's trailing glyph - a drag handle, a pin - is centred in: Auxio's `size_touchable_small`,
 * the touch target the options button's glyph sits in too, so every trailing glyph lines up with it.
 */
private val TrailingSlotSize = 48.dp

/**
 * The drag handle a reorderable list hands its rows, or null in a list whose rows do not move.
 *
 * A row is drawn the same wherever it is listed, so it is told through the composition rather than
 * through a parameter every list without a handle would have to pass.
 */
val LocalDragHandle = compositionLocalOf<Modifier?> { null }

/** Whether the row drawn here is the one being moved - told through the composition, as [LocalDragHandle] is. */
val LocalIsRowLifted = compositionLocalOf { false }

/**
 * A row that joins whatever selection is running: once one is, tapping it selects rather than opens.
 *
 * In a list with a [DragSelection], a long press selects the row and starts a drag across its
 * neighbours, and the row tells the list where it is laid out; elsewhere a long press toggles it.
 */
fun Modifier.selectableRow(
    selection: SelectionState,
    selectionKey: Any?,
    dragSelection: DragSelection?,
    onClick: () -> Unit,
): Modifier = pressable(
    onClick = {
        dragSelection?.onRowTap()
        when {
            !selection.isActive -> onClick()
            selectionKey != null -> selection.toggle(selectionKey)
        }
    },
    onLongClick = {
        when {
            selectionKey == null -> Unit
            dragSelection != null -> dragSelection.onRowLongPress(selectionKey)
            else -> selection.toggle(selectionKey)
        }
    },
).then(
    if (dragSelection != null && selectionKey != null) Modifier.dragSelectableRow(dragSelection, selectionKey) else Modifier,
)

/**
 * The one row every list in the app is built from - the library's tracks, albums, artists, genres,
 * folders and playlists, and the player's queue - so the same thing looks and behaves the same
 * wherever it is listed.
 *
 * [cover] draws whatever stands for the row, told whether it is selected. [onOpenOptions] is null for
 * a row with no options of its own, which then draws no options button - drawn as [optionsIcon], named
 * [optionsLabel], for a row whose button opens something other than a menu; [selection] is null for a list
 * that cannot be selected from, whose rows are plainly clickable. [isPinned] marks a row held at the top
 * of its list, with a pin where an options button would be.
 *
 * [containerColor] is what the row is painted on - the surface of whatever is listing it, so a row in
 * a sheet sits on the sheet's own colour rather than cutting a hole in it. [contentColor] is what reads
 * against it, taken from whatever is listing the row unless it is given one.
 *
 * [subtitleColor] marks a row whose subtitle is a warning - a download that failed - and [supporting] is
 * what stands under the subtitle, for a row with more to show as it goes: a download's progress. [trailing] is
 * a row's one action of its own at its end, before its options button - a download's pause, play or fix.
 */
@Composable
fun SonaListRow(
    title: String,
    subtitle: String,
    selection: SelectionState?,
    selectionKey: Any?,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPinned: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = LocalContentColor.current,
    optionsIcon: ImageVector = SonaIcons.MoreVert,
    optionsLabel: String = stringResource(R.string.list_row_more_options),
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    cover: @Composable (isSelected: Boolean) -> Unit,
) {
    val isSelected = selectionKey != null && selection?.isSelected(selectionKey) == true
    val dragHandle = LocalDragHandle.current
    val dragSelection = LocalDragSelection.current
    // A row being selected is not swiped: a sideways swipe over a selection would act on one row of it.
    val swipeActions = LocalSwipeActions.current?.takeUnless { selection?.isActive == true }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        SwipeActionsBox(actions = swipeActions, modifier = modifier) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Every row is inset from the list's sides in a shape of its own, its content still on the keyline. It is
                    // painted within it alone: a row moved or swiped shows no edge past its own.
                    .listRowBounds()
                    .background(containerColor)
                    .listRowMarks(isCurrent, isSelected)
                    .then(
                        if (selection == null) {
                            Modifier.pressable(onClick = onClick, onLongClick = onLongClick)
                        } else {
                            Modifier.selectableRow(selection, selectionKey, dragSelection, onClick)
                        },
                    )
                    .padding(
                        start = SonaComponentStyle.ContentHorizontalPadding - ListRowInset,
                        top = 8.dp,
                        // The overflow glyph, not its 48dp touch target, ends on the keyline: the target
                        // holds the glyph 12dp in from its edge.
                        end = (SonaComponentStyle.ContentHorizontalPadding - 12.dp - ListRowInset).coerceAtLeast(0.dp),
                        bottom = 8.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cover(isSelected)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = 12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = RowTitleSize, lineHeight = RowTitleLineHeight),
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = RowSubtitleSize, lineHeight = RowSubtitleLineHeight),
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    supporting?.invoke()
                }
                if (dragHandle != null) {
                    Box(
                        modifier = Modifier
                            .size(TrailingSlotSize)
                            .then(dragHandle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = SonaIcons.DragHandle,
                            contentDescription = stringResource(R.string.list_row_reorder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (isPinned) {
                    Box(modifier = Modifier.size(TrailingSlotSize), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = SonaIcons.PushPin,
                            contentDescription = stringResource(R.string.list_row_pinned),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                trailing?.invoke()
                if (onOpenOptions != null) {
                    SonaIconButton(
                        onClick = onOpenOptions,
                        icon = optionsIcon,
                        contentDescription = optionsLabel,
                    )
                }
            }
        }
    }
}

/**
 * A track row: cover art, title over "artist - album" - the library's lists and the player's queue
 * alike. A video's is drawn as a video wherever it is listed: its cover wide, with its length, over its [videoFacts].
 *
 * [isCurrent] and [isPlaying] are lambdas, not values, on purpose. Passed as `Boolean`s, every row in
 * the list recomposes whenever the playing track changes, because each row's parameters changed.
 * Read inside the row's own composition, only the row that was marked and the row that now is do any
 * work.
 */
@Composable
fun SonaTrackRow(
    track: Track,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    selection: SelectionState?,
    selectionKey: Any?,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    // Null for the usual "artist • album", or a video's facts; a list whose rows share one of the two names the other.
    subtitle: String? = null,
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = LocalContentColor.current,
    optionsIcon: ImageVector = SonaIcons.MoreVert,
    optionsLabel: String = stringResource(R.string.list_row_more_options),
) {
    val current = isCurrent()
    SonaListRow(
        title = track.title,
        subtitle = subtitle ?: if (track.isVideo) track.videoFacts() else "${track.artist}$INFO_SEPARATOR${track.album}",
        selection = selection,
        selectionKey = selectionKey,
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
        onLongClick = onLongClick,
        containerColor = containerColor,
        contentColor = contentColor,
        optionsIcon = optionsIcon,
        optionsLabel = optionsLabel,
    ) { isSelected ->
        SonaTrackCover(track, isCurrent = current, isPlaying = isPlaying(), isSelected = isSelected)
    }
}

/** How faded a watched video's row is drawn: still read, as one done with. */
private const val WATCHED_ROW_ALPHA = 0.5f

/** Draws a video's row faded, and says it is watched, where it [isWatched] - none for the one playing. */
@Composable
fun Modifier.watchedRow(isWatched: Boolean): Modifier {
    val label = stringResource(R.string.list_row_watched)
    return graphicsLayer { alpha = if (isWatched) WATCHED_ROW_ALPHA else 1f }.semantics { if (isWatched) stateDescription = label }
}

/**
 * A video row: its 16:9 cover - its length, and how far it was watched - title over its frame and file size,
 * "1080p • 111.6 MB". Laid out as every row is, so a video reads as one of the library's own wherever it
 * is listed. One [isWatched] is drawn faded, unless it is the one playing.
 *
 * [resumePositionMs] is where it was left, 0 for none: a lambda, as [isCurrent] is, read only as the cover's
 * line is drawn - see [SonaTrackRow].
 */
@Composable
fun SonaVideoRow(
    video: Track,
    resumePositionMs: () -> Long,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    selection: SelectionState?,
    selectionKey: Any?,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    optionsIcon: ImageVector = SonaIcons.MoreVert,
    optionsLabel: String = stringResource(R.string.list_row_more_options),
    isWatched: () -> Boolean = { false },
) {
    val current = isCurrent()
    SonaListRow(
        title = video.title,
        subtitle = video.videoFacts(),
        selection = selection,
        selectionKey = selectionKey,
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier.watchedRow(isWatched() && !current),
        isCurrent = current,
        containerColor = containerColor,
        optionsIcon = optionsIcon,
        optionsLabel = optionsLabel,
    ) { isSelected ->
        SonaVideoCover(
            coverArtUri = video.coverArtUri,
            durationMs = video.durationMs,
            watchedFraction = { if (video.durationMs > 0L) resumePositionMs().toFloat() / video.durationMs else 0f },
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
        )
    }
}

/**
 * "1080p • 111.6 MB" - its frame by its shorter side, as a video's quality is named, and its size; what is known of them.
 * A video's line of detail, wherever it is shown.
 */
fun Track.videoFacts(): String = listOfNotNull(
    minOf(width, height).takeIf { it > 0 }?.let { "${it}p" },
    sizeBytes.takeIf { it > 0L }?.let(::formatFileSize),
).joinToString(INFO_SEPARATOR)
