package dev.megh.companion

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import dev.megh.companion.auth.AuthManager
import dev.megh.companion.ui.ConfirmManualScreen
import dev.megh.companion.ui.ConfirmScanScreen
import dev.megh.companion.ui.ConnectScreen
import dev.megh.companion.ui.DoneScreen
import dev.megh.companion.ui.MeghColors
import dev.megh.companion.ui.MeghTheme
import dev.megh.companion.ui.PairViewModel
import dev.megh.companion.ui.Step
import dev.megh.companion.ui.WelcomeScreen
import dev.megh.core.AccessError
import net.openid.appauth.AuthorizationException

/** The whole phone app: sign in, connect a TV, done. See [PairViewModel]. */
class MainActivity : ComponentActivity() {

    private lateinit var auth: AuthManager
    private val vm: PairViewModel by viewModels()

    private val signIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        auth.handleAuthResult(result.data) { outcome ->
            runOnUiThread {
                outcome
                    .onSuccess(vm::signedIn)
                    .onFailure { error ->
                        if (!auth.isCancellation(error)) {
                            vm.signInFailed(
                                if (error is AuthorizationException) AccessError.fromOAuth(error.error) else AccessError.from(error),
                            )
                        }
                    }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = AuthManager(this)
        if (savedInstanceState == null) handleLink(intent)
        setContent {
            MeghTheme {
                Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
                    val email = vm.auth?.email.orEmpty()
                    BackHandler(enabled = vm.step !is Step.Welcome && vm.step !is Step.Done) { vm.back() }
                    when (val step = vm.step) {
                        is Step.Welcome -> WelcomeScreen(
                            notice = step.notice,
                            onSignIn = { signIn.launch(auth.authorizationIntent()) },
                            onLicenses = { startActivity(Intent(this@MainActivity, LicensesActivity::class.java)) },
                        )
                        Step.Connect -> ConnectScreen(email, vm::openTv)
                        is Step.ConfirmScan -> ConfirmScanScreen(step, email, vm::confirmScan, vm::back)
                        is Step.ConfirmManual -> ConfirmManualScreen(step, vm::confirmManual, vm::back)
                        Step.Done -> DoneScreen(vm::another, ::finish)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "megh") vm.onLink(data.toString())
    }

    override fun onDestroy() {
        auth.dispose()
        super.onDestroy()
    }
}
