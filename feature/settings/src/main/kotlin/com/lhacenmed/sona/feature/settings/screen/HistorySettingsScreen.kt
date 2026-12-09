package com.lhacenmed.sona.feature.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsActionItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsList
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsNavigationItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSection
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSectionDivider
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSwitchItem
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.BuiltInList
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.stats.ListeningStatsScreen
import com.lhacenmed.sona.feature.library.uncounted.CountedCollectionsScreen
import com.lhacenmed.sona.feature.settings.R

/** What Sona remembers of what is played: the stats it makes of it, what counts towards Your top, and the history itself. */
data object HistorySettingsScreen : Screen {
    override val titleRes: Int get() = R.string.history_settings_title

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val playbackViewModel: PlaybackSettingsViewModel = hiltViewModel()
        val behaviorViewModel: BehaviorSettingsViewModel = hiltViewModel()
        val countsVideosInMostPlayed by playbackViewModel.countsVideosInMostPlayed.collectAsStateWithLifecycle()
        val pausesListenHistory by behaviorViewModel.pausesListenHistory.collectAsStateWithLifecycle()
        var isClearingListenHistory by rememberSaveable { mutableStateOf(false) }

        SettingsList {
            SettingsNavigationItem(
                title = stringResource(DesignR.string.listening_stats_title),
                summary = stringResource(R.string.listening_stats_summary),
                onClick = { navigator.go(ListeningStatsScreen) },
                icon = SonaIcons.ShowChart,
            )

            SettingsSectionDivider()

            SettingsSection(BuiltInList.MOST_PLAYED.title) {
                SettingsNavigationItem(
                    title = stringResource(R.string.uncounted_collections_title),
                    summary = stringResource(R.string.uncounted_collections_summary),
                    onClick = { navigator.go(CountedCollectionsScreen) },
                    icon = SonaIcons.FilterList,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.counts_videos_in_most_played_title),
                    summary = stringResource(R.string.counts_videos_in_most_played_summary),
                    checked = countsVideosInMostPlayed,
                    onCheckedChange = playbackViewModel::setCountsVideosInMostPlayed,
                    icon = SonaIcons.VideoLibrary,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.behavior_history_section)) {
                SettingsSwitchItem(
                    title = stringResource(DesignR.string.pause_listen_history_title),
                    summary = stringResource(R.string.pause_listen_history_summary),
                    checked = pausesListenHistory,
                    onCheckedChange = behaviorViewModel::setPausesListenHistory,
                    icon = SonaIcons.HistoryToggleOff,
                )
                SettingsActionItem(
                    title = stringResource(DesignR.string.clear_listen_history_title),
                    summary = stringResource(R.string.clear_listen_history_summary),
                    onClick = { isClearingListenHistory = true },
                    icon = SonaIcons.DeleteSweep,
                )
            }
        }

        if (isClearingListenHistory) {
            SonaConfirmationDialog(
                title = stringResource(DesignR.string.clear_listen_history_title),
                icon = SonaIcons.DeleteSweep,
                message = stringResource(DesignR.string.clear_listen_history_confirm),
                confirmLabel = stringResource(DesignR.string.action_clear),
                successMessage = stringResource(DesignR.string.clear_listen_history_done),
                failureMessage = stringResource(DesignR.string.clear_listen_history_failed),
                onDismiss = { isClearingListenHistory = false },
                operation = behaviorViewModel::clearListenHistory,
            )
        }
    }
}
