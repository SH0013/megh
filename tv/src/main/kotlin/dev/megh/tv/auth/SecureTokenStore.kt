package dev.megh.tv.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.megh.core.auth.AccountRecord
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Per-account token records in EncryptedSharedPreferences (AES256-GCM
 * MasterKey via AndroidX Security — works on API 28+ with no GMS).
 *
 * allowBackup=false in the manifest so key material is never cloud-backed-up.
 */
class SecureTokenStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "megh_tokens",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private fun key(email: String) = "account:$email"

    fun save(record: AccountRecord) {
        prefs.edit()
            .putString(key(record.email), json.encodeToString(AccountRecord.serializer(), record))
            .apply()
    }

    fun get(email: String): AccountRecord? =
        prefs.getString(key(email), null)
            ?.let { json.decodeFromString(AccountRecord.serializer(), it) }

    fun updateAccessToken(email: String, accessToken: String, expiryUnix: Long) {
        val current = get(email) ?: return
        save(current.copy(accessToken = accessToken, accessTokenExpiryUnix = expiryUnix))
    }

    fun listEmails(): List<String> =
        prefs.all.keys
            .filter { it.startsWith("account:") }
            .map { it.removePrefix("account:") }
            .sorted()

    /**
     * Remove account = delete the local record + best-effort server-side
     * revocation of the refresh token. Blocking — call off the UI thread.
     */
    fun remove(email: String, http: OkHttpClient) {
        val record = get(email)
        prefs.edit().remove(key(email)).apply()
        if (record != null) {
            try {
                val body = FormBody.Builder().add("token", record.refreshToken).build()
                val request = Request.Builder()
                    .url("https://oauth2.googleapis.com/revoke")
                    .post(body)
                    .build()
                http.newCall(request).execute().close()
            } catch (_: Exception) {
                // Best-effort: the local record is already gone.
            }
        }
    }
}
