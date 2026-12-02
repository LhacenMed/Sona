package com.lhacenmed.sona.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.tageditor.rememberFileChangeRequest

/**
 * Translates a track's lyrics into a language, in its file - see `LyricsTranslator` - once Android lets Sona change the
 * file. Remembered where it outlasts whatever asks it, as Android's answer comes after.
 */
@Composable
internal fun rememberLyricsTranslation(lyricsViewModel: LyricsViewModel): (Track, language: String) -> Unit {
    var asked by remember { mutableStateOf<Pair<Track, String>?>(null) }
    val requestFileChange = rememberFileChangeRequest(onGranted = { asked?.let { (track, language) -> lyricsViewModel.translateLyrics(track, language) } })
    return remember(requestFileChange) {
        { track, language ->
            asked = track to language
            requestFileChange(listOf(track))
        }
    }
}
