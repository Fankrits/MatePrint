package com.fankrits.mateprint

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.jmdns.JmDNS

/** Android has to hold a multicast lock to hear mDNS replies; MainActivity swaps this for the real one. */
var multicastLock: () -> AutoCloseable = { AutoCloseable {} }

/** The shortest address [ippUri] turns back into the printer's URI: "192.168.1.20", "192.168.1.20:8631" or "host/ipp/lp". */
internal fun ippAddress(host: String, port: Int, path: String): String {
    val rp = path.trim('/')
    return host + (if (port != 631) ":$port" else "") + (if (rp.isNotEmpty() && rp != "ipp/print") "/$rp" else "")
}

/** Asks every Wi-Fi / Ethernet interface for `_ipp._tcp` services. ponytail: IPv4 only, 3 s listen; add IPv6 / `_ipps` if a printer shows up missing. */
internal suspend fun discoverIpp(): List<Found> = withContext(Dispatchers.IO) {
    val ips = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
    }.getOrDefault(emptyList())
    runCatching { multicastLock() }.getOrNull().use {
        coroutineScope {
            ips.map { ip ->
                async {
                    runCatching {
                        JmDNS.create(ip).use { dns ->
                            dns.list("_ipp._tcp.local.", 3_000).mapNotNull { s ->
                                val host = s.inet4Addresses.firstOrNull()?.hostAddress ?: return@mapNotNull null
                                Found(s.name, ippAddress(host, s.port, s.getPropertyString("rp") ?: ""))
                            }
                        }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten().distinctBy { it.address }
        }
    }
}
