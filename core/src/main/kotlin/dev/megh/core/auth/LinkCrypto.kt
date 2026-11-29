package dev.megh.core.auth

import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The encryption between the sign-in page and the TV, matching what the page
 * does with WebCrypto: P-256 ECDH, HKDF-SHA256, AES-256-GCM. The TV makes a
 * fresh key pair per sign-in, so the relay only ever carries ciphertext.
 */
object LinkCrypto {
    private const val INFO = "megh-link-v1"

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    /** Uncompressed point (0x04 ‖ X ‖ Y), as WebCrypto exports a "raw" key. */
    fun rawPublicKey(keys: KeyPair): ByteArray {
        val point = (keys.public as ECPublicKey).w
        return byteArrayOf(4) + unsigned32(point.affineX) + unsigned32(point.affineY)
    }

    /** The page's message: its one-time public key, the IV and the AES-GCM ciphertext. */
    @Throws(GeneralSecurityException::class)
    fun decrypt(keys: KeyPair, senderRaw: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        if (senderRaw.size != 65 || senderRaw[0] != 4.toByte()) throw GeneralSecurityException("not a P-256 point")
        val params = (keys.public as ECPublicKey).params
        val sender = KeyFactory.getInstance("EC").generatePublic(
            ECPublicKeySpec(
                ECPoint(BigInteger(1, senderRaw.copyOfRange(1, 33)), BigInteger(1, senderRaw.copyOfRange(33, 65))),
                params,
            ),
        )
        val shared = KeyAgreement.getInstance("ECDH").run {
            init(keys.private)
            doPhase(sender, true)
            generateSecret()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(hkdf(shared), "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    /** HKDF-SHA256 with an empty salt, one 32-byte block (RFC 5869). */
    internal fun hkdf(secret: ByteArray): ByteArray {
        val extract = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(ByteArray(32), "HmacSHA256")) }
        val prk = extract.doFinal(secret)
        val expand = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(prk, "HmacSHA256")) }
        return expand.doFinal(INFO.toByteArray() + byteArrayOf(1))
    }

    private fun unsigned32(value: BigInteger): ByteArray {
        val bytes = value.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        return ByteArray(32 - bytes.size) + bytes
    }

    fun base64Url(bytes: ByteArray): String = bytes.toByteString().base64Url().trimEnd('=')

    fun fromBase64Url(text: String): ByteArray? = text.decodeBase64()?.toByteArray()
}
