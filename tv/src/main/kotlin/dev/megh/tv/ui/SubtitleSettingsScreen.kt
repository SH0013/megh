package dev.megh.tv.ui

import dev.megh.tv.ui.theme.MeghType
import dev.megh.tv.ui.theme.MeghShapes
import android.util.TypedValue
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.tv.R
import dev.megh.tv.playback.applyMeghStyle
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.settings.SubtitlePosition
import dev.megh.tv.settings.next
import dev.megh.tv.ui.theme.MeghColors

private const val PREVIEW_BAR = 0.22f

/**
 * Size, colour, background and position for subtitles, over a live preview drawn by the
 * same view the player uses. Choices apply and save at once; there's no Save.
 */
@OptIn(UnstableApi::class)
@Composable
fun SubtitleSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    var style by remember { mutableStateOf(settings.subtitleStyle) }
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)

    fun update(new: dev.megh.tv.settings.SubtitleStyle) {
        style = new
        settings.subtitleStyle = new
    }

    Column(Modifier.fillMaxSize().padding(start = 40.dp, top = 28.dp, end = 40.dp)) {
        Text("Subtitles", style = MeghType.PageTitle)
        Spacer(Modifier.height(12.dp))
        // A bright-to-dark sample, so legibility shows against any scene.
        Box(
            Modifier
                .fillMaxWidth(0.7f)
                .height(150.dp)
                .clip(MeghShapes.Surface)
                .background(Brush.horizontalGradient(listOf(Color(0xFFE8E4DA), Color(0xFF6E7F92), Color(0xFF101418)))),
        ) {
            if (style.position == SubtitlePosition.BELOW_PICTURE) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(PREVIEW_BAR).align(Alignment.BottomCenter).background(Color.Black))
                Box(Modifier.fillMaxWidth().fillMaxHeight(PREVIEW_BAR).align(Alignment.TopCenter).background(Color.Black))
            }
            AndroidView(
                factory = { c -> SubtitleView(c) },
                update = {
                    // Mimics the player: a scope film's bar when "below the picture" is chosen.
                    val below = style.position == SubtitlePosition.BELOW_PICTURE
                    it.setBottomPaddingFraction(if (below) 0f else SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION)
                    val cue = Cue.Builder().setText("Subtitles will look like this")
                    if (below) cue.setLine(1f - PREVIEW_BAR, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
                    it.setCues(listOf(cue.build()))
                    it.applyMeghStyle(style, it.context)
                    // Full-screen size, not a fraction of this small box: what you see is what you get.
                    val screenHeight = it.resources.displayMetrics.heightPixels
                    it.setFixedTextSize(TypedValue.COMPLEX_UNIT_PX, style.size.fraction * screenHeight)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth(0.7f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingRow(
                icon = R.drawable.ic_subtitles,
                title = "Size",
                subtitle = style.size.label,
                onClick = { update(style.copy(size = style.size.next())) },
                modifier = Modifier.focusRequester(first),
            )
            SettingRow(
                icon = R.drawable.ic_palette,
                title = "Colour",
                subtitle = style.color.label,
                onClick = { update(style.copy(color = style.color.next())) },
            )
            SettingRow(
                icon = R.drawable.ic_movie,
                title = "Background",
                subtitle = style.background.label,
                onClick = { update(style.copy(background = style.background.next())) },
            )
            SettingRow(
                icon = R.drawable.ic_home,
                title = "Position",
                subtitle = style.position.label,
                onClick = { update(style.copy(position = style.position.next())) },
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
