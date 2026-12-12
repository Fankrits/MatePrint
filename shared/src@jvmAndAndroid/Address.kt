package com.fankrits.mateprint

import java.net.URI

/** A printer address as a person types it, taken apart. [host] has no brackets even for IPv6. */
internal class IppAddress(val host: String, val port: Int, val path: String)

private val schemeRe = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://")
private val hostRe = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
private val ipv6Re = Regex("[0-9A-Fa-f:.]+")
private val pathRe = Regex("[A-Za-z0-9._~%/-]+")

private fun badAddress() = IllegalArgumentException(tr("That doesn't look like an address. Use an IP address like 192.168.1.20, or a name like printer.local."))

/**
 * "192.168.1.20", "host:631", "[fe80::1]:631", " ipp://host/ipp/lp " and "http://host" are all accepted.
 * Anything else throws [IllegalArgumentException] with a sentence a person can act on, before the network is touched.
 * ponytail: no ipps:// (the sending code speaks plain IPP), no IPv6 zone ids (fe80::1%en0).
 */
internal fun parseAddress(input: String): IppAddress {
    var a = input.trim()
    schemeRe.find(a)?.let { m ->
        when (m.groupValues[1].lowercase()) {
            "ipp", "http" -> Unit
            "ipps", "https" -> throw IllegalArgumentException(tr("Encrypted addresses (ipps://, https://) aren't supported yet. Use the printer's plain address, like 192.168.1.20."))
            else -> throw badAddress()
        }
        a = a.substring(m.value.length)
    }
    val hostPort = a.substringBefore('/')
    val path = a.substringAfter('/', "").trim('/').ifEmpty { "ipp/print" }
    val host: String
    val portText: String?
    if (hostPort.startsWith("[")) {
        val end = hostPort.indexOf(']')
        if (end < 0) throw badAddress()
        host = hostPort.substring(1, end)
        val rest = hostPort.substring(end + 1)
        if (rest.isNotEmpty() && !rest.startsWith(":")) throw badAddress()
        portText = if (rest.isEmpty()) null else rest.substring(1)
        if (!ipv6Re.matches(host) || ':' !in host) throw badAddress()
    } else {
        host = hostPort.substringBefore(':')
        portText = if (':' in hostPort) hostPort.substringAfter(':') else null
        if (!hostRe.matches(host)) throw badAddress()
    }
    val port = if (portText == null) 631 else portText.toIntOrNull()?.takeIf { it in 1..65535 }
        ?: throw IllegalArgumentException(tr("The port must be a number from 1 to 65535."))
    if (!pathRe.matches(path)) throw badAddress()
    return IppAddress(host.lowercase(), port, path)
}

/** "192.168.1.20", "192.168.1.20:8631" or "host/ipp/lp": the shortest address [ippUri] turns back into the same URI. Brackets mark IPv6. */
internal fun ippAddress(host: String, port: Int, path: String): String {
    val rp = path.trim('/')
    val h = if (':' in host && !host.startsWith("[")) "[$host]" else host
    return h + (if (port != 631) ":$port" else "") + (if (rp.isNotEmpty() && rp != "ipp/print") "/$rp" else "")
}

/** Every spelling of one printer's address becomes the same text, so it can be its id: no scheme, no default port or path, lower case. */
internal fun normalizeAddress(input: String): String = parseAddress(input).let { ippAddress(it.host, it.port, it.path) }

/** "192.168.1.20", "host:631" or a full "ipp://host:631/ipp/print" all become the same kind of URI. */
fun ippUri(address: String): URI = parseAddress(address).let { URI("ipp", null, it.host, it.port, "/${it.path}", null, null) }
