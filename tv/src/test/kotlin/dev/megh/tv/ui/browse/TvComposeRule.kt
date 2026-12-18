package dev.megh.tv.ui.browse

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** API 25 Robolectric resolves activities against the variant APK, which excludes test hosts. */
internal fun tvComposeRule() = run {
    val app = RuntimeEnvironment.getApplication()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    createAndroidComposeRule<ComponentActivity>()
}
