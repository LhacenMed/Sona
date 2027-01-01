package com.lhacenmed.sona.feature.library.cleanup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.format.formatFileSize
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.SonaTrackCover
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.fab.ExtendedFloatingActionButtonContent
import com.lhacenmed.sona.core.designsystem.component.fab.SonaExtendedFloatingActionButtons
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.operation.DeleteFromDeviceDialog

private val CopyCoverHeight = 48.dp

/** The copies found - the same file, while [isExact], or the same recording - each group with the one that stays and those that go. */
data class CopiesScreen(val isExact: Boolean) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel: CleanUpViewModel = hiltViewModel()
        val search by viewModel.search.collectAsStateWithLifecycle()
        val groups = search.groups.filter { it.isExact == isExact }
        val going = groups.flatMap { group -> viewModel.choiceOf(group).let { choice -> group.tracks.filter { it.id in choice.goingIds }.map { it to choice.keptId } } }
        val tracks = going.map { it.first }
        var isConfirming by rememberSaveable { mutableStateOf(false) }

        // The last of them gone, there is nothing left to do here.
        LaunchedEffect(groups.isEmpty(), search.isLooking) { if (groups.isEmpty() && !search.isLooking) navigator.close() }

        SonaExtendedFloatingActionButtons(
            listOf(
                ExtendedFloatingActionButtonContent(
                    label = pluralStringResource(R.plurals.clean_up_delete, tracks.size, tracks.size, formatFileSize(tracks.sumOf { it.sizeBytes })),
                    icon = SonaIcons.Delete,
                    onClick = { isConfirming = true },
                    isPrimary = true,
                    isVisible = tracks.isNotEmpty(),
                ),
            ),
        )
        val areAllGoing = tracks.size == groups.spare.size
        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = stringResource(if (isExact) R.string.clean_up_exact else R.string.clean_up_likely),
                onNavigateBack = navigator::back,
                actions = listOf(
                    TopBarAction(
                        label = stringResource(if (areAllGoing) DesignR.string.top_bar_deselect_all else DesignR.string.top_bar_select_all),
                        icon = if (areAllGoing) SonaIcons.Deselect else SonaIcons.SelectAll,
                    ) { viewModel.setAllGoing(groups, going = !areAllGoing) },
                ),
            )
            val listState = rememberLazyListState()
            FastScroller(listState, Modifier.fillMaxSize()) { overscrollEffect ->
                LazyColumn(
                    state = listState,
                    overscrollEffect = overscrollEffect,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
                    verticalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
                ) {
                    items(groups, key = { it.key }) { group ->
                        CopyGroupCard(
                            group = group,
                            choice = viewModel.choiceOf(group),
                            onOpen = { viewModel.comparedKey = group.key },
                            onToggle = { viewModel.choose(group, viewModel.choiceOf(group).toggled(it)) },
                            modifier = Modifier.animateItem().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
                        )
                    }
                }
            }
        }

        groups.firstOrNull { it.key == viewModel.comparedKey }?.let { group ->
            val playCounts by viewModel.playCounts.collectAsStateWithLifecycle()
            CompareCopiesSheet(
                group = group,
                keptId = viewModel.choiceOf(group).keptId,
                playCounts = playCounts,
                onKeep = { viewModel.choose(group, viewModel.choiceOf(group).keeping(it)) },
                onDifferent = {
                    viewModel.comparedKey = null
                    viewModel.setDifferent(group)
                },
                onDismiss = { viewModel.comparedKey = null },
            )
        }
        if (isConfirming) {
            DeleteFromDeviceDialog(tracks = tracks, onDismiss = { isConfirming = false }, keptByCopy = going.associate { (track, keptId) -> track.id to keptId })
        }
    }
}

/** One song or video and its copies: a press on any compares them, and a tick says which go. */
@Composable
internal fun CopyGroupCard(group: CopyGroup, choice: CopyChoice, onOpen: () -> Unit, onToggle: (trackId: Long) -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = group.tracks.first { it.id == choice.keptId }.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Badge(
                    text = if (group.isExact) stringResource(R.string.clean_up_same_file) else stringResource(R.string.clean_up_match, group.matchPercent),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            group.tracks.forEach { track -> CopyRow(track, isKept = track.id == choice.keptId, isGoing = track.id in choice.goingIds) { onToggle(track.id) } }
        }
    }
}

@Composable
private fun CopyRow(track: Track, isKept: Boolean, isGoing: Boolean, onToggle: () -> Unit) {
    Row(
        // All but the one kept answer a press themselves, anywhere on them: what goes is never a small target.
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isKept) Modifier else Modifier.clickable(onClick = onToggle))
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SonaTrackCover(track = track, height = CopyCoverHeight)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = track.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOfNotNull(track.qualityLabel(), formatFileSize(track.sizeBytes), track.folderPath.substringAfterLast('/')).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isKept) {
            Box(Modifier.padding(end = 8.dp)) { Badge(stringResource(R.string.clean_up_keep), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) }
        } else {
            Checkbox(checked = isGoing, onCheckedChange = { onToggle() })
        }
    }
}

@Composable
internal fun Badge(text: String, color: Color, contentColor: Color) {
    Surface(shape = CircleShape, color = color, contentColor = contentColor) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

/** How good [this] is, as its kind is told: a video by its lines, a song by its kilobits - null where neither is known. */
@Composable
internal fun Track.qualityLabel(): String? = when {
    isVideo && minOf(width, height) > 0 -> stringResource(R.string.clean_up_video_lines, minOf(width, height))
    durationMs > 0 && sizeBytes > 0 -> stringResource(R.string.properties_kbps, (sizeBytes * 8 / durationMs).toInt())
    else -> null
}
