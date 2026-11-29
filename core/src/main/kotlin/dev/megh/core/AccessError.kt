package dev.megh.core

import dev.megh.core.auth.AccountExpiredException
import dev.megh.core.auth.TokenRefreshException
import dev.megh.core.drive.DriveApiException
import java.io.IOException

/**
 * Failures in words people can act on. Raw exception text never reaches the
 * screen: it says what happened and what to do next.
 */
enum class AccessError(val title: String, val message: String) {
    RECONNECT(
        "Reconnect this account",
        "Google ended this sign-in. Sign in again with a code to carry on.",
    ),
    NOT_APPROVED(
        "Google didn't allow this account",
        "Sign in again and choose Allow, or try a different Google account.",
    ),
    QUOTA(
        "Google Drive is busy",
        "Drive is limiting requests right now. Try again in a few minutes.",
    ),
    NOT_ALLOWED(
        "Drive won't share this file",
        "Its owner has turned off downloads, or it has hit Drive's download limit.",
    ),
    NETWORK(
        "Can't reach Google Drive",
        "Check this device's internet connection and try again.",
    ),
    UNKNOWN(
        "Something went wrong",
        "Try again. If it keeps happening, restart Megh.",
    );

    companion object {
        fun from(error: Throwable): AccessError = when (error) {
            is AccountExpiredException -> RECONNECT
            is DriveApiException -> when (error.code) {
                401 -> RECONNECT
                403 -> if (error.message.orEmpty().contains("ateLimit") || error.message.orEmpty().contains("quotaExceeded")) {
                    QUOTA
                } else {
                    NOT_ALLOWED
                }
                429 -> QUOTA
                else -> UNKNOWN
            }
            is TokenRefreshException -> if (error.cause is IOException) NETWORK else UNKNOWN
            is IOException -> NETWORK
            else -> UNKNOWN
        }

        /** From an OAuth `error` value, e.g. what Google's sign-in page returned. */
        fun fromOAuth(error: String?): AccessError = when (error) {
            "access_denied", "org_internal", "admin_policy_enforced" -> NOT_APPROVED
            "invalid_grant" -> RECONNECT
            else -> UNKNOWN
        }
    }
}
