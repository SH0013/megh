package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    /** The title's logo, shown instead of [title] when TMDb has one. */
    val logo: String? = null,
)

fun TitleInfo.featured(file: DriveFile? = null) = Featured(
    title = displayTitle,
    subtitle = null,
    meta = metaLine(),
    overview = overview,
    backdrop = TmdbImages.backdrop(backdropPath),
    file = file,
    logo = TmdbImages.logo(logoPath),
)

/**
 * A title as Netflix shows it: its logo artwork where TMDb has one (left
 * aligned, at most [height] tall), else the name in large type. The name
 * stays until the logo has loaded, so nothing jumps.
 */
@Composable
fun TitleArt(name: String, logo: String?, images: ImageLoader?, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 96.dp, maxLines: Int = 2) {
    // 0 loading, 1 shown, 2 too dark to read on black (the name in type instead).
    var state by remember(logo) { mutableStateOf(0) }
    // The same height whether it ends up the name or the logo, so nothing below
    // jumps when the logo arrives (it loads after the page appears).
    Box(modifier.height(height), contentAlignment = Alignment.BottomStart) {
        if (state != 1) {
            Text(name, style = MaterialTheme.typography.displaySmall, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
        if (logo != null && images != null && state != 2) {
            AsyncImage(
                model = logo,
                imageLoader = images,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                // Invisible until judged, so a dark logo never flashes up.
                alpha = if (state == 1) 1f else 0f,
                modifier = Modifier.height(height).fillMaxWidth(),
                onSuccess = { result ->
                    val bitmap = (result.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    state = if (bitmap != null && tooDarkOnBlack(bitmap)) 2 else 1
                },
            )
        }
    }
}

/**
 * Whether a logo's visible pixels are, on average, too dark to read on Megh's
 * black (a brown script, say). Looks at a 24×24 sample, so it's quick.
 */
private fun tooDarkOnBlack(bitmap: android.graphics.Bitmap): Boolean {
    val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    var sum = 0.0
    var count = 0
    for (y in 0 until 24) for (x in 0 until 24) {
        val c = small.getPixel(x, y)
        if (android.graphics.Color.alpha(c) < 128) continue
        sum += (0.2126 * android.graphics.Color.red(c) + 0.7152 * android.graphics.Color.green(c) + 0.0722 * android.graphics.Color.blue(c)) / 255
        count++
    }
    if (small !== bitmap) small.recycle()
    return count > 0 && sum / count < 0.28
}

fun DriveFile.featured() = Featured(
    title = MediaLabels.title(this),
    subtitle = null,
    meta = if (isVideo) MediaLabels.videoDetails(this) else MediaLabels.photoDetails(this),
    overview = "",
    backdrop = null,
    file = this,
)

fun Title.featured() = info.featured()
