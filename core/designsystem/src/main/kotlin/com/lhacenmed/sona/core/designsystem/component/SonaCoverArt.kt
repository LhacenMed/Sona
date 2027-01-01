package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import com.lhacenmed.sona.core.common.cover.DefaultCover
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.designsystem.component.cover.CoverComposition
import com.lhacenmed.sona.core.designsystem.component.cover.CoverCompositionFetcher
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.CoverStyle
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.CollageLayout
import coil3.size.Size as DecodeSize
import com.lhacenmed.sona.core.model.Track

/** What a cover with no image stands on, where the screen's own ground would not show - on a card of that very colour. */
val LocalCoverGround = compositionLocalOf<Color?> { null }

private val coverGround: Color
    @Composable get() = LocalCoverGround.current ?: MaterialTheme.colorScheme.surfaceContainer

/** The look every cover shares - Auxio's cover dimensions. */
object CoverArtDefaults {

    /** The size a track's cover takes in a list row: Auxio's `size_touchable_small`. */
    val ListSize = 48.dp

    /** The shape of a video's cover, wherever its own is not known. */
    const val VIDEO_ASPECT_RATIO = 16f / 9f

    /** The size a video's cover takes in a list row: 16:9, as tall as a collection's cover nearly is. */
    val VideoListSize = DpSize(96.dp, 54.dp)

    /** The size an album's, artist's, genre's, playlist's or folder's cover takes: Auxio's `size_touchable_medium`. */
    val CollectionListSize = 56.dp

    /** The size an options sheet's cover takes: Auxio's `Widget.Auxio.Image.MidFull`, larger than any list row's. */
    val OptionsHeaderSize = 72.dp

    /** The corners a list cover is cut with in round mode: the corners every component shares. */
    val ListCornerRadius = SonaComponentStyle.CornerRadius

    /** The size a detail screen's header cover takes: Auxio's `Widget.Auxio.Image.Huge`. */
    val DetailHeaderSize = 256.dp

    /** The corners a detail screen's header cover is cut with: Auxio's `Corner.ExtraLarge`. */
    val DetailHeaderCornerRadius = 28.dp

    /** The line along a video cover's foot that shows how far the video was watched. */
    internal val WatchedLineHeight = 3.dp

    /** How far a video cover's length badge sits in from its bottom end. */
    internal val DurationBadgeInset = 4.dp

    /** The icon a collection's cover shows while it has no image: Auxio's `size_icon_medium`. */
    internal val CollectionGlyphSize = 32.dp

    internal val SelectionBadgeSize = 20.dp

    /** How far the selection badge sits in from the cover's bottom end: Auxio's `spacing_tiny`. */
    internal val SelectionBadgeInset = 4.dp
}

/** The scale the selection badge shrinks to as it fades away, and grows from as it appears. */
private const val SELECTION_BADGE_HIDDEN_SCALE = 0.9f

/** How dark the current track's cover is dimmed beneath its playing indicator: ArchiveTune's `ActiveBoxAlpha`. */
private const val ACTIVE_COVER_SCRIM_ALPHA = 0.6f

/** How dark a video cover's length badge and the unwatched part of its line are, over whatever frame shows. */
private const val VIDEO_OVERLAY_SCRIM_ALPHA = 0.6f

/** The shape a cover with [cornerRadius] is cut to - square corners when round mode is off. */
fun CoverStyle.shape(cornerRadius: Dp): Shape = RoundedCornerShape(if (isRounded) cornerRadius else 0.dp)

/** The shape an artist's cover is cut to: Auxio's circular shape appearance - square when round mode is off. */
fun CoverStyle.circularShape(): Shape = if (isRounded) CircleShape else RoundedCornerShape(0.dp)

/**
 * A cover filling whatever it is laid over, for artwork that sits behind content rather than beside it.
 *
 * Like every other cover, it is the default cover - its ground, with its glyph - until an image has
 * loaded over it: while one is on its way, and wherever there is none to show (no cover, covers turned
 * off, or one that failed to load).
 */
@Composable
fun SonaCoverBackdrop(
    coverArtUri: String?,
    modifier: Modifier = Modifier,
) {
    CoverBackdrop(request = rememberCoverRequest(coverArtUri, LocalCoverStyle.current), modifier = modifier)
}

/**
 * A playlist's cover filling whatever it is laid over - [SonaCoverBackdrop] for a playlist: its covers
 * laid out exactly as its row lays them, [seed] keeping them the same, composed at the size it
 * fills so it is as sharp there as a row's is.
 */
@Composable
fun SonaPlaylistCoverBackdrop(
    coverArtUris: List<String>,
    seed: Int,
    modifier: Modifier = Modifier,
    layout: CollageLayout = CollageLayout.STACKED,
) {
    BoxWithConstraints(modifier = modifier) {
        CoverBackdrop(
            request = rememberCompositionRequest(coverArtUris, layout, seed, max(maxWidth, maxHeight)),
            modifier = Modifier.matchParentSize(),
        )
    }
}

@Composable
private fun CoverBackdrop(
    request: ImageRequest?,
    modifier: Modifier = Modifier,
) {
    val isImageLoaded = remember(request) { mutableStateOf(false) }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (request == null) {
            DefaultCoverGlyph(contentDescription = null)
        } else {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { isImageLoaded.value = true },
                modifier = Modifier.fillMaxSize().glyphUntil(isImageLoaded, SonaIcons.CoverPlaceholder),
            )
        }
    }
}

/**
 * One album cover, drawn the way the cover settings say. Every cover in the app is one of these.
 *
 * It sits on a `surfaceContainer` ground cut to the cover's shape. With force-square covers the image
 * is cropped to fill it; otherwise the whole image is fitted inside with its own corners rounded, the
 * way Auxio rounds the bitmap itself - so a wide cover is a rounded rectangle on the ground rather than
 * a strip cut off square by the shape's edge. Where there is no image to show - no cover, covers turned
 * off, or one that failed to load - an album icon half the cover's size stands in for it, as it does
 * while an image is still loading.
 */
@Composable
fun SonaCoverImage(
    coverArtUri: String?,
    contentDescription: String?,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    isVideo: Boolean = false,
) {
    // A video's is shown whole within the cover's place, whatever a song's are cut to.
    val style = LocalCoverStyle.current.let { if (isVideo) it.copy(isForcedSquare = false) else it }
    Box(
        modifier = modifier
            .clip(style.shape(cornerRadius))
            .then(if (isVideo) Modifier else Modifier.background(coverGround)),
        contentAlignment = Alignment.Center,
    ) {
        CoverPicture(
            request = rememberCoverRequest(coverArtUri, style),
            contentDescription = contentDescription,
            cornerRadius = cornerRadius,
            style = style,
        )
    }
}

/**
 * The cover a screen is about, as large as a detail screen's, in the picture's own shape: a video's thumbnail lies wide, or
 * stands where the video does, with nothing cut off it and no ground beside it. Until it has loaded it is a [isVideo]'s usual
 * shape, or a song's square - which a song's stays with force-square covers.
 */
@Composable
fun SonaHeaderCover(coverArtUri: String?, isVideo: Boolean, modifier: Modifier = Modifier) {
    val style = LocalCoverStyle.current
    // Kept as another picture is chosen, so the header goes from one shape to the next with none between.
    var pictureRatio by remember(isVideo) { mutableFloatStateOf(if (isVideo) CoverArtDefaults.VIDEO_ASPECT_RATIO else 1f) }
    Box(
        modifier = modifier
            .heightIn(max = CoverArtDefaults.DetailHeaderSize)
            .aspectRatio(if (style.isForcedSquare && !isVideo) 1f else pictureRatio)
            .clip(style.shape(CoverArtDefaults.DetailHeaderCornerRadius))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        CoverPicture(
            request = rememberCoverRequest(coverArtUri, style),
            contentDescription = null,
            cornerRadius = CoverArtDefaults.DetailHeaderCornerRadius,
            style = style,
            onAspectRatio = { ratio -> pictureRatio = ratio.coerceIn(1 / HEADER_MAX_ASPECT_RATIO, HEADER_MAX_ASPECT_RATIO) },
        )
    }
}

/** How long or tall a header's picture may be before it is cut: past any video's or cover's, short of a sliver. */
private const val HEADER_MAX_ASPECT_RATIO = 2.4f

/**
 * [track]'s cover as what it is: a song's square, a video's wide with its length - see [SonaVideoCover]. As tall as a list's,
 * or as [height] asks.
 */
@Composable
fun SonaTrackCover(
    track: Track,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    height: Dp? = null,
) {
    if (track.isVideo) {
        SonaVideoCover(
            coverArtUri = track.coverArtUri,
            durationMs = track.durationMs,
            watchedFraction = { 0f },
            modifier = modifier,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            isSelected = isSelected,
            size = height?.let { DpSize(it * CoverArtDefaults.VIDEO_ASPECT_RATIO, it) } ?: CoverArtDefaults.VideoListSize,
        )
    } else {
        SonaCoverArt(
            coverArtUri = track.coverArtUri,
            contentDescription = null,
            modifier = modifier,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            isSelected = isSelected,
            size = height ?: CoverArtDefaults.ListSize,
        )
    }
}

/**
 * A track's list cover: Auxio's `CoverView` as its `item_song` sizes it.
 *
 * While its track is the current one the cover is dimmed beneath the playing indicator, the way
 * ArchiveTune's thumbnail shows it: the cover is the only thing that changes, so the list keeps its
 * rhythm and a selected row still reads as selected underneath.
 */
@Composable
fun SonaCoverArt(
    coverArtUri: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: Dp = CoverArtDefaults.ListSize,
) {
    val style = LocalCoverStyle.current
    ListCoverFrame(
        size = DpSize(size, size),
        shape = style.shape(CoverArtDefaults.ListCornerRadius),
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        modifier = modifier,
    ) {
        CoverPicture(
            request = rememberCoverRequest(coverArtUri, style),
            contentDescription = contentDescription,
            cornerRadius = CoverArtDefaults.ListCornerRadius,
            style = style,
        )
    }
}

/**
 * A video's list cover: a frame of it at 16:9, its length on a badge in the bottom end corner and - once left
 * part-way - how far it was watched as a line along its foot. Otherwise a track's cover exactly: dimmed
 * beneath the playing indicator while current, badged while selected.
 *
 * [watchedFraction] is read only while drawing, so a position saved meanwhile redraws the line alone.
 */
@Composable
fun SonaVideoCover(
    coverArtUri: String?,
    durationMs: Long,
    watchedFraction: () -> Float,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: DpSize = CoverArtDefaults.VideoListSize,
) {
    val style = LocalCoverStyle.current
    ListCoverFrame(
        size = size,
        shape = style.shape(CoverArtDefaults.ListCornerRadius),
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        modifier = modifier,
    ) {
        CoverPicture(
            request = rememberCoverRequest(coverArtUri, style),
            contentDescription = null,
            cornerRadius = CoverArtDefaults.ListCornerRadius,
            style = style,
        )
        if (durationMs > 0L) VideoCoverBadge(SonaIcons.Play, formatDuration(durationMs), iconSize = 10.dp)
        val watchedColor = MaterialTheme.colorScheme.primary
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(CoverArtDefaults.WatchedLineHeight)
                .drawBehind {
                    val fraction = watchedFraction().coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        drawRect(Color.Black.copy(alpha = VIDEO_OVERLAY_SCRIM_ALPHA))
                        drawRect(watchedColor, size = Size(this.size.width * fraction, this.size.height))
                    }
                },
        )
    }
}

/**
 * The list cover of several videos standing as one: the first of them over the edges of those under it, [count] on the badge its
 * length would be on. As large as a video's own cover, so it lines up with theirs.
 */
@Composable
fun SonaVideoGroupCover(
    coverArtUri: String?,
    count: Int,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
) {
    val style = LocalCoverStyle.current
    val size = CoverArtDefaults.VideoListSize
    val edge = MaterialTheme.colorScheme.outline
    Column(modifier = modifier.size(size), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(GroupEdgeGap)) {
        GroupEdgeShares.forEach { share ->
            Box(Modifier.size(size.width * share, GroupEdgeHeight).background(edge.copy(alpha = share * share), style.shape(GroupEdgeHeight)))
        }
        val top = (GroupEdgeHeight + GroupEdgeGap) * GroupEdgeShares.size
        ListCoverFrame(
            size = DpSize(size.width, size.height - top),
            shape = style.shape(CoverArtDefaults.ListCornerRadius),
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            isSelected = isSelected,
        ) {
            CoverPicture(
                request = rememberCoverRequest(coverArtUri, style),
                contentDescription = null,
                cornerRadius = CoverArtDefaults.ListCornerRadius,
                style = style,
            )
            VideoCoverBadge(SonaIcons.Playlist, count.toString(), iconSize = 12.dp)
        }
    }
}

/** How wide the edge of each video under a group's first is, of its own width - the furthest first - how tall, and how far apart. */
private val GroupEdgeShares = listOf(0.7f, 0.85f)
private val GroupEdgeHeight = 2.dp
private val GroupEdgeGap = 2.dp

/** What a video's cover says in its bottom end corner: [text], after what it is of. */
@Composable
private fun BoxScope.VideoCoverBadge(icon: ImageVector, text: String, iconSize: Dp) {
    Row(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(CoverArtDefaults.DurationBadgeInset)
            .background(Color.Black.copy(alpha = VIDEO_OVERLAY_SCRIM_ALPHA), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(iconSize))
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

/**
 * An album's list cover: Auxio's `CoverView` bound to an album in its `item_parent`.
 *
 * An album is one cover, so it is drawn like a track's - only larger.
 */
@Composable
fun SonaAlbumCover(
    coverArtUri: String?,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: Dp = CoverArtDefaults.CollectionListSize,
    cornerRadius: Dp = CoverArtDefaults.ListCornerRadius,
) {
    CollectionCover(
        request = rememberCoverRequest(coverArtUri, LocalCoverStyle.current),
        glyph = SonaIcons.CoverPlaceholder,
        isCircular = false,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        size = size,
        cornerRadius = cornerRadius,
        modifier = modifier,
    )
}

/**
 * An artist's list cover: Auxio's `CoverView` bound to an artist - circular, and with four or more
 * covers among the artist's tracks, those covers scattered like a messy pile of records.
 *
 * [seed] keeps the pile the same every time the cover is drawn: the artist's identity.
 */
@Composable
fun SonaArtistCover(
    coverArtUris: List<String>,
    seed: Int,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: Dp = CoverArtDefaults.CollectionListSize,
) {
    CollectionCover(
        request = rememberCompositionRequest(coverArtUris, CollageLayout.SCATTERED, seed, size),
        glyph = SonaIcons.Artist,
        isCircular = true,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        size = size,
        modifier = modifier,
    )
}

/**
 * A genre's list cover: Auxio's `CoverView` bound to a genre - with four or more covers among the
 * genre's tracks, those covers framed side by side like a gallery wall.
 *
 * [seed] keeps the gallery the same every time the cover is drawn: the genre's identity.
 */
@Composable
fun SonaGenreCover(
    coverArtUris: List<String>,
    seed: Int,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: Dp = CoverArtDefaults.CollectionListSize,
    cornerRadius: Dp = CoverArtDefaults.ListCornerRadius,
) {
    CollectionCover(
        request = rememberCompositionRequest(coverArtUris, CollageLayout.FRAMED, seed, size),
        glyph = SonaIcons.Genre,
        isCircular = false,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        size = size,
        cornerRadius = cornerRadius,
        modifier = modifier,
    )
}

/**
 * A playlist's list cover: Auxio's `CoverView` bound to a playlist - with four or more covers among
 * [coverArtUris], those covers laid out as [layout].
 *
 * [seed] keeps the layout the same every time the cover is drawn: the playlist's identity.
 */
@Composable
fun SonaPlaylistCover(
    coverArtUris: List<String>,
    seed: Int,
    modifier: Modifier = Modifier,
    layout: CollageLayout = CollageLayout.STACKED,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: Dp = CoverArtDefaults.CollectionListSize,
    cornerRadius: Dp = CoverArtDefaults.ListCornerRadius,
) {
    CollectionCover(
        request = rememberCompositionRequest(coverArtUris, layout, seed, size),
        glyph = SonaIcons.Playlist,
        isCircular = false,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        size = size,
        cornerRadius = cornerRadius,
        modifier = modifier,
    )
}

/**
 * A selection's cover: Auxio's `CoverView` bound to a list of songs - the selected tracks' covers
 * stacked as a playlist's are, over the song glyph while there is none to show.
 *
 * [seed] keeps the pile the same every time the cover is drawn: the selection's identity.
 */
@Composable
fun SonaSelectionCover(
    coverArtUris: List<String>,
    seed: Int,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    CollectionCover(
        request = rememberCompositionRequest(coverArtUris, CollageLayout.STACKED, seed, size),
        glyph = SonaIcons.Song,
        isCircular = false,
        isCurrent = false,
        isPlaying = false,
        isSelected = false,
        size = size,
        modifier = modifier,
    )
}

/**
 * A folder's list cover: a few of its tracks' covers as one, as a playlist's are. Auxio has no folders of its own.
 *
 * [seed] - the folder's path - picks their layout, and keeps it the same every time the cover is drawn.
 */
@Composable
fun SonaFolderCover(
    coverArtUris: List<String>,
    seed: Int,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    size: Dp = CoverArtDefaults.CollectionListSize,
    cornerRadius: Dp = CoverArtDefaults.ListCornerRadius,
) {
    CollectionCover(
        request = rememberCompositionRequest(coverArtUris, CollageLayout.of(seed), seed, size),
        glyph = SonaIcons.Folder,
        isCircular = false,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        size = size,
        cornerRadius = cornerRadius,
        modifier = modifier,
    )
}

/** The list cover every album, artist, genre, playlist and folder shares: Auxio's `Widget.Auxio.Image.Medium`. */
@Composable
private fun CollectionCover(
    request: ImageRequest?,
    glyph: ImageVector,
    isCircular: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CoverArtDefaults.ListCornerRadius,
) {
    val style = LocalCoverStyle.current
    ListCoverFrame(
        size = DpSize(size, size),
        shape = if (isCircular) style.circularShape() else style.shape(cornerRadius),
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isSelected = isSelected,
        modifier = modifier,
    ) {
        CoverPicture(
            request = request,
            contentDescription = null,
            cornerRadius = cornerRadius,
            style = style,
            isCircular = isCircular,
            glyph = glyph,
            // The glyph keeps the same share of the cover whatever size the cover is drawn at.
            glyphSize = size * (CoverArtDefaults.CollectionGlyphSize / CoverArtDefaults.CollectionListSize),
        )
    }
}

/**
 * A list cover's frame: its ground cut to [shape], the playing indicator over whatever is playing, and a
 * check badge that springs onto its corner while its row is selected.
 *
 * Every list cover in the app is one of these, so a track, an album and a genre all say "this is the one
 * playing" in exactly the same way.
 */
@Composable
private fun ListCoverFrame(
    size: DpSize,
    shape: Shape,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    cover: @Composable BoxScope.() -> Unit,
) {
    val badgeAlpha = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "coverSelectionBadgeAlpha",
    )
    val badgeScale = animateFloatAsState(
        targetValue = if (isSelected) 1f else SELECTION_BADGE_HIDDEN_SCALE,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "coverSelectionBadgeScale",
    )

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(coverGround),
            contentAlignment = Alignment.Center,
        ) {
            cover()
            // ArchiveTune's thumbnail: white on a black scrim in the cover's own shape.
            SonaPlayingIndicatorBox(
                isActive = isCurrent,
                isPlaying = isPlaying,
                color = Color.White,
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = Color.Black.copy(alpha = ACTIVE_COVER_SCRIM_ALPHA), shape = shape),
            )
        }
        // Outside the clipped cover, so the badge keeps its round shape on a square-cornered cover.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(CoverArtDefaults.SelectionBadgeInset)
                .size(CoverArtDefaults.SelectionBadgeSize)
                .graphicsLayer {
                    alpha = badgeAlpha.value
                    scaleX = badgeScale.value
                    scaleY = badgeScale.value
                }
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Icon(
                imageVector = SonaIcons.SelectedBadge,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * The image of a cover, over its placeholder icon.
 *
 * The icon is drawn from the first frame and taken away only once the image has loaded, so a cover shows
 * the default cover while its image is on its way and keeps it wherever the image never comes - no
 * artwork, covers turned off, or a load that fails. A cover already in memory draws straight over it.
 * Drawing the icon only after a load had failed is what left covers blank in between: a track without
 * artwork still has an artwork address, and only the failed load says there is nothing there.
 *
 * A circular cover is always cropped to fill its circle, as Auxio square-crops every circular image.
 */
@Composable
private fun CoverPicture(
    request: ImageRequest?,
    contentDescription: String?,
    cornerRadius: Dp,
    style: CoverStyle,
    modifier: Modifier = Modifier,
    isCircular: Boolean = false,
    glyph: ImageVector = SonaIcons.CoverPlaceholder,
    glyphSize: Dp? = null,
    onAspectRatio: (Float) -> Unit = {},
) {
    if (request == null) {
        // Described only when it is all there is to show; otherwise the image carries the description.
        DefaultCoverGlyph(contentDescription = contentDescription, glyph = glyph, size = glyphSize, modifier = modifier)
    } else {
        val cropsToFill = style.isForcedSquare || isCircular
        val isImageLoaded = remember(request) { mutableStateOf(false) }
        val imageAspectRatio = remember(request) { mutableFloatStateOf(Float.NaN) }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = if (cropsToFill) ContentScale.Crop else ContentScale.Fit,
            onSuccess = { success ->
                val intrinsicSize = success.painter.intrinsicSize
                val aspectRatio = intrinsicSize.width / intrinsicSize.height
                imageAspectRatio.floatValue = aspectRatio
                if (aspectRatio.isFinite()) onAspectRatio(aspectRatio)
                isImageLoaded.value = true
            },
            modifier = modifier
                .fillMaxSize()
                .glyphUntil(isImageLoaded, glyph, glyphSize)
                .then(
                    if (cropsToFill) {
                        Modifier
                    } else {
                        Modifier.clipToFittedImage(
                            aspectRatio = imageAspectRatio::floatValue,
                            cornerRadius = if (style.isRounded) cornerRadius else 0.dp,
                        )
                    },
                ),
        )
    }
}

/**
 * [glyph] behind an image until it [isLoaded], as [DefaultCoverGlyph] draws it. Told only as it is drawn: a cover in memory already is
 * there from the first frame, with no glyph before it, and none is laid out to be taken away again.
 */
@Composable
private fun Modifier.glyphUntil(isLoaded: State<Boolean>, glyph: ImageVector, size: Dp? = null): Modifier {
    val painter = rememberVectorPainter(glyph)
    val tint = ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
    return drawBehind {
        if (isLoaded.value) return@drawBehind
        val side = size?.toPx() ?: (this.size.minDimension * DefaultCover.GLYPH_SIZE_FRACTION)
        translate((this.size.width - side) / 2, (this.size.height - side) / 2) { with(painter) { draw(Size(side, side), colorFilter = tint) } }
    }
}

/**
 * [glyph] in the theme's colour: [DefaultCover]'s glyph by default. It is [size] when given, and otherwise
 * spans [DefaultCover]'s share of the cover it stands in for.
 */
@Composable
private fun DefaultCoverGlyph(
    contentDescription: String?,
    modifier: Modifier = Modifier,
    glyph: ImageVector = SonaIcons.CoverPlaceholder,
    size: Dp? = null,
) {
    Icon(
        imageVector = glyph,
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.onSurface,
        // An icon keeps its aspect ratio inside its bounds, so on a wide backdrop the glyph spans the
        // same share of the shorter side as it does on a square cover.
        modifier = if (size == null) {
            modifier.fillMaxSize(DefaultCover.GLYPH_SIZE_FRACTION)
        } else {
            modifier.size(size)
        },
    )
}

/**
 * A request for [coverArtUri], decoded no larger than the cover mode allows - or null when there is no
 * image to load: no cover, or covers turned off.
 */
@Composable
private fun rememberCoverRequest(coverArtUri: String?, style: CoverStyle): ImageRequest? {
    val context = LocalPlatformContext.current
    return remember(coverArtUri, style.showsCovers, style.maxResolutionPx) {
        if (coverArtUri == null || !style.showsCovers) return@remember null
        ImageRequest.Builder(context)
            .data(coverArtUri)
            .apply { style.maxResolutionPx?.let { maxBitmapSize(DecodeSize(it, it)) } }
            .build()
    }
}

/**
 * A request for [coverArtUris] composed as [layout] at a collection's list cover size - or null when
 * there is no image to load: no covers, or covers turned off.
 *
 * Its corner is Auxio's `responsiveCornerRatio`: the squarish corner as a share of the cover's side, even
 * for an artist's circular cover - a row's at every size, so that it is one picture wherever it is drawn.
 */
@Composable
private fun rememberCompositionRequest(
    coverArtUris: List<String>,
    layout: CollageLayout,
    seed: Int,
    size: Dp = CoverArtDefaults.CollectionListSize,
): ImageRequest? {
    val style = LocalCoverStyle.current
    val context = LocalPlatformContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    return remember(coverArtUris, layout, seed, style.showsCovers, style.isRounded, sizePx) {
        if (coverArtUris.isEmpty() || !style.showsCovers) return@remember null
        val composition = CoverComposition(
            coverArtUris = coverArtUris,
            layout = layout,
            seed = seed,
            cornerRadiusRatio = if (style.isRounded) CoverArtDefaults.ListCornerRadius / CoverArtDefaults.CollectionListSize else 0f,
        )
        ImageRequest.Builder(context)
            .data(composition)
            .fetcherFactory(CoverCompositionFetcher.Factory)
            .memoryCacheKey("${composition.key}.$sizePx")
            .size(sizePx)
            .build()
    }
}

/**
 * Rounds the corners of an image fitted inside its bounds, where the image actually lies rather than at
 * the bounds' edge. Nothing is drawn before the image is known, so there is nothing to clip until then.
 */
private fun Modifier.clipToFittedImage(aspectRatio: () -> Float, cornerRadius: Dp) = drawWithCache {
    val aspectRatio = aspectRatio()
    val fittedSize = when {
        aspectRatio.isNaN() -> size
        aspectRatio > size.width / size.height -> Size(size.width, size.width / aspectRatio)
        else -> Size(size.height * aspectRatio, size.height)
    }
    val topLeft = Offset((size.width - fittedSize.width) / 2f, (size.height - fittedSize.height) / 2f)
    val clip = Path().apply {
        addRoundRect(RoundRect(Rect(topLeft, fittedSize), CornerRadius(cornerRadius.toPx())))
    }
    onDrawWithContent {
        clipPath(clip) { this@onDrawWithContent.drawContent() }
    }
}
