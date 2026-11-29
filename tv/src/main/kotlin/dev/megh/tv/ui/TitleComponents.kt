package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import coil.compose.AsyncImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.Title
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.ui.theme.MeghColors
import java.util.Locale

val PosterWidth = 132.dp
val PosterHeight = PosterWidth * 1.5f

/** An image from the web (TMDb), with the title in its place while loading or when there's none. */
@Composable
fun RemoteImage(url: String?, images: ImageLoader?, fallback: String, modifier: Modifier = Modifier) {
    if (url == null || images == null) {
        TitleFallback(fallback, modifier)
        return
    }
    // Plain AsyncImage over the title, not SubcomposeAsyncImage: a sub-tree per
    // poster made scrolling rows stutter on the stick.
    var loaded by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) TitleFallback(fallback, Modifier.fillMaxSize())
        AsyncImage(
            model = url,
            imageLoader = images,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded = true },
        )
    }
}

@Composable
private fun TitleFallback(text: String, modifier: Modifier) {
    Box(modifier.background(MeghColors.Surface).padding(10.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** A film or show as a 2:3 poster, no caption: the hero above names what's focused. */
@Composable
fun PosterTile(
    info: TitleInfo,
    images: ImageLoader?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
) {
    Tile(PosterWidth, PosterHeight, onClick, modifier, onFocused = onFocused) {
        RemoteImage(TmdbImages.poster(info.posterPath), images, info.displayTitle, Modifier.fillMaxSize())
    }
}

/** A film or show's poster, with its menu (hold Select). */
@Composable
fun TitlePoster(title: Title, images: ImageLoader?, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) =
    WithCardMenu(CardTarget(title.info.displayTitle, title.files, title)) {
        PosterTile(title.info, images, onClick, modifier, onFocused)
    }

/**
 * A 16:9 card for something you're part-way through: TMDb's backdrop when the
 * file is a known title, Drive's own frame otherwise.
 */
@Composable
fun BackdropTile(
    file: DriveFile,
    info: TitleInfo?,
    caption: String,
    images: ImageLoader?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    progress: Float? = null,
) {
    Tile(VideoCardWidth, VideoCardWidth * 9f / 16f, onClick, modifier, title = caption, onFocused = onFocused) {
        Box(Modifier.fillMaxSize()) {
            val backdrop = TmdbImages.backdrop(info?.backdropPath)
            if (backdrop != null) {
                RemoteImage(backdrop, images, caption, Modifier.fillMaxSize())
            } else {
                Thumbnail(file, images, Modifier.fillMaxSize())
            }
            if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
        }
    }
}

/** "2006 · ★ 6.2 · 2h 30m · Action, Drama". */
fun TitleInfo.metaLine(): String = listOfNotNull(
    year?.toString(),
    rating?.let { "★ " + String.format(Locale.US, "%.1f", it) },
    runtimeMinutes?.takeIf { it > 0 }?.let { MediaLabels.duration(it * 60_000L) },
    genres.take(3).joinToString(", ").ifEmpty { null },
).joinToString(" · ")

/** What the hero shows for whatever has focus. */
data class Featured(
    val title: String,
    /** The other-language title, when there is one. */
    val subtitle: String?,
    val meta: String,
    val overview: String,
    val backdrop: String?,
    /** Drive's frame when TMDb has no picture. */
    val file: DriveFile?,
)

fun TitleInfo.featured(file: DriveFile? = null) = Featured(
    title = displayTitle,
    subtitle = null,
    meta = metaLine(),
    overview = overview,
    backdrop = TmdbImages.backdrop(backdropPath),
    file = file,
)

fun DriveFile.featured() = Featured(
    title = MediaLabels.title(this),
    subtitle = null,
    meta = if (isVideo) MediaLabels.videoDetails(this) else MediaLabels.photoDetails(this),
    overview = "",
    backdrop = null,
    file = this,
)

fun Title.featured() = info.featured()
