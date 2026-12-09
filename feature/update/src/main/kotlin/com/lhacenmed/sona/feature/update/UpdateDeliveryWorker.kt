package com.lhacenmed.sona.feature.update

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.lhacenmed.sona.core.common.notification.SonaNotificationChannel
import com.lhacenmed.sona.core.common.notification.SonaNotificationId
import com.lhacenmed.sona.core.common.notification.SonaNotifications
import com.lhacenmed.sona.feature.update.notification.UpdateSettingsEntryPoint
import dagger.hilt.android.EntryPointAccessors

/**
 * Delivers the newest update by itself, start to finish - what [UpdateWork.deliver] runs, on a connection the
 * user allows: looks again for what is newest, so a run that waited days delivers today's release, then
 * [AutoUpdater] stages and installs it.
 *
 * Every step that cannot be taken yet - GitHub out of reach, a download cut short, the app in use - is come
 * back to, WorkManager waiting longer each time; one already taken is not taken again.
 */
class UpdateDeliveryWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = EntryPointAccessors
            .fromApplication(applicationContext, UpdateSettingsEntryPoint::class.java)
            .updateSettings()
        if (!settings.autoUpdate.value) return Result.success()

        val latest = UpdateChecker.check(applicationContext, settings.channel.value).getOrElse { return Result.retry() }
        if (!UpdateChecker.isUpdate(applicationContext, latest)) return Result.success()
        // In the foreground while it downloads, where Android allows it: a phone short of memory ends plain
        // background work at once, mid-download, and the delivery then waits ever longer to try again.
        if (ApkDownloader.stagedUpdate(applicationContext)?.versionName != latest.versionName) runsInForeground()
        val staged = AutoUpdater.stage(applicationContext, latest) ?: return Result.retry()
        return if (AutoUpdater.install(applicationContext, staged)) Result.success() else Result.retry()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = SonaNotifications.builder(applicationContext, SonaNotificationChannel.UPDATE_DOWNLOAD)
            .setContentTitle(applicationContext.getString(R.string.update_notif_title))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(SonaNotificationId.UPDATE_DOWNLOAD, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(SonaNotificationId.UPDATE_DOWNLOAD, notification)
        }
    }

    // From the background on Android 12 and later, Android may refuse - the work then goes on as it is.
    private suspend fun runsInForeground() {
        try {
            setForeground(getForegroundInfo())
        } catch (_: IllegalStateException) {
        }
    }
}
