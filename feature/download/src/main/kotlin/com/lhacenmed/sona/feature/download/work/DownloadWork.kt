package com.lhacenmed.sona.feature.download.work

import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lhacenmed.sona.core.datastore.DownloadSettings
import com.lhacenmed.sona.core.downloader.DownloaderRuntime
import com.lhacenmed.sona.core.downloader.RuntimeState
import com.lhacenmed.sona.core.downloader.YtDlp
import com.lhacenmed.sona.core.model.DownloaderPreferences
import com.lhacenmed.sona.core.model.UpdateInterval
import com.lhacenmed.sona.feature.download.DownloadQueue
import com.lhacenmed.sona.feature.download.WatchChecker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

private const val DOWNLOADS = "downloads"
private const val DOWNLOADS_LATER = "downloads_later"
private const val YT_DLP_UPDATE = "yt_dlp_update"
private const val WATCH_CHECK = "download_watch_check"

/**
 * What Android is asked to do for downloads: to bring the app back for those queued, should it be closed or killed with some left
 * - once the network the settings ask for is there, or the time one was set to start at. While the app runs, [DownloadEngine]
 * runs them itself.
 */
object DownloadWork {

    /** Has the app brought back for the queue, as soon as the network [preferences] ask for is there. */
    fun start(context: Context, preferences: DownloaderPreferences) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(networkConstraints(preferences))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        // In place of the last asked for, never behind it: that one may wait for a network the settings no longer ask for, and hold
        // up all that follows it for good. Replacing one that runs stops no download: those are the engine's.
        WorkManager.getInstance(context).enqueueUniqueWork(DOWNLOADS, ExistingWorkPolicy.REPLACE, request)
    }

    /** Wakes the queue at [at] - for the soonest download set to start later. */
    internal fun startAt(context: Context, at: Long, preferences: DownloaderPreferences) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(networkConstraints(preferences))
            .setInitialDelay((at - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(DOWNLOADS_LATER, ExistingWorkPolicy.REPLACE, request)
    }

    /** Keeps watched channels looked at twice a day - whatever screen is open, or none. */
    fun followMaintenance(context: Context) {
        val workManager = WorkManager.getInstance(context)
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        workManager.enqueueUniquePeriodicWork(
            WATCH_CHECK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchCheckWorker>(12, TimeUnit.HOURS).setConstraints(online).build(),
        )
    }

    /**
     * Brings yt-dlp up to date every [interval] - on the channel chosen as it runs - or never while it is null: the schedule
     * changed in place as the interval is, keeping when it last ran.
     */
    fun followYtDlpUpdates(context: Context, interval: UpdateInterval?) {
        val workManager = WorkManager.getInstance(context)
        if (interval == null) {
            workManager.cancelUniqueWork(YT_DLP_UPDATE)
            return
        }
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        workManager.enqueueUniquePeriodicWork(
            YT_DLP_UPDATE,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<YtDlpUpdateWorker>(interval.days, TimeUnit.DAYS).setConstraints(online).build(),
        )
    }

    private fun networkConstraints(preferences: DownloaderPreferences): Constraints {
        val constraints = Constraints.Builder()
        if (!preferences.wifiOnly) return constraints.setRequiredNetworkType(NetworkType.CONNECTED).build()
        // Wi-Fi as the user means it, metered or not - and by way of a VPN. Before Android 9, unmetered is all that can be asked for.
        val offMobileData = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        return constraints.setRequiredNetworkRequest(offMobileData, NetworkType.UNMETERED).build()
    }
}

/** Has [DownloadEngine] run the queue to its end, holding the app in the foreground where [DownloadService] does not. */
internal class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo() = DownloadNotifications.foregroundInfo(applicationContext, running = emptyList())

    override suspend fun doWork(): Result {
        // Refused from the background - a watched channel's videos queued by its look, twice a day - the queue still runs, as a job:
        // left unrun, it would read as downloading while nothing does.
        if (!DownloadService.isForeground) {
            try {
                setForeground(getForegroundInfo())
            } catch (_: IllegalStateException) {
            }
        }
        // What waits for its network is come back for once that is there.
        return if (downloadEntryPoint(applicationContext).engine().drain()) Result.retry() else Result.success()
    }
}

/** Brings yt-dlp up to date, while the downloader is here: the sites it reads change under it within weeks. */
internal class YtDlpUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val entryPoint = downloadEntryPoint(applicationContext)
        if (entryPoint.runtime().state.value != RuntimeState.Installed) return Result.success()
        return try {
            entryPoint.ytDlp().update(entryPoint.settings().preferences.value.ytDlpChannel)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

/** Looks at every watched channel and playlist, queueing what is new on them - see [WatchChecker]. */
internal class WatchCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        downloadEntryPoint(applicationContext).watchChecker().checkAll()
        return Result.success()
    }
}

internal fun downloadEntryPoint(context: Context): DownloadEntryPoint = EntryPointAccessors.fromApplication(context, DownloadEntryPoint::class.java)

/** The workers, the service and the notification's actions are made by Android, not Hilt, so they reach what they need through here. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DownloadEntryPoint {
    fun queue(): DownloadQueue
    fun engine(): DownloadEngine
    fun settings(): DownloadSettings
    fun runtime(): DownloaderRuntime
    fun ytDlp(): YtDlp
    fun watchChecker(): WatchChecker
}
