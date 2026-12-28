package dev.midonav.core.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Observes network connectivity and, importantly, distinguishes Wi-Fi from
 * metered mobile data so MidoNav can honour the user's "download on Wi-Fi only"
 * preference (required by section 6 / 23 of the spec).
 */
data class ConnectivityState(
    val available: Boolean,
    val isWifi: Boolean,
    val isMetered: Boolean,
)

class ConnectivityMonitor(private val context: Context) {

    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun observe(): Flow<ConnectivityState> = callbackFlow {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        // Declared before the callback: local functions must precede their uses.
        fun emitCurrent() {
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            val available = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            val isMetered = caps?.let { !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) } ?: true
            trySend(ConnectivityState(available, isWifi, isMetered && available))
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = emitCurrent()
            override fun onLost(network: Network) = emitCurrent()
            override fun onCapabilitiesChanged(
                network: Network,
                caps: NetworkCapabilities,
            ) = emitCurrent()
        }

        cm.registerNetworkCallback(request, callback)
        emitCurrent()
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }

    /** One-shot check used before a download. */
    fun current(): ConnectivityState {
        val active = cm.activeNetwork ?: return ConnectivityState(false, false, true)
        val caps = cm.getNetworkCapabilities(active) ?: return ConnectivityState(false, false, true)
        val available = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return ConnectivityState(available, isWifi, isMetered && available)
    }
}
