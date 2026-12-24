package com.lhacenmed.sona.feature.video.popup

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.lhacenmed.sona.core.common.entry.AppEntry
import com.lhacenmed.sona.core.common.notification.SonaNotificationChannel
import com.lhacenmed.sona.core.common.notification.SonaNotificationId
import com.lhacenmed.sona.core.common.notification.SonaNotifications
import com.lhacenmed.sona.core.common.notification.startForegroundCompat
import com.lhacenmed.sona.feature.video.R

/**
 * Runs for as long as a video floats over other apps - see [VideoPopup]. From Android 15 on, sound is only an app's to start, or
 * start again, in front or with a service such as this; and it keeps Android from closing Sona under its pop-up. Its notification
 * opens the app, the video with it.
 */
class VideoPopupService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = SonaNotifications.builder(this, SonaNotificationChannel.PLAYBACK)
            // As it was left: the channel's own entry would start the app over, and the video with it.
            .setContentIntent(PendingIntent.getActivity(this, SonaNotificationId.VIDEO_POPUP, AppEntry.AS_LEFT.intent(this), PendingIntent.FLAG_IMMUTABLE))
            .setContentTitle(getString(R.string.video_popup_playing))
            .setOngoing(true)
            .build()
        startForegroundCompat(SonaNotificationId.VIDEO_POPUP, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        return START_NOT_STICKY
    }
}
