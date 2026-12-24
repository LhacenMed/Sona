package com.lhacenmed.sona

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.R
import com.lhacenmed.sona.core.datastore.LibraryTab
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.fab.FloatingActionButtonStack
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.feature.download.DownloadScreen
import com.lhacenmed.sona.feature.library.LibraryPagerScreen
import com.lhacenmed.sona.feature.library.LibraryTabRequest
import com.lhacenmed.sona.feature.settings.QuickPlaySourceSetting
import com.lhacenmed.sona.feature.settings.SettingsScreen
import com.lhacenmed.sona.feature.settings.about.AboutScreen

/**
 * The app's first place: the library. [playingTab] opens it on the tab the queue plays from, at its playing row;
 * [tabRequest] slides it to a tab, as a tap on the tab does.
 */
@Composable
fun AppShell(playingTab: LibraryTab?, tabRequest: LibraryTabRequest?, modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.current

    // The library owns the top bar rather than this Scaffold, because the bar has to become a
    // context bar when a tab has a selection - and only the library knows which tab that is. These
    // are the actions the shell itself contributes.
    val settingsLabel = stringResource(R.string.app_settings)
    val libraryActions = remember(navigator, settingsLabel) {
        listOf(
            TopBarAction(label = settingsLabel, icon = SonaIcons.Settings) { navigator.go(SettingsScreen) },
        )
    }

    // No top bar slot and no content insets: the library's own bar handles the status bar
    // inset, so letting the Scaffold add it too would pad the screen twice. The mini player lies over it: each
    // list keeps its own end clear, rather than the screen being cut short, so rows still scroll behind it.
    FloatingActionButtonStack {
        Scaffold(modifier = modifier, contentWindowInsets = WindowInsets(0, 0, 0, 0)) { innerPadding ->
            LibraryPagerScreen(
                onChooseQuickPlaySource = { navigator.go(QuickPlaySourceSetting) },
                onOpenDownloads = { navigator.go(DownloadScreen()) },
                onOpenAbout = { navigator.go(AboutScreen) },
                modifier = Modifier.padding(innerPadding),
                actions = libraryActions,
                playingTab = playingTab,
                tabRequest = tabRequest,
            )
        }
    }
}
