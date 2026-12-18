package dev.megh.tv.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.tv.playback.VideoFit
import dev.megh.tv.ui.browse.focusWhenPlaced

@Composable
internal fun ScreenSizeOptions(selected: VideoFit, choose: (VideoFit) -> Unit) {
    val focus = remember { FocusRequester() }
    Column {
        Text("Screen size", style = MaterialTheme.typography.headlineSmall, color = Color.White,
            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
        VideoFit.entries.forEach { mode ->
            ListRow(
                title = mode.label,
                subtitle = mode.explanation,
                checked = mode == selected,
                modifier = if (mode == selected) Modifier.focusRequester(focus) else Modifier,
                onClick = { choose(mode) },
            )
        }
    }
    LaunchedEffect(selected) { focus.focusWhenPlaced() }
}
