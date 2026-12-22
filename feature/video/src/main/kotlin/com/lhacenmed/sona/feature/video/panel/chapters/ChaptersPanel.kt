package com.lhacenmed.sona.feature.video.panel.chapters

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.dragSelection
import com.lhacenmed.sona.core.designsystem.component.rememberDragSelection
import com.lhacenmed.sona.core.designsystem.component.rememberSelectionState
import com.lhacenmed.sona.core.designsystem.component.selectAllAction
import com.lhacenmed.sona.core.designsystem.component.selectableRow
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.player.formatPlaybackTime
import com.lhacenmed.sona.core.model.VideoChapter
import com.lhacenmed.sona.feature.video.PlayerText
import com.lhacenmed.sona.feature.video.R
import com.lhacenmed.sona.feature.video.VideoPlayerTokens
import com.lhacenmed.sona.feature.video.VideoPlayerType
import com.lhacenmed.sona.feature.video.controls.VideoAction
import com.lhacenmed.sona.feature.video.controls.VideoBarButton
import com.lhacenmed.sona.feature.video.panel.PanelActionRow
import com.lhacenmed.sona.feature.video.panel.PanelFactRow
import com.lhacenmed.sona.feature.video.panel.PanelHeader

/**
 * The video's chapters, each with where it starts, the one playing marked - tapping one goes to it, and closes the panel.
 * Where they [canEdit], one is added from here, changed by its pencil, and deleted once selected - held, or from the header -
 * each asked for by [onRequest], as a dialog over the panel: see [ChapterDialogs].
 */
@Composable
internal fun ColumnScope.ChaptersPanel(
    chapters: List<VideoChapter>,
    currentIndex: Int?,
    canEdit: Boolean,
    onSelect: (VideoChapter) -> Unit,
    onRequest: (ChapterRequest) -> Unit,
    onClose: () -> Unit,
) {
    val selection = rememberSelectionState()
    // Each by itself, as it is: one changed or deleted is no longer the one selected.
    LaunchedEffect(chapters) { selection.deselectAll(selection.selectedKeys - chapters.toSet()) }
    BackHandler(enabled = selection.isActive, onBack = selection::clear)
    val selectAll = selection.selectAllAction(chapters)
    val selectAllButton = @Composable { VideoBarButton(VideoAction(selectAll.icon, selectAll.label, selectAll.onClick)) }
    if (selection.isActive) {
        PanelHeader(
            title = stringResource(DesignR.string.top_bar_selected_count, selection.count),
            onClose = selection::clear,
            action = {
                selectAllButton()
                VideoBarButton(VideoAction(SonaIcons.Delete, stringResource(DesignR.string.action_delete), {
                    onRequest(ChapterRequest.Delete(chapters.filter(selection::isSelected).toSet()))
                }))
            },
        )
    } else {
        PanelHeader(stringResource(R.string.video_chapters), onClose, action = selectAllButton.takeIf { canEdit && chapters.isNotEmpty() })
    }
    when {
        !canEdit -> PanelFactRow(SonaIcons.Info, stringResource(R.string.video_chapters_fixed))
        !selection.isActive -> PanelActionRow(SonaIcons.Add, stringResource(R.string.video_chapter_add), onClick = { onRequest(ChapterRequest.Add) })
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = ((currentIndex ?: 0) - 1).coerceAtLeast(0))
    val dragSelection = rememberDragSelection(selection, listState, chapters)
    LazyColumn(state = listState, modifier = Modifier.weight(1f, fill = false).dragSelection(dragSelection)) {
        itemsIndexed(chapters, key = { _, chapter -> chapter.startMs }) { index, chapter ->
            val open = {
                onSelect(chapter)
                onClose()
            }
            ChapterRow(
                time = formatPlaybackTime(chapter.startMs),
                name = chapterName(chapters, index),
                isCurrent = index == currentIndex,
                isSelected = selection.isSelected(chapter),
                onEdit = { onRequest(ChapterRequest.Edit(chapter)) }.takeIf { canEdit && !selection.isActive },
                modifier = Modifier
                    .clip(RoundedCornerShape(VideoPlayerTokens.PanelRowCornerRadius))
                    .selectableRow(selection, chapter.takeIf { canEdit }, dragSelection, open),
            )
        }
    }
}

/** What [chapters]' [index]th is called: its name, or its place among them where it has none. */
@Composable
internal fun chapterName(chapters: List<VideoChapter>, index: Int): String =
    chapters[index].title.ifBlank { stringResource(R.string.video_chapter_unnamed, index + 1) }

/** One chapter: ticked while it plays, on a ground of its own while selected - [onEdit] changing it, where it can be. */
@Composable
private fun ChapterRow(time: String, name: String, isCurrent: Boolean, isSelected: Boolean, onEdit: (() -> Unit)?, modifier: Modifier) {
    val color = if (isCurrent) VideoPlayerTokens.ContentColor else VideoPlayerTokens.UnchosenContent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(VideoPlayerTokens.BarButtonSize)
            .background(if (isSelected) VideoPlayerTokens.SegmentChosen else Color.Transparent)
            .semantics { selected = isSelected || isCurrent }
            .padding(start = 10.dp),
    ) {
        if (isCurrent) {
            Icon(SonaIcons.Check, contentDescription = null, tint = VideoPlayerTokens.Accent, modifier = Modifier.size(18.dp))
        } else {
            Spacer(Modifier.size(18.dp))
        }
        PlayerText(time, VideoPlayerType.PanelRow, color = VideoPlayerTokens.SecondaryContent)
        PlayerText(name, VideoPlayerType.PanelRow, color = color, modifier = Modifier.weight(1f))
        onEdit?.let { VideoBarButton(VideoAction(SonaIcons.Edit, stringResource(R.string.video_chapter_edit), it, tint = VideoPlayerTokens.SecondaryContent)) }
    }
}
