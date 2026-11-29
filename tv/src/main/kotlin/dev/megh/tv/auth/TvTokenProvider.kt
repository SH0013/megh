package dev.megh.tv.auth

import dev.megh.core.auth.TokenRefresher
import dev.megh.core.drive.TokenProvider

/**
 * Token access for the player and Drive threads. Reads are lock-free;
 * refresh is single-flight so one 401 storm triggers exactly one token call.
 * All methods are blocking — never call on the UI thread.
 */
class TvTokenProvider(
    private val store: SecureTokenStore,
    private val refresher: TokenRefresher,
    private val email: String,
) : TokenProvider {

    override fun accessToken(): String = currentAccessToken()

    override fun refresh(rejected: String): String = refreshBlocking(rejected)

    @Volatile
    private var cached: String? = null

    fun currentAccessToken(): String =
        cached ?: store.get(email)?.accessToken
            ?: error("no stored account for $email")

    /**
     * Refreshes the access token after [rejected] got a 401. If another thread
     * already replaced it while this one waited for the lock, returns that
     * token instead of refreshing again.
     */
    @Synchronized
    fun refreshBlocking(rejected: String): String {
        val current = currentAccessToken()
        if (current != rejected) return current
        val record = store.get(email) ?: error("no stored account for $email")
        val refreshed = refresher.refresh(record.refreshToken, record.client)
        store.updateAccessToken(email, refreshed.accessToken, refreshed.expiresAtUnix)
        cached = refreshed.accessToken
        return refreshed.accessToken
    }
}
