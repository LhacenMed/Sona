package com.lhacenmed.sona.core.designsystem.component.dialog

import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.R

/*
 * How a confirmation names what it acts on, so its message reads as the user sees it: one thing by its own name, in
 * quotes - "Blinding Lights" - and several by how many there are - 3 songs and 2 videos.
 */

/** [names] - one by its name, several by [counted]'s count; one without a name is counted too. */
@Composable
fun namedOrCounted(names: List<String?>, @PluralsRes counted: Int): String {
    val name = names.singleOrNull()?.takeIf { it.isNotBlank() }
    return if (name != null) stringResource(R.string.dialog_quoted, name) else pluralStringResource(counted, names.size, names.size)
}

/** Songs and videos - [names], [videoCount] of them videos: one by its name, several counted by kind. */
@Composable
fun namedMedia(names: List<String>, videoCount: Int): String {
    names.singleOrNull()?.takeIf { it.isNotBlank() }?.let { return stringResource(R.string.dialog_quoted, it) }
    val songCount = names.size - videoCount
    val songs = pluralStringResource(R.plurals.dialog_songs, songCount, songCount)
    val videos = pluralStringResource(R.plurals.dialog_videos, videoCount, videoCount)
    return when {
        videoCount == 0 -> songs
        songCount == 0 -> videos
        else -> stringResource(R.string.dialog_and, songs, videos)
    }
}
