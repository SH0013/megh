package dev.megh.core.net

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What the TV's QR code carries: `megh://pair?host=…&port=…&fp=…&code=…`.
 * Scanning it replaces typing the address and comparing the fingerprint.
 *
 * A link can come from anywhere, not just a TV's screen, and pairing sends a
 * Drive token to [host]. So only private-network hosts parse, and the phone
 * must still ask the user to confirm before connecting.
 */
data class PairingLink(
    /** URL-ready host: IPv4, or IPv6 in brackets. */
    val host: String,
    val port: Int,
    /** SHA-256 certificate fingerprint, grouped uppercase hex ("A3:F1:…"). */
    val fingerprint: String,
    /** The 6-digit pairing code. */
    val code: String,
) {
    /** Compact form for the QR code: fewer characters make a scannable code at a distance. */
    fun encode(): String = "megh://pair?host=${enc(host)}&port=$port&fp=${fingerprint.replace(":", "")}&code=$code"

    companion object {
        private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        private val IPV6 = Regex("""\[[0-9A-Fa-f:]+]""")
        private val FINGERPRINT = Regex("[0-9A-Fa-f]{64}")
        private val CODE = Regex("\\d{6}")

        /** Null unless [link] is a well-formed Megh link to a private-network address. */
        fun parse(link: String): PairingLink? {
            val uri = try {
                URI(link.trim())
            } catch (_: Exception) {
                return null
            }
            if (uri.scheme != "megh" || uri.host != "pair") return null
            val params = uri.rawQuery.orEmpty().split('&').mapNotNull { pair ->
                val i = pair.indexOf('=')
                if (i <= 0) null else pair.substring(0, i) to dec(pair.substring(i + 1))
            }.toMap()
            val host = params["host"]?.takeIf(::isPrivateHost) ?: return null
            val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val fp = params["fp"]?.takeIf(FINGERPRINT::matches) ?: return null
            val code = params["code"]?.takeIf(CODE::matches) ?: return null
            return PairingLink(host, port, fp.uppercase().chunked(2).joinToString(":"), code)
        }

        /**
         * IPv4 10/8, 172.16/12, 192.168/16, 169.254/16, or IPv6 unique-local
         * fc00::/7. IP literals only, so parsing never does a DNS lookup.
         */
        fun isPrivateHost(host: String): Boolean {
            if (IPV4.matches(host)) {
                val p = host.split('.').map { it.toInt() }
                if (p.any { it > 255 }) return false
                return p[0] == 10 ||
                    (p[0] == 172 && p[1] in 16..31) ||
                    (p[0] == 192 && p[1] == 168) ||
                    (p[0] == 169 && p[1] == 254)
            }
            if (IPV6.matches(host)) {
                val first = host.removePrefix("[").substringBefore(':').lowercase()
                return first.length == 4 && (first.startsWith("fc") || first.startsWith("fd"))
            }
            return false
        }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        private fun dec(s: String) = try {
            URLDecoder.decode(s, "UTF-8")
        } catch (_: Exception) {
            ""
        }
    }
}
