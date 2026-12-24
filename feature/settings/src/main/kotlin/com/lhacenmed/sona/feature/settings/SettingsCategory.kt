package com.lhacenmed.sona.feature.settings

import androidx.compose.ui.graphics.vector.ImageVector
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.download.settings.DownloadsSettingsScreen
import com.lhacenmed.sona.feature.library.stats.ListeningStatsScreen
import com.lhacenmed.sona.feature.settings.about.AboutScreen
import com.lhacenmed.sona.feature.settings.appearance.AppearanceScreen
import com.lhacenmed.sona.feature.settings.backup.BackupScreen
import com.lhacenmed.sona.feature.settings.screen.LibrarySettingsScreen
import com.lhacenmed.sona.feature.settings.screen.PlaybackScreen
import com.lhacenmed.sona.feature.settings.screen.PrivacyScreen
import com.lhacenmed.sona.feature.settings.updates.UpdatesScreen

/** The bands the settings home groups its categories into, each under its name: what Sona does, then Sona itself. */
enum class SettingsGroup(val titleRes: Int) {
    General(R.string.settings_group_general),
    App(R.string.settings_group_app),
}

/**
 * Every category the settings home offers, in the order it offers them - each named for what the user comes to change, not
 * for a kind of media: Playback is songs' and videos' alike.
 *
 * Declared as data rather than written out as rows, so a category is added in one place instead of
 * two and cannot end up in the list without a destination or with a title that disagrees with its
 * screen's. A category has no title of its own: its row is named as the screen it opens is, from that screen's own
 * string, so the two always read the same. The home reads this; nothing else needs to know the order.
 */
enum class SettingsCategory(
    val group: SettingsGroup,
    val summaryRes: Int,
    val icon: ImageVector,
    val screen: Screen,
    // Its name: its screen's, shown in its bar - given here for a screen that draws a bar of its own.
    val titleRes: Int = checkNotNull(screen.titleRes),
) {
    Appearance(SettingsGroup.General, R.string.appearance_summary, SonaIcons.Palette, AppearanceScreen),
    Playback(SettingsGroup.General, R.string.playback_summary, SonaIcons.PlayCircle, PlaybackScreen),
    Library(
        SettingsGroup.General,
        R.string.library_settings_summary,
        SonaIcons.LibraryMusic,
        LibrarySettingsScreen,
    ),
    ListeningStats(
        SettingsGroup.General,
        R.string.listening_stats_summary,
        SonaIcons.ShowChart,
        ListeningStatsScreen,
        DesignR.string.listening_stats_title,
    ),

    // The downloads' own settings, as their screen's bar opens them too, and named as that screen is.
    Downloads(
        SettingsGroup.General,
        R.string.downloads_settings_summary,
        SonaIcons.Download,
        DownloadsSettingsScreen,
    ),
    Privacy(SettingsGroup.App, R.string.privacy_summary, SonaIcons.Shield, PrivacyScreen),
    Backup(SettingsGroup.App, R.string.backup_summary, SonaIcons.Backup, BackupScreen),
    Updates(SettingsGroup.App, R.string.updates_summary, SonaIcons.SystemUpdate, UpdatesScreen),
    About(SettingsGroup.App, R.string.about_summary, SonaIcons.Info, AboutScreen),
}
