package com.lhacenmed.sona.core.common.network

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** What the connection banner shows - ArchiveTune's `NetworkBannerUiState`. */
sealed interface NetworkBanner {
    data object Hidden : NetworkBanner

    data object Offline : NetworkBanner

    data object BackOnline : NetworkBanner
}

/** How long going offline must last before it is said, so a blip between networks never is. */
private const val OFFLINE_DEBOUNCE_MILLIS = 750L
private const val OFFLINE_SHOWN_MILLIS = 3_000L
private const val BACK_ONLINE_SHOWN_MILLIS = 2_500L

/**
 * The banner for a connection going up and down - ArchiveTune's `asNetworkBannerUiState`: going offline is
 * said once it has lasted a moment, then the banner goes; coming back is said only after going offline was.
 * Starting online says nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Boolean>.asNetworkBanner(): Flow<NetworkBanner> {
    var hasShownOffline = false
    return distinctUntilChanged().transformLatest { isOnline ->
        when {
            !isOnline -> {
                delay(OFFLINE_DEBOUNCE_MILLIS.milliseconds)
                hasShownOffline = true
                emit(NetworkBanner.Offline)
                delay(OFFLINE_SHOWN_MILLIS.milliseconds)
                emit(NetworkBanner.Hidden)
            }
            hasShownOffline -> {
                hasShownOffline = false
                emit(NetworkBanner.BackOnline)
                delay(BACK_ONLINE_SHOWN_MILLIS.milliseconds)
                emit(NetworkBanner.Hidden)
            }
            else -> emit(NetworkBanner.Hidden)
        }
    }
}
