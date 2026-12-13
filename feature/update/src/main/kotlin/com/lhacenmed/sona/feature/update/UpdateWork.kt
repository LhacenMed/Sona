package com.lhacenmed.sona.feature.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.lhacenmed.sona.feature.update.notification.UpdateCheckWorker
import java.util.concurrent.TimeUnit

/**
 * The update work done while the app is closed, and the one place it is scheduled: looking for a new version
 * every [CHECK_INTERVAL_HOURS] or once pushed ([UpdateCheckWorker]), and delivering one found ([UpdateDeliveryWorker]). Each
 * has one name, so it is never queued twice, and survives the app being closed and the device restarting.
 */
object UpdateWork {
    private const val CHECK_WORK = "update_check_work"
    private const val CHECK_NOW_WORK = "update_check_now_work"
    private const val DELIVERY_WORK = "update_delivery_work"

    private const val CHECK_INTERVAL_HOURS = 6L
    private const val CHECK_FLEX_MINUTES = 30L

    /** How long a delivery that could not finish waits before its next attempt - longer by as much each time. */
    private const val DELIVERY_RETRY_MINUTES = 10L

    /** Keeps the background check scheduled while [isWanted] - updates installed by themselves, or announced. */
    fun followChecks(context: Context, isWanted: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (!isWanted) {
            workManager.cancelUniqueWork(CHECK_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
            CHECK_INTERVAL_HOURS, TimeUnit.HOURS,
            CHECK_FLEX_MINUTES, TimeUnit.MINUTES,
        ).setConstraints(
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
        ).build()
        workManager.enqueueUniquePeriodicWork(CHECK_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Checks once, as soon as there is a connection - a new version pushed, see `UpdatePush`. */
    fun checkNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(CHECK_NOW_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * Delivers the newest update - on Wi-Fi, or any network that costs nothing, unless [usesMobileData] - expedited,
     * so a phone short of memory does not end it first. One under way stands, as it delivers whatever is newest; one
     * only waiting to try again starts now. [replacing] even one under way is for a connection newly allowed or
     * refused, which it must start again to follow.
     */
    fun deliver(context: Context, usesMobileData: Boolean, replacing: Boolean = false) {
        val workManager = WorkManager.getInstance(context)
        val isUnderWay = runCatching {
            workManager.getWorkInfosForUniqueWork(DELIVERY_WORK).get().any { it.state == WorkInfo.State.RUNNING }
        }.getOrDefault(false)
        val request = OneTimeWorkRequestBuilder<UpdateDeliveryWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (usesMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.LINEAR, DELIVERY_RETRY_MINUTES, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniqueWork(
            DELIVERY_WORK,
            if (replacing || !isUnderWay) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelDelivery(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(DELIVERY_WORK)
    }
}
