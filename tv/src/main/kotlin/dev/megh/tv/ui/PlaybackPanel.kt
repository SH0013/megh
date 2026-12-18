package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.tv.R
import dev.megh.tv.playback.PlaybackTuning
import dev.megh.tv.playback.VideoFit
import dev.megh.tv.ui.browse.focusWhenPlaced
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghShapes

internal enum class Adjustment(val label: String) {
    AUDIO("Audio delay"), SUBTITLE("Subtitle delay"), SPEED("Playback speed"), ZOOM("Custom zoom");

    fun change(value: PlaybackTuning, step: Int): PlaybackTuning = when (this) {
        AUDIO -> value.copy(audioMs = if (step == 0) 0 else (value.audioMs + step * 50).coerceIn(-3000, 3000))
        SUBTITLE -> value.copy(subtitleMs = if (step == 0) 0 else (value.subtitleMs + step * 50).coerceIn(-3000, 3000))
        SPEED -> value.copy(speed = if (step == 0) 100 else (value.speed + step * 5).coerceIn(50, 200))
        ZOOM -> value.copy(fit = if (step == 0) VideoFit.FIT else VideoFit.CUSTOM,
            zoom = if (step == 0) 110 else (value.zoom + step * 5).coerceIn(100, 200))
    }

    fun display(value: PlaybackTuning): String {
        fun delay(ms: Int) = when {
            ms < 0 -> "${-ms} ms earlier"
            ms > 0 -> "$ms ms later"
            else -> "0 ms"
        }
        return when (this) {
            AUDIO -> delay(value.audioMs)
            SUBTITLE -> delay(value.subtitleMs)
            SPEED -> "%.2f×".format(value.speed / 100.0)
            ZOOM -> if (value.fit == VideoFit.CUSTOM) "${value.zoom}%" else value.fit.label
        }
    }
}

@Composable
internal fun PlaybackPanel(
    modifier: Modifier,
    tuning: PlaybackTuning,
    hasSubtitles: Boolean,
    startAtZoom: Boolean,
    update: (PlaybackTuning) -> Unit,
    versions: (() -> Unit)?,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    technical: List<String>,
    autoplay: Boolean,
    toggleAutoplay: () -> Unit,
) {
    val first = remember { FocusRequester() }
    var info by remember { mutableStateOf(false) }
    Column(
        modifier.padding(36.dp).width(414.dp).heightIn(max = 450.dp)
            .clip(MeghShapes.Surface).background(MeghColors.Panel).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Playback", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text("◀  ▶  Adjust     ·     Select to reset     ·     Saved for this file",
            style = MaterialTheme.typography.bodySmall, color = MeghColors.TextSecondary)
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Adjustment.entries.filter { hasSubtitles || it != Adjustment.SUBTITLE }.forEach { option ->
                val focus = if (startAtZoom) Adjustment.ZOOM else Adjustment.AUDIO
                ListRow(
                    title = option.label,
                    trailing = option.display(tuning),
                    modifier = (if (option == focus) Modifier.focusRequester(first) else Modifier)
                        .onPreviewKeyEvent { event ->
                            val step = when (event.key) {
                                Key.DirectionLeft -> -1
                                Key.DirectionRight -> 1
                                else -> return@onPreviewKeyEvent false
                            }
                            if (event.type == KeyEventType.KeyDown) update(option.change(tuning, step))
                            true
                        },
                    onClick = { update(option.change(tuning, 0)) },
                )
            }
            versions?.let { ListRow(it, "Switch version", icon = R.drawable.ic_versions) }
            ListRow(toggleAutoplay, "Autoplay next", subtitle = if (autoplay) "On" else "Off")
            previous?.let { ListRow(it, "Previous", icon = R.drawable.ic_skip_previous) }
            next?.let { ListRow(it, "Next", icon = R.drawable.ic_skip_next) }
            ListRow({ info = !info }, "Playback information", icon = R.drawable.ic_info,
                subtitle = if (info) technical.joinToString("\n") else null, wrapText = true)
        }
    }
    LaunchedEffect(Unit) { first.focusWhenPlaced() }
}
