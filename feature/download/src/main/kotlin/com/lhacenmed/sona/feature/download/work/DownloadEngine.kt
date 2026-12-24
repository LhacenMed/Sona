package com.lhacenmed.sona.feature.download.work

import android.content.Context
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.network.NetworkMonitor
import com.lhacenmed.sona.core.database.dao.DownloadDao
import com.lhacenmed.sona.core.datastore.DownloadSettings
import com.lhacenmed.sona.feature.download.DownloadQueue
import com.lhacenmed.sona.feature.download.DownloadRunner
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How soon what waits for the connection is looked at again, should the connection be back before anyone saw it go. */
private const val CONNECTION_RECHECK_MILLIS = 5_000L

/** How long the worker gives the engine to begin what is queued, before it takes its network for gone. */
private const val BEGIN_MILLIS = 30_000L

/** What the downloads queued wait for, while they cannot run. */
internal enum class NetworkWait { CONNECTION, WIFI }

/** What downloads wait for on the network as it is, [wifiOnly] keeping them off mobile data - null where they can run. */
internal fun networkWaitOf(isOnline: Boolean, isOffMobileData: Boolean, wifiOnly: Boolean): NetworkWait? = when {
    !isOnline -> NetworkWait.CONNECTION
    wifiOnly && !isOffMobileData -> NetworkWait.WIFI
    else -> null
}

/**
 * Runs the [DownloadQueue] in the app itself, the moment something is queued and the network the settings allow is there - never
 * waiting for Android to start a job, which some phones put off for good - and stops it as that network goes. While it works,
 * [DownloadService] keeps the app running, whatever is on the screen; [DownloadWorker] is there for when the app is not.
 */
@Singleton
class DownloadEngine @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val queue: DownloadQueue,
    private val runner: DownloadRunner,
    private val dao: DownloadDao,
    private val settings: DownloadSettings,
    networkMonitor: NetworkMonitor,
    @ApplicationScope scope: CoroutineScope,
) {
    private val waits: Flow<NetworkWait?> = combine(networkMonitor.isOnline, networkMonitor.isOffMobileData, settings.preferences.flow) { isOnline, isOffMobileData, preferences ->
        networkWaitOf(isOnline, isOffMobileData, preferences.wifiOnly)
    }.distinctUntilChanged()

    /** What the queue waits for on the network now - null while it can run. */
    internal val networkWait: StateFlow<NetworkWait?> = waits.stateIn(scope, SharingStarted.Eagerly, null)

    private val _isWorking = MutableStateFlow(false)

    /** Whether downloads are being run. */
    internal val isWorking: StateFlow<Boolean> = _isWorking.asStateFlow()

    init {
        scope.launch {
            waits.collectLatest { wait ->
                while (wait != NetworkWait.CONNECTION) {
                    val waitsForConnection = work(onlyStartedNow = wait == NetworkWait.WIFI)
                    val nextStartAt = dao.nextStartAt(System.currentTimeMillis())
                    nextStartAt?.let { DownloadWork.startAt(context, it, settings.preferences.value) }
                    val idleMillis = when {
                        waitsForConnection -> CONNECTION_RECHECK_MILLIS
                        nextStartAt != null -> (nextStartAt - System.currentTimeMillis()).coerceAtLeast(0)
                        else -> null
                    }
                    if (idleMillis == null) queue.changes.receive() else withTimeoutOrNull(idleMillis.milliseconds) { queue.changes.receive() }
                }
            }
        }
        // The worker waits for the network the settings ask for: asked for another, it waits for that one.
        scope.launch {
            settings.preferences.flow.map { it.wifiOnly }.distinctUntilChanged().drop(1).collect { if (hasWork()) DownloadWork.start(context, settings.preferences.value) }
        }
    }

    /**
     * Runs what is queued - or, [onlyStartedNow], what of it the user had start at once - until nothing is left that can start now.
     * Whether any of it waits for the connection to come back.
     */
    private suspend fun work(onlyStartedNow: Boolean): Boolean {
        if (if (onlyStartedNow) queue.waitingStartedNow(except = emptySet()).isEmpty() else !hasWork()) return false
        _isWorking.value = true
        try {
            DownloadService.start(context)
            return coroutineScope {
                val notifications = launch { DownloadNotifications.follow(context, queue.running) }
                try {
                    runner.runQueue(onlyStartedNow)
                } finally {
                    notifications.cancel()
                }
            }
        } finally {
            _isWorking.value = false
        }
    }

    private suspend fun hasWork(): Boolean = dao.nextToRun(emptyList(), System.currentTimeMillis(), limit = 1).isNotEmpty()

    /** Has what is queued run, and returns once none of it can run any further. Whether some is left, its network not there. */
    internal suspend fun drain(): Boolean {
        queue.changes.trySend(Unit)
        while (hasWork()) {
            withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { isWorking.first { it } } ?: return true
            isWorking.first { !it }
        }
        return false
    }
}
