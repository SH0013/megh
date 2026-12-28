package dev.megh.tv.pairing

import dev.megh.tv.ui.theme.MeghShapes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.core.auth.LinkPoll
import dev.megh.core.auth.DirectLink
import android.net.ConnectivityManager
import java.net.Inet4Address
import dev.megh.tv.BuildConfig
import dev.megh.tv.auth.OAuthClients
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.ui.AppViewModel
import dev.megh.tv.ui.MeghLogo
import dev.megh.tv.ui.MessageScreen
import dev.megh.tv.ui.QrCode
import dev.megh.tv.ui.qrBitmap
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme
import okhttp3.OkHttpClient
import java.util.concurrent.Executors

/** Direct sign-in from a browser on the same home network. */
class SignInActivity : ComponentActivity() {

    private sealed interface UiState {
        data object Starting : UiState
        data class Ready(val code: String, val qr: ImageBitmap) : UiState
        data class SignedIn(val email: String) : UiState
        data class Stopped(val title: String, val message: String) : UiState
    }

    private lateinit var store: SecureTokenStore
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var state by mutableStateOf<UiState>(UiState.Starting)

    @Volatile
    private var running = true
    @Volatile private var direct: DirectLink? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        store = SecureTokenStore(this)
        setContent { MeghTheme { Screen() } }
        if (OAuthClients.signInConfigured) {
            io.execute(::signIn)
        } else {
            state = UiState.Stopped("Sign-in isn't set up", "This build has no web sign-in client. See docs/ACCESS.md.")
        }
    }

    /** Runs on [io]: makes a code, then waits for the sign-in page to hand one back. */
    private fun signIn() {
        val signIn = OAuthClients.linkSignIn(OkHttpClient())
        try {
            val cm = getSystemService(ConnectivityManager::class.java)
            val address = cm?.activeNetwork?.let { cm.getLinkProperties(it) }?.linkAddresses
                ?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
                ?: return stop("Connect to your home network", "Use the same Wi-Fi as your phone and try again.")
            val link = DirectLink(address, signIn, BuildConfig.LINK_URL)
            direct = link
            if (!running) return
            val qr = qrBitmap(link.qrUrl)
            main.post { if (running) state = UiState.Ready(link.laptopCode ?: link.browserAddress, qr) }
            val expiresAt = android.os.SystemClock.elapsedRealtime() + CODE_LIFETIME_MS
            while (running) {
                if (android.os.SystemClock.elapsedRealtime() > expiresAt) return stop("This link expired", "Start again for a fresh QR code.")
                val result = link.poll()
                if (!running) return
                when (result) {
                    LinkPoll.Pending -> Unit
                    LinkPoll.NoDriveAccess -> return stop(
                        "Megh needs Drive access",
                        "Start again and leave the Google Drive box ticked on the permissions page.",
                    )
                    is LinkPoll.Granted -> {
                        store.save(result.account)
                        AppViewModel.showAfterSignIn(this, result.account.email)
                        main.post {
                            state = UiState.SignedIn(result.account.email)
                            main.postDelayed({ finish() }, 1800)
                        }
                        return
                    }
                }
            }
        } catch (_: InterruptedException) {
        } catch (_: Exception) {
            if (running) stop("Could not finish sign-in", "Check the TV connection and start again with a new QR code.")
        } finally {
            direct?.close()
        }
    }

    private fun stop(title: String, message: String) {
        main.post { state = UiState.Stopped(title, message) }
    }

    private companion object {
        const val CODE_LIFETIME_MS = 10 * 60 * 1000L

    }

    override fun onDestroy() {
        running = false
        direct?.close()
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }

    @Composable
    private fun Screen() {
        Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
            when (val s = state) {
                UiState.Starting -> MessageScreen("Getting ready", "Making a sign-in code…")
                is UiState.Ready -> Ready(s)
                is UiState.SignedIn -> MessageScreen("You're signed in", "${s.email} is linked. Loading your Drive…")
                is UiState.Stopped -> {
                    val focus = remember { FocusRequester() }
                    val configured = OAuthClients.signInConfigured
                    MessageScreen(
                        s.title,
                        s.message,
                        action = if (configured) "Start again" else "Back",
                        onAction = { if (configured) recreate() else finish() },
                        focus = Modifier.focusRequester(focus),
                    )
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
                Text("Sign in with Google", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(20.dp))
                Text("Use the same Wi-Fi as this TV.", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(16.dp))
                if (s.code.startsWith("http://")) {
                    Text("On a laptop, open", style = MaterialTheme.typography.bodyMedium)
                    Text(s.code, style = MaterialTheme.typography.titleMedium)
                } else {
                    Text("On a laptop, open " + BuildConfig.LINK_URL.removePrefix("https://"),
                        style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(s.code.chunked(if (s.code.length == 10) 5 else 4).joinToString(" "),
                        style = MaterialTheme.typography.displaySmall, color = MeghColors.Text)
                }
                Spacer(Modifier.height(18.dp))
                Text("Choose your Google account, allow Drive access, then select Send to TV.",
                    style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextSecondary)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                QrCode(s.qr, "QR code that opens the Google sign-in page")
                Spacer(Modifier.height(12.dp))
                Text("Scan with your phone \u00b7 10 minutes", style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted)
            }
        }
    }
}
