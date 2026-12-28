package dev.megh.core.auth

import okio.ByteString.Companion.encodeUtf8
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.BindException
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

/** One private-network sign-in. Only the TV has the private key and PKCE verifier. */
class DirectLink(
    address: Inet4Address,
    private val signIn: LinkSignIn,
    page: String,
    private val session: LinkSession = signIn.directSession(),
) : Closeable {
    private val verifier = LinkCrypto.base64Url(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private val challenge = LinkCrypto.base64Url(verifier.encodeUtf8().sha256().toByteArray())
    private val key = LinkCrypto.base64Url(LinkCrypto.rawPublicKey(session.keys))
    private val server = ServerSocket().apply {
        reuseAddress = true
        soTimeout = 1000
        try {
            bind(InetSocketAddress(address, PORT), 4)
        } catch (_: BindException) {
            bind(InetSocketAddress(address, 0), 4)
        }
    }
    private val host = "${address.hostAddress}:${server.localPort}"
    val browserAddress = "http://$host/${session.code}"
    val laptopCode = if (server.localPort == PORT) addressPrefix(address)?.plus(session.code) else null
    val qrUrl = "$page?v=direct2#tv=$host&key=$key&challenge=$challenge"

    override fun close() = server.close()

    /** Serve one bounded request. The caller checks cancellation and expiry between requests. */
    fun poll(): LinkPoll {
        val socket = try { server.accept() } catch (_: java.net.SocketTimeoutException) { return LinkPoll.Pending }
        return socket.use { client ->
            if (!client.inetAddress.isSiteLocalAddress && !client.inetAddress.isLoopbackAddress) return LinkPoll.Pending
            client.soTimeout = 2000
            val path = try { request(client) } catch (_: IOException) { null }
            if (path == null) return LinkPoll.Pending
            if (path == "/favicon.ico") {
                reply(client, "404 Not Found", "")
                return LinkPoll.Pending
            }
            if (path == "/finish") {
                reply(client, "200 OK", FINISH)
                return LinkPoll.Pending
            }
            val supplied = path.substringBefore('?').trim('/').replace("-", "")
            if (supplied.equals(session.code, ignoreCase = true) || supplied.equals(laptopCode, ignoreCase = true)) {
                reply(client, "302 Found", "Open Megh sign-in", "Location: $qrUrl\r\n")
                return LinkPoll.Pending
            }
            val message = path.takeIf { it.startsWith("/receive/") }?.removePrefix("/receive/")
                ?.let { LinkCrypto.fromBase64Url(it) }?.toString(Charsets.UTF_8)
            if (message == null) {
                reply(client, "400 Bad Request", "Check the full address on the TV, including the letters after the slash.")
                return LinkPoll.Pending
            }
            val result = try {
                signIn.directExchange(session, message, verifier)
            } catch (e: IOException) {
                reply(client, "502 Bad Gateway", "Google sign-in was not completed. Start again on the TV.")
                throw e
            }
            if (result == LinkPoll.Pending) {
                reply(client, "400 Bad Request", "This response does not match the current TV session. Scan the current QR code.")
            } else {
                close()
                reply(client, "200 OK", if (result is LinkPoll.Granted) "Google sign-in complete. Check your TV."
                    else "Drive access was missing. Start again on your TV.")
            }
            result
        }
    }

    private fun request(client: Socket): String? {
        val input = client.getInputStream().buffered()
        val end = System.nanoTime() + 2_000_000_000L
        val headers = StringBuilder()
        while (headers.length < 8192 && System.nanoTime() < end) {
            val b = input.read()
            if (b < 0) return null
            headers.append(b.toChar())
            if (b == 10 && headers.endsWith("\r\n\r\n")) {
                val lines = headers.toString().split("\r\n")
                if (!lines.any { it.equals("Host: $host", ignoreCase = true) }) return null
                val first = lines.first().split(' ')
                if (first.first() == "GET") return first.getOrNull(1)
                if (first.first() != "POST" || first.getOrNull(1) != "/complete") return null
                if (!lines.any { it.equals("Origin: http://$host", ignoreCase = true) }) return null
                val length = lines.singleOrNull { it.startsWith("Content-Length:", true) }
                    ?.substringAfter(':')?.trim()?.toIntOrNull()?.takeIf { it in 1..4096 } ?: return null
                val bytes = ByteArray(length)
                var used = 0
                while (used < length && System.nanoTime() < end) {
                    val count = input.read(bytes, used, length - used)
                    if (count <= 0) return null
                    used += count
                }
                return if (used == length) "/receive/" + String(bytes, Charsets.US_ASCII) else null
            }
        }
        return null
    }

    internal companion object {
        const val PORT = 8787

        // The browser derives only the private LAN address. The eight random
        // characters identifying the session go directly to that address.
        fun addressPrefix(address: Inet4Address): String? {
            val (a, b, c, d) = address.address.map { it.toInt() and 255 }
            val compact = when {
                a == 10 && b == 0 && c == 0 -> d
                a == 192 && b == 168 && c <= 1 -> 256 + c * 256 + d
                else -> null
            }
            var value = compact ?: when {
                a == 10 -> (b * 256 + c) * 256 + d
                a == 172 && b in 16..31 -> 16777216 + ((b - 16) * 256 + c) * 256 + d
                a == 192 && b == 168 -> 17825792 + c * 256 + d
                else -> return null
            }
            val alphabet = LinkSignIn.ALPHABET
            return buildString {
                repeat(if (compact == null) 5 else 2) {
                    append(alphabet[value % alphabet.length])
                    value /= alphabet.length
                }
            }.reversed()
        }
        // The URL fragment stays in the browser. Post the encrypted envelope from this same origin.
        const val FINISH = """
            <span id="result">Connecting to your TV...</span>
            <script>
            (async function () {
              const output = document.getElementById("result");
              const data = location.hash.slice(1);
              history.replaceState(null, "", "/finish");
              if (!data) {
                output.textContent = "Return to the Google sign-in tab and choose Send to TV.";
                return;
              }
              try {
                const response = await fetch("/complete", {method:"POST", body:data, cache:"no-store"});
                const html = new DOMParser().parseFromString(await response.text(), "text/html");
                output.textContent = html.body.textContent.replace(/^Megh/, "");
              } catch {
                output.textContent = "Check the TV for confirmation. If it is still waiting, go back and tap Send to TV.";
              }
            })();
            </script>
        """
    }

    private fun reply(client: Socket, status: String, text: String, extra: String = "") {
        val body = "<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'>" +
            "<title>Megh</title><body style='background:black;color:white;font:20px system-ui;padding:10%'>Megh<br><br>$text"
        val response = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n$extra\r\n$body"
        try { client.getOutputStream().write(response.toByteArray()) } catch (_: IOException) {
            // A disconnected browser must not discard an already completed account exchange.
        }
    }
}
