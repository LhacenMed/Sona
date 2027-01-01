package com.lhacenmed.sona

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.lifecycle.AppOpening
import com.lhacenmed.sona.core.common.notification.SonaNotifications
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.datastore.DownloadSettings
import com.lhacenmed.sona.core.datastore.EffectSettings
import com.lhacenmed.sona.core.datastore.QuickPlaySettings
import com.lhacenmed.sona.core.datastore.SettingsLoader
import com.lhacenmed.sona.core.designsystem.component.cover.MediaThumbnailFetcher
import com.lhacenmed.sona.core.designsystem.effect.SonaEffects
import com.lhacenmed.sona.core.designsystem.icon.SonaIconPack
import com.lhacenmed.sona.feature.backup.BackupSettings
import com.lhacenmed.sona.feature.backup.work.BackupWork
import com.lhacenmed.sona.feature.download.ChannelPictureFinder
import com.lhacenmed.sona.feature.download.DownloadQueue
import com.lhacenmed.sona.feature.download.work.DownloadWork
import com.lhacenmed.sona.feature.feedback.CrashReports
import com.lhacenmed.sona.feature.tageditor.artist.ArtistPictureFinder
import com.lhacenmed.sona.feature.tageditor.lyrics.MissingLyricsFinder
import com.lhacenmed.sona.feature.update.UpdateMonitor
import com.lhacenmed.sona.shortcut.QuickPlayShortcut
import com.lhacenmed.sona.widget.PlaybackWidgets
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * The most the pictures kept take: the covers of videos and collages, which nothing else keeps, and those from the web. Songs' are not
 * among them - Android keeps its own. Those longest unseen go first, and are made again if seen.
 */
private const val MAX_IMAGE_CACHE_BYTES = 100L * 1024 * 1024

@HiltAndroidApp
class SonaApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var settingsLoader: SettingsLoader

    // Providers, for what reads settings as it is built - the repository, and everything built on it: Hilt injects
    // these fields before onCreate has loaded the settings, so each is built only when asked for, after that.
    @Inject
    lateinit var libraryRepository: Provider<LibraryRepository>

    @Inject
    lateinit var missingLyricsFinder: Provider<MissingLyricsFinder>

    @Inject
    lateinit var artistPictureFinder: Provider<ArtistPictureFinder>

    @Inject
    lateinit var channelPictureFinder: Provider<ChannelPictureFinder>

    @Inject
    lateinit var playbackWidgets: Provider<PlaybackWidgets>

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var effectSettings: EffectSettings

    @Inject
    lateinit var quickPlaySettings: QuickPlaySettings

    @Inject
    lateinit var updateMonitor: UpdateMonitor

    @Inject
    lateinit var backupSettings: BackupSettings

    @Inject
    lateinit var crashReports: CrashReports

    @Inject
    lateinit var downloadSettings: DownloadSettings

    @Inject
    lateinit var downloadQueue: Lazy<DownloadQueue>

    /** Coil's own loader, drawing a track's or a video's cover from Android's thumbnail of its file - see [MediaThumbnailFetcher]. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(MediaThumbnailFetcher.Factory) }
            .diskCache {
                DiskCache.Builder().directory(context.cacheDir.resolve("coil3_disk_cache")).maxSizeBytes(MAX_IMAGE_CACHE_BYTES).build()
            }
            .build()

    override fun onCreate() {
        super.onCreate()
        AppOpening.start()
        // Before anything else can crash, so even a crash as the app starts is there to be reported next time.
        crashReports.install()
        // Before any icon is drawn: an icon pack's drawables replace the icons they are named for.
        SonaIconPack.install(this)
        // First, and blocking: every setting is in memory before the first activity, the playback
        // service or a media button is created, so each of them starts with the user's choices
        // already in place - the way it would start with defaults - instead of correcting itself
        // once they arrive. The files are small and load concurrently, once per process.
        runBlocking { settingsLoader.load() }
        // Before anything can post: every channel, named in the current language, in one system call.
        SonaNotifications.createChannels(this)
        followEffectSettings()
        // Touching the repository here starts its eager database read at the earliest moment the
        // process has a Context - typically well before the first activity is created, and always
        // before the first frame. By the time anything asks for the track list, the query has
        // either finished or is already in flight; nothing waits for it to be started on demand.
        libraryRepository.get()
        applicationScope.launch(Dispatchers.Main) {
            // None of it is on the first screen, and all of it at once is what the first screen would wait for.
            AppOpening.awaitOver()
            startInBackground()
        }
    }

    /** What goes on for as long as the process does, whatever it was started for. */
    private fun startInBackground() {
        // Updates are looked for from here on, whichever activity is open, and in the background as the
        // settings have it: what the last session left is put back first - see UpdateMonitor.
        updateMonitor.start()
        // The tracks around the one playing are given the lyrics their files lack, whichever screen is open.
        missingLyricsFinder.get().start()
        // Every artist is given their own picture, where the web has one.
        artistPictureFinder.get().start()
        // And every channel opened, the one it has at its own site.
        channelPictureFinder.get().start()
        // A widget on the home screen follows playback from the moment the process starts, whatever started it.
        playbackWidgets.get().takeIf { it.isPlaced }?.start()
        // Automatic backups are made exactly as often as the user chose.
        applicationScope.launch { backupSettings.schedule.collect { BackupWork.follow(this@SonaApplication, it) } }
        // yt-dlp kept up to date as often as the user chose, and watched channels looked at, whether or not the download screen
        // is ever opened.
        applicationScope.launch {
            downloadSettings.preferences.flow.map { it.ytDlpAutoUpdate }.distinctUntilChanged()
                .collect { DownloadWork.followYtDlpUpdates(this@SonaApplication, it) }
        }
        applicationScope.launch { DownloadWork.followMaintenance(this@SonaApplication) }
        // What was left downloading goes on as the app starts, whatever screen it opens on.
        applicationScope.launch { downloadQueue.get() }
        // The launcher shortcut is named and drawn for how quick play plays, so it follows that as it changes.
        // Calls to the system's shortcut service, so off the main thread as well.
        applicationScope.launch { quickPlaySettings.mode.flow.collect { QuickPlayShortcut.publish(this@SonaApplication, it) } }
    }

    /**
     * The one place the stored effect settings reach [SonaEffects], which every screen, animation and
     * haptic reads: set before the first frame, then kept in step as the user changes them.
     */
    private fun followEffectSettings() {
        SonaEffects.areAnimationsDisabled = effectSettings.disableAnimations.value
        SonaEffects.isHighRefreshRateForced = effectSettings.forceHighRefreshRate.value
        SonaEffects.areHapticsEnabled = effectSettings.hapticsEnabled.value
        SonaEffects.areScreenshotsBlocked = effectSettings.blockScreenshots.value
        applicationScope.launch { effectSettings.disableAnimations.flow.collect { SonaEffects.areAnimationsDisabled = it } }
        applicationScope.launch { effectSettings.forceHighRefreshRate.flow.collect { SonaEffects.isHighRefreshRateForced = it } }
        applicationScope.launch { effectSettings.hapticsEnabled.flow.collect { SonaEffects.areHapticsEnabled = it } }
        applicationScope.launch { effectSettings.blockScreenshots.flow.collect { SonaEffects.areScreenshotsBlocked = it } }
    }
}
