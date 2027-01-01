package com.lhacenmed.sona.feature.library.cleanup

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lhacenmed.sona.core.common.format.formatFileSize
import com.lhacenmed.sona.core.common.lifecycle.isAppInForegroundNow
import com.lhacenmed.sona.core.common.notification.SonaNotificationAction
import com.lhacenmed.sona.core.common.notification.SonaNotificationChannel
import com.lhacenmed.sona.core.common.notification.SonaNotificationId
import com.lhacenmed.sona.core.common.notification.SonaNotifications
import com.lhacenmed.sona.core.common.notification.startForegroundCompat
import com.lhacenmed.sona.core.data.duplicates.CopySearch
import com.lhacenmed.sona.core.data.duplicates.CopySearchStep
import com.lhacenmed.sona.core.data.duplicates.DuplicateFinder
import com.lhacenmed.sona.feature.library.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import com.lhacenmed.sona.core.common.R as CommonR
import com.lhacenmed.sona.core.designsystem.R as DesignR

/** How often the notification may follow the search: Android drops updates that come faster. */
private val ProgressInterval = 1000.milliseconds

/** What Android lets such a service run in a day, which no search comes near. */
private val LongestSearch = 6.hours

private const val ACTION_STOP = "com.lhacenmed.sona.action.STOP_CLEAN_UP"

/**
 * Keeps the app alive and the phone awake while [DuplicateFinder] looks for copies, its progress in the shade: the search goes on
 * with the screen off and the app closed. Ended by Android meanwhile, it is started again and goes on from where it was.
 */
@AndroidEntryPoint
class CleanUpService : Service() {

    @Inject
    lateinit var duplicateFinder: DuplicateFinder

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wakeLock by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sona:clean-up") }
    private var following: Job? = null

    /** The last start delivered: stopped as of it, one still on its way starts the service again. */
    private var lastStartId = 0

    /** When the search began, the time its notification keeps. */
    private val startedAt = System.currentTimeMillis()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_STOP) {
            duplicateFinder.stop()
            return START_NOT_STICKY
        }
        SonaNotifications.cancel(this, SonaNotificationId.CLEAN_UP_DONE)
        try {
            // startForegroundService() requires startForeground() within 5s on every delivery.
            startForegroundCompat(SonaNotificationId.CLEAN_UP, progressNotification(CopySearch()))
        } catch (refused: IllegalStateException) {
            // Started again by Android with the app closed, or the day's allowance used up: it goes on for as long as the app does.
            Log.w("CleanUpService", "Refused the foreground", refused)
        }
        if (!wakeLock.isHeld) wakeLock.acquire(LongestSearch.inWholeMilliseconds)
        duplicateFinder.start()
        following?.cancel()
        following = scope.launch {
            follow()
            ServiceCompat.stopForeground(this@CleanUpService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(lastStartId)
        }
        return START_STICKY
    }

    /** Mirrors the search to the notification until it is over, and says what it found to a user who has left the app. */
    @OptIn(FlowPreview::class)
    private suspend fun follow() {
        duplicateFinder.progress.takeWhile { it.isLooking }.sample(ProgressInterval)
            .collect { SonaNotifications.post(this, SonaNotificationId.CLEAN_UP, progressNotification(it)) }
        val search = duplicateFinder.search.first()
        if (search.step == CopySearchStep.DONE && !isAppInForegroundNow) {
            SonaNotifications.post(this, SonaNotificationId.CLEAN_UP_DONE, doneNotification(search))
        }
    }

    /** Android's limit on how long it may run in a day, reached: stopped, or the app would be. */
    override fun onTimeout(startId: Int, fgsType: Int) = duplicateFinder.stop()

    override fun onDestroy() {
        if (wakeLock.isHeld) wakeLock.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun progressNotification(search: CopySearch): Notification = SonaNotifications.progress(
        context = this,
        channel = SonaNotificationChannel.CLEAN_UP,
        title = getString(R.string.clean_up_title),
        text = search.stepText(this),
        detail = search.timeLeftText(this),
        percent = search.percent.takeIf { search.total > 0 },
        actions = listOf(
            SonaNotificationAction(
                label = getString(DesignR.string.action_stop),
                iconRes = CommonR.drawable.icon_close,
                intent = PendingIntent.getService(this, 0, Intent(this, CleanUpService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
            ),
        ),
        since = startedAt,
    )

    private fun doneNotification(search: CopySearch): Notification {
        val spare = search.groups.spare
        return SonaNotifications.builder(this, SonaNotificationChannel.CLEAN_UP)
            .setContentTitle(getString(R.string.clean_up_done_title))
            .setContentText(
                if (spare.isEmpty()) {
                    getString(R.string.clean_up_no_copies)
                } else {
                    resources.getQuantityString(R.plurals.clean_up_done_found, spare.size, spare.size, formatFileSize(spare.sumOf { it.sizeBytes }))
                },
            )
            .setAutoCancel(true)
            .build()
    }

    companion object {
        /** Looks for copies, in the background - no-op while it already does. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, CleanUpService::class.java))
        }
    }
}

/** How far the search is, in whole percent - never all of it before it is over. */
internal val CopySearch.percent: Int get() = if (total == 0) 0 else (done * 100 / total).coerceAtMost(99)

/** What the search is doing now: which of its files it is at, once it knows how many there are. */
internal fun CopySearch.stepText(context: Context): String =
    if (total == 0) context.getString(R.string.clean_up_searching) else context.getString(R.string.clean_up_checked_of, done, total)

/** How long the search still takes, roughly - null while it cannot tell. */
internal fun CopySearch.timeLeftText(context: Context): String? = secondsLeft?.let { seconds ->
    if (seconds < 60) {
        context.getString(R.string.clean_up_less_than_minute_left)
    } else {
        ((seconds + 59) / 60).let { minutes -> context.resources.getQuantityString(R.plurals.clean_up_minutes_left, minutes, minutes) }
    }
}
