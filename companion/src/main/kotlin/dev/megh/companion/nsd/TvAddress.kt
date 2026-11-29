package dev.megh.companion.nsd

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/** Which of a TV's advertised addresses the phone connects to. */
object TvAddress {

    /**
     * IPv4 first (what home Wi-Fi reliably routes), then a routable IPv6
     * address. Link-local IPv6 (fe80::) is left out: it needs a zone id
     * (`%wlan0`) that Android's HTTPS stack can't put in a URL.
     */
    fun pick(addresses: List<InetAddress>): InetAddress? =
        addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: addresses.firstOrNull {
                it is Inet6Address && !it.isLinkLocalAddress && !it.isLoopbackAddress
            }

    private val IPV4_WITH_PORT = Regex("""(\d{1,3}(?:\.\d{1,3}){3}):(\d{1,5})""")
    private val IPV6_WITH_PORT = Regex("""\[([0-9A-Fa-f:.]+)]:(\d{1,5})""")

    /**
     * The address typed from the TV's pairing screen, for when discovery
     * can't see the TV (emulators behind NAT, routers that block mDNS).
     * Accepts `192.168.1.20:41234` or `[2001:db8::5]:41234`; IP literals
     * only, so parsing never does a DNS lookup. Null if malformed.
     */
    fun parseManual(input: String): DiscoveredTv? {
        val text = input.trim()
        IPV4_WITH_PORT.matchEntire(text)?.let { m ->
            val (host, port) = m.destructured
            if (host.split('.').any { it.toInt() > 255 }) return null
            return manual(host, host, port)
        }
        IPV6_WITH_PORT.matchEntire(text)?.let { m ->
            val (host, port) = m.destructured
            val address = try {
                InetAddress.getByName(host) as? Inet6Address ?: return null
            } catch (_: Exception) {
                return null
            }
            if (address.isLinkLocalAddress) return null
            return manual(text.substringBeforeLast(':'), urlHost(address), port)
        }
        return null
    }

    private fun manual(shown: String, urlHost: String, port: String): DiscoveredTv? {
        val p = port.toInt()
        if (p !in 1..65535) return null
        return DiscoveredTv("TV at $shown:$p", urlHost, p)
    }

    /** Host part of a URL: IPv6 literals go in brackets, without a zone id. */
    fun urlHost(address: InetAddress): String = when (address) {
        is Inet6Address -> "[${address.hostAddress!!.substringBefore('%')}]"
        else -> address.hostAddress!!
    }
}
