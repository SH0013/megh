package dev.megh.core.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Stored credential record for one linked Google account.
 * The refresh token is the long-lived secret; the access token lives here too
 * so a cold start can refresh without the phone present (M1 proof #5).
 */
@Serializable
data class AccountRecord(
    val email: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("access_token_expiry_unix") val accessTokenExpiryUnix: Long,
    /** Which OAuth client minted the refresh token; refreshing must use the same one. */
    val client: String = CLIENT_ANDROID,
) {
    companion object {
        /** The phone app's Android client (whole-Drive access). */
        const val CLIENT_ANDROID = "android"
        /** The web client behind Megh's sign-in page (whole-Drive access). */
        const val CLIENT_WEB = "web"
    }

    /** True when the access token is usable, with a skew margin before expiry. */
    fun accessTokenValid(
        nowUnix: Long = System.currentTimeMillis() / 1000,
        skewSeconds: Long = 60,
    ): Boolean = accessTokenExpiryUnix - skewSeconds > nowUnix
}

/** Result of a refresh_token grant. */
@Serializable
data class RefreshedTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_at_unix") val expiresAtUnix: Long,
)
