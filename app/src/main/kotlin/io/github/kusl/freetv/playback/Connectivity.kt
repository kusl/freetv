package io.github.kusl.freetv.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import io.github.kusl.freetv.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class Connectivity(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val mutable = MutableStateFlow(manager.activeNetwork != null)
    val online: StateFlow<Boolean> = mutable

    private var description = describe(manager.activeNetwork?.let(manager::getNetworkCapabilities))

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) =
            update(networkCapabilities)

        override fun onLost(network: Network) = update(null)
    }

    init {
        AppLog.info("Network", "Connection: $description")
        manager.registerDefaultNetworkCallback(callback)
    }

    private fun update(capabilities: NetworkCapabilities?) {
        mutable.value = capabilities != null
        val current = describe(capabilities)
        if (current != description) AppLog.info("Network", "Connection changed from $description to $current")
        description = current
    }

    private fun describe(capabilities: NetworkCapabilities?): String =
        transports.filterKeys { capabilities?.hasTransport(it) == true }.values.joinToString(" and ").ifEmpty { "none" }

    private companion object {
        val transports = mapOf(
            NetworkCapabilities.TRANSPORT_VPN to "VPN",
            NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
            NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet",
            NetworkCapabilities.TRANSPORT_CELLULAR to "mobile data",
            NetworkCapabilities.TRANSPORT_BLUETOOTH to "Bluetooth",
        )
    }
}
