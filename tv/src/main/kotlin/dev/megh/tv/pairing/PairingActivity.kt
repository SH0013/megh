package dev.megh.tv.pairing

import dev.megh.tv.ui.theme.MeghShapes
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.core.net.PairingLink
import dev.megh.core.net.PairingRequest
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.net.NsdAdvertiser
import dev.megh.tv.net.PairingIdentity
import dev.megh.tv.net.PairingServer
import dev.megh.tv.ui.MeghLogo
import dev.megh.tv.ui.MessageScreen
import dev.megh.tv.ui.QrCode
import dev.megh.tv.ui.qrBitmap
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme
import java.net.Inet4Address
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * "Add account" screen. Generates the one-time 6-digit code, starts the TLS
 * pairing server, advertises it over NSD, and shows a QR code carrying the
 * address, certificate fingerprint and code, with the manual details as a
 * fallback. Never left running unattended: hard 5-minute TTL.
 */
class PairingActivity : ComponentActivity() {

    private sealed interface UiState {
        data object Starting : UiState
        data class Ready(
            val code: String,
            val fingerprint: String,
            val serviceName: String,
            val address: String?,
            val qr: ImageBitmap?,
        ) : UiState
        data class Paired(val email: String) : UiState
        data class Stopped(val title: String, val message: String) : UiState
    }

    private lateinit var store: SecureTokenStore
    private lateinit var advertiser: NsdAdvertiser
    private var server: PairingServer? = null
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var state by mutableStateOf<UiState>(UiState.Starting)

    private val pairingTtlMillis = 5 * 60 * 1000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        store = SecureTokenStore(this)
        advertiser = NsdAdvertiser(this)
        setContent { MeghTheme { Screen() } }
        startPairing()
    }

    private fun startPairing() {
        io.execute {
            try {
                val code = "%06d".format(SecureRandom().nextInt(1_000_000))
                val fingerprint = PairingIdentity.fingerprint()
                val server = PairingServer(
                    sslSocketFactory = PairingIdentity.serverSocketFactory(),
                    pairingCode = code,
                    expiresAtMillis = System.currentTimeMillis() + pairingTtlMillis,
                    listener = object : PairingServer.Listener {
                        override fun onPaired(request: PairingRequest) {
                            store.save(request.account.toAccountRecord())
                            main.post {
                                state = UiState.Paired(request.account.email)
                                // Let the 200 response flush before tearing down.
                                main.postDelayed({ teardown(); finish() }, 1800)
                            }
                        }

                        override fun onCodeInvalidated() {
                            main.post {
                                state = UiState.Stopped("Too many wrong codes", "For safety this code no longer works. Start again for a new one.")
                                teardown()
                            }
                        }
                    },
                )
                this.server = server
                server.start()
                advertiser.register(
                    port = server.listeningPort,
                    onRegistered = { name ->
                        val ip = activeIpv4()
                        val link = ip?.takeIf(PairingLink::isPrivateHost)
                            ?.let { PairingLink(it, server.listeningPort, fingerprint, code).encode() }
                        val qr = link?.let(::qrBitmap)
                        main.post {
                            if (state is UiState.Starting) {
                                state = UiState.Ready(code, fingerprint, name, ip?.let { "$it:${server.listeningPort}" }, qr)
                            }
                        }
                    },
                    onError = {
                        main.post {
                            state = UiState.Stopped("Pairing couldn't start", "Check this TV's network connection and try again.")
                        }
                    },
                )
                main.postDelayed({
                    if (state !is UiState.Paired) {
                        state = UiState.Stopped("This code expired", "Codes last 5 minutes. Start again for a new one.")
                    }
                    teardown()
                }, pairingTtlMillis)
            } catch (_: Exception) {
                main.post {
                    state = UiState.Stopped("Pairing couldn't start", "Check this TV's network connection and try again.")
                }
            }
        }
    }

    /**
     * IPv4 address of the network Android routes through (the Wi-Fi or
     * Ethernet the TV is really on). Display and QR only: the server listens
     * everywhere.
     */
    private fun activeIpv4(): String? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        val links = cm.activeNetwork?.let { cm.getLinkProperties(it) } ?: return null
        return links.linkAddresses
            .map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }

    private fun teardown() {
        try {
            advertiser.unregister()
        } catch (_: Exception) {
        }
        // stop() closes the TLS sockets, which is network I/O: off the main
        // thread, or StrictMode aborts it and client connections stay open.
        val stopping = server ?: return
        server = null
        Thread {
            try {
                stopping.stop()
            } catch (_: Exception) {
            }
        }.start()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        teardown()
        io.shutdownNow()
        super.onDestroy()
    }

    @Composable
    private fun Screen() {
        Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
            when (val s = state) {
                UiState.Starting -> MessageScreen("Getting ready", "Starting secure pairing…")
                is UiState.Ready -> Ready(s)
                is UiState.Paired -> MessageScreen("You're all set", "${s.email} is linked. Loading your Drive…")
                is UiState.Stopped -> {
                    val focus = remember { FocusRequester() }
                    MessageScreen(s.title, s.message, action = "Start again", onAction = { recreate() }, focus = Modifier.focusRequester(focus))
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                }
            }
        }
    }

    @Composable
    private fun Ready(s: UiState.Ready) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(56.dp),
        ) {
            Column(Modifier.weight(1f)) {
                MeghLogo(markSize = 44.dp)
                Spacer(Modifier.height(24.dp))
                Text("Link your Google account", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(20.dp))
                Step("1", "Open the Megh app on your phone and sign in")
                Step("2", if (s.qr != null) "Scan this code with your phone's camera" else "Pick \"${s.serviceName}\" from the list")
                Step("3", "Confirm on your phone. That's it")
                Spacer(Modifier.height(24.dp))
                Text(
                    buildString {
                        append("Can't scan? In the app pick \"${s.serviceName}\"")
                        if (s.address != null) append(" or enter ${s.address}")
                        append(", then enter this code:")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MeghColors.TextMuted,
                )
                Spacer(Modifier.height(6.dp))
                Text(s.code.chunked(3).joinToString(" "), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text("Certificate: ${s.fingerprint}", style = MaterialTheme.typography.bodySmall.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize * 0.8f), color = MeghColors.TextMuted)
            }
            if (s.qr != null) QrCode(s.qr, "QR code to pair your phone")
        }
    }

    @Composable
    private fun Step(number: String, text: String) {
        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp).clip(MeghShapes.Circle).background(MeghColors.Brand), contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
