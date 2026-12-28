package dev.megh.core.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.encodeUtf8
import java.io.IOException
import java.security.KeyPair
import java.security.SecureRandom

/** The relay couldn't be reached: worth trying again, unlike a failed sign-in. */
class RelayException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** One sign-in in progress: the code the TV shows, and the key only this TV holds. */
class LinkSession internal constructor(val code: String, internal val keys: KeyPair) {
    internal val tried = mutableSetOf<String>()

    /** "K7QM2XPA" shown as "K7QM-2XPA". */
    val displayCode: String get() = code.chunked(4).joinToString("-")
}

sealed interface LinkPoll {
    data object Pending : LinkPoll
    /** Signed in, but the Google Drive box on the permissions page was left unticked. */
    data object NoDriveAccess : LinkPoll
    data class Granted(val account: AccountRecord) : LinkPoll
}

@Serializable
private data class RelayMessage(val id: String = "", val event: String = "", val message: String = "")

@Serializable
private data class SealedCode(val v: Int = 1, val epk: String, val iv: String, val ct: String)

@Serializable
private data class CodeExchangeResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("id_token") val idToken: String? = null,
    @SerialName("scope") val scope: String = "",
)

/**
 * Sign-in for the whole Drive without a phone app. The TV shows a code; the
 * person enters it on Megh's sign-in page on any phone or computer and signs
 * in with Google there. The page encrypts Google's one-time authorisation
 * code to this TV's key and leaves it on a public relay (ntfy.sh); the TV
 * picks it up and exchanges it with Google itself. The relay sees only the
 * TV's public key and ciphertext.
 */
class LinkSignIn(
    private val http: OkHttpClient,
    private val clientId: String,
    private val clientSecret: String,
    /** The sign-in page's address, which Google sent the code back to. */
    private val redirectUri: String,
    private val relayUrl: String = "https://ntfy.sh",
    private val tokenUrl: String = "https://oauth2.googleapis.com/token",
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun directSession(): LinkSession {
        val random = SecureRandom()
        return LinkSession(String(CharArray(CODE_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }), LinkCrypto.newKeyPair())
    }

    internal fun directExchange(session: LinkSession, message: String, verifier: String): LinkPoll {
        val code = open(session, message)?.takeIf { it.isNotBlank() } ?: return LinkPoll.Pending
        return exchange(code, verifier)
    }

    /** Blocking. Makes a code and publishes this TV's key for the page to find. */
    @Throws(IOException::class)
    fun start(): LinkSession {
        val random = SecureRandom()
        val code = String(CharArray(CODE_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        val session = LinkSession(code, LinkCrypto.newKeyPair())
        val body = """{"v":1,"k":"${LinkCrypto.base64Url(LinkCrypto.rawPublicKey(session.keys))}"}"""
        val request = Request.Builder().url("$relayUrl/${topic("key", code)}").post(body.toRequestBody()).build()
        http.newCall(request).execute().use { if (!it.isSuccessful) throw IOException("relay publish failed: HTTP ${it.code}") }
        return session
    }

    /** Blocking. One look at the relay for the page's answer. */
    @Throws(IOException::class)
    fun poll(session: LinkSession): LinkPoll {
        val url = "$relayUrl/${topic("reply", session.code)}/json".toHttpUrl().newBuilder()
            .addQueryParameter("poll", "1")
            .addQueryParameter("since", "all")
            .build()
        val lines = try {
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) throw RelayException("relay poll failed: HTTP ${it.code}")
                it.body?.string().orEmpty().lines().filter(String::isNotBlank)
            }
        } catch (e: RelayException) {
            throw e
        } catch (e: IOException) {
            throw RelayException("relay poll failed", e)
        }
        for (line in lines.asReversed()) {
            val message = runCatching { json.decodeFromString(RelayMessage.serializer(), line) }.getOrNull() ?: continue
            if (message.event != "message" || !session.tried.add(message.id)) continue
            // Anyone can post to a relay topic: anything that doesn't decrypt is ignored.
            val authCode = open(session, message.message) ?: continue
            return exchange(authCode)
        }
        return LinkPoll.Pending
    }

    private fun open(session: LinkSession, text: String): String? = runCatching {
        val sealed = json.decodeFromString(SealedCode.serializer(), text)
        val plain = LinkCrypto.decrypt(
            session.keys,
            LinkCrypto.fromBase64Url(sealed.epk)!!,
            LinkCrypto.fromBase64Url(sealed.iv)!!,
            LinkCrypto.fromBase64Url(sealed.ct)!!,
        )
        String(plain, Charsets.UTF_8)
    }.getOrNull()

    private fun exchange(authCode: String, verifier: String? = null): LinkPoll {
        val body = FormBody.Builder()
            .add("code", authCode)
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .add("redirect_uri", redirectUri)
            .add("grant_type", "authorization_code")
            .apply { if (verifier != null) add("code_verifier", verifier) }
            .build()
        http.newCall(Request.Builder().url(tokenUrl).post(body).build()).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("code exchange failed: HTTP ${response.code}")
            val tokens = json.decodeFromString(CodeExchangeResponse.serializer(), payload)
            if (DRIVE_READONLY !in tokens.scope.split(' ')) return LinkPoll.NoDriveAccess
            val refreshToken = tokens.refreshToken ?: throw IOException("Google returned no refresh token")
            val email = tokens.idToken?.let(::emailFromIdToken) ?: throw IOException("sign-in returned no email")
            return LinkPoll.Granted(
                AccountRecord(
                    email = email,
                    refreshToken = refreshToken,
                    accessToken = tokens.accessToken,
                    accessTokenExpiryUnix = System.currentTimeMillis() / 1000 + tokens.expiresIn,
                    client = AccountRecord.CLIENT_WEB,
                ),
            )
        }
    }

    /**
     * The email claim of an ID token received straight from Google over TLS,
     * so its signature needn't be checked here.
     */
    private fun emailFromIdToken(idToken: String): String? {
        val payload = idToken.split('.').getOrNull(1)?.decodeBase64()?.utf8() ?: return null
        return runCatching { json.parseToJsonElement(payload).jsonObject["email"]?.jsonPrimitive?.content }.getOrNull()
    }

    companion object {
        const val DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"

        /** Megh's own hidden folder in Drive, for watch history shared between TVs. Optional. */
        const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"

        /** No 0/O, 1/I/L: easy to read off a TV and type. */
        internal const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        private const val CODE_LENGTH = 8

        /** Relay topic for one side of a sign-in. The page computes the same names. */
        fun topic(kind: String, code: String): String =
            "megh-" + "megh-$kind:$code".encodeUtf8().sha256().hex().take(32)
    }
}
