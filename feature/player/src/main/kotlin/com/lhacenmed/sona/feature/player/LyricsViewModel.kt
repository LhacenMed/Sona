package com.lhacenmed.sona.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.lyrics.DictionaryState
import com.lhacenmed.sona.core.data.lyrics.JapaneseDictionary
import com.lhacenmed.sona.core.data.lyrics.LyricsEntry
import com.lhacenmed.sona.core.data.lyrics.LyricsTranslations
import com.lhacenmed.sona.core.data.taste.TasteSignal
import com.lhacenmed.sona.core.data.taste.TasteSignals
import com.lhacenmed.sona.core.datastore.LyricsSettings
import com.lhacenmed.sona.core.datastore.Setting
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.tageditor.TrackTagsRepository
import com.lhacenmed.sona.feature.tageditor.lyrics.LyricsTranslator
import com.lhacenmed.sona.feature.tageditor.lyrics.MissingLyricsFinder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The player's lyrics - its pill and the lyrics it opens into - and the stored settings they are drawn with. */
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val trackTagsRepository: TrackTagsRepository,
    private val lyricsSettings: LyricsSettings,
    japaneseDictionary: JapaneseDictionary,
    private val missingLyricsFinder: MissingLyricsFinder,
    private val lyricsTranslator: LyricsTranslator,
    private val lyricsTranslations: LyricsTranslations,
    private val tasteSignals: TasteSignals,
) : ViewModel() {

    val lyricsClick: StateFlow<Boolean> = lyricsSettings.lyricsClick.state()
    val lyricsScroll: StateFlow<Boolean> = lyricsSettings.lyricsScroll.state()
    val lyricsTextSize: StateFlow<Float> = lyricsSettings.lyricsTextSize.state()
    val lyricsLineSpacing: StateFlow<Float> = lyricsSettings.lyricsLineSpacing.state()
    val lyricsLineBlur: StateFlow<Boolean> = lyricsSettings.lyricsLineBlur.state()
    val showLyricsPlayerControls: StateFlow<Boolean> = lyricsSettings.showLyricsPlayerControls.state()
    val bounceFactor: StateFlow<Float> = lyricsSettings.bounceFactor.state()
    val glowFactor: StateFlow<Float> = lyricsSettings.glowFactor.state()
    val fillTransitionWidth: StateFlow<Float> = lyricsSettings.fillTransitionWidth.state()
    val lrcBounceEnabled: StateFlow<Boolean> = lyricsSettings.lrcBounceEnabled.state()
    val romanizeArabic: StateFlow<Boolean> = lyricsSettings.romanizeArabic.state()
    /** Japanese is romanized while it is turned on and its dictionary is downloaded - the dictionary does it. */
    val romanizeJapanese: StateFlow<Boolean> = combine(lyricsSettings.romanizeJapanese.flow, japaneseDictionary.state) { enabled, dictionary ->
        enabled && dictionary == DictionaryState.Installed
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        lyricsSettings.romanizeJapanese.value && japaneseDictionary.state.value == DictionaryState.Installed,
    )
    val romanizeKorean: StateFlow<Boolean> = lyricsSettings.romanizeKorean.state()
    val romanizeChinese: StateFlow<Boolean> = lyricsSettings.romanizeChinese.state()
    val romanizeHindi: StateFlow<Boolean> = lyricsSettings.romanizeHindi.state()
    val romanizeOtherLanguages: StateFlow<Boolean> = lyricsSettings.romanizeOtherLanguages.state()
    val showsRomanizationOnly: StateFlow<Boolean> = lyricsSettings.showsRomanizationOnly.state()

    /** The lyrics [track]'s file holds, read again whenever Sona writes them - blank where it holds none. */
    fun lyrics(track: Track): Flow<String> = trackTagsRepository.lyrics(track)

    /** Whether [track]'s lyrics are being looked for on the web this moment, to be written into its file once found. */
    fun isFindingLyrics(track: Track): Flow<Boolean> = missingLyricsFinder.searchingTrackIds.map { track.id in it }

    /** Looks for [track]'s lyrics on the web again, as the user asks - once Sona may change its file. */
    fun findLyrics(track: Track) = missingLyricsFinder.findLyricsNow(track)

    /** [track]'s lyrics translation, each line's words to theirs - empty where it has none. */
    fun translation(track: Track): Flow<Map<String, String>> = lyricsTranslations.of(track.id)

    /** Translates [track]'s lyrics - its [entries] - into [language], shown beside its lines; its file left as it is. */
    fun translateLyrics(track: Track, entries: List<LyricsEntry>, language: String) =
        lyricsTranslator.translate(track.id, entries.map { it.text }, language)

    /** Takes [track]'s translation away, its lines romanized again as the user has them. */
    fun removeTranslation(track: Track) = lyricsTranslator.remove(track.id)

    /** The user opened [track]'s lyrics - followed along, which taste learns from. */
    fun onLyricsOpened(track: Track) = tasteSignals.record(TasteSignal.LYRICS_OPENED, listOf(track))

    fun setShowLyricsPlayerControls(enabled: Boolean) {
        viewModelScope.launch { lyricsSettings.setShowLyricsPlayerControls(enabled) }
    }

    private fun <T> Setting<T>.state(): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), value)
}
