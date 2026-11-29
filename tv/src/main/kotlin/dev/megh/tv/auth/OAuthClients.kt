package dev.megh.tv.auth

import dev.megh.core.auth.LinkSignIn
import dev.megh.core.auth.TokenRefresher
import dev.megh.tv.BuildConfig
import okhttp3.OkHttpClient

/** The OAuth clients baked into this build, in one place. */
object OAuthClients {
    /** False in builds without a web client in local.properties. */
    val signInConfigured: Boolean
        get() = BuildConfig.WEB_CLIENT_ID.isNotBlank() && BuildConfig.WEB_CLIENT_SECRET.isNotBlank()

    fun refresher(http: OkHttpClient) =
        TokenRefresher(http, BuildConfig.OAUTH_CLIENT_ID, BuildConfig.WEB_CLIENT_ID, BuildConfig.WEB_CLIENT_SECRET)

    fun linkSignIn(http: OkHttpClient) =
        LinkSignIn(http, BuildConfig.WEB_CLIENT_ID, BuildConfig.WEB_CLIENT_SECRET, BuildConfig.LINK_REDIRECT, BuildConfig.RELAY_URL)
}
