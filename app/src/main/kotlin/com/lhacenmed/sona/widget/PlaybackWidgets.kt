package com.lhacenmed.sona.widget

import com.lhacenmed.sona.core.common.R as CommonR
import android.appwidget.AppWidgetManager
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.PowerManager
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import com.lhacenmed.sona.core.common.entry.AppEntry
import com.lhacenmed.sona.R
import com.lhacenmed.sona.core.common.cover.drawDefaultCover
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.datastore.CoverMode
import com.lhacenmed.sona.core.datastore.ImageSettings
import com.lhacenmed.sona.core.datastore.ThemeSettings
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.theme.AppTheme
import com.lhacenmed.sona.core.designsystem.theme.ThemeColors
import com.lhacenmed.sona.core.designsystem.theme.ThemeConfig
import com.lhacenmed.sona.core.designsystem.theme.colorScheme
import com.lhacenmed.sona.core.designsystem.theme.extractCoverColors
import com.lhacenmed.sona.core.designsystem.theme.isDark
import com.lhacenmed.sona.core.model.RepeatMode
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.WidgetColorSource
import com.lhacenmed.sona.core.model.byline
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.playback.PlaybackSpace
import com.lhacenmed.sona.feature.playback.PlaybackUiState
import com.lhacenmed.sona.feature.playback.labelRes
import com.lhacenmed.sona.feature.player.R as PlayerR
import com.lhacenmed.sona.feature.player.controls.INACTIVE_TOGGLE_ALPHA
import com.lhacenmed.sona.feature.playback.transportIconRes
import com.lhacenmed.sona.feature.player.lyrics.LyricsLines
import com.lhacenmed.sona.feature.player.lyrics.PlayingLyrics
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.lhacenmed.sona.feature.playback.R as PlaybackR

/** The side a cover is loaded at: as sharp as the widget ever shows it, and well within what a widget may hold. */
private const val COVER_SIZE_PX = 512

/** The timeline's level once played to its end - see `widget_progress`. */
private const val MAX_TIMELINE_LEVEL = 10_000


/**
 * The home screen's widgets, kept in step with playback - Auxio's `WidgetComponent` with its `WidgetProvider`'s
 * layouts: "Now Playing", the playing track's cover, title and artist, its timeline and the player's controls, and
 * the one-row "Mini player", and the "Lyrics", the line being sung and the next - see [WidgetKind] - all in the app's own colours, unless given their own: see [WidgetColorSource].
 *
 * Drawn from what the app itself shows: the playback state every screen reads, the library's tracks and
 * favorites, whether covers are shown, and the app's theme - its mode and colours, the playing cover's while the
 * theme takes them, as [AppTheme] works them out for the app. The Private Folder's media is named as the
 * notification names it, and shows no cover.
 *
 * Two kinds of draw, because a widget is a picture sent to the launcher rather than a view: the whole widget,
 * cover included, whenever anything on it but the timeline changes; and the timeline alone each second it
 * moves by, while the screen is on - a few numbers rather than a cover each time.
 *
 * Tapping it opens the app as the media notification does - see [PlaybackUiState.opensNowPlaying].
 */
@Singleton
class PlaybackWidgets @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val playbackController: PlaybackController,
    private val repository: LibraryRepository,
    private val imageSettings: ImageSettings,
    private val appTheme: AppTheme,
    private val themeSettings: ThemeSettings,
    private val playingLyrics: PlayingLyrics,
) {
    private val widgetManager = AppWidgetManager.getInstance(context)
    private val components = WidgetKind.entries.associateWith { ComponentName(context, it.provider) }
    private val powerManager = context.getSystemService(PowerManager::class.java)

    private val isStarted = AtomicBoolean(false)
    private val configuration = MutableStateFlow(Configuration(context.resources.configuration))

    /** Counts the launcher's asks for the widgets to be drawn again - one just placed among them. */
    private val redraws = MutableStateFlow(0)

    /** The last cover drawn, kept so a press of play does not load it again. */
    private var artwork: Artwork? = null

    /** Where the playing song's lyrics are, as last read - null with no song, or none of it to show. */
    private var lyricsLines: LyricsLines? = null

    /** Whether any of the widgets is on the home screen at all. */
    val isPlaced: Boolean
        get() = components.values.any { widgetManager.getAppWidgetIds(it).isNotEmpty() }

    /** Follows playback from now on, drawing every widget placed; asked again, draws them all once more. */
    fun start() {
        if (!isStarted.compareAndSet(false, true)) {
            redraws.update { it + 1 }
            return
        }
        context.registerComponentCallbacks(
            object : ComponentCallbacks {
                override fun onConfigurationChanged(newConfig: Configuration) {
                    configuration.value = Configuration(newConfig)
                }

                // Required by the interface, though Android now sends memory pressure as onTrimMemory - and a widget has
                // nothing to free for either.
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onLowMemory() = Unit
            },
        )
        scope.launch { widgetContent().collectLatest(::drawWidget) }
        scope.launch { timeline().collect(::drawTimeline) }
        scope.launch {
            lyrics().collect { (lines, isScreenOn) ->
                lyricsLines = lines
                if (isScreenOn) drawLyrics()
            }
        }
    }

    /**
     * Does what a press of the widget's [action] asks, once the queue is known - so a press that started the
     * app is not lost to the moment before the player is reached.
     */
    fun perform(action: WidgetAction) {
        scope.launch(Dispatchers.Main) {
            val playback = playbackController.playbackState.first { it.isReady }
            when (action) {
                WidgetAction.PLAY_PAUSE -> playbackController.togglePlayPause()
                WidgetAction.PREVIOUS -> playbackController.skipToPrevious()
                WidgetAction.NEXT -> playbackController.skipToNext()
                WidgetAction.SHUFFLE -> playbackController.setShuffleEnabled(!playback.shuffleEnabled)
                WidgetAction.REPEAT -> playbackController.cycleRepeatMode()
                WidgetAction.FAVORITE -> playback.libraryTrackId?.let { trackId ->
                    repository.setFavorite(trackId, trackId !in repository.favoriteTrackIds.value)
                }
            }
        }
    }

    // Nothing is drawn until the queue and the library are both known - see [timelineOf] too: until then the launcher
    // goes on showing what was drawn last, the track left playing, rather than nothing playing as the process starts.
    private fun widgetContent(): Flow<WidgetContent> = combine(
        playbackController.playbackState,
        repository.loadedTracksById,
        repository.favoriteTrackIds,
        imageSettings.coverMode.flow,
        combine(widgetTheme(), redraws, ::Pair),
    ) { playback, tracksById, favoriteTrackIds, coverMode, (theme, redraw) ->
        if (!playback.isReady || tracksById == null) return@combine null
        val trackId = playback.libraryTrackId
        WidgetContent(
            track = trackId?.let(tracksById::get),
            isPrivate = playback.space == PlaybackSpace.Private,
            opensNowPlaying = playback.opensNowPlaying,
            isPlaying = playback.isPlaying,
            isShuffled = playback.shuffleEnabled,
            repeatMode = playback.repeatMode,
            isFavorite = trackId != null && trackId in favoriteTrackIds,
            showsCover = coverMode != CoverMode.OFF,
            theme = theme,
            redraw = redraw,
        )
    }.filterNotNull().distinctUntilChanged()

    /**
     * The app's theme as the widgets draw it, worked out again as the system's dark mode or wallpaper colours
     * change - nothing until [AppTheme] has worked it out in full, so no widget is drawn in a default first.
     */
    private fun widgetTheme(): Flow<WidgetTheme> = combine(
        appTheme.config,
        flow { emit(appTheme.awaitReady()) },
        configuration,
        themeSettings.widgetColors.flow,
    ) { config, _, configuration, source ->
        val isAppDark = config.isDark(isSystemDark = configuration.isNight)
        when (source) {
            WidgetColorSource.APP, WidgetColorSource.COVER -> WidgetTheme(config, isAppDark, takesCoverColors = source == WidgetColorSource.COVER)
            WidgetColorSource.WHITE -> WidgetTheme(config.copy(colors = ThemeColors.Vivid(ground = Color.White, ink = Color.Black)), isDark = false)
            WidgetColorSource.BLACK -> WidgetTheme(config.copy(colors = ThemeColors.Vivid(ground = Color.Black, ink = Color.White)), isDark = true)
        }
    }.flowOn(Dispatchers.Default)

    private fun timeline(): Flow<Timeline> = combine(playbackController.playbackState, repository.loadedTracksById, ::timelineOf)
        .filterNotNull()
        .distinctUntilChanged()

    /**
     * Where the playing song's lyrics are, and whether the screen is on to show them, so they are drawn as it comes on. Read
     * only while a widget shows them: a song's file is opened for its lyrics.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun lyrics(): Flow<Pair<LyricsLines?, Boolean>> = combine(
        playbackController.playbackState.map { it.libraryTrackId }.distinctUntilChanged(),
        repository.loadedTracksById,
        redraws,
    ) { trackId, tracksById, _ -> trackId?.let { tracksById?.get(it) }?.takeIf { widgetManager.getAppWidgetIds(components.getValue(WidgetKind.LYRICS)).isNotEmpty() } }
        .distinctUntilChanged()
        .flatMapLatest { track ->
            if (track == null) flowOf(null to true) else playbackController.playbackState.map { it.positionMs }.distinctUntilChanged().let { position ->
                combine(playingLyrics.linesOf(track, position), position) { lines, _ -> lines to powerManager.isInteractive }
            }
        }
        .distinctUntilChanged()

    /**
     * The timeline [playback] is at, once it and [tracksById] are known - its length the track's, as the player
     * shows it, so a track put back is not shown 0:00 long until the player has read it.
     */
    private fun timelineOf(playback: PlaybackUiState, tracksById: Map<Long, Track>?): Timeline? {
        if (!playback.isReady || tracksById == null) return null
        val durationMs = playback.libraryTrackId?.let(tracksById::get)?.durationMs?.takeIf { it > 0L } ?: playback.durationMs
        return Timeline(elapsedSeconds = playback.positionMs / 1000, durationSeconds = durationMs / 1000)
    }

    /** Draws each kind of widget placed, from the one content - each in its own layout, with the views it has. */
    private suspend fun drawWidget(content: WidgetContent) {
        val placed = components.filterValues { widgetManager.getAppWidgetIds(it).isNotEmpty() }
        if (placed.isEmpty()) return
        val artwork = artworkFor(content)
        val timeline = timelineOf(playbackController.playbackState.value, repository.loadedTracksById.value)
        for ((kind, component) in placed) {
            val views = RemoteViews(context.packageName, kind.layoutRes).apply {
                bindContent(kind, content, artwork)
                if (kind.hasTimeline && timeline != null) bindTimeline(timeline)
                if (kind == WidgetKind.LYRICS) bindLyrics(content.track != null)
            }
            widgetManager.updateAppWidget(component, views)
        }
    }

    private fun drawLyrics() {
        val ids = widgetManager.getAppWidgetIds(components.getValue(WidgetKind.LYRICS))
        if (ids.isEmpty()) return
        val hasTrack = playbackController.playbackState.value.libraryTrackId != null
        widgetManager.partiallyUpdateAppWidget(ids, RemoteViews(context.packageName, WidgetKind.LYRICS.layoutRes).apply { bindLyrics(hasTrack) })
    }

    private fun drawTimeline(timeline: Timeline) {
        if (!powerManager.isInteractive) return
        for ((kind, component) in components) {
            if (!kind.hasTimeline) continue
            val ids = widgetManager.getAppWidgetIds(component)
            if (ids.isEmpty()) continue
            val views = RemoteViews(context.packageName, kind.layoutRes).apply { bindTimeline(timeline) }
            widgetManager.partiallyUpdateAppWidget(ids, views)
        }
    }

    /** [content]'s cover - the last one again while it is the same. */
    private suspend fun artworkFor(content: WidgetContent): Artwork {
        val coverArtUri = content.track?.coverArtUri
            ?.takeIf { it.isNotEmpty() && content.showsCover && !content.isPrivate }
        val theme = content.theme
        val key = ArtworkKey(coverArtUri, theme)
        artwork?.takeIf { it.key == key }?.let { return it }
        return withContext(Dispatchers.Default) {
            val cover = coverArtUri?.let { loadCover(it) }
            val coverColors = cover?.takeIf { theme.takesCoverColors }?.extractCoverColors()?.let { colors ->
                val (ground, ink) = colors.ground to colors.ink
                if (ground != null && ink != null) ThemeColors.Vivid(ground, ink) else ThemeColors.Seed(colors.seed)
            }
            val config = coverColors?.let { theme.config.copy(colors = it) } ?: theme.config
            val source = cover ?: drawDefaultCover(context, theme.isDark, COVER_SIZE_PX)
            Artwork(
                key,
                covers = WidgetKind.entries.associateWith { source.toWidgetCover(it.coverCornerFraction) },
                colors = WidgetColors(config.colorScheme(context, theme.isDark)),
            )
        }.also { artwork = it }
    }

    private suspend fun loadCover(uri: String): Bitmap? = withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(COVER_SIZE_PX)
            .scale(Scale.FILL)
            // Cut to the widget's shape, and sent to the launcher - neither of which a hardware bitmap allows.
            .allowHardware(false)
            .build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private fun RemoteViews.bindContent(kind: WidgetKind, content: WidgetContent, artwork: Artwork) {
        val colors = artwork.colors
        val track = content.track
        setInt(R.id.widget_card, "setColorFilter", colors.card)
        setImageViewBitmap(R.id.widget_cover, artwork.covers.getValue(kind))

        val title = when {
            content.isPrivate -> context.getString(PlaybackR.string.vault_display_title)
            track != null -> track.title
            else -> context.getString(R.string.widget_nothing_playing)
        }
        setTextViewText(R.id.widget_title, title)
        setTextViewText(R.id.widget_artist, track?.byline.orEmpty())
        setTextColor(R.id.widget_title, colors.title)
        setTextColor(R.id.widget_artist, colors.subtitle)
        setTextColor(R.id.widget_lyrics_line, colors.title)
        setTextColor(R.id.widget_lyrics_next, colors.subtitle)
        setTextColor(R.id.widget_elapsed, colors.subtitle)
        setTextColor(R.id.widget_duration, colors.subtitle)

        // The same icons and names the notification's buttons have, for the same states.
        setImageViewResource(
            R.id.widget_favorite,
            if (content.isFavorite) CommonR.drawable.icon_favorite else CommonR.drawable.icon_favorite_border,
        )
        setContentDescription(
            R.id.widget_favorite,
            context.getString(
                if (content.isFavorite) PlaybackR.string.playback_action_remove_favorite else PlaybackR.string.playback_action_add_favorite,
            ),
        )
        // The toggles as the player draws them: one glyph each, whole while on and faint while off - see INACTIVE_TOGGLE_ALPHA.
        setImageViewResource(R.id.widget_shuffle, CommonR.drawable.icon_shuffle)
        setInt(R.id.widget_shuffle, "setImageAlpha", toggleAlpha(isOn = content.isShuffled))
        setContentDescription(
            R.id.widget_shuffle,
            context.getString(if (content.isShuffled) PlaybackR.string.playback_action_shuffle_off else PlaybackR.string.playback_action_shuffle_on),
        )
        setImageViewResource(R.id.widget_repeat, content.repeatMode.transportIconRes)
        setInt(R.id.widget_repeat, "setImageAlpha", toggleAlpha(isOn = content.repeatMode != RepeatMode.OFF))
        setContentDescription(R.id.widget_repeat, context.getString(content.repeatMode.labelRes))
        val playPauseIcon = if (content.isPlaying) CommonR.drawable.icon_pause else CommonR.drawable.icon_play
        setImageViewResource(R.id.widget_play_pause_icon, playPauseIcon)
        // The mini player's, a glyph alone in the icon colour - no circle round it.
        setImageViewResource(R.id.widget_play_pause_glyph, playPauseIcon)
        setContentDescription(
            R.id.widget_play_pause,
            context.getString(if (content.isPlaying) DesignR.string.action_pause else DesignR.string.action_play),
        )

        for (icon in TintedIcons) setInt(icon, "setColorFilter", colors.icon)
        setInt(R.id.widget_play_pause_circle, "setColorFilter", colors.playButton)
        setInt(R.id.widget_play_pause_icon, "setColorFilter", colors.onPlayButton)
        setInt(R.id.widget_progress, "setColorFilter", colors.timeline)
        setInt(R.id.widget_progress_track, "setColorFilter", colors.timelineTrack)

        val entry = if (content.opensNowPlaying) AppEntry.NOW_PLAYING else AppEntry.AS_LEFT
        setOnClickPendingIntent(android.R.id.background, entry.pendingIntent(context))
        for (action in WidgetAction.entries) setOnClickPendingIntent(action.viewId, action.pendingIntent(context))
    }

    /** The line being sung and the next - or, for a song with none, that it has none. */
    private fun RemoteViews.bindLyrics(hasTrack: Boolean) {
        val lines = lyricsLines?.takeIf { hasTrack }
        setTextViewText(R.id.widget_lyrics_line, if (lines != null && lines.current == null) context.getString(PlayerR.string.player_lyrics_not_found) else lines?.current.orEmpty())
        setTextViewText(R.id.widget_lyrics_next, lines?.next.orEmpty())
    }

    private fun RemoteViews.bindTimeline(timeline: Timeline) {
        setTextViewText(R.id.widget_elapsed, formatDuration(timeline.elapsedSeconds * 1000))
        setTextViewText(R.id.widget_duration, formatDuration(timeline.durationSeconds * 1000))
        val played = if (timeline.durationSeconds > 0) timeline.elapsedSeconds.toFloat() / timeline.durationSeconds else 0f
        // Never 0: a scaled drawable at level 0 is not drawn at all, and the dot would vanish at the start.
        setInt(R.id.widget_progress, "setImageLevel", (played.coerceIn(0f, 1f) * MAX_TIMELINE_LEVEL).toInt().coerceAtLeast(1))
    }
}

/** Everything the widget shows but its timeline - see [PlaybackWidgets]. */
private data class WidgetContent(
    /** The library's track playing - null while the Private Folder plays, or nothing does. */
    val track: Track?,
    val isPrivate: Boolean,
    val opensNowPlaying: Boolean,
    val isPlaying: Boolean,
    val isShuffled: Boolean,
    val repeatMode: RepeatMode,
    val isFavorite: Boolean,
    val showsCover: Boolean,
    val theme: WidgetTheme,
    /** Changes with each ask to draw the widgets again, so the same content is drawn once more. */
    val redraw: Int,
)

/** The timeline, to the second it shows. */
private data class Timeline(val elapsedSeconds: Long, val durationSeconds: Long)

/** What a cover is drawn for: the default cover is drawn for the mode it is shown in, and the colours are the theme's or the cover's. */
private data class ArtworkKey(val coverArtUri: String?, val theme: WidgetTheme)

/** A cover, cut once for each kind of widget, in the shape it draws it in - and the colours the widgets are drawn in with it. */
private class Artwork(val key: ArtworkKey, val covers: Map<WidgetKind, Bitmap>, val colors: WidgetColors)

/**
 * The theme the widgets are drawn in, dark or not - over whose colours the playing cover's own are taken where it [takesCoverColors].
 * Never equal to another: one worked out again, the wallpaper's colours may be others.
 */
private class WidgetTheme(val config: ThemeConfig, val isDark: Boolean, val takesCoverColors: Boolean = false)

/** What the widget is drawn in, taken from the app's colour scheme - its roles where the app's player has them. */
private class WidgetColors(scheme: ColorScheme) {
    val card = scheme.surface.toArgb()
    val title = scheme.onSurface.toArgb()
    val subtitle = scheme.onSurfaceVariant.toArgb()
    val icon = scheme.onSurface.toArgb()
    val playButton = scheme.primary.toArgb()
    val onPlayButton = scheme.onPrimary.toArgb()
    val timeline = scheme.onSurface.toArgb()
    val timelineTrack = scheme.outlineVariant.toArgb()
}

/** A toggle's image alpha, out of 255: whole while [isOn], [INACTIVE_TOGGLE_ALPHA] of it while off. */
private fun toggleAlpha(isOn: Boolean): Int = if (isOn) 255 else (INACTIVE_TOGGLE_ALPHA * 255).roundToInt()

/** The icons drawn in the plain icon colour. */
private val TintedIcons = intArrayOf(
    R.id.widget_favorite,
    R.id.widget_shuffle,
    R.id.widget_previous,
    R.id.widget_next,
    R.id.widget_repeat,
    R.id.widget_play_pause_glyph,
)

private val Configuration.isNight: Boolean
    get() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** This cut to the square at its centre, its corners rounded by [cornerFraction] of its side - a cover as a widget shows it. */
private fun Bitmap.toWidgetCover(cornerFraction: Float): Bitmap {
    val side = minOf(width, height)
    val cover = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val shader = BitmapShader(this, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply { setTranslate(-(width - side) / 2f, -(height - side) / 2f) })
    }
    val radius = side * cornerFraction
    Canvas(cover).drawRoundRect(
        0f,
        0f,
        side.toFloat(),
        side.toFloat(),
        radius,
        radius,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader },
    )
    return cover
}
