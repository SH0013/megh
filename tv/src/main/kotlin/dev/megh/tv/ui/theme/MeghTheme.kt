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

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 6) =
    TextStyle(fontFamily = Sora, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp)

private val typography = Typography(
    displaySmall = style(30, FontWeight.Bold, 38),
    headlineSmall = style(22, FontWeight.SemiBold),
    titleMedium = style(15, FontWeight.SemiBold),
    titleSmall = style(13, FontWeight.SemiBold),
    bodyMedium = style(13),
    bodySmall = style(11, line = 16),
    labelLarge = style(13, FontWeight.SemiBold),
    labelMedium = style(12, FontWeight.SemiBold),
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
