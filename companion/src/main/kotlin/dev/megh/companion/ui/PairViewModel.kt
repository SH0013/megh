package dev.megh.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.megh.companion.auth.GoogleAuth
import dev.megh.companion.net.PairingClient
import dev.megh.companion.net.PairingResult
import dev.megh.companion.nsd.DiscoveredTv
import dev.megh.core.AccessError
import dev.megh.core.net.PairingLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the three-step flow is. Tokens live only in memory, for this one pairing. */
sealed interface Step {
    data class Welcome(val notice: String? = null) : Step
    data object Connect : Step

    /** From a QR scan: the code carries everything, the user only confirms. */
    data class ConfirmScan(val link: PairingLink, val problem: String? = null, val busy: Boolean = false) : Step

    /** Picked from the list or typed: compare the fingerprint, enter the code. */
    data class ConfirmManual(
        val tv: DiscoveredTv,
        val fingerprint: String? = null,
        val problem: String? = null,
        val busy: Boolean = false,
    ) : Step

    data object Done : Step
}

class PairViewModel : ViewModel() {
    var step by mutableStateOf<Step>(Step.Welcome())
        private set
    var auth by mutableStateOf<GoogleAuth?>(null)
        private set

    /** A scanned TV waiting for sign-in to finish. */
    private var pendingLink: PairingLink? = null

    fun signedIn(result: GoogleAuth) {
        auth = result
        val link = pendingLink
        pendingLink = null
        step = if (link != null) Step.ConfirmScan(link) else Step.Connect
    }

    fun signInFailed(error: AccessError) {
        step = Step.Welcome(notice = "${error.title}. ${error.message}")
    }

    /** A `megh://pair` link arrived, from the camera or anywhere else. */
    fun onLink(raw: String) {
        val link = PairingLink.parse(raw)
        if (link == null) {
            step = if (auth == null) Step.Welcome(notice = NOT_A_TV_CODE) else Step.Connect
            return
        }
        if (auth == null) {
            pendingLink = link
            step = Step.Welcome(notice = "TV found. Sign in with Google to connect it.")
        } else {
            step = Step.ConfirmScan(link)
        }
    }

    fun openTv(tv: DiscoveredTv) {
        step = Step.ConfirmManual(tv)
        viewModelScope.launch {
            val fingerprint = withContext(Dispatchers.IO) { PairingClient.captureFingerprint(tv.urlHost, tv.port) }
            val current = step as? Step.ConfirmManual ?: return@launch
            step = if (fingerprint != null) {
                current.copy(fingerprint = fingerprint)
            } else {
                current.copy(problem = UNREACHABLE)
            }
        }
    }

    fun confirmScan() {
        val current = step as? Step.ConfirmScan ?: return
        val link = current.link
        step = current.copy(busy = true, problem = null)
        send(link.host, link.port, link.fingerprint, link.code) { problem ->
            step = current.copy(busy = false, problem = problem)
        }
    }

    fun confirmManual(code: String) {
        val current = step as? Step.ConfirmManual ?: return
        val fingerprint = current.fingerprint ?: return
        if (code.length != 6) {
            step = current.copy(problem = "Enter the 6-digit code from the TV.")
            return
        }
        step = current.copy(busy = true, problem = null)
        send(current.tv.urlHost, current.tv.port, fingerprint, code) { problem ->
            step = current.copy(busy = false, problem = problem)
        }
    }

    private fun send(host: String, port: Int, fingerprint: String, code: String, onProblem: (String) -> Unit) {
        val account = auth ?: return
        viewModelScope.launch {
            when (withContext(Dispatchers.IO) { PairingClient.send(host, port, fingerprint, code, account) }) {
                PairingResult.Paired -> step = Step.Done
                PairingResult.WrongCode -> onProblem("That code doesn't match the TV. Check it and try again.")
                PairingResult.CodeExpired -> onProblem("This code has expired. Start again on the TV for a new one.")
                PairingResult.IdentityMismatch -> onProblem("This doesn't match the TV you chose, so nothing was sent. Scan the code on your TV again.")
                PairingResult.Unreachable -> onProblem(UNREACHABLE)
                PairingResult.Failed -> onProblem("That didn't work. Start again on the TV and try once more.")
            }
        }
    }

    fun back() {
        step = if (auth != null && step !is Step.Connect) Step.Connect else Step.Welcome()
    }

    /** Pair another TV with the same sign-in. */
    fun another() {
        step = Step.Connect
    }

    private companion object {
        const val UNREACHABLE = "Can't reach the TV. Make sure it's showing the pairing screen and is on the same Wi-Fi."
        const val NOT_A_TV_CODE = "That doesn't look like a Megh TV code. Sign in, then scan the code on your TV."
    }
}
