package dev.bintier.android

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 列出可给另一台设备访问的本机 IPv4 地址：只保留当前 EasyTier 虚拟局域网网段内、
 * 经隧道接口分配的地址，Wi-Fi / 蜂窝地址不作为共享入口。
 */
object RemoteShareNetwork {
    fun localIpv4Addresses(scope: RemoteLanScope? = null): List<RemoteShareAddress> {
        if (scope == null) return emptyList()
        val found = mutableListOf<RemoteShareAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback) continue
                val addresses = network.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address !is Inet4Address) continue
                    if (address.isLoopbackAddress || address.isLinkLocalAddress) continue
                    if (!scope.contains(address)) continue
                    found += RemoteShareAddress(network.name, address.hostAddress.orEmpty())
                }
            }
        }
        return found
            .filter { it.ip.isNotBlank() }
            .distinctBy { it.ip }
            .sortedWith(
                compareBy<RemoteShareAddress>(
                    { interfacePriority(it.interfaceName) },
                    { it.interfaceName },
                    { it.ip },
                ),
            )
    }

    private fun interfacePriority(name: String): Int {
        val lower = name.lowercase()
        return when {
            "tun" in lower || "easytier" in lower || "wg" in lower || "ppp" in lower -> 0
            "wlan" in lower || "wifi" in lower || "swlan" in lower -> 1
            "eth" in lower -> 2
            "rmnet" in lower || "ccmni" in lower || "wwan" in lower || "pdp" in lower -> 4
            else -> 3
        }
    }
}
