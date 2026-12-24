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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import dev.megh.tv.R

/** Monochrome TV controls and branding keep the focus on the artwork. */
object MeghColors {
    val Night = Color.Black
    val Surface = Color(0xFF181818)
    val SurfaceHigh = Color(0xFF2E2E2E)
    val Brand = Color(0xFF383838)
    val Text = Color(0xFFF5F5F5)
    val TextMuted = Color(0xFFA3A3A3)
    /** Secondary and tertiary text over pictures (white, so it takes the picture's tone). */
    val TextSecondary = Color(0xB3FFFFFF)
    val TextTertiary = Color(0x99FFFFFF)

    /** Focus outline on cards. */
    val Focus = Color.White

    /** Resting button fill: a translucent grey that reads on pictures too. */
    val Button = Color(0x40FFFFFF)
    /** Keep idle actions dark so white always indicates remote focus. */
    val ButtonPrimary = Color(0xE63D3D3D)
    /** Thin outlines: format chips, dividers. */
    val Hairline = Color(0x4DFFFFFF)
    /** Progress and seek bars: the unplayed track, and the played part. */
    val Track = Color(0x40FFFFFF)
    val Fill = Color(0xF2FFFFFF)
    /** Darkening over pictures behind text and controls. */
    val Scrim = Color(0xB3000000)
    val ScrimStrong = Color(0xE6000000)
    /** Panels and menus that float over video or pictures. */
    val Panel = Color(0xF5151515)
    /** The avatar and other neutral discs. */
    val Disc = Color(0xFF3A3A3A)
    /** Panel rows at rest: light grey text on the dark panel. */
    val PanelText = Color(0xFFE6E6E6)
    /** The top bar's band, and the dark under text over photos and documents. */
    val Band = Color(0xCC000000)
    val Veil = Color(0x99000000)
    /** Hairline round floating panels. */
    val PanelEdge = Color(0x26FFFFFF)
}

/**
 * Every corner in Megh comes from here, so a control never looks square on
 * one screen and round on the next. Controls are pills; artwork has a small
 * radius; surfaces that hold rows of text have a medium one.
 */
object MeghShapes {
    /** Buttons, chips, filter pills, tabs, player buttons, progress bars, the seek bubble. */
    val Pill = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
    /** Artwork: cards, posters, stills, folder and file tiles. */
    val Card = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    /** List rows, panels, dialogs, the search field, toasts, the QR code's frame. */
    val Surface = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    /** Format chips ("1080p", "DTS 5.1"). */
    val Badge = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
    /** The avatar, cast portraits, page dots, the watched mark. */
    val Circle = androidx.compose.foundation.shape.CircleShape
}

/** Margins and gaps shared by every page. */
object MeghSpacing {
    /** Left and right page margin: text, buttons and the first card of every row line up on it. */
    val Page = 48.dp
    /** Between sections of a page (rows, Cast, More like this). */
    val Section = 28.dp
    /** Between controls in a row. */
    val Gap = 12.dp
}

/** Text roles, so the same kind of text looks the same everywhere. */
object MeghType {
    /** A page's own name: "All films", "Settings", "Search". */
    val PageTitle get() = typography.headlineMedium
    /** A row or section heading: "Continue watching", "Cast", "Seasons". */
    val SectionTitle = style(16, FontWeight.SemiBold, 21, tracking = -0.2)
    val Body get() = typography.bodyMedium
    /** Quiet facts: "2014 · 2h 42m", "42m left". Take [MeghColors.TextSecondary] with it. */
    val Meta get() = typography.bodySmall
}

/** Paints the window black before Compose draws, so there's no flash. Every activity calls this first. */
fun Activity.applyMeghTheme() {
    window.setBackgroundDrawable(ColorDrawable(MeghColors.Night.toArgb()))
}

/** The brand face: only the "megh" wordmark uses it now. */
val Sora = FontFamily(
    Font(R.font.sora_regular, FontWeight.Normal),
    Font(R.font.sora_semibold, FontWeight.SemiBold),
    Font(R.font.sora_bold, FontWeight.Bold),
)

/** The text face: neutral and legible from the sofa, the way streaming services read. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 6, tracking: Double = 0.0) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.sp)

/** Big type set tight, small type given room: the way streaming apps read from the sofa. */
private val typography = Typography(
    // Sized against Netflix's TV app at the same screen width (960 dp): calm, not shouty.
    // A step below where they were: row headings 16, tabs 14, story and facts 13.
    displaySmall = style(26, FontWeight.Bold, 32, tracking = -0.5),
    headlineMedium = style(22, FontWeight.Bold, 28, tracking = -0.4),
    headlineSmall = style(18, FontWeight.SemiBold, 24, tracking = -0.2),
    titleMedium = style(14, FontWeight.SemiBold, 19, tracking = -0.1),
    titleSmall = style(13, FontWeight.SemiBold, 18),
    bodyMedium = style(13, line = 19),
    bodySmall = style(11, line = 16),
    labelLarge = style(13, FontWeight.Medium, 18),
    labelMedium = style(11, FontWeight.Medium, 15),
)

/** Digits all the same width, so clocks and number columns never shift as they change. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** One motion for everything that moves: quick, eased out. */
object MeghMotion {
    const val MS = 200
    val easing = androidx.compose.animation.core.FastOutSlowInEasing
}

@Composable
fun MeghTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Color.White,
        onPrimary = Color.Black,
        secondary = Color.White,
        onSecondary = Color.Black,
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
