package dev.megh.tv.ui

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme

/** Entry point; the whole browsing UI is [MeghApp]. */
open class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val rescue = FocusRescue()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        // A kept press is played after the focus change that let it go, not inside it.
        rescue.replay = { code ->
            window.decorView.post {
                val now = SystemClock.uptimeMillis()
                dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
                dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
            }
        }
        setContent { MeghTheme { MeghApp(vm, rescue) } }
    }

    /** See [FocusRescue]: the remote never goes dead. */
    // This is the public Activity callback. AndroidX marks its intermediate override restricted.
    // Delegate unhandled events to super so Compose and system shortcuts still receive them.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (rescue.before(event)) return true
        val handled = super.dispatchKeyEvent(event)
        return rescue.after(event, handled) || handled
    }

    override fun onResume() {
        super.onResume()
        // Returning from pairing may have added an account.
        vm.refreshAccounts()
        // Returning from the player: Continue watching and Resume move on.
        vm.refreshWatching()
        vm.personal.sync()
    }

    override fun onStop() {
        super.onStop()
        // The player needs the memory more than hidden posters and backdrops
        // do: on Android 7 pictures live in the app's own (small) heap.
        vm.images.value?.memoryCache?.clear()
    }
}
