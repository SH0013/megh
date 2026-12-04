package dev.megh.tv.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import dev.megh.tv.R

/**
 * Megh's colours: pure black behind everything (OLED pixels switch fully
 * off), neutral greys, white for focus. Megh's indigo is only an accent: the
 * logo, progress bars and step numbers (branding/README.md).
 */
object MeghColors {
    val Night = Color.Black
    val Surface = Color(0xFF181818)
    val SurfaceHigh = Color(0xFF2E2E2E)
    val Indigo = Color(0xFF5B3DF5)
    val Text = Color(0xFFF5F5F5)
    val TextMuted = Color(0xFFA3A3A3)

    /** Focus outline on cards. */
    val Focus = Color.White

    /** Resting button fill: a translucent grey that reads on pictures too. */
    val Button = Color(0x4DFFFFFF)
}

/** Paints the window black before Compose draws, so there's no flash. Every activity calls this first. */
fun Activity.applyMeghTheme() {
    window.setBackgroundDrawable(ColorDrawable(MeghColors.Night.toArgb()))
}

val Sora = FontFamily(
    Font(R.font.sora_regular, FontWeight.Normal),
    Font(R.font.sora_semibold, FontWeight.SemiBold),
    Font(R.font.sora_bold, FontWeight.Bold),
)

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 6, tracking: Double = 0.0) =
    TextStyle(fontFamily = Sora, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.sp)

/** Big type set tight, small type given room: the way streaming apps read from the sofa. */
private val typography = Typography(
    displaySmall = style(34, FontWeight.Bold, 40, tracking = -0.6),
    headlineMedium = style(26, FontWeight.Bold, 32, tracking = -0.3),
    headlineSmall = style(22, FontWeight.SemiBold, 28, tracking = -0.2),
    titleMedium = style(17, FontWeight.SemiBold, 22),
    titleSmall = style(13, FontWeight.SemiBold),
    bodyMedium = style(14, line = 21),
    bodySmall = style(12, line = 17),
    labelLarge = style(14, FontWeight.SemiBold, tracking = 0.1),
    labelMedium = style(12, FontWeight.SemiBold, tracking = 0.2),
)

@Composable
fun MeghTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Color.White,
        onPrimary = Color.Black,
        secondary = MeghColors.Indigo,
        onSecondary = Color.White,
        background = MeghColors.Night,
        onBackground = MeghColors.Text,
        surface = MeghColors.Night,
        onSurface = MeghColors.Text,
        surfaceVariant = MeghColors.Surface,
        onSurfaceVariant = MeghColors.TextMuted,
        border = MeghColors.Focus,
    )
    MaterialTheme(colorScheme = colors, typography = typography) {
        // Text defaults to this; there's no Surface at the root to set it.
        CompositionLocalProvider(LocalContentColor provides MeghColors.Text, content = content)
    }
}
