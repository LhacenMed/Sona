package com.lhacenmed.sona.feature.library

import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogCheckbox
import com.lhacenmed.sona.core.model.ContinueWatchingChoice
import com.lhacenmed.sona.core.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The video a list watched in order - a series' episodes - carries on from: the first one in [tracks]' order not among
 * [watchedVideoIds], once one before it is. Null while the list's first video is still unwatched, or every one is watched.
 */
internal fun continueFrom(tracks: List<Track>, watchedVideoIds: Set<Long>): Track? {
    val index = tracks.indexOfFirst { it.isVideo && it.id !in watchedVideoIds }
    if (index <= 0) return null
    return tracks[index].takeIf { tracks.subList(0, index).any { it.isVideo && it.id in watchedVideoIds } }
}

/**
 * Where playing a list from its top starts - the one rule for every way a list is played whole: its own Play, a row's swipe,
 * its options. Part watched, it carries on from [continueFrom]'s video, unless the user chose always to start over; only the
 * list's own Play [asks] first, while the user has not said which they want.
 */
@Singleton
class ContinueWatching @Inject constructor(
    private val repository: LibraryRepository,
    private val videoSettings: VideoSettings,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** Where playing [tracks] - in the order shown - carries on from, or null where it starts at their top. */
    fun pointIn(tracks: List<Track>): Track? =
        continueFrom(tracks, repository.watchedVideoIds.value).takeUnless { videoSettings.continueWatching.value == ContinueWatchingChoice.FROM_START }

    /** Whether a list's own Play asks before carrying on. */
    val asks: Boolean get() = videoSettings.continueWatching.value == ContinueWatchingChoice.ASK

    /** Keeps the user's answer - to carry on where [continues], or to start over - as what is done without asking from now on. */
    fun remember(continues: Boolean) {
        scope.launch { videoSettings.setContinueWatching(if (continues) ContinueWatchingChoice.CONTINUE else ContinueWatchingChoice.FROM_START) }
    }
}

/**
 * Play, in a list part watched: carry on from [video], the first one not watched yet, or start over - [onAnswer] told which, and
 * whether to do the same from now on without asking. Settings' Video changes that again.
 */
@Composable
internal fun ContinueWatchingDialog(video: Track, onAnswer: (continues: Boolean, remembers: Boolean) -> Unit, onDismiss: () -> Unit) {
    var remembers by remember { mutableStateOf(false) }
    val fromStartLabel = stringResource(R.string.continue_watching_from_start)
    val continueLabel = stringResource(DesignR.string.action_continue)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.continue_watching_title),
        icon = SonaIcons.VideoLibrary,
        buttons = {
            actionButton(label = fromStartLabel, onClick = {
                onAnswer(false, remembers)
                onDismiss()
            })
            actionButton(label = continueLabel, onClick = {
                onAnswer(true, remembers)
                onDismiss()
            })
        },
    ) {
        Text(text = stringResource(R.string.continue_watching_message, video.title), style = MaterialTheme.typography.bodyMedium)
        SonaDialogCheckbox(label = stringResource(R.string.continue_watching_dont_ask), checked = remembers, onCheckedChange = { remembers = it })
    }
}
