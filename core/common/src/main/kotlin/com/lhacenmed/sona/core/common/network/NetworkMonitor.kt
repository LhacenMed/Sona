package com.lhacenmed.sona.core.common.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.lhacenmed.sona.core.common.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn

/**
 * Whether the device can reach the internet - ArchiveTune's `NetworkMonitor`, one for the whole app.
 *
 * Online means some network is validated for internet access, not merely connected: a captive-portal
 * Wi-Fi reads as offline until it is signed into. Every network that carries internet is followed on
 * its own, so losing Wi-Fi while mobile data is still validated never reads as going offline.
 */
@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    private val connectivityManager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))

    /** The networks validated for internet access, each with whether it is unmetered. */
    private val networks: Flow<Map<Network, Boolean>> = validatedNetworks().shareIn(scope, SharingStarted.Eagerly, replay = 1)

    /**
     * Online now, and every change after - followed for as long as the app runs, so its value is always
     * the current answer and every collector shares the one callback.
     */
    val isOnline: StateFlow<Boolean> = networks.map { it.isNotEmpty() }
        .stateIn(scope, SharingStarted.Eagerly, context.isNetworkOnline())

    /** Whether a network that costs nothing by the megabyte is up - Wi-Fi, mostly - for what is better left until one is. */
    val isUnmetered: StateFlow<Boolean> = networks.map { networks -> networks.any { it.value } }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** What the banner over every screen says of [isOnline] - see [asNetworkBanner]. */
    val banner: StateFlow<NetworkBanner> = isOnline.asNetworkBanner()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), NetworkBanner.Hidden)

    private fun validatedNetworks(): Flow<Map<Network, Boolean>> = callbackFlow {
        val validated = mutableMapOf<Network, Boolean>()
        connectivityManager.activeNetwork?.let { network ->
            val capabilities = connectivityManager.getNetworkCapabilities(network)
            if (capabilities.isValidatedInternet()) validated[network] = capabilities.isUnmetered()
        }
        trySend(validated.toMap())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.isValidatedInternet()) validated[network] = capabilities.isUnmetered() else validated -= network
                trySend(validated.toMap())
            }

            override fun onLost(network: Network) {
                validated -= network
                trySend(validated.toMap())
            }
        }
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        connectivityManager.registerNetworkCallback(request, callback)
        awaitClose { runCatching { connectivityManager.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()
}

/** Whether a validated network is up at this moment - for a one-off question asked outside any flow. */
fun Context.isNetworkOnline(): Boolean {
    val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return false
    return connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork).isValidatedInternet()
}

private fun NetworkCapabilities?.isValidatedInternet(): Boolean =
    this?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

private fun NetworkCapabilities?.isUnmetered(): Boolean =
    this?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
