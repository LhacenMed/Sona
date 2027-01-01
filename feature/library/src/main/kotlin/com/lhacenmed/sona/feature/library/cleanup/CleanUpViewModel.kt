package com.lhacenmed.sona.feature.library.cleanup

import androidx.compose.runtime.getValue
import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.duplicates.CopySearch
import com.lhacenmed.sona.core.data.duplicates.DuplicateFinder
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.scanner.MediaScanner
import com.lhacenmed.sona.feature.scanner.RecordingFiles
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How sure two tracks must be one for the lesser to be picked to go without being asked: short of it, the user picks. */
private const val PICKED_MATCH_PERCENT = 95

/** What the user chose of a group of copies: which stays, and which of the others go. */
internal data class CopyChoice(val keptId: Long, val goingIds: Set<Long>)

/** What of [this] stays and goes until the user says: the best stays, the others go where it is sure enough they are the same. */
internal fun CopyGroup.firstChoice(): CopyChoice =
    CopyChoice(tracks.first().id, if (matchPercent >= PICKED_MATCH_PERCENT) tracks.drop(1).mapTo(HashSet()) { it.id } else emptySet())

/** [this] with [trackId] staying instead: the one that stayed goes in its place, where it was to go. */
internal fun CopyChoice.keeping(trackId: Long): CopyChoice =
    if (trackId == keptId) this else CopyChoice(trackId, if (trackId in goingIds) goingIds - trackId + keptId else goingIds)

/** [this] with [trackId] going, or staying too. The one kept never goes: something of each group always stays. */
internal fun CopyChoice.toggled(trackId: Long): CopyChoice = when (trackId) {
    keptId -> this
    in goingIds -> copy(goingIds = goingIds - trackId)
    else -> copy(goingIds = goingIds + trackId)
}

@HiltViewModel
internal class CleanUpViewModel @Inject constructor(
    private val duplicateFinder: DuplicateFinder,
    private val recordingFiles: RecordingFiles,
    private val librarySettings: LibrarySettings,
    private val mediaScanner: MediaScanner,
    @ApplicationContext private val context: Context,
    repository: LibraryRepository,
) : ViewModel() {

    val search: StateFlow<CopySearch> = duplicateFinder.search.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CopySearch())

    /** The songs that may be recordings - null until read. */
    val doubtful: StateFlow<List<Track>?> = recordingFiles.doubtful.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val playCounts: StateFlow<Map<Long, Int>> = repository.playCounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** What the user chose, by group - see [choiceOf]. */
    private val choices = mutableStateMapOf<Long, CopyChoice>()

    /** The group being compared, by its key. */
    var comparedKey by mutableStateOf<Long?>(null)

    init {
        look()
    }

    /** Looks for copies, from where it was stopped. */
    fun look() = CleanUpService.start(context)

    fun stopLooking() = duplicateFinder.stop()

    fun choiceOf(group: CopyGroup): CopyChoice {
        val ids = group.tracks.mapTo(HashSet()) { it.id }
        // One chosen before some of its copies went may be of a track no longer there.
        return choices[group.key]?.takeIf { it.keptId in ids }?.let { it.copy(goingIds = it.goingIds intersect ids) } ?: group.firstChoice()
    }

    fun choose(group: CopyGroup, choice: CopyChoice) {
        choices[group.key] = choice
    }

    /** Has all but the one kept of each of [groups] go - or, while not [going], none. */
    fun setAllGoing(groups: List<CopyGroup>, going: Boolean) = groups.forEach { group ->
        val keptId = choiceOf(group).keptId
        choose(group, CopyChoice(keptId, if (going) group.tracks.mapNotNullTo(HashSet()) { track -> track.id.takeIf { it != keptId } } else emptySet()))
    }

    fun setDifferent(group: CopyGroup) {
        viewModelScope.launch { duplicateFinder.setDifferent(group.tracks) }
    }

    fun keepAsMusic(tracks: List<Track>) {
        viewModelScope.launch { recordingFiles.keepAsMusic(tracks.map { it.path }) }
    }

    fun exclude(tracks: List<Track>) {
        viewModelScope.launch {
            librarySettings.addExcludedFolders(tracks.map { it.path })
            mediaScanner.requestScan()
        }
    }
}
