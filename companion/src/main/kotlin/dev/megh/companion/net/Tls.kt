package dev.megh.companion.net

import java.security.MessageDigest
import java.security.cert.Certificate
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** TLS helpers for the pairing flow. Identity is the pinned cert, not DNS. */
object Tls {

    /** SHA-256 fingerprint, grouped hex — the value the user compares. */
    fun fingerprint(cert: Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString(":") { "%02X".format(it) }

    /**
     * Trust manager that accepts the peer only to capture its certificate.
     * Used for the fingerprint-display step, before the user has verified.
     */
    fun permissiveTrustManager(onCert: (X509Certificate) -> Unit): X509TrustManager =
        object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                onCert(chain.first())
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

    /**
     * Trust manager that pins the exact certificate the user verified, by
     * SHA-256 fingerprint. Constant-time compare; anything else fails closed.
     */
    fun pinningTrustManager(expectedFingerprint: String): X509TrustManager =
        object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                val actual = fingerprint(chain.first())
                val matches = MessageDigest.isEqual(
                    actual.toByteArray(Charsets.UTF_8),
                    expectedFingerprint.toByteArray(Charsets.UTF_8),
                )
                if (!matches) throw CertificateException("certificate fingerprint mismatch")
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

    fun socketFactory(trustManager: X509TrustManager): SSLSocketFactory {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(trustManager), null)
        return ctx.socketFactory
    }
}
