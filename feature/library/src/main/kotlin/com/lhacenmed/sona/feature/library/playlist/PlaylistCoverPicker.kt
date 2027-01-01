package com.lhacenmed.sona.feature.library.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaCoverArt
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.feature.library.R

/** No track's id: a place whose cover was taken out. */
internal const val EMPTY_PLACE = 0L

private const val MIN_COLUMNS = 3
private val MinCoverSize = 112.dp
private val CoverGap = 8.dp

/**
 * These places once the cover of [trackId] is tapped: taken out, leaving its place open and every other where it is - or put in the
 * first place open, if there is one.
 */
internal fun LongArray.tapped(trackId: Long): LongArray {
    val place = indexOf(trackId).takeIf { it >= 0 } ?: indexOf(EMPTY_PLACE)
    if (place < 0) return this
    return copyOf().also { it[place] = if (this[place] == trackId) EMPTY_PLACE else trackId }
}

/**
 * Picking the covers a playlist's collage is made of, among [covers] - each by a track it is of - every place numbered: from the
 * [initial] ones, those it shows now, so changing one is two taps.
 */
@Composable
internal fun PlaylistCoverPicker(
    covers: Map<Long, String>,
    titleOf: (trackId: Long) -> String,
    initial: List<Long>,
    onPicked: (List<Long>) -> Unit,
    onBack: () -> Unit,
) {
    var places by rememberSaveable { mutableStateOf(initial.toLongArray()) }
    val left = places.count { it == EMPTY_PLACE }
    val listState = rememberLazyListState()
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize()) {
        SonaTopAppBar(
            title = stringResource(R.string.edit_playlist_covers_choose),
            onNavigateBack = onBack,
            actions = listOf(
                TopBarAction(label = stringResource(DesignR.string.top_bar_deselect_all), icon = SonaIcons.Deselect, enabled = left < places.size) {
                    places = LongArray(places.size) { EMPTY_PLACE }
                },
                TopBarAction(label = stringResource(DesignR.string.action_done), icon = SonaIcons.Check, enabled = left == 0) { onPicked(places.toList()) },
            ),
        )
        Text(
            text = if (left == 0) stringResource(R.string.edit_playlist_covers_full) else pluralStringResource(R.plurals.edit_playlist_covers_left, left, left),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding)
                .padding(bottom = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val width = maxWidth - SonaComponentStyle.ContentHorizontalPadding * 2
            val columns = ((width + CoverGap) / (MinCoverSize + CoverGap)).toInt().coerceAtLeast(MIN_COLUMNS)
            val size = (width - CoverGap * (columns - 1)) / columns
            FastScroller(listState = listState, modifier = Modifier.fillMaxSize()) { overscrollEffect ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = SonaComponentStyle.ContentHorizontalPadding,
                        end = SonaComponentStyle.ContentHorizontalPadding,
                        bottom = LocalBottomContentPadding.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(CoverGap),
                    overscrollEffect = overscrollEffect,
                ) {
                    items(items = covers.entries.chunked(columns), key = { row -> row.first().key }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(CoverGap)) {
                            row.forEach { (trackId, coverArtUri) ->
                                val place = places.indexOf(trackId)
                                PickedCover(coverArtUri, titleOf(trackId), size, place, isEnabled = place >= 0 || left > 0) { places = places.tapped(trackId) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A cover to pick: ringed and numbered by its [place] once picked. */
@Composable
private fun PickedCover(coverArtUri: String, title: String, size: Dp, place: Int, isEnabled: Boolean, onToggle: () -> Unit) {
    val isPicked = place >= 0
    val shape = RoundedCornerShape(CoverArtDefaults.ListCornerRadius)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .toggleable(value = isPicked, enabled = isEnabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .then(if (isPicked) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
    ) {
        // Under its ring.
        SonaCoverArt(coverArtUri = coverArtUri, contentDescription = title, size = size, modifier = Modifier.padding(if (isPicked) 2.dp else 0.dp))
        if (isPicked) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = (place + 1).toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
