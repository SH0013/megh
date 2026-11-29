package dev.megh.companion.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import dev.megh.companion.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.CodeVerifierUtil
import net.openid.appauth.ResponseTypeValues
import java.io.Serializable

/** Tokens captured on the phone after a successful Google sign-in. */
data class GoogleAuth(
    val email: String,
    val refreshToken: String,
    val accessToken: String,
    val accessTokenExpiryUnix: Long,
) : Serializable

/**
 * Standard OAuth 2.0 authorization-code flow with PKCE via AppAuth.
 * Scope: drive.readonly. Pure OAuth over HTTPS — no Google Play Services.
 *
 * Google only returns a refresh token with access_type=offline + consent,
 * hence the additional parameters below.
 */
class AuthManager(private val context: Context) {
    private val service = AuthorizationService(context)

    companion object {
        const val DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"

        /** Scheme must match manifestPlaceholders["appAuthRedirectScheme"] in build.gradle.kts. */
        val REDIRECT_URI: Uri = Uri.parse("dev.megh.companion:/oauth2redirect")

        val SERVICE_CONFIG = AuthorizationServiceConfiguration(
            Uri.parse("https://accounts.google.com/o/oauth2/v2/auth"),
            Uri.parse("https://oauth2.googleapis.com/token"),
        )
    }

    fun authorizationIntent(): Intent {
        val request = AuthorizationRequest.Builder(
            SERVICE_CONFIG,
            BuildConfig.OAUTH_CLIENT_ID,
            ResponseTypeValues.CODE,
            REDIRECT_URI,
        )
            .setScopes("openid", "email", "profile", DRIVE_READONLY)
            .setCodeVerifier(CodeVerifierUtil.generateRandomCodeVerifier())
            // AppAuth rejects "prompt" as an additional parameter (it has a
            // builder method); access_type has none, so it stays here.
            .setPrompt(AuthorizationRequest.Prompt.CONSENT)
            .setAdditionalParameters(mapOf("access_type" to "offline"))
            .build()
        return service.getAuthorizationRequestIntent(request)
    }

    /**
     * Feed the result data of [authorizationIntent] here (from onActivityResult).
     * AppAuth's RedirectUriReceiverActivity catches the redirect and returns it
     * through AuthorizationManagementActivity, which also holds the PKCE verifier
     * needed for the token exchange. Errors and cancellation arrive with no
     * response, so they are checked first.
     */
    fun handleAuthResult(data: Intent?, callback: (Result<GoogleAuth>) -> Unit) {
        if (data == null) {
            callback(Result.failure(AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW))
            return
        }
        val authError = AuthorizationException.fromIntent(data)
        if (authError != null) {
            callback(Result.failure(authError))
            return
        }
        val response = AuthorizationResponse.fromIntent(data)
            ?: return callback(Result.failure(IllegalStateException("no authorization response")))
        service.performTokenRequest(response.createTokenExchangeRequest()) { tokenResponse, ex ->
            if (ex != null || tokenResponse == null) {
                callback(Result.failure(ex ?: IllegalStateException("empty token response")))
                return@performTokenRequest
            }
            try {
                val email = emailFromIdToken(tokenResponse.idToken)
                    ?: return@performTokenRequest callback(
                        Result.failure(IllegalStateException("no email in id_token")),
                    )
                val refreshToken = tokenResponse.refreshToken
                    ?: return@performTokenRequest callback(
                        Result.failure(IllegalStateException("no refresh token — re-consent required")),
                    )
                val accessToken = tokenResponse.accessToken
                    ?: return@performTokenRequest callback(
                        Result.failure(IllegalStateException("no access token")),
                    )
                // Google access tokens live ~3600s; stay inside that window.
                val expiry = System.currentTimeMillis() / 1000 + 3500
                callback(Result.success(GoogleAuth(email, refreshToken, accessToken, expiry)))
            } catch (e: Exception) {
                callback(Result.failure(e))
            }
        }
    }

    /** Email comes from the ID token payload — no extra userinfo call needed. */
    private fun emailFromIdToken(idToken: String?): String? {
        if (idToken == null) return null
        val parts = idToken.split(".")
        if (parts.size < 2) return null
        val payload = String(
            Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP),
            Charsets.UTF_8,
        )
        return Json.parseToJsonElement(payload).jsonObject["email"]?.jsonPrimitive?.content
    }

    fun dispose() = service.dispose()

    /** Whether a sign-in failure is just the user backing out (nothing to report). */
    fun isCancellation(error: Throwable): Boolean =
        error is AuthorizationException &&
            error.type == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW.type &&
            error.code == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW.code
}
