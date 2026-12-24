package dev.megh.tv.ui

import dev.megh.tv.ui.theme.MeghType
import dev.megh.tv.ui.theme.MeghShapes
import androidx.activity.compose.BackHandler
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
import androidx.tv.material3.Text
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.settings.SubtitlePosition
import dev.megh.tv.settings.next

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.megh.tv.playback.CaptionText
import dev.megh.tv.settings.SubtitleStyle

internal data class SubtitleChoice(val label: String, val value: String, val change: () -> Unit)

internal fun subtitleChoices(style: SubtitleStyle, update: (SubtitleStyle) -> Unit) = buildList {
    add(SubtitleChoice("Use file styling", if (style.overrideStyle) "Off" else "On") {
        update(style.copy(overrideStyle = !style.overrideStyle))
    })
    if (style.overrideStyle) {
        add(SubtitleChoice("Size", style.size.label) { update(style.copy(size = style.size.next())) })
        add(SubtitleChoice("Weight", style.weight.label) { update(style.copy(weight = style.weight.next())) })
        add(SubtitleChoice("Colour", style.color.label) { update(style.copy(color = style.color.next())) })
        add(SubtitleChoice("Outline", style.outline.label) { update(style.copy(outline = style.outline.next())) })
        add(SubtitleChoice("Shadow", style.shadow.label) { update(style.copy(shadow = style.shadow.next())) })
        add(SubtitleChoice("Background", style.background.label) { update(style.copy(background = style.background.next())) })
        add(SubtitleChoice("Position", style.position.label) { update(style.copy(position = style.position.next())) })
    }
    add(SubtitleChoice("Reset style", "") { update(SubtitleStyle()) })
}

@Composable
internal fun SubtitlePreview(style: SubtitleStyle, modifier: Modifier) {
    Box(modifier.clip(MeghShapes.Surface).background(
        Brush.horizontalGradient(listOf(Color(0xFFE8E4DA), Color(0xFF6E7F92), Color(0xFF101418))),
    ), contentAlignment = Alignment.Center) {
        val below = style.position == SubtitlePosition.BELOW_PICTURE && style.overrideStyle
        if (below) Box(Modifier.fillMaxWidth().fillMaxHeight(.45f).align(Alignment.BottomCenter).background(Color.Black))
        AndroidView(
            factory = { CaptionText(it) },
            update = {
                if (style.overrideStyle) it.show("A new day", style, if (below) .06f else .24f)
                else it.show("File styling", SubtitleStyle(), .24f)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun SubtitleSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    var style by remember { mutableStateOf(settings.subtitleStyle) }
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    Row(Modifier.fillMaxSize().padding(36.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Subtitles", style = MeghType.PageTitle)
            Spacer(Modifier.height(24.dp))
            SubtitlePreview(style, Modifier.fillMaxWidth().height(180.dp))
            Spacer(Modifier.height(16.dp))
            Text(if (style.overrideStyle) "Applies to text subtitles. Image subtitles keep their original look."
                else "Subtitle appearance comes from the video file.")
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            subtitleChoices(style) { style = it; settings.subtitleStyle = it }.forEachIndexed { i, option ->
                ListRow(option.change, option.label, if (i == 0) Modifier.focusRequester(first) else Modifier,
                    trailing = option.value, onPanel = false)
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}
