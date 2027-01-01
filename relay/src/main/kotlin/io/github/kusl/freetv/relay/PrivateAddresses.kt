package io.github.kusl.freetv.relay

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

internal fun InetAddress.isPrivate(): Boolean {
    if (isLoopbackAddress || isAnyLocalAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return true
    }
    val first = address[0].toInt() and 0xFF
    val second = address[1].toInt() and 0xFF
    return when (this) {
        is Inet4Address -> first == 100 && second in 64..127
        is Inet6Address -> first and 0xFE == 0xFC
        else -> false
    }
}
