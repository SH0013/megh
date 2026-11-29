package dev.megh.core.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

open class TokenRefreshException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Google rejected the refresh token (`invalid_grant`): revoked, or the 7-day
 * limit on consent screens in Testing. Only pairing again fixes it.
 */
class AccountExpiredException(message: String) : TokenRefreshException(message)

@Serializable
private data class RefreshResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("token_type") val tokenType: String = "Bearer",
)

/**
 * Exchanges a refresh token for a fresh access token over plain HTTPS.
 * No Google Play Services, no WebView, no browser needed.
 *
 * A refresh token only works with the client that minted it: the phone
 * app's public Android client (no secret), or the web client behind Megh's
 * sign-in page ([LinkSignIn]), whose secret ships inside the TV app.
 */
class TokenRefresher(
    private val http: OkHttpClient,
    private val clientId: String,
    private val webClientId: String = "",
    private val webClientSecret: String = "",
    private val tokenUrl: String = "https://oauth2.googleapis.com/token",
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Blocking. Call off the UI thread. [client] is [AccountRecord.client]. */
    @Throws(TokenRefreshException::class)
    fun refresh(refreshToken: String, client: String = AccountRecord.CLIENT_ANDROID): RefreshedTokens {
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
        if (client == AccountRecord.CLIENT_WEB) {
            form.add("client_id", webClientId).add("client_secret", webClientSecret)
        } else {
            form.add("client_id", clientId)
        }
        val body = form.build()
        val request = Request.Builder()
            .url(tokenUrl)
            .post(body)
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (payload.contains("invalid_grant")) throw AccountExpiredException("refresh token rejected")
                    throw TokenRefreshException("token refresh failed: HTTP ${response.code}: $payload")
                }
                val parsed = json.decodeFromString(RefreshResponse.serializer(), payload)
                val expiresAt = System.currentTimeMillis() / 1000 + parsed.expiresIn
                return RefreshedTokens(parsed.accessToken, expiresAt)
            }
        } catch (e: TokenRefreshException) {
            throw e
        } catch (e: IOException) {
            throw TokenRefreshException("token refresh network error", e)
        }
    }
}
