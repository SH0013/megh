package dev.megh.tv.net

import dev.megh.core.net.PairingRequest
import dev.megh.core.net.PairingResponse
import fi.iki.elonen.NanoHTTPD
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import javax.net.ssl.SSLServerSocketFactory

/**
 * LAN-only TLS pairing server. Serves exactly one endpoint: POST /pair.
 *
 * The retired LAN pairing (docs/AUTH-PROTOCOL.md, in git history). Security:
 * - pairing code: 6 digits, single-use, 5-minute TTL (enforced by caller too)
 * - constant-time code comparison
 * - 3 wrong attempts invalidate the code (user must restart pairing on TV);
 *   checked under a lock, because NanoHTTPD serves each connection on its own
 *   thread and parallel guesses must not slip past the limit
 *
 * Listens on all interfaces (IPv4 and IPv6) on a port the OS picks; read the
 * real port from [getListeningPort] after [start]. Picking one interface
 * address breaks on TVs where the first one found is Wi-Fi Direct, Ethernet
 * or a VPN rather than the Wi-Fi the phone is on.
 */
class PairingServer(
    sslSocketFactory: SSLServerSocketFactory,
    pairingCode: String,
    private val expiresAtMillis: Long,
    private val listener: Listener,
) : NanoHTTPD(null, 0) {

    interface Listener {
        fun onPaired(request: PairingRequest)
        fun onCodeInvalidated()
    }

    private val expectedCode = pairingCode.toByteArray(Charsets.UTF_8)
    private var failures = 0
    private var consumed = false
    private val json = Json { ignoreUnknownKeys = true }

    init {
        makeSecure(sslSocketFactory, null)
    }

    override fun serve(session: IHTTPSession): Response {
        if (session.method != Method.POST || session.uri != "/pair") {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found")
        }
        val body = readBody(session)
            ?: return jsonResponse(Response.Status.BAD_REQUEST, PairingResponse(false, "empty body"))
        val request = try {
            json.decodeFromString(PairingRequest.serializer(), body)
        } catch (_: Exception) {
            return jsonResponse(Response.Status.BAD_REQUEST, PairingResponse(false, "bad json"))
        }
        if (request.protocolVersion != 1) {
            return jsonResponse(Response.Status.BAD_REQUEST, PairingResponse(false, "unsupported protocol"))
        }
        return checkCode(request)
    }

    /** Expiry, consumption and the failure count are decided atomically. */
    @Synchronized
    private fun checkCode(request: PairingRequest): Response {
        if (consumed || System.currentTimeMillis() > expiresAtMillis) {
            return jsonResponse(Response.Status.FORBIDDEN, PairingResponse(false, "pairing expired"))
        }
        val matches = MessageDigest.isEqual(
            request.pairingCode.toByteArray(Charsets.UTF_8),
            expectedCode,
        )
        if (!matches) {
            failures++
            if (failures >= 3) {
                consumed = true
                listener.onCodeInvalidated()
                return jsonResponse(Response.Status.FORBIDDEN, PairingResponse(false, "code invalidated"))
            }
            return jsonResponse(Response.Status.UNAUTHORIZED, PairingResponse(false, "wrong code"))
        }
        consumed = true
        listener.onPaired(request)
        return jsonResponse(Response.Status.OK, PairingResponse(true))
    }

    private fun readBody(session: IHTTPSession): String? {
        val length = session.headers["content-length"]?.toIntOrNull() ?: return null
        if (length <= 0 || length > 64 * 1024) return null
        val input = session.inputStream ?: return null
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(buffer, read, length - read)
            if (n < 0) break
            read += n
        }
        return String(buffer, 0, read, Charsets.UTF_8)
    }

    private fun jsonResponse(status: Response.Status, payload: PairingResponse): Response =
        newFixedLengthResponse(
            status,
            "application/json",
            Json.encodeToString(PairingResponse.serializer(), payload),
        )
}
