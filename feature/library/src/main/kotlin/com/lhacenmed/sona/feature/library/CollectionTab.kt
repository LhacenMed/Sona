package com.lhacenmed.sona.feature.library

import androidx.annotation.StringRes

/** The kinds of collection a screen picks among - a playlist's tracks' sources, what counts in Most played - in the library's own tab order. */
internal enum class CollectionTab(@StringRes val labelRes: Int) {
    ARTISTS(R.string.library_artists_title),
    ALBUMS(R.string.library_albums_title),
    GENRES(R.string.library_genres_title),
    FOLDERS(R.string.library_folders_title),
    PLAYLISTS(R.string.playlists_title),
}
