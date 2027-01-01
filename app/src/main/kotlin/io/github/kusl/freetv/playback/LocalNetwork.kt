package io.github.kusl.freetv.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

internal object LocalNetwork {
    private val privateHost = Regex("""10\..+|192\.168\..+|172\.(1[6-9]|2\d|3[01])\..+|169\.254\..+|.+\.local|[^.:]+""")
    private val preferredInterfaces = listOf("wlan", "eth", "swlan", "ap")
    private val ignoredInterfaces = listOf("rmnet", "ccmni", "tun", "ppp", "ipsec", "dummy", "p2p")

    val permission: String?
        get() = if (Build.VERSION.SDK_INT >= 37) Manifest.permission.ACCESS_LOCAL_NETWORK else null

    fun isAllowed(context: Context): Boolean = permission?.let {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    } ?: true

    fun isLocal(url: String): Boolean = url.toHttpUrlOrNull()?.host?.let(privateHost::matches) == true

    fun address(): InetAddress? = NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty()
        .filter { network -> network.isUp && !network.isLoopback && ignoredInterfaces.none(network.name::startsWith) }
        .sortedBy { network ->
            preferredInterfaces.indexOfFirst(network.name::startsWith).let { if (it < 0) Int.MAX_VALUE else it }
        }
        .flatMap { it.inetAddresses.asSequence() }
        .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
}
