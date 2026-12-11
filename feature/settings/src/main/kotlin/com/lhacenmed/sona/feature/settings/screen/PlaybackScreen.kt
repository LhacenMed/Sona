package com.lhacenmed.sona.feature.settings.screen

import androidx.compose.runtime.Composable
import kotlin.math.roundToInt
import com.lhacenmed.sona.core.designsystem.component.section.FoldingColumn
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.datastore.VolumeLevelling
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.data.quickplay.QuickPlaySource
import com.lhacenmed.sona.core.datastore.QuickPlayMode
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsActionItem
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.model.BuiltInList
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.builtInList
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.equalizer.EqualizerScreen
import com.lhacenmed.sona.feature.library.quickplay.QuickPlaySourceKind
import com.lhacenmed.sona.feature.library.quickplay.QuickPlaySourcePickerScreen
import com.lhacenmed.sona.feature.library.quickplay.quickPlaySourceKind
import com.lhacenmed.sona.feature.settings.R
import com.lhacenmed.sona.feature.equalizer.R as EqualizerR
import com.lhacenmed.sona.feature.settings.appearance.AppearanceSettingsViewModel
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsChoiceItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsList
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsNavigationItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSection
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSectionDivider
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSliderItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSwitchItem

/**
 * How songs and videos play - one screen for both, as one queue plays both: what moving through it does, shuffle and quick
 * play, the sound, headphones, and what is left once Sona closes. The lyrics and the video player, each a player's own, are a
 * step away.
 */
data object PlaybackScreen : Screen {
    override val titleRes: Int get() = R.string.playback_title

    @Composable
    override fun Content() {
        val secondsFormat = stringResource(R.string.seconds_format)
        val decibelsFormat = stringResource(R.string.decibels_format)
        val off = stringResource(R.string.playback_off)
        val viewModel: PlaybackSettingsViewModel = hiltViewModel()
        val videoViewModel: VideoSettingsViewModel = hiltViewModel()
        val appearanceViewModel: AppearanceSettingsViewModel = hiltViewModel()
        val playerAppearance by appearanceViewModel.player.collectAsStateWithLifecycle()
        val rewindBeforeSkipBack by viewModel.rewindBeforeSkipBack.collectAsStateWithLifecycle()
        val exitsOnClose by viewModel.exitsOnClose.collectAsStateWithLifecycle()
        val rememberPause by viewModel.rememberPause.collectAsStateWithLifecycle()
        val headsetAutoplay by viewModel.headsetAutoplay.collectAsStateWithLifecycle()
        val stopAfterCurrentEnabled by viewModel.stopAfterCurrentEnabled.collectAsStateWithLifecycle()
        val videoStopAfterCurrentEnabled by videoViewModel.stopAfterCurrentEnabled.collectAsStateWithLifecycle()
        val seekSeconds by videoViewModel.doubleTapSeekSeconds.collectAsStateWithLifecycle()
        val persistedPlaybackNotification by viewModel.persistedPlaybackNotification.collectAsStateWithLifecycle()
        val keepShuffle by viewModel.keepShuffle.collectAsStateWithLifecycle()
        val shuffleByTaste by viewModel.shuffleByTaste.collectAsStateWithLifecycle()
        val reshuffleEachTime by viewModel.reshuffleEachTime.collectAsStateWithLifecycle()
        val rememberShuffleOrder by viewModel.rememberShuffleOrder.collectAsStateWithLifecycle()
        val showQuickPlayButton by viewModel.showQuickPlayButton.collectAsStateWithLifecycle()
        val quickPlayMode by viewModel.quickPlayMode.collectAsStateWithLifecycle()
        val quickPlaySource by viewModel.quickPlaySource.collectAsStateWithLifecycle()
        val skipsUnplayable by viewModel.skipsUnplayable.collectAsStateWithLifecycle()
        val restoresQueue by viewModel.restoresQueue.collectAsStateWithLifecycle()
        val skipsSilence by viewModel.skipsSilence.collectAsStateWithLifecycle()
        val audioOffload by viewModel.audioOffload.collectAsStateWithLifecycle()
        val pausesOnMute by viewModel.pausesOnMute.collectAsStateWithLifecycle()
        val volumeLevelling by viewModel.volumeLevelling.collectAsStateWithLifecycle()
        val volumeLevellingPreAmp by viewModel.volumeLevellingPreAmp.collectAsStateWithLifecycle()
        val crossfadeSeconds by viewModel.crossfadeSeconds.collectAsStateWithLifecycle()
        val bluetoothAutoplay by viewModel.bluetoothAutoplay.collectAsStateWithLifecycle()
        val swapsSkipButtons by viewModel.swapsSkipButtons.collectAsStateWithLifecycle()
        val navigator = LocalNavigator.current
        var isResettingTaste by rememberSaveable { mutableStateOf(false) }

        SettingsList {
            SettingsSection(stringResource(R.string.playback_playing_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.remember_pause_title),
                    summary = stringResource(R.string.remember_pause_summary),
                    checked = rememberPause,
                    onCheckedChange = viewModel::setRememberPause,
                    icon = SonaIcons.Pause,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.rewind_before_skip_title),
                    summary = stringResource(R.string.rewind_before_skip_summary),
                    checked = rewindBeforeSkipBack,
                    onCheckedChange = viewModel::setRewindBeforeSkipBack,
                    icon = SonaIcons.SkipPrevious,
                )
                // One amount for every seek: the video player's double taps, and a headset's, a car's or a watch's buttons.
                SettingsChoiceItem(
                    title = stringResource(R.string.seek_amount_title),
                    options = VideoSettings.DoubleTapSeekSecondsChoices.map { secondsFormat.format(it) },
                    selectedIndex = VideoSettings.DoubleTapSeekSecondsChoices.indexOf(seekSeconds).coerceAtLeast(0),
                    onSelect = { videoViewModel.setDoubleTapSeekSeconds(VideoSettings.DoubleTapSeekSecondsChoices[it]) },
                    icon = SonaIcons.FastForward,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.skip_on_error_title),
                    summary = stringResource(R.string.skip_on_error_summary),
                    checked = skipsUnplayable,
                    onCheckedChange = viewModel::setSkipsUnplayable,
                    icon = SonaIcons.SkipNext,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.persistent_queue_title),
                    summary = stringResource(R.string.persistent_queue_summary),
                    checked = restoresQueue,
                    onCheckedChange = viewModel::setRestoresQueue,
                    icon = SonaIcons.Restore,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.stop_after_current_option_title),
                    summary = stringResource(R.string.stop_after_current_option_summary),
                    checked = stopAfterCurrentEnabled,
                    onCheckedChange = viewModel::setStopAfterCurrentEnabled,
                    icon = SonaIcons.RepeatStop,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.video_stop_after_current_title),
                    summary = stringResource(R.string.stop_after_current_option_summary),
                    checked = videoStopAfterCurrentEnabled,
                    onCheckedChange = videoViewModel::setStopAfterCurrentEnabled,
                    icon = SonaIcons.RepeatStop,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.playback_shuffle_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.shuffle_by_taste_title),
                    summary = stringResource(R.string.shuffle_by_taste_summary),
                    checked = shuffleByTaste,
                    onCheckedChange = viewModel::setShuffleByTaste,
                    icon = SonaIcons.ThumbUp,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.keep_shuffle_title),
                    summary = stringResource(R.string.keep_shuffle_summary),
                    checked = keepShuffle,
                    onCheckedChange = viewModel::setKeepShuffle,
                    icon = SonaIcons.Shuffle,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.reshuffle_each_time_title),
                    summary = stringResource(R.string.reshuffle_each_time_summary),
                    checked = reshuffleEachTime,
                    onCheckedChange = viewModel::setReshuffleEachTime,
                    icon = SonaIcons.Refresh,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.remember_shuffle_order_title),
                    summary = stringResource(R.string.remember_shuffle_order_summary),
                    checked = rememberShuffleOrder,
                    onCheckedChange = viewModel::setRememberShuffleOrder,
                    icon = SonaIcons.Bookmark,
                )
                SettingsActionItem(
                    title = stringResource(R.string.shuffle_reset_taste_title),
                    summary = stringResource(R.string.shuffle_reset_taste_summary),
                    onClick = { isResettingTaste = true },
                    icon = SonaIcons.RestartAlt,
                )
            }

            SettingsSectionDivider()

            // The action and the source stay live with the button hidden: the launcher shortcut plays them too.
            SettingsSection(stringResource(R.string.playback_quick_play_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.quick_play_button_title),
                    summary = stringResource(R.string.quick_play_button_summary),
                    checked = showQuickPlayButton,
                    onCheckedChange = viewModel::setShowQuickPlayButton,
                    icon = SonaIcons.PlayCircle,
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.quick_play_mode_title),
                    options = QuickPlayMode.entries.map { it.label() },
                    selectedIndex = quickPlayMode.ordinal,
                    onSelect = { viewModel.setQuickPlayMode(QuickPlayMode.entries[it]) },
                    icon = SonaIcons.Play,
                )
                QuickPlaySourceItem(
                    source = quickPlaySource,
                    onChoose = viewModel::chooseQuickPlaySource,
                    onChooseKind = { kind -> navigator.go(QuickPlaySourcePickerScreen(kind)) },
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.playback_sound_section)) {
                SettingsNavigationItem(
                    title = stringResource(EqualizerR.string.equalizer_title),
                    summary = stringResource(R.string.equalizer_settings_summary),
                    onClick = { navigator.go(EqualizerScreen) },
                    icon = SonaIcons.Equalizer,
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.volume_levelling_title),
                    // In VolumeLevelling's order, so an option's index is its levelling.
                    options = listOf(
                        stringResource(R.string.playback_off),
                        stringResource(R.string.volume_levelling_track),
                        stringResource(R.string.volume_levelling_album),
                        stringResource(R.string.volume_levelling_auto),
                    ),
                    selectedIndex = volumeLevelling.ordinal,
                    onSelect = { viewModel.setVolumeLevelling(VolumeLevelling.entries[it]) },
                    icon = SonaIcons.Volume,
                )
                FoldingColumn(visible = volumeLevelling != VolumeLevelling.OFF) {
                    SettingsSliderItem(
                        title = stringResource(R.string.volume_levelling_pre_amp_title),
                        value = volumeLevellingPreAmp.toFloat(),
                        onValueChangeFinished = { viewModel.setVolumeLevellingPreAmp(it.roundToInt()) },
                        valueRange = PlaybackSettings.PRE_AMP_RANGE.first.toFloat()..PlaybackSettings.PRE_AMP_RANGE.last.toFloat(),
                        steps = PlaybackSettings.PRE_AMP_RANGE.last - PlaybackSettings.PRE_AMP_RANGE.first - 1,
                        formatValue = { decibelsFormat.format(it.roundToInt()) },
                        defaultValue = PlaybackSettings.DEFAULT_PRE_AMP.toFloat(),
                        icon = SonaIcons.Tune,
                    )
                }
                SettingsSliderItem(
                    title = stringResource(R.string.crossfade_title),
                    value = crossfadeSeconds.toFloat(),
                    onValueChangeFinished = { viewModel.setCrossfadeSeconds(it.roundToInt()) },
                    valueRange = PlaybackSettings.CROSSFADE_RANGE.first.toFloat()..PlaybackSettings.CROSSFADE_RANGE.last.toFloat(),
                    steps = PlaybackSettings.CROSSFADE_RANGE.last - PlaybackSettings.CROSSFADE_RANGE.first - 1,
                    formatValue = { if (it.roundToInt() == 0) off else secondsFormat.format(it.roundToInt()) },
                    defaultValue = PlaybackSettings.DEFAULT_CROSSFADE_SECONDS.toFloat(),
                    icon = SonaIcons.SwapHoriz,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.skip_silence_title),
                    summary = stringResource(R.string.skip_silence_summary),
                    checked = skipsSilence,
                    onCheckedChange = viewModel::setSkipsSilence,
                    icon = SonaIcons.ContentCut,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.pause_on_mute_title),
                    summary = stringResource(R.string.pause_on_mute_summary),
                    checked = pausesOnMute,
                    onCheckedChange = viewModel::setPausesOnMute,
                    icon = SonaIcons.Muted,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.audio_offload_title),
                    summary = stringResource(R.string.audio_offload_summary),
                    checked = audioOffload,
                    onCheckedChange = viewModel::setAudioOffload,
                    icon = SonaIcons.Bolt,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.playback_videos_section)) {
                VideoPlaybackRows()
            }

            SettingsSectionDivider()

            // Both players' gestures, side by side: their looks are in Appearance.
            SettingsSection(stringResource(R.string.playback_gestures_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.swipe_to_change_song_title),
                    summary = stringResource(R.string.swipe_to_change_song_summary),
                    checked = playerAppearance.swipeToChangeTrack,
                    onCheckedChange = appearanceViewModel::setSwipeToChangeTrack,
                    icon = SonaIcons.SwapHoriz,
                )
                VideoGestureRows()
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.playback_headphones_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.headset_autoplay_title),
                    summary = stringResource(R.string.headset_autoplay_summary),
                    checked = headsetAutoplay,
                    onCheckedChange = viewModel::setHeadsetAutoplay,
                    icon = SonaIcons.Headphones,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.bluetooth_autoplay_title),
                    summary = stringResource(R.string.bluetooth_autoplay_summary),
                    checked = bluetoothAutoplay,
                    onCheckedChange = viewModel::setBluetoothAutoplay,
                    icon = SonaIcons.Bluetooth,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.swap_headphone_buttons_title),
                    summary = stringResource(R.string.swap_headphone_buttons_summary),
                    checked = swapsSkipButtons,
                    onCheckedChange = viewModel::setSwapsSkipButtons,
                    icon = SonaIcons.SwapHoriz,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.playback_closing_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.persisted_playback_notification_title),
                    summary = stringResource(R.string.persisted_playback_notification_summary),
                    checked = persistedPlaybackNotification,
                    onCheckedChange = viewModel::setPersistedPlaybackNotification,
                    icon = SonaIcons.Notifications,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.stop_on_task_clear_title),
                    summary = stringResource(R.string.stop_on_task_clear_summary),
                    checked = exitsOnClose,
                    onCheckedChange = viewModel::setExitsOnClose,
                    icon = SonaIcons.StopCircle,
                )
            }

        }

        if (isResettingTaste) {
            SonaConfirmationDialog(
                title = stringResource(R.string.shuffle_reset_taste_title),
                icon = SonaIcons.RestartAlt,
                message = stringResource(R.string.shuffle_reset_taste_confirm),
                confirmLabel = stringResource(DesignR.string.dialog_reset),
                successMessage = stringResource(R.string.shuffle_reset_taste_done),
                failureMessage = stringResource(R.string.shuffle_reset_taste_failed),
                onDismiss = { isResettingTaste = false },
                operation = viewModel::resetTaste,
            )
        }
    }
}

/** The sources chosen outright, in the order the source row offers them - ahead of the kinds of collection. */
private val directSources = listOf(QuickPlaySource.AllTracks, QuickPlaySource.RecentlyPlayed, QuickPlaySource.MostPlayed)

/**
 * What quick play plays - the library's button and the launcher shortcut alike. Every track and the two
 * listening histories are chosen right here; a kind of collection opens its picker, where the one to play
 * is chosen.
 */
@Composable
private fun QuickPlaySourceItem(
    source: QuickPlaySource,
    onChoose: (PlaybackParent?) -> Unit,
    onChooseKind: (QuickPlaySourceKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val kinds = QuickPlaySourceKind.entries
    SettingsChoiceItem(
        title = stringResource(R.string.quick_play_source_title),
        options = directSources.map { it.label() } + kinds.map { it.label() },
        selectedIndex = when (source) {
            is QuickPlaySource.Collection -> source.parent.quickPlaySourceKind?.let { directSources.size + kinds.indexOf(it) } ?: 0
            else -> directSources.indexOf(source)
        },
        onSelect = { index ->
            if (index < directSources.size) onChoose(directSources[index].parent) else onChooseKind(kinds[index - directSources.size])
        },
        modifier = modifier,
        summary = if (source is QuickPlaySource.Collection) source.label() else null,
        icon = SonaIcons.LibraryMusic,
    )
}

@Composable
private fun QuickPlayMode.label(): String =
    stringResource(
        when (this) {
            QuickPlayMode.SHUFFLE -> R.string.quick_play_mode_shuffle
            QuickPlayMode.PLAY -> R.string.quick_play_mode_play
        },
    )

/** A source's name - a collection's with its kind before it. */
@Composable
private fun QuickPlaySource.label(): String =
    when (this) {
        QuickPlaySource.AllTracks -> stringResource(R.string.quick_play_source_all_tracks)
        QuickPlaySource.RecentlyPlayed -> BuiltInList.RECENTLY_PLAYED.title
        QuickPlaySource.MostPlayed -> BuiltInList.MOST_PLAYED.title
        is QuickPlaySource.Collection ->
            stringResource(R.string.quick_play_source_collection, parent.quickPlaySourceKind?.label().orEmpty(), parent.builtInList?.title ?: name)
    }

@Composable
private fun QuickPlaySourceKind.label(): String =
    stringResource(
        when (this) {
            QuickPlaySourceKind.PLAYLIST -> R.string.quick_play_source_playlist
            QuickPlaySourceKind.ARTIST -> R.string.quick_play_source_artist
            QuickPlaySourceKind.ALBUM -> R.string.quick_play_source_album
            QuickPlaySourceKind.GENRE -> R.string.quick_play_source_genre
            QuickPlaySourceKind.FOLDER -> R.string.quick_play_source_folder
        },
    )
