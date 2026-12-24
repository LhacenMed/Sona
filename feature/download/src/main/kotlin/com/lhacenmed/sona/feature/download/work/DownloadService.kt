package com.lhacenmed.sona.feature.download.work

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import com.lhacenmed.sona.core.common.notification.SonaNotificationId
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the app running, in the foreground with its notification, for as long as [DownloadEngine] works. Started while the app is
 * on the screen, which is when Android allows it - from the background it refuses, and [DownloadWorker] stands in.
 */
internal class DownloadService : Service() {
    private val scope = MainScope()
    private var ending: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this, SonaNotificationId.DOWNLOAD, DownloadNotifications.service(this, running = emptyList()), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
            isForeground = true
        } catch (refused: IllegalStateException) {
            // Left the screen meanwhile, or the day's allowance of it used up: the downloads go on for as long as the app does.
            Log.w("DownloadService", "Refused the foreground", refused)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        ending?.cancel()
        ending = scope.launch {
            downloadEntryPoint(this@DownloadService).engine().isWorking.first { !it }
            // Unless it was started again meanwhile.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Android's limit on how long it may run in a day, reached: stopped, or the app would be. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        isForeground = false
        scope.cancel()
    }

    companion object {
        /** Whether it holds the app in the foreground now. */
        @Volatile
        var isForeground = false
            private set

        fun start(context: Context) {
            try {
                context.startService(Intent(context, DownloadService::class.java))
            } catch (refused: IllegalStateException) {
                Log.i("DownloadService", "Not started from the background", refused)
            }
        }
    }
}
