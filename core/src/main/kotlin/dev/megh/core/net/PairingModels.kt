package dev.megh.core.net

import dev.megh.core.auth.AccountRecord
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Pairing payloads for the companion → TV token transfer.
 * Wire format of the retired phone-to-TV LAN pairing (its write-up,
 * docs/AUTH-PROTOCOL.md, is in git history; sign-in now uses LinkSignIn).
 */
@Serializable
data class PairingAccount(
    val email: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("access_token_expiry_unix") val accessTokenExpiryUnix: Long,
) {
    fun toAccountRecord(): AccountRecord =
        AccountRecord(email, refreshToken, accessToken, accessTokenExpiryUnix)
}

@Serializable
data class PairingRequest(
    @SerialName("protocol_version") val protocolVersion: Int = 1,
    @SerialName("pairing_code") val pairingCode: String,
    val account: PairingAccount,
)

@Serializable
data class PairingResponse(
    val ok: Boolean,
    val error: String? = null,
)
