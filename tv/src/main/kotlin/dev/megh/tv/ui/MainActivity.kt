package dev.megh.tv.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme

/** Entry point; the whole browsing UI is [MeghApp]. */
class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        setContent { MeghTheme { MeghApp(vm) } }
    }

    override fun onResume() {
        super.onResume()
        // Returning from pairing may have added an account.
        vm.refreshAccounts()
        // Returning from the player: Continue watching and Resume move on.
        vm.refreshWatching()
    }

    override fun onStop() {
        super.onStop()
        // The player needs the memory more than hidden posters and backdrops
        // do: on Android 7 pictures live in the app's own (small) heap.
        vm.images.value?.memoryCache?.clear()
    }
}
