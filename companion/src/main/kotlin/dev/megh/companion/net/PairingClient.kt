package dev.megh.companion.net

import dev.megh.companion.auth.GoogleAuth
import dev.megh.core.net.PairingAccount
import dev.megh.core.net.PairingRequest
import dev.megh.core.net.PairingResponse
import kotlinx.serialization.json.Json
import java.net.URL
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException

/** How a pairing attempt ended, in terms the screen can act on. */
sealed interface PairingResult {
    data object Paired : PairingResult
    data object WrongCode : PairingResult
    /** The code was used up or expired on the TV. */
    data object CodeExpired : PairingResult
    /** The certificate isn't the one scanned or confirmed. */
    data object IdentityMismatch : PairingResult
    data object Unreachable : PairingResult
    data object Failed : PairingResult
}

/**
 * The phone's side of the retired LAN pairing (docs/AUTH-PROTOCOL.md, in git history). Identity is the pinned
 * certificate, not DNS (a TV has no DNS name). Blocking: call off the main
 * thread.
 */
object PairingClient {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Connects without trusting, only to read the certificate so the user can
     * compare it with the TV screen. Null if the TV can't be reached. A QR
     * scan skips this: the code already carries the fingerprint.
     */
    fun captureFingerprint(host: String, port: Int): String? {
        var captured: X509Certificate? = null
        val conn = (URL("https://$host:$port/").openConnection() as HttpsURLConnection).apply {
            sslSocketFactory = Tls.socketFactory(Tls.permissiveTrustManager { captured = it })
            hostnameVerifier = HostnameVerifier { _, _ -> true }
            connectTimeout = 10_000
            readTimeout = 10_000
        }
        try {
            // GET / 404s on the pairing server; the cert is captured during the handshake.
            conn.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
        }
        return captured?.let { Tls.fingerprint(it) }
    }

    /** Sends the tokens over TLS pinned to [fingerprint]. */
    fun send(host: String, port: Int, fingerprint: String, code: String, auth: GoogleAuth): PairingResult {
        val body = Json.encodeToString(
            PairingRequest.serializer(),
            PairingRequest(
                pairingCode = code,
                account = PairingAccount(auth.email, auth.refreshToken, auth.accessToken, auth.accessTokenExpiryUnix),
            ),
        )
        return try {
            val conn = (URL("https://$host:$port/pair").openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = Tls.socketFactory(Tls.pinningTrustManager(fingerprint))
                hostnameVerifier = HostnameVerifier { _, _ -> true }
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            val response = json.decodeFromString(PairingResponse.serializer(), text)
            when {
                response.ok -> PairingResult.Paired
                status == 401 -> PairingResult.WrongCode
                status == 403 -> PairingResult.CodeExpired
                else -> PairingResult.Failed
            }
        } catch (e: SSLException) {
            if (isPinFailure(e)) PairingResult.IdentityMismatch else PairingResult.Unreachable
        } catch (_: java.io.IOException) {
            PairingResult.Unreachable
        } catch (_: Exception) {
            PairingResult.Failed
        }
    }

    private fun isPinFailure(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any { it is CertificateException }
}
