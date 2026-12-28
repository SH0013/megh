package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.Title
import dev.megh.core.media.Watch
import dev.megh.core.media.WatchEntry
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.ui.browse.BrowseTile
import dev.megh.tv.ui.browse.browseMeta
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghType

/**
 * A card's width in a row: four and a half on screen, as Netflix's TV rows
 * show them, so the next card always peeks in at the right.
 */
fun rowCardWidth(screenWidth: Dp): Dp = screenWidth * 0.215f

/** A card's picture height: every card is 16:9. */
fun cardHeight(width: Dp): Dp = width * 9f / 16f

/** The line under a card (its facts, in focus) and the gap above it. Always reserved, so nothing moves. */
val CardCaptionHeight = 26.dp

/**
 * Megh's one artwork card: 16:9, the title's backdrop with its TMDb logo (or
 * name) on the darkened foot, a white progress line for something part-way
 * through, a white ring in focus. Under it, in focus only, one quiet line of
 * facts. Every row, grid and list of films and shows uses this card, so the
 * shape never switches between poster and landscape.
 */
@Composable
fun TitleCard(
    title: Title,
    images: ImageLoader?,
    onClick: () -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    watched: Boolean = false,
    /** The line under the card in focus; the title's facts ("Action · 2014 · 2h 42m") by default. */
    caption: String? = null,
    showCaption: Boolean = true,
    onFocus: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        BrowseTile(title, onClick, modifier.size(width, cardHeight(width)).semantics {
            contentDescription = title.info.displayTitle
            if (watched) stateDescription = "Watched"
            else if (progress != null) stateDescription = "${(progress * 100).toInt()} percent watched"
        }, onFocus = { focused = it; onFocus(it) }) {
            TitleCardArt(title, images, progress, watched)
        }
        if (showCaption) Text(
            if (focused) caption ?: title.browseMeta("  ·  ") else "",
            style = MeghType.Meta, color = MeghColors.TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp).height(CardCaptionHeight - 8.dp),
        )
    }
}

/** A Drive file (a home video, a photo) as the same 16:9 card: Drive's picture, its name under it in focus. */
@Composable
fun DriveCard(file: DriveFile, images: ImageLoader?, onClick: () -> Unit, width: Dp, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        WithCardMenu(CardTarget(MediaLabels.title(file), listOf(file))) {
            BrowseTile(null, onClick, modifier.size(width, cardHeight(width)), onFocus = { focused = it }) {
                Thumbnail(file, images, Modifier.fillMaxSize())
                // Named on the dark foot, as a film's card is.
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to MeghColors.ScrimStrong)))
                Text(
                    MediaLabels.title(file), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 12.dp, bottom = 9.dp),
                )
            }
        }
        Text(
            if (focused) listOfNotNull(
                file.createdTime?.take(4),
                file.videoMediaMetadata?.durationMillis?.toLongOrNull()?.let { MediaLabels.duration(it) },
            ).joinToString("  ·  ") else "",
            style = MeghType.Meta, color = MeghColors.TextSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp).height(CardCaptionHeight - 8.dp),
        )
    }
}

/** A card's picture: backdrop, else the poster on a wash; the logo or name on a dark foot. */
@Composable
fun TitleCardArt(title: Title, images: ImageLoader?, progress: Float? = null, watched: Boolean = false) {
    val info = title.info
    val backdrop = TmdbImages.backdrop(info.cardBackdropPath ?: info.backdropPath)
    val poster = TmdbImages.poster(info.posterPath)
    // A language tag on TMDb's image doesn't guarantee a readable title in the TV crop.
    val nameOnArt = backdrop != null || poster != null || info.logoPath != null
    Box(Modifier.fillMaxSize()) {
        when {
            backdrop != null -> RemoteImage(backdrop, images, "", Modifier.fillMaxSize())
            poster != null -> PosterOnBlack(poster, images, Modifier.fillMaxSize())
            else -> RemoteImage(null, images, if (nameOnArt) "" else info.displayTitle, Modifier.fillMaxSize())
        }
        if (nameOnArt) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to MeghColors.ScrimStrong)))
            TitleArt(
                info.displayTitle, TmdbImages.logoCard(info.logoPath), images,
                Modifier.align(Alignment.BottomStart)
                    .padding(start = 10.dp, end = 12.dp, bottom = if (progress != null) 12.dp else 9.dp)
                    .fillMaxWidth(0.8f),
                height = 26.dp, maxLines = 1,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
        }
        if (title is Title.Series && currentPreferences()["list/Watchlist/" + info.key] == "New episodes") {
            Text("New episodes", modifier = Modifier.align(Alignment.TopStart).background(MeghColors.ScrimStrong).padding(4.dp),
                style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
        if (watched) WatchedMark(Modifier.align(Alignment.TopEnd))
        if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
    }
}

/**
 * Under a Continue watching card: what's next and how long is left
 * ("S1 E8 · 23m left", "42m left").
 */
fun continueCaption(title: Title, watch: Map<String, WatchEntry>): String? {
    fun left(entry: WatchEntry?) = entry?.takeIf { it.durationMs > 0 }
        ?.let { MediaLabels.duration((it.durationMs - it.positionMs).coerceAtLeast(0)) + " left" }
    return when (title) {
        is Title.Film -> left(title.files.mapNotNull { watch[it.id] }.filter { it.resumable }.maxByOrNull { it.updatedAt })
        is Title.Series -> Watch.upNext(title.show, watch).let { next ->
            val number = if (next.episode.isSpecial) next.episode.name else "S${next.episode.season} E${next.episode.episode}"
            listOfNotNull(number, left(watch[next.file.id]?.takeIf { next.positionMs > 0 })).joinToString("  ·  ")
        }
    }
}
