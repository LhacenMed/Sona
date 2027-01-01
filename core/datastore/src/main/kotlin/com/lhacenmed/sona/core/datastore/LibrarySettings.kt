package com.lhacenmed.sona.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.model.FastScrollTouchArea
import com.lhacenmed.sona.core.model.FolderView
import com.lhacenmed.sona.core.model.ListLayout
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

private val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")

// Stored as the set of *hidden* tabs (not visible ones), so a tab added later is visible to everyone
// who has chosen theirs - and a fresh datastore means [DEFAULT_HIDDEN_TABS], with no seed step.
private val HIDDEN_TABS = stringSetPreferencesKey("hidden_tabs")

/**
 * Genres and folders are hidden until asked for: the library opens on Tracks, Videos, Artists and Albums, which already reach
 * every file.
 */
private val DEFAULT_HIDDEN_TABS = setOf(LibraryTab.GENRES.name, LibraryTab.FOLDERS.name)

// Stored as names, separated, so a tab added later - named nowhere in it - simply joins the end.
private val TAB_ORDER = stringPreferencesKey("tab_order")
private val LAUNCH_TAB = stringPreferencesKey("launch_tab")
private const val TAB_ORDER_SEPARATOR = ","

private val INTELLIGENT_SORTING_ENABLED = booleanPreferencesKey("intelligent_sorting_enabled")

private val FAST_SCROLL_TOUCH_AREA = stringPreferencesKey("fast_scroll_touch_area")

private val PULL_TO_REFRESH_ENABLED = booleanPreferencesKey("pull_to_refresh_enabled")

private val SEPARATE_ARTISTS = booleanPreferencesKey("separate_artists")
private val HIDES_COLLABORATORS = booleanPreferencesKey("hides_collaborators")
private val SHOWS_ARTIST_PICTURES = booleanPreferencesKey("shows_artist_pictures")
private val KNOWN_MUSIC = stringSetPreferencesKey("known_music")
private val HIDES_RECORDINGS = booleanPreferencesKey("hides_recordings")
private val AUTOMATIC_RELOADING = booleanPreferencesKey("automatic_reloading")

private val FOLDER_VIEW = stringPreferencesKey("folder_view")
private val PLAYLISTS_LAYOUT = stringPreferencesKey("playlists_layout")
private val FOLDED_PLAYLIST_SHELVES = stringSetPreferencesKey("folded_playlist_shelves")
private val GROUPS_PLAYLISTS = booleanPreferencesKey("groups_playlists")
private val PLAYS_SHOWN_LIST = booleanPreferencesKey("plays_shown_list")
private val DETAIL_PLAYS_ALL = booleanPreferencesKey("detail_plays_all")


@Singleton
class LibrarySettings @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
) {

    private val dataStore = context.libraryDataStore
    private val cache = PreferencesCache(dataStore, scope)

    internal suspend fun awaitLoaded() = cache.awaitLoaded()

    val excludedFolders: Setting<Set<String>> = cache.setting { it[EXCLUDED_FOLDERS] ?: emptySet() }

    /** Keeps [paths] out of the library, all in one write. */
    suspend fun addExcludedFolders(paths: Collection<String>) {
        dataStore.edit { it[EXCLUDED_FOLDERS] = (it[EXCLUDED_FOLDERS] ?: emptySet()) + paths }
    }

    /** Lets [paths] back into the library, all in one write. */
    suspend fun removeExcludedFolders(paths: Collection<String>) {
        dataStore.edit { it[EXCLUDED_FOLDERS] = (it[EXCLUDED_FOLDERS] ?: emptySet()) - paths.toSet() }
    }

    /** Whether voice messages, voice memos and recorded calls are kept out of the library - which files are is the scanner's to tell. */
    val hidesRecordings: Setting<Boolean> = cache.setting { it[HIDES_RECORDINGS] ?: true }

    suspend fun setHidesRecordings(hides: Boolean) {
        dataStore.edit { it[HIDES_RECORDINGS] = hides }
    }

    /** The files the user said are music, which are never taken for recordings. */
    val knownMusic: Setting<Set<String>> = cache.setting { it[KNOWN_MUSIC] ?: emptySet() }

    suspend fun addKnownMusic(paths: Collection<String>) {
        dataStore.edit { it[KNOWN_MUSIC] = (it[KNOWN_MUSIC] ?: emptySet()) + paths }
    }

    /** Has what was said of each file moved - new path by old - hold where it is now. */
    suspend fun followMoves(moves: Map<String, String>) {
        dataStore.edit { preferences ->
            for (key in listOf(KNOWN_MUSIC, EXCLUDED_FOLDERS)) {
                val paths = preferences[key] ?: continue
                if (paths.any(moves::containsKey)) preferences[key] = paths.mapTo(HashSet()) { moves[it] ?: it }
            }
        }
    }

    /**
     * Every tab, shown or not, in the order the library's strip lists them: Videos first, then the tabs of songs in the
     * order the user set - see [launchTab] for where the library opens.
     */
    val tabOrder: Setting<List<LibraryTab>> = cache.setting(::readTabOrder)

    suspend fun setTabOrder(order: List<LibraryTab>) {
        dataStore.edit { it[TAB_ORDER] = order.joinToString(TAB_ORDER_SEPARATOR) { tab -> tab.name } }
    }

    /** The tabs shown, in [tabOrder]. */
    val visibleTabs: Setting<List<LibraryTab>> = cache.setting(::readVisibleTabs)

    /**
     * Hides or shows [tab]. A tab hidden is no longer opened at launch: the choice goes with it, back to the first tab of
     * songs - so showing it again later shows it, and opens nothing differently.
     */
    suspend fun setTabVisible(tab: LibraryTab, visible: Boolean) {
        dataStore.edit { preferences ->
            val hidden = (preferences[HIDDEN_TABS] ?: DEFAULT_HIDDEN_TABS).toMutableSet()
            if (visible) hidden.remove(tab.name) else hidden.add(tab.name)
            preferences[HIDDEN_TABS] = hidden
            if (!visible && preferences[LAUNCH_TAB] == tab.name) preferences.remove(LAUNCH_TAB)
        }
    }

    /** The tab the user chose to open the library on - null while it is the first tab of songs, as it is by default. */
    val chosenLaunchTab: Setting<LibraryTab?> = cache.setting(::readChosenLaunchTab)

    /**
     * Where the library opens: the tab chosen, or - with none chosen - the first tab of songs shown, following the order
     * as it changes; Videos only when no tab of songs is shown.
     */
    val launchTab: Setting<LibraryTab?> = cache.setting { preferences ->
        val visible = readVisibleTabs(preferences)
        readChosenLaunchTab(preferences)?.takeIf { it in visible }
            ?: visible.firstOrNull { it != LibraryTab.VIDEOS }
            ?: visible.firstOrNull()
    }

    /** Opens the library on [tab] - shown, if it was hidden - or, with null, on the first tab of songs again. */
    suspend fun setLaunchTab(tab: LibraryTab?) {
        dataStore.edit { preferences ->
            if (tab == null) {
                preferences.remove(LAUNCH_TAB)
                return@edit
            }
            preferences[HIDDEN_TABS] = (preferences[HIDDEN_TABS] ?: DEFAULT_HIDDEN_TABS) - tab.name
            preferences[LAUNCH_TAB] = tab.name
        }
    }

    val intelligentSortingEnabled: Setting<Boolean> =
        cache.setting { it[INTELLIGENT_SORTING_ENABLED] ?: true }

    suspend fun setIntelligentSortingEnabled(enabled: Boolean) {
        dataStore.edit { it[INTELLIGENT_SORTING_ENABLED] = enabled }
    }

    val fastScrollTouchArea: Setting<FastScrollTouchArea> = cache.setting { preferences ->
        preferences[FAST_SCROLL_TOUCH_AREA]
            ?.let { name -> runCatching { FastScrollTouchArea.valueOf(name) }.getOrNull() }
            ?: FastScrollTouchArea.Default
    }

    suspend fun setFastScrollTouchArea(touchArea: FastScrollTouchArea) {
        dataStore.edit { it[FAST_SCROLL_TOUCH_AREA] = touchArea.name }
    }

    /** Whether pulling a library tab's list down past its top rescans the library. */
    val pullToRefreshEnabled: Setting<Boolean> = cache.setting { it[PULL_TO_REFRESH_ENABLED] ?: true }

    suspend fun setPullToRefreshEnabled(enabled: Boolean) {
        dataStore.edit { it[PULL_TO_REFRESH_ENABLED] = enabled }
    }

    /**
     * Whether a song tapped in a searched library tab plays among the songs found, rather than the whole tab - the
     * search otherwise only pointing it out.
     */
    val playsShownList: Setting<Boolean> = cache.setting { it[PLAYS_SHOWN_LIST] ?: false }

    suspend fun setPlaysShownList(enabled: Boolean) {
        dataStore.edit { it[PLAYS_SHOWN_LIST] = enabled }
    }

    /** Whether a song tapped in an album, artist or other collection plays among every song, rather than the collection's. */
    val detailPlaysAll: Setting<Boolean> = cache.setting { it[DETAIL_PLAYS_ALL] ?: false }

    suspend fun setDetailPlaysAll(enabled: Boolean) {
        dataStore.edit { it[DETAIL_PLAYS_ALL] = enabled }
    }

    /**
     * Whether a credit naming several artists - "Justin Bieber, Benny Blanco & Billie Eilish" - is read as each
     * of them, an artist of their own, rather than as one artist by that whole name.
     */
    val separateArtists: Setting<Boolean> = cache.setting { it[SEPARATE_ARTISTS] ?: true }

    suspend fun setSeparateArtists(enabled: Boolean) {
        dataStore.edit { it[SEPARATE_ARTISTS] = enabled }
    }

    /** Whether the lists of artists leave out those only credited on tracks - no album of their own to their name. */
    val hidesCollaborators: Setting<Boolean> = cache.setting { it[HIDES_COLLABORATORS] ?: false }

    suspend fun setHidesCollaborators(enabled: Boolean) {
        dataStore.edit { it[HIDES_COLLABORATORS] = enabled }
    }

    /** Whether artists are shown by their own pictures, found on the web, rather than by their albums' covers. */
    val showsArtistPictures: Setting<Boolean> = cache.setting { it[SHOWS_ARTIST_PICTURES] ?: true }

    suspend fun setShowsArtistPictures(enabled: Boolean) {
        dataStore.edit { it[SHOWS_ARTIST_PICTURES] = enabled }
    }

    /** Whether the library follows the device on its own, rather than only as the app opens or is asked to. */
    val automaticReloading: Setting<Boolean> = cache.setting { it[AUTOMATIC_RELOADING] ?: true }

    suspend fun setAutomaticReloading(enabled: Boolean) {
        dataStore.edit { it[AUTOMATIC_RELOADING] = enabled }
    }

    /** How the Folders tab lists folders that lie inside one another. */
    val folderView: Setting<FolderView> = cache.setting { preferences ->
        preferences[FOLDER_VIEW]?.let { name -> runCatching { FolderView.valueOf(name) }.getOrNull() } ?: FolderView.SEPARATE
    }

    suspend fun setFolderView(view: FolderView) {
        dataStore.edit { it[FOLDER_VIEW] = view.name }
    }

    /** How the playlists screen lays its playlists out. */
    val playlistsLayout: Setting<ListLayout> = cache.setting { preferences ->
        preferences[PLAYLISTS_LAYOUT]?.let { name -> runCatching { ListLayout.valueOf(name) }.getOrNull() } ?: ListLayout.LIST
    }

    /** The shelves of the playlists screen the user folded away, by name. */
    val foldedPlaylistShelves: Setting<Set<String>> = cache.setting { it[FOLDED_PLAYLIST_SHELVES] ?: emptySet() }

    suspend fun setFoldedPlaylistShelves(shelves: Set<String>) {
        dataStore.edit { it[FOLDED_PLAYLIST_SHELVES] = shelves }
    }

    /** Whether Songs and Videos list each playlist grouped as one row - see `Playlist.isGrouped` - rather than all it holds. */
    val groupsPlaylists: Setting<Boolean> = cache.setting { it[GROUPS_PLAYLISTS] ?: true }

    suspend fun setGroupsPlaylists(groups: Boolean) {
        dataStore.edit { it[GROUPS_PLAYLISTS] = groups }
    }

    suspend fun setPlaylistsLayout(layout: ListLayout) {
        dataStore.edit { it[PLAYLISTS_LAYOUT] = layout.name }
    }
}

private fun readVisibleTabs(preferences: Preferences): List<LibraryTab> {
    val hidden = (preferences[HIDDEN_TABS] ?: DEFAULT_HIDDEN_TABS).mapNotNullTo(mutableSetOf()) { name ->
        runCatching { LibraryTab.valueOf(name) }.getOrNull()
    }
    return readTabOrder(preferences) - hidden
}

private fun readChosenLaunchTab(preferences: Preferences): LibraryTab? =
    preferences[LAUNCH_TAB]?.let { name -> runCatching { LibraryTab.valueOf(name) }.getOrNull() }

/** The stored order, any tab it does not name - one added since, or every tab before an order was chosen - after it. */
private fun readTabOrder(preferences: Preferences): List<LibraryTab> {
    val stored = preferences[TAB_ORDER]?.split(TAB_ORDER_SEPARATOR).orEmpty()
        .mapNotNull { name -> runCatching { LibraryTab.valueOf(name) }.getOrNull() }
        .distinct()
    // Videos always first, a group of their own before the tabs of songs, whatever order was kept before.
    return listOf(LibraryTab.VIDEOS) + (stored + (LibraryTab.entries - stored.toSet()) - LibraryTab.VIDEOS)
}
