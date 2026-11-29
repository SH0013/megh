package dev.megh.tv.net

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Calendar
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocketFactory
import javax.security.auth.x500.X500Principal

/**
 * EC P-256 keypair + self-signed certificate in AndroidKeyStore, generated
 * once and reused across pairings. AndroidKeyStore self-signs the certificate
 * on key generation — no BouncyCastle, no extra dependency.
 *
 * The private key never leaves the keystore: TLS signs through it in place.
 * DIGEST_NONE is required because the TLS stack hashes the handshake itself
 * and asks the key for a raw ECDSA signature; SHA-256 lets the keystore
 * self-sign the certificate.
 */
object PairingIdentity {
    private const val ALIAS = "megh-pairing-ec"

    private fun loadKs(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun ensure() {
        if (!loadKs().containsAlias(ALIAS)) generate()
    }

    private fun generate() {
        val notBefore = Calendar.getInstance()
        val notAfter = Calendar.getInstance().apply { add(Calendar.YEAR, 10) }
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
            .setCertificateSubject(X500Principal("CN=Megh Pairing"))
            .setCertificateSerialNumber(BigInteger(128, SecureRandom()))
            .setCertificateNotBefore(notBefore.time)
            .setCertificateNotAfter(notAfter.time)
            .build()
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        kpg.initialize(spec)
        kpg.generateKeyPair()
    }

    fun certificate(): Certificate {
        ensure()
        return loadKs().getCertificate(ALIAS) ?: error("pairing certificate missing")
    }

    /**
     * SHA-256 fingerprint of the certificate, grouped hex ("A3:F1:…").
     * Shown on the TV screen; the phone user confirms it matches.
     */
    fun fingerprint(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate().encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    /**
     * TLS server socket factory for NanoHTTPD. The KeyManagerFactory reads the
     * AndroidKeyStore directly — keystore private keys are not exportable, so
     * they cannot be copied into an in-memory keystore.
     */
    fun serverSocketFactory(): SSLServerSocketFactory {
        ensure()
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(loadKs(), null)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, null, null)
        return ctx.serverSocketFactory
    }
}
