package com.lhacenmed.sona.feature.tageditor

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.taste.TasteSignal
import com.lhacenmed.sona.core.data.taste.TasteSignals
import com.lhacenmed.sona.core.downloader.DownloaderRuntime
import com.lhacenmed.sona.core.downloader.FileFormat
import com.lhacenmed.sona.core.downloader.MediaConverter
import com.lhacenmed.sona.core.downloader.RuntimeState
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.tageditor.R
import com.lhacenmed.sona.feature.tageditor.autotag.AutoTagger
import com.lhacenmed.sona.feature.tageditor.lookup.TrackQueries
import com.lhacenmed.sona.feature.tageditor.tags.CoverChoice
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The track [trackId]'s tags as a [TrackTagDraft] - AutomaTag's editor - and what keeping them does.
 *
 * Opened on the track itself, the draft is made from its file and reaches it only on [save]: the moment it opens,
 * the track is looked up in the catalogues and its lyrics on the web, both at once, under the likeliest reading of
 * its names. [isInAutoTagRun], it is the run's draft for the track, already filled - see [AutoTagger] - and keeping
 * it keeps it in the run, to be saved with the rest.
 */
@HiltViewModel(assistedFactory = TagEditorViewModel.Factory::class)
class TagEditorViewModel @AssistedInject constructor(
    @Assisted private val trackId: Long,
    @Assisted val isInAutoTagRun: Boolean,
    private val libraryRepository: LibraryRepository,
    private val trackTagsRepository: TrackTagsRepository,
    private val fileChanges: TrackFileChanges,
    private val converter: MediaConverter,
    private val downloaderRuntime: DownloaderRuntime,
    private val playbackController: PlaybackController,
    private val autoTagger: AutoTagger,
    private val openTagDrafts: OpenTagDrafts,
    private val tasteSignals: TasteSignals,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(trackId: Long, isInAutoTagRun: Boolean): TagEditorViewModel
    }

    /**
     * The draft - null until the file's tags have been read, or for a run's track the run no longer holds. Held
     * open while the editor is, for the lyrics editor opened over it - see [OpenTagDrafts].
     */
    var draft by mutableStateOf<TrackTagDraft?>(null)
        private set

    private var releaseDraft: () -> Unit = {}

    /**
     * What the draft held as the editor opened it - what leaving without keeping goes back to. Snapshot state, as
     * [hasChanges] is read against it: set once the file has been read, it has the screen look again.
     */
    private var opened by mutableStateOf<TrackTagDraft.Edits?>(null)

    var isSaving by mutableStateOf(false)
        private set

    /**
     * How the last save ended, until the screen has acted on it - see [onSaveOutcomeHandled]. Set together
     * with [isSaving] turning false, so whatever the screen holds while saving is let go before it acts.
     */
    var saveOutcome by mutableStateOf<SaveOutcome?>(null)
        private set

    /** Whether the track's file is being renamed, moved or converted - see [TrackFileChanges]. */
    var isChangingFile by mutableStateOf(false)
        private set

    /** Why the last change of the track's file failed, until the screen has said so - see [onFileChangeFailureShown]. */
    var fileChangeFailure by mutableStateOf<FileChangeFailure?>(null)
        private set

    /** Whether files can be converted: the downloader, which brings FFmpeg, is here. */
    val converterState: StateFlow<RuntimeState> = converter.runtimeState

    /** Downloads the downloader, which converting needs - see [DownloaderRuntime]. */
    fun onGetConverter() = downloaderRuntime.download()

    /** Gives the track's file the whole [fileName] typed - see [TrackFileChanges.changeName]. */
    fun changeFileName(fileName: String) = changeFile { fileChanges.changeName(it, fileName) }

    fun moveTo(folder: File) = changeFile { fileChanges.move(it, folder) }

    fun convertTo(format: FileFormat) = changeFile { fileChanges.convert(it, format) }

    fun onFileChangeFailureShown() {
        fileChangeFailure = null
    }

    /** Runs [change] on the track's file - one at a time - saying why where it fails. */
    private fun changeFile(change: suspend (Track) -> Unit) {
        val track = draft?.track ?: return
        if (isChangingFile) return
        isChangingFile = true
        viewModelScope.launch {
            fileChangeFailure = try {
                change(track)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: FileExistsException) {
                FileChangeFailure(R.string.tag_editor_file_exists, e.file.name)
            } catch (e: Exception) {
                FileChangeFailure(R.string.tag_editor_file_change_failed, e.message)
            }
            isChangingFile = false
        }
    }

    /** Whether the draft was changed since the editor opened it. */
    val hasChanges: Boolean
        get() {
            val draft = draft ?: return false
            val opened = opened ?: return false
            return draft.tags != opened.tags || draft.cover != opened.cover || draft.link != opened.link
        }

    /** Whether the track is the one playing, and playing. */
    val isPlaying: StateFlow<Boolean> = playbackController.playbackState
        .map { it.libraryTrackId == trackId && it.isPlaying }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Has the playing track repeat while the editor is in front - see [PlaybackController.holdCurrentTrack]. */
    fun holdPlayingTrack(): () -> Unit = playbackController.holdCurrentTrack()

    /** Pauses or plays on the track where it is the one playing; otherwise starts it, on its own. */
    fun togglePlayback() {
        val track = draft?.track ?: return
        if (playbackController.playbackState.value.libraryTrackId == track.id) {
            playbackController.togglePlayPause()
        } else {
            playbackController.playTracks(listOf(track), startIndex = 0, shuffled = false, startPositionMs = 0L)
        }
    }

    /**
     * The chosen cover's picture, on its way from the moment it is chosen - downloaded or scaled down while the
     * rest is edited, so saving seldom waits for it. Null for the file's own.
     */
    private var preparedCover: Deferred<ByteArray?>? = null

    init {
        if (isInAutoTagRun) {
            draft = autoTagger.session?.items?.firstOrNull { it.track.id == trackId }?.draft
            opened = draft?.edits
            draft?.let { releaseDraft = openTagDrafts.hold(it) }
        } else {
            // The library's own copy of the track is already in memory, so the editor is whole from its first frame.
            libraryRepository.tracksById.value[trackId]?.let(::openOnFile)
                ?: viewModelScope.launch { openOnFile(libraryRepository.tracksById.map { it[trackId] }.filterNotNull().first()) }
        }
    }

    /** Makes the draft for [track] at once, then has it take what its file holds, and looks the track up. */
    private fun openOnFile(track: Track) {
        val draft = TrackTagDraft(track, viewModelScope)
        this.draft = draft
        releaseDraft = openTagDrafts.hold(draft)
        // The track as the library has it now: its file renamed, moved or converted, the draft is saved into it there.
        viewModelScope.launch { libraryRepository.tracksById.map { it[trackId] }.filterNotNull().distinctUntilChanged().collect { draft.track = it } }
        viewModelScope.launch {
            // Read before anything can be applied over them - a matter of milliseconds, as the file is local.
            draft.takeFile(trackTagsRepository.read(track))
            if (track.isVideo) draft.link = trackTagsRepository.readLink(track)
            opened = draft.edits
            // A video is no song any catalogue or lyrics site knows.
            if (!track.isVideo) draft.lookUp(TrackQueries.of(track), album = track.album.takeUnless { it == UnknownNames.ALBUM })
            snapshotFlow { draft.cover }.collect(::prepareCover)
        }
    }

    /** Writes the draft into the file - or, [isInAutoTagRun], keeps it in the run; [saveOutcome] tells how it went. */
    fun save() {
        val draft = draft ?: return
        if (isSaving) return
        if (isInAutoTagRun) {
            autoTagger.keepReview(trackId)
            saveOutcome = SaveOutcome.Saved
            return
        }
        isSaving = true
        viewModelScope.launch {
            val outcome = saveOutcomeOf(R.string.tag_editor_save_failed) {
                trackTagsRepository.save(draft.track, draft.tags, preparedCover?.await())
                // A link half typed is no page: the one the file names stays.
                val link = draft.link.trim()
                if (draft.link != opened?.link && (link.isEmpty() || isWebAddress(link))) trackTagsRepository.saveLink(draft.track, link)
            }
            // A cover that could not be had is fetched afresh, so saving again tries it again.
            if (outcome != SaveOutcome.Saved && preparedCover?.isCancelled == true) prepareCover(draft.cover)
            if (outcome == SaveOutcome.Saved) tasteSignals.record(TasteSignal.TAGS_EDITED, listOf(draft.track))
            isSaving = false
            saveOutcome = outcome
        }
    }

    /** Leaves the draft as the editor opened it - for a run's, which outlives the editor. */
    fun discardChanges() {
        opened?.let { draft?.restore(it) }
    }

    fun onSaveOutcomeHandled() {
        saveOutcome = null
    }

    override fun onCleared() {
        releaseDraft()
    }

    private fun prepareCover(choice: CoverChoice) {
        preparedCover?.cancel()
        preparedCover = if (choice == CoverChoice.Own) null else viewModelScope.async { trackTagsRepository.coverBytes(choice) }
    }
}

/** Why changing a track's file failed: [messageRes], naming [detail] where it has one. */
data class FileChangeFailure(@StringRes val messageRes: Int, val detail: String?)
