package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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

/**
 * Big art (the hero, a page's backdrop): full colour depth, so dark skies
 * don't band, fading in. The same request fetches it ahead of time (the
 * hero's next picture), so the cached copy is found when it's shown.
 */
fun largeImageRequest(context: android.content.Context, url: String): coil.request.ImageRequest =
    coil.request.ImageRequest.Builder(context)
        .data(url)
        .allowRgb565(false)
        .bitmapConfig(android.graphics.Bitmap.Config.ARGB_8888)
        .crossfade(dev.megh.tv.ui.theme.MeghMotion.MS)
        // Its own entry: the loader caches RGB565 copies of the same picture for cards.
        .memoryCacheKey("$url#full")
        .build()

/** An image from the web (TMDb), with the title in its place while loading or when there's none. */
@Composable
fun RemoteImage(
    url: String?, images: ImageLoader?, fallback: String, modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    /** Big art (hero, page backdrop): full colour depth, so dark skies don't band, and a soft fade in. */
    large: Boolean = false,
) {
    if (url == null || images == null) {
        TitleFallback(fallback, modifier)
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val model: Any = if (!large) url else remember(url) { largeImageRequest(context, url) }
    // Plain AsyncImage over the title, not SubcomposeAsyncImage: a sub-tree per
    // poster made scrolling rows stutter on the stick.
    var loaded by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) TitleFallback(fallback, Modifier.fillMaxSize())
        AsyncImage(
            model = model,
            imageLoader = images,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = alignment,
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

/**
 * The big picture behind a title page: the backdrop; else the poster standing
 * sharp at the right on black (the page's words are on the left); else Drive's
 * own frame.
 */
@Composable
fun WideArt(backdrop: String?, poster: String?, file: DriveFile?, images: ImageLoader?, modifier: Modifier = Modifier, sizePx: Int = THUMB_PX, large: Boolean = false) {
    Box(modifier) {
        when {
            backdrop != null -> RemoteImage(backdrop, images, "", Modifier.fillMaxSize(), large = large)
            poster != null -> PosterOnBlack(poster, images, Modifier.fillMaxSize(), Alignment.CenterEnd, large = large)
            file != null -> Thumbnail(file, images, Modifier.fillMaxSize(), sizePx = sizePx)
        }
    }
}

/**
 * A title that has only a tall poster, in a wide frame: the whole poster,
 * uncropped and sharp, on plain black. Centred on a card; at the right on a
 * title page, where its left edge fades into the black so there's no seam.
 * No blurred wash: on the stick it could only be a smear of colours.
 */
@Composable
fun PosterOnBlack(
    poster: String, images: ImageLoader?, modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center, large: Boolean = false,
) {
    Box(modifier.background(MeghColors.Night), contentAlignment = alignment) {
        val fade = alignment == Alignment.CenterEnd
        RemoteImage(
            poster, images, "",
            Modifier.fillMaxHeight().aspectRatio(2f / 3f).then(
                if (!fade) Modifier else Modifier
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.18f to Color.Black), blendMode = BlendMode.DstIn)
                    },
            ),
            large = large,
        )
    }
}
/**
 * A title as Netflix shows it: its logo artwork where TMDb has one (left
 * aligned, at most [height] tall), else the name in large type. The name
 * stays until the logo has loaded, so nothing jumps.
 */
@Composable
fun TitleArt(
    name: String,
    logo: String?,
    images: ImageLoader?,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 96.dp,
    maxLines: Int = 2,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.displaySmall,
) {
    // Keep dark logos legible against the scrim by using their alpha mask in white.
    var state by remember(logo) { mutableStateOf(0) }
    // The same height whether it ends up the name or the logo, so nothing below
    // jumps when the logo arrives (it loads after the page appears).
    Box(modifier.height(height), contentAlignment = Alignment.BottomStart) {
        if (state == 0 || images == null) {
            Text(name, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
        if (logo != null && images != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            AsyncImage(
                model = remember(logo, context) {
                    coil.request.ImageRequest.Builder(context).data(logo).allowHardware(false).build()
                },
                imageLoader = images,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                // Invisible until judged, so a dark logo never flashes up.
                alpha = if (state == 0) 0f else 1f,
                colorFilter = if (state == 2) androidx.compose.ui.graphics.ColorFilter.tint(Color.White) else null,
                onError = { state = 0 },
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
