package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.AccessError
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.drive.VideoBadges
import dev.megh.core.media.WatchEntry
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors

/**
 * A video's page: backdrop, title, details, and Play, or Resume and Play from
 * start once it's been started. [onPlay] takes the position to start at.
 */
@Composable
fun DetailsScreen(
    file: DriveFile,
    images: ImageLoader?,
    watched: WatchEntry?,
    /** "Is this a film?": look it up on TMDb by hand. Null hides the button. */
    onFindTitle: (() -> Unit)? = null,
    onPlay: (Long) -> Unit,
) {
    val resume = watched?.takeIf { it.resumable }
    val play = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
        Thumbnail(file, images, Modifier.fillMaxSize(), sizePx = BACKDROP_PX)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to MeghColors.Night, 0.75f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to MeghColors.Night)))
        Column(
            Modifier.fillMaxWidth(0.6f).align(Alignment.BottomStart).padding(start = 48.dp, bottom = 48.dp),
        ) {
            Text(MediaLabels.title(file), style = MaterialTheme.typography.displaySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Text(MediaLabels.videoDetails(file), style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
            // The title is cleaned up; the real file name stays one glance away.
            Spacer(Modifier.height(4.dp))
            Text(file.name, style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // The resolution is in the line above already.
            val badges = remember(file) {
                val resolution = MediaLabels.resolution(file.videoMediaMetadata?.width, file.videoMediaMetadata?.height)
                VideoBadges.of(file, includeAudio = false).filter { it != resolution }
            }
            if (badges.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Badges(badges)
            }
            if (resume != null) {
                Spacer(Modifier.height(16.dp))
                ProgressBar(resume.progress, Modifier.width(240.dp).clip(dev.megh.tv.ui.theme.MeghShapes.Pill))
            }
            Spacer(Modifier.height(24.dp))
            if (file.isDownloadable) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MeghButton(onClick = { onPlay(resume?.positionMs ?: 0) }, modifier = Modifier.focusRequester(play)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(R.drawable.ic_play, size = 20.dp, tint = LocalButtonTint())
                            Spacer(Modifier.width(6.dp))
                            Text(if (resume != null) "Resume ${MediaLabels.clock(resume.positionMs)}" else "Play")
                        }
                    }
                    if (resume != null) {
                        MeghButton(onClick = { onPlay(0) }) { Text("Play from start") }
                    }
                    if (onFindTitle != null) {
                        MeghButton(onClick = onFindTitle) { Text("Is this a film or show?") }
                    }
                }
            } else {
                Text(AccessError.NOT_ALLOWED.title, style = MaterialTheme.typography.titleMedium)
                Text(AccessError.NOT_ALLOWED.message, style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
            }
        }
    }
    LaunchedEffect(Unit) {
        if (file.isDownloadable) runCatching { play.requestFocus() }
    }
}

@Composable
private fun LocalButtonTint(): Color = androidx.tv.material3.LocalContentColor.current
