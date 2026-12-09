package com.lhacenmed.sona.feature.settings.screen

import com.lhacenmed.sona.core.datastore.VolumeLevelling
import com.lhacenmed.sona.core.datastore.Setting
import com.lhacenmed.sona.core.common.coroutines.launchOperation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.quickplay.QuickPlaySource
import com.lhacenmed.sona.core.data.quickplay.QuickPlaySourceRepository
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import com.lhacenmed.sona.core.datastore.QuickPlayMode
import com.lhacenmed.sona.core.datastore.QuickPlaySettings
import com.lhacenmed.sona.core.datastore.ShuffleSettings
import com.lhacenmed.sona.core.model.PlaybackParent
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The stored playback settings the [PlaybackScreen] rows are connected to. */
@HiltViewModel
class PlaybackSettingsViewModel @Inject constructor(
    private val playbackSettings: PlaybackSettings,
    private val shuffleSettings: ShuffleSettings,
    private val quickPlaySettings: QuickPlaySettings,
    private val quickPlaySources: QuickPlaySourceRepository,
) : ViewModel() {

    private fun <T> Setting<T>.state(): StateFlow<T> = flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), value)

    private fun save(write: suspend PlaybackSettings.() -> Unit) {
        viewModelScope.launch { playbackSettings.write() }
    }

    val skipsUnplayable = playbackSettings.skipsUnplayable.state()
    fun setSkipsUnplayable(enabled: Boolean) = save { setSkipsUnplayable(enabled) }

    val restoresQueue = playbackSettings.restoresQueue.state()
    fun setRestoresQueue(enabled: Boolean) = save { setRestoresQueue(enabled) }

    val skipsSilence = playbackSettings.skipsSilence.state()
    fun setSkipsSilence(enabled: Boolean) = save { setSkipsSilence(enabled) }

    val audioOffload = playbackSettings.audioOffload.state()
    fun setAudioOffload(enabled: Boolean) = save { setAudioOffload(enabled) }

    val pausesOnMute = playbackSettings.pausesOnMute.state()
    fun setPausesOnMute(enabled: Boolean) = save { setPausesOnMute(enabled) }

    val volumeLevelling = playbackSettings.volumeLevelling.state()
    fun setVolumeLevelling(levelling: VolumeLevelling) = save { setVolumeLevelling(levelling) }

    val volumeLevellingPreAmp = playbackSettings.volumeLevellingPreAmp.state()
    fun setVolumeLevellingPreAmp(decibels: Int) = save { setVolumeLevellingPreAmp(decibels) }

    val crossfadeSeconds = playbackSettings.crossfadeSeconds.state()
    fun setCrossfadeSeconds(seconds: Int) = save { setCrossfadeSeconds(seconds) }

    val bluetoothAutoplay = playbackSettings.bluetoothAutoplay.state()
    fun setBluetoothAutoplay(enabled: Boolean) = save { setBluetoothAutoplay(enabled) }

    val swapsSkipButtons = playbackSettings.swapsSkipButtons.state()
    fun setSwapsSkipButtons(enabled: Boolean) = save { setSwapsSkipButtons(enabled) }

    val rememberPause: StateFlow<Boolean> = playbackSettings.rememberPause.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.rememberPause.value)

    fun setRememberPause(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setRememberPause(enabled) }
    }

    val headsetAutoplay: StateFlow<Boolean> = playbackSettings.headsetAutoplay.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.headsetAutoplay.value)

    fun setHeadsetAutoplay(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setHeadsetAutoplay(enabled) }
    }

    val countsVideosInMostPlayed: StateFlow<Boolean> = playbackSettings.countsVideosInMostPlayed.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.countsVideosInMostPlayed.value)

    fun setCountsVideosInMostPlayed(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setCountsVideosInMostPlayed(enabled) }
    }

    val exitsOnClose: StateFlow<Boolean> = playbackSettings.exitsOnClose.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.exitsOnClose.value)

    fun setExitsOnClose(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setExitsOnClose(enabled) }
    }

    val rewindBeforeSkipBack: StateFlow<Boolean> = playbackSettings.rewindBeforeSkipBack.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.rewindBeforeSkipBack.value)

    val persistedPlaybackNotification: StateFlow<Boolean> = playbackSettings.persistedPlaybackNotification.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.persistedPlaybackNotification.value)

    val stopAfterCurrentEnabled: StateFlow<Boolean> = playbackSettings.stopAfterCurrentEnabled.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), playbackSettings.stopAfterCurrentEnabled.value)

    val keepShuffle: StateFlow<Boolean> = shuffleSettings.keepShuffle.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), shuffleSettings.keepShuffle.value)

    val shuffleByTaste: StateFlow<Boolean> = shuffleSettings.byTaste.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), shuffleSettings.byTaste.value)

    fun setShuffleByTaste(enabled: Boolean) {
        viewModelScope.launch { shuffleSettings.setByTaste(enabled) }
    }

    fun resetTaste(onFinished: (succeeded: Boolean) -> Unit) {
        viewModelScope.launchOperation(onFinished) { shuffleSettings.resetTaste() }
    }

    val reshuffleEachTime: StateFlow<Boolean> = shuffleSettings.reshuffleEachTime.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), shuffleSettings.reshuffleEachTime.value)

    val rememberShuffleOrder: StateFlow<Boolean> = shuffleSettings.rememberOrder.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), shuffleSettings.rememberOrder.value)

    val showQuickPlayButton: StateFlow<Boolean> = quickPlaySettings.showButton.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), quickPlaySettings.showButton.value)

    val quickPlayMode: StateFlow<QuickPlayMode> = quickPlaySettings.mode.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), quickPlaySettings.mode.value)

    val quickPlaySource: StateFlow<QuickPlaySource> = quickPlaySources.source

    fun setRewindBeforeSkipBack(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setRewindBeforeSkipBack(enabled) }
    }

    fun setPersistedPlaybackNotification(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setPersistedPlaybackNotification(enabled) }
    }

    fun setStopAfterCurrentEnabled(enabled: Boolean) {
        viewModelScope.launch { playbackSettings.setStopAfterCurrentEnabled(enabled) }
    }

    fun setKeepShuffle(enabled: Boolean) {
        viewModelScope.launch { shuffleSettings.setKeepShuffle(enabled) }
    }

    fun setReshuffleEachTime(enabled: Boolean) {
        viewModelScope.launch { shuffleSettings.setReshuffleEachTime(enabled) }
    }

    fun setRememberShuffleOrder(enabled: Boolean) {
        viewModelScope.launch { shuffleSettings.setRememberOrder(enabled) }
    }

    fun setShowQuickPlayButton(enabled: Boolean) {
        viewModelScope.launch { quickPlaySettings.setShowButton(enabled) }
    }

    fun setQuickPlayMode(mode: QuickPlayMode) {
        viewModelScope.launch { quickPlaySettings.setMode(mode) }
    }

    /**
     * Makes [parent] - every track while null, or a listening history - what quick play plays: the sources
     * chosen right here. A collection is chosen on its own picker instead.
     */
    fun chooseQuickPlaySource(parent: PlaybackParent?) {
        quickPlaySources.choose(parent)
    }
}
