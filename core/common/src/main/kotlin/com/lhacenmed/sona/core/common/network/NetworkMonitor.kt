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

    /** The networks validated for internet access, each with what using it costs. */
    private val networks: Flow<Map<Network, NetworkCost>> = validatedNetworks().shareIn(scope, SharingStarted.Eagerly, replay = 1)

    /**
     * Online now, and every change after - followed for as long as the app runs, so its value is always
     * the current answer and every collector shares the one callback.
     */
    val isOnline: StateFlow<Boolean> = networks.map { it.isNotEmpty() }
        .stateIn(scope, SharingStarted.Eagerly, context.isNetworkOnline())

    /** Whether a network that costs nothing by the megabyte is up - Wi-Fi, mostly - for what is better left until one is. */
    val isUnmetered: StateFlow<Boolean> = networks.map { networks -> networks.any { it.value.isUnmetered } }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /**
     * Whether a network other than mobile data is up - Wi-Fi, mostly, metered or not: what someone who keeps something off their
     * mobile data means. A hotspot's Wi-Fi is often metered, and Wi-Fi all the same.
     */
    val isOffMobileData: StateFlow<Boolean> = networks.map { networks -> networks.any { !it.value.isMobileData } }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** What the banner over every screen says of [isOnline] - see [asNetworkBanner]. */
    val banner: StateFlow<NetworkBanner> = isOnline.asNetworkBanner()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), NetworkBanner.Hidden)

    private fun validatedNetworks(): Flow<Map<Network, NetworkCost>> = callbackFlow {
        val validated = mutableMapOf<Network, NetworkCost>()
        connectivityManager.activeNetwork?.let { network ->
            val capabilities = connectivityManager.getNetworkCapabilities(network)
            if (capabilities != null && capabilities.isValidatedInternet()) validated[network] = capabilities.cost()
        }
        trySend(validated.toMap())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.isValidatedInternet()) validated[network] = capabilities.cost() else validated -= network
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

/** What using a network costs its user. */
private data class NetworkCost(val isUnmetered: Boolean, val isMobileData: Boolean)

private fun NetworkCapabilities.cost(): NetworkCost {
    val isWifiOrWired = hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    return NetworkCost(
        isUnmetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        // A VPN that does not say what it runs over may run over mobile data: the network beneath it is counted on its own.
        isMobileData = hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) || (hasTransport(NetworkCapabilities.TRANSPORT_VPN) && !isWifiOrWired),
    )
}
