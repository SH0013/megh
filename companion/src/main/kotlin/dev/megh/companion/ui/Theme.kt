package dev.megh.companion.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.megh.companion.R

/** Megh's palette; see branding/README.md. */
object MeghColors {
    val Night = Color(0xFF120D2E)
    val Surface = Color(0xFF1E1846)
    val SurfaceHigh = Color(0xFF2A2360)
    val Indigo = Color(0xFF5B3DF5)
    val Lilac = Color(0xFF9A86FF)
    val Text = Color(0xFFF4F2FF)
    val TextMuted = Color(0xFFB4ADD6)
    val Error = Color(0xFFFFB4A9)
}

val Sora = FontFamily(
    Font(R.font.sora_regular, FontWeight.Normal),
    Font(R.font.sora_semibold, FontWeight.SemiBold),
    Font(R.font.sora_bold, FontWeight.Bold),
)

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 8) =
    TextStyle(fontFamily = Sora, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp)

@Composable
fun MeghTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = MeghColors.Indigo,
            onPrimary = Color.White,
            secondary = MeghColors.Lilac,
            background = MeghColors.Night,
            onBackground = MeghColors.Text,
            surface = MeghColors.Night,
            onSurface = MeghColors.Text,
            surfaceVariant = MeghColors.Surface,
            onSurfaceVariant = MeghColors.TextMuted,
            outline = MeghColors.SurfaceHigh,
            error = MeghColors.Error,
        ),
        typography = Typography(
            headlineMedium = style(28, FontWeight.Bold, 36),
            titleLarge = style(20, FontWeight.SemiBold),
            titleMedium = style(16, FontWeight.SemiBold),
            bodyLarge = style(16),
            bodyMedium = style(14),
            bodySmall = style(12),
            labelLarge = style(15, FontWeight.SemiBold),
        ),
    ) {
        // Text defaults to this; there's no Surface at the root to set it.
        CompositionLocalProvider(LocalContentColor provides MeghColors.Text, content = content)
    }
}
