package com.lhacenmed.sona.feature.library.stats

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lhacenmed.sona.core.data.stats.StatsMedia
import com.lhacenmed.sona.core.designsystem.component.INFO_SEPARATOR
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.designsystem.component.SonaCoverImage
import com.lhacenmed.sona.core.designsystem.component.SonaGenreCover
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.component.ListRowInset
import com.lhacenmed.sona.core.designsystem.component.listRowBounds
import com.lhacenmed.sona.core.designsystem.component.pressable
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.designsystem.theme.roundedShape
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.feature.library.AlbumDetailScreen
import com.lhacenmed.sona.feature.library.ArtistDetailScreen
import com.lhacenmed.sona.feature.library.GenreDetailScreen
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.core.designsystem.R as DesignR

/** How many things Your top ranks before the rest are a list of their own. */
private const val TOP_COUNT = 5
private val CoverRadius = 12.dp

internal val TopCategory.titleRes: Int
    get() = when (this) {
        TopCategory.SONGS -> R.string.library_tracks_title
        TopCategory.VIDEOS -> R.string.library_videos_title
        TopCategory.ARTISTS -> R.string.library_artists_title
        TopCategory.ALBUMS -> R.string.library_albums_title
        TopCategory.GENRES -> R.string.library_genres_title
    }

private val TopCategory.seeAllRes: Int
    get() = when (this) {
        TopCategory.SONGS -> R.plurals.stats_see_all_songs
        TopCategory.VIDEOS -> R.plurals.stats_see_all_videos
        TopCategory.ARTISTS -> R.plurals.stats_see_all_artists
        TopCategory.ALBUMS -> R.plurals.stats_see_all_albums
        TopCategory.GENRES -> R.plurals.stats_see_all_genres
    }

/** [this] track's artist, where its file names one. */
internal val Track.knownArtist: String get() = artist.takeIf { it != UnknownNames.ARTIST }.orEmpty()

internal val TopItem.title: String
    get() = when (this) {
        is TopItem.OfTrack -> track.title
        is TopItem.OfArtist -> artist.name
        is TopItem.OfAlbum -> album.title
        is TopItem.OfGenre -> genre.name
    }

internal val TopItem.subtitle: String
    get() = when (this) {
        is TopItem.OfTrack -> track.knownArtist
        is TopItem.OfAlbum -> album.artistName.takeIf { it != UnknownNames.ARTIST }.orEmpty()
        is TopItem.OfArtist, is TopItem.OfGenre -> ""
    }

internal val TopItem.key: String
    get() = when (this) {
        is TopItem.OfTrack -> "track${track.id}"
        is TopItem.OfArtist -> "artist${artist.id}"
        is TopItem.OfAlbum -> "album${album.id}"
        is TopItem.OfGenre -> "genre${genre.id}"
    }

/** A tap on [item]: a track plays, among [items]; a collection opens. */
internal fun openTopItem(item: TopItem, items: List<TopItem>, navigator: AppNavigator, viewModel: ListeningStatsViewModel) {
    when (item) {
        is TopItem.OfTrack -> viewModel.play(item, items)
        is TopItem.OfArtist -> navigator.go(ArtistDetailScreen(item.artist.id))
        is TopItem.OfAlbum -> navigator.go(AlbumDetailScreen(item.album.id))
        is TopItem.OfGenre -> navigator.go(GenreDetailScreen(item.genre.id))
    }
}

@Composable
internal fun YourTop(content: StatsContent, viewModel: ListeningStatsViewModel) {
    val text = rememberStatsText()
    val navigator = LocalNavigator.current
    var picked by rememberSaveable { mutableStateOf(TopCategory.SONGS) }
    // A category with nothing in this period gives way to the first that has something.
    val category = picked.takeIf { it in content.top } ?: content.top.keys.first()
    val items = content.top.getValue(category)
    Column(modifier = Modifier.padding(top = SectionSpacing)) {
        SectionHeader(
            title = stringResource(DesignR.string.built_in_most_played),
            modifier = Modifier.padding(bottom = 12.dp),
            summary = stringResource(R.string.stats_your_top_summary),
        ) {
            FilledTonalButton(onClick = { viewModel.playAll(content, category) }, shapes = buttonPressShapes()) {
                IconAndLabel(SonaIcons.Play, stringResource(R.string.stats_play_all))
            }
        }
        Row(
            modifier = Modifier
                .outdented(SonaComponentStyle.ContentHorizontalPadding)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
        ) {
            content.top.keys.forEach { option ->
                FilterChip(
                    selected = option == category,
                    onClick = { picked = option },
                    label = { Text(stringResource(option.titleRes), style = statsStyle(13.sp, 18.sp, 600)) },
                    leadingIcon = if (option == category) {
                        { Icon(SonaIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    } else {
                        null
                    },
                    modifier = Modifier.animateContentSize().semantics { role = Role.RadioButton },
                )
            }
        }
        Fading(category to items, key = { it.first }) { (_, ranked) -> Ranking(ranked, text, navigator, viewModel) }
        Appearing(items.size.takeIf { it > TOP_COUNT }) { count ->
            TextButton(
                onClick = { navigator.go(StatsListScreen(content.choice, category)) },
                shapes = buttonPressShapes(),
                modifier = Modifier.padding(top = 4.dp).offset(x = (-12).dp),
            ) { Text(text.count(category.seeAllRes, count)) }
        }
    }
}

/** The first of [items]: its No. 1 giving way to the next, the rows under it moving to the place they have come to. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Ranking(items: List<TopItem>, text: StatsText, navigator: AppNavigator, viewModel: ListeningStatsViewModel) {
    LookaheadScope {
        Column(
            modifier = Modifier
                // Wide enough that growing never cuts a pressed row's shape.
                .outdented(SonaComponentStyle.ContentHorizontalPadding)
                .animateContentSize(tween(CHANGE_MILLIS, easing = StatsEasing))
                .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
        ) {
            Changing(items.first(), key = { it.key }) { item ->
                NumberOne(item, text, onClick = { openTopItem(item, items, navigator, viewModel) }, onPlay = { viewModel.play(item, items) })
            }
            items.take(TOP_COUNT).forEachIndexed { index, item ->
                if (index == 0) return@forEachIndexed
                key(item.key) {
                    RankRow(
                        rank = index + 1,
                        lastRank = minOf(items.size, TOP_COUNT),
                        item = item,
                        text = text,
                        onClick = { openTopItem(item, items, navigator, viewModel) },
                        modifier = Modifier
                            .animateBounds(this@LookaheadScope, boundsTransform = { _, _ -> tween(CHANGE_MILLIS, easing = StatsEasing) })
                            .fadesIn(),
                    )
                }
            }
        }
    }
}

/** How wide a digit of a rank stands, at the rank's own size. */
private val RankDigitWidth = 12.sp

/** A pressed row's shape here is any list's - see [listRowBounds] - with what it holds still on the keyline. */
@Composable
private fun Modifier.statsRow(onClick: () -> Unit): Modifier = this
    .outdented(SonaComponentStyle.ContentHorizontalPadding)
    .fillMaxWidth()
    .listRowBounds()
    .pressable(onClick = onClick, role = Role.Button)
    .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding - ListRowInset)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NumberOne(item: TopItem, text: StatsText, onClick: () -> Unit, onPlay: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .statsRow(onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val shape = MaterialShapes.Cookie12Sided.toShape()
        TopCover(item, 88.dp, radius = 0.dp, iconSize = 36.dp, modifier = if (item is TopItem.OfArtist) Modifier else Modifier.clip(shape))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.stats_number_one, text.number(1)).uppercase(),
                style = statsStyle(12.sp, 16.sp, 700),
                color = colors.primary,
            )
            Text(item.title, style = statsStyle(20.sp, 26.sp, 650), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotEmpty()) {
                Text(item.subtitle, style = statsStyle(14.sp, 20.sp), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Plays(item.plays, text, Modifier.padding(top = 4.dp))
        }
        SonaIconButton(
            onClick = onPlay,
            icon = SonaIcons.Play,
            contentDescription = stringResource(DesignR.string.action_play),
            modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
        )
    }
}

/** [item] at its [rank], which has the room [lastRank] takes, so the covers of a list stand in one line. */
@Composable
internal fun RankRow(rank: Int, lastRank: Int, item: TopItem, text: StatsText, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val rankWidth = with(LocalDensity.current) { (RankDigitWidth * text.number(lastRank).length).toDp() }
    Row(
        modifier = modifier.statsRow(onClick).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Changing(rank, Modifier.width(maxOf(24.dp, rankWidth)), contentAlignment = Alignment.Center) {
            Text(
                text.number(it),
                style = statsStyle(18.sp, 24.sp, 650),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TopCover(item, 48.dp, radius = CoverRadius, iconSize = 22.dp)
        TitleAndLine(item.title, item.subtitle, Modifier.weight(1f))
        // A long count takes two lines rather than the title's room.
        Plays(item.plays, text, Modifier.widthIn(max = 96.dp), textAlign = TextAlign.End)
    }
}

@Composable
private fun TitleAndLine(title: String, line: String, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(title, style = statsStyle(15.sp, 20.sp, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line.isNotEmpty()) {
            Text(line, style = statsStyle(13.sp, 18.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Plays(plays: Int, text: StatsText, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Start) {
    ChangingText(
        text.count(R.plurals.stats_plays, plays),
        style = statsStyle(13.sp, 18.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        modifier = modifier,
    )
}

@Composable
private fun TopCover(item: TopItem, size: Dp, radius: Dp, iconSize: Dp, modifier: Modifier = Modifier) {
    when (item) {
        is TopItem.OfTrack -> SingleCover(item.track.coverArtUri, if (item.track.isVideo) SonaIcons.Video else SonaIcons.Song, size, radius, iconSize, modifier)
        is TopItem.OfAlbum -> SingleCover(item.album.coverArtUri, SonaIcons.Album, size, radius, iconSize, modifier)
        is TopItem.OfArtist -> SonaArtistCover(item.artist.coverArtUris, seed = item.artist.id.hashCode(), size = size, modifier = modifier)
        is TopItem.OfGenre -> SonaGenreCover(item.genre.coverArtUris, seed = item.genre.id.hashCode(), size = size, cornerRadius = radius, modifier = modifier)
    }
}

@Composable
private fun SingleCover(coverArtUri: String?, icon: ImageVector, size: Dp, radius: Dp, iconSize: Dp, modifier: Modifier = Modifier) {
    if (coverArtUri != null) {
        SonaCoverImage(coverArtUri, contentDescription = null, cornerRadius = radius, modifier = modifier.size(size))
    } else {
        val colors = MaterialTheme.colorScheme
        Box(modifier = modifier.size(size).background(colors.surfaceContainerHighest, roundedShape(radius)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
internal fun NewAndBack(content: StatsContent, viewModel: ListeningStatsViewModel) {
    val text = rememberStatsText()
    val navigator = LocalNavigator.current
    Appearing(content.takeIf { it.newTracks.isNotEmpty() || it.cameBack != null }) { shown ->
        Column(modifier = Modifier.padding(top = SectionSpacing)) {
            SectionHeader(stringResource(R.string.stats_new_and_back), Modifier.padding(bottom = 12.dp))
            // One cover is a row's own; several, stacked, are wider, and the row under them leaves the same room.
            val coverWidth = if (shown.newTracks.size > 1) StackWidth else CoverSize
            Appearing(shown.newTracks.takeIf { it.isNotEmpty() }) { tracks ->
                val plural = if (shown.choice.media == StatsMedia.VIDEOS) R.plurals.stats_new_videos else R.plurals.stats_new_songs
                NewAndBackRow(
                    title = text.count(plural, tracks.size),
                    line = text.newIn(shown.choice.period, shown.today),
                    onClick = { navigator.go(StatsListScreen(shown.choice, category = null)) },
                    cover = { CoverStack(tracks.take(STACK_COUNT), coverWidth) },
                    end = { Icon(SonaIcons.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
            Appearing(shown.cameBack) { back ->
                val since = shown.stats.cameBack?.let { text.firstSince(it.lastDay, shown.today) }
                val play = { viewModel.play(listOf(back)) }
                NewAndBackRow(
                    title = back.title,
                    line = listOfNotNull(since, back.knownArtist.takeIf { it.isNotEmpty() }).joinToString(INFO_SEPARATOR),
                    onClick = play,
                    cover = { CoverStack(listOf(back), coverWidth) },
                    end = { SonaIconButton(onClick = play, icon = SonaIcons.Play, contentDescription = stringResource(DesignR.string.action_play)) },
                )
            }
        }
    }
}

private const val STACK_COUNT = 3
private val CoverSize = 48.dp
private val StackCoverSize = 40.dp
private val StackStep = 12.dp
private val StackWidth = StackCoverSize + StackStep * (STACK_COUNT - 1)

/** [tracks]' covers in [width]: one as any row's, several a little smaller and overlapping. */
@Composable
private fun CoverStack(tracks: List<Track>, width: Dp) {
    val ring = MaterialTheme.colorScheme.surface
    Box(modifier = Modifier.size(width, CoverSize), contentAlignment = if (tracks.size == 1) Alignment.Center else Alignment.CenterStart) {
        tracks.forEachIndexed { index, track ->
            SingleCover(
                track.coverArtUri,
                if (track.isVideo) SonaIcons.Video else SonaIcons.Song,
                size = if (tracks.size == 1) CoverSize else StackCoverSize,
                radius = CoverRadius,
                iconSize = if (tracks.size == 1) 22.dp else 18.dp,
                modifier = Modifier
                    .offset(x = StackStep * index)
                    .then(if (index > 0) Modifier.border(2.dp, ring, roundedShape(CoverRadius)) else Modifier),
            )
        }
    }
}

@Composable
private fun NewAndBackRow(title: String, line: String, onClick: () -> Unit, cover: @Composable () -> Unit, end: @Composable () -> Unit) {
    Row(
        modifier = Modifier.statsRow(onClick).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        cover()
        Changing(title to line, Modifier.weight(1f)) { (shownTitle, shownLine) -> TitleAndLine(shownTitle, shownLine, Modifier.fillMaxWidth()) }
        end()
    }
}
