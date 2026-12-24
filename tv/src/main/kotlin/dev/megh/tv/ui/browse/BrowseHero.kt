package dev.megh.tv.ui.browse

import dev.megh.tv.ui.theme.MeghShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.BrowseRow
import dev.megh.core.media.Title
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.R
import dev.megh.tv.ui.*
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghMotion

internal fun chooseHero(previous: String?, titles: List<Title>, rows: List<BrowseRow>): Title? =
    featuredTitles(previous, titles, rows).firstOrNull()

/** How many titles the hero takes turns with. */
internal const val FEATURED_COUNT = 5

/**
 * The titles the hero shows in turn: the one shown last first (so coming
 * back doesn't change it), then new and top-rated titles with TMDb title art
 * (a logo reads as key art; a plain still with the name typed over it reads
 * as a home video), then the rest that have a backdrop at all.
 */
internal fun featuredTitles(previous: String?, titles: List<Title>, rows: List<BrowseRow>, count: Int = FEATURED_COUNT): List<Title> {
    fun eligible(title: Title) = !title.info.backdropPath.isNullOrBlank()
    fun hasLogo(title: Title) = !title.info.logoPath.isNullOrBlank()
    val recent = rows.firstOrNull { it.key == "recent" }?.titles.orEmpty()
    val top = rows.firstOrNull { it.key == "top" }?.titles.orEmpty()
    val kept = previous?.let { key -> titles.firstOrNull { it.info.key == key && eligible(it) } }
    val pool = (recent + top).filter(::eligible)
    return (listOfNotNull(kept) + pool.filter(::hasLogo) + pool + titles.filter(::eligible))
        .distinctBy { it.info.key }
        .take(count)
}

/** "Drama · 2014 · 2h 42m", or seasons for a show: only what's known. */
internal fun Title.browseMeta(separator: String = "  ·  "): String = listOfNotNull(
    info.genres.firstOrNull(),
    info.year?.toString(),
    when (this) {
        is Title.Film -> info.runtimeMinutes?.takeIf { it > 0 }?.let { MediaLabels.duration(it * 60000L) }
        is Title.Series -> show.seasons.keys.count { it > 0 }.takeIf { it > 0 }?.let {
            if (it == 1) "1 season" else "$it seasons"
        }
    },
).joinToString(separator)

private val HeroShape = MeghShapes.Surface

/** Title art (72) + facts (21) + three lines of story (63) + the gaps between. */
private val HeroTextHeight = 172.dp

/** Full-bleed: title art (60) + facts (21) + two lines of story (42) + the gaps. */
private val HeroTextHeightCompact = 140.dp

/** One line of story. */
private val StoryLine = 21.dp

/** The hero's words and buttons, full-bleed, with [storyLines] of story: what's left above the first row. */
internal fun heroBlockHeight(storyLines: Int = 2) = heroTextHeight(storyLines) + 8.dp + 4.dp + 8.dp + 40.dp + 8.dp

private fun heroTextHeight(storyLines: Int) = HeroTextHeightCompact - StoryLine * (2 - storyLines)

internal val HeroBlockHeight = heroBlockHeight()

/**
 * The featured title's artwork behind the whole page, darkened on the left
 * (for the words) and at the foot (for the first row). It fades to black once
 * the rows below are being browsed.
 */
@Composable
internal fun HeroBackdrop(title: Title?, images: ImageLoader?, visible: Boolean) {
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (visible && title != null) 1f else 0f, androidx.compose.animation.core.tween(MeghMotion.MS * 2), label = "backdrop",
    )
    if (title == null || alpha == 0f) return
    val fade = androidx.compose.animation.core.tween<Float>(MeghMotion.MS * 2, easing = MeghMotion.easing)
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        androidx.compose.animation.Crossfade(title, Modifier.fillMaxSize(), animationSpec = fade, label = "backdrop art") { shown ->
            RemoteImage(
                TmdbImages.backdropLarge(shown.info.backdropPath), images, "",
                // A touch larger than the screen: some backdrops carry thin black bars in the picture itself.
                Modifier.fillMaxSize().graphicsLayer { scaleX = 1.04f; scaleY = 1.04f }, large = true,
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = .9f), .4f to Color.Black.copy(alpha = .5f), .7f to Color.Transparent,
        )))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .55f), .18f to Color.Transparent, .42f to Color.Transparent, .68f to Color.Black.copy(alpha = .9f), 1f to Color.Black,
        )))
    }
}

/**
 * The featured title, as on Netflix's TV home: artwork in a rounded frame,
 * logo, a line of facts, the synopsis, then Play and More info. The frame
 * itself isn't focusable: the buttons are, so there's no outline round the
 * whole picture. [extra] sits after the buttons (All films, Filters).
 */
@Composable
internal fun BrowseHero(
    title: Title, images: ImageLoader?, onPlay: (Title) -> Unit, onOpen: (Title) -> Unit,
    play: FocusRequester, modifier: Modifier, extra: @Composable RowScope.() -> Unit = {},
    /** Which of the featured titles this is, and how many take turns: small dots, none for one. */
    page: Int = 0, pages: Int = 1,
    /**
     * The words and buttons only, the artwork being the page's own background ([HeroBackdrop]),
     * as on Netflix's and Apple TV's home: no frame, and room for a whole row below.
     */
    fullBleed: Boolean = false,
    /** Full-bleed: how many lines of story (one under a page's tools line). */
    storyLines: Int = 2,
    action: String = "Play",
    contextLine: String? = null,
    compact: Boolean = false,
) {
    val fade = androidx.compose.animation.core.tween<Float>(MeghMotion.MS * 2, easing = MeghMotion.easing)
    val inset = if (fullBleed) RowStart else 28.dp
    Box(if (fullBleed) modifier else modifier.clip(HeroShape).background(MeghColors.Surface)) {
        // The picture and the words change together when the hero moves on; the buttons stay
        // put (and keep focus), only what they act on changes.
        if (!fullBleed) {
            androidx.compose.animation.Crossfade(title, Modifier.fillMaxSize(), animationSpec = fade, label = "hero art") { shown ->
                // A touch larger than the frame: some backdrops carry thin black bars in the picture itself.
                RemoteImage(
                    TmdbImages.backdropLarge(shown.info.backdropPath), images, "",
                    Modifier.fillMaxSize().graphicsLayer { scaleX = 1.06f; scaleY = 1.06f }, large = true,
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = .88f), .45f to Color.Black.copy(alpha = .35f), .75f to Color.Transparent,
            )))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to Color.Black.copy(alpha = .8f))))
        }
        if (pages > 1) Row(
            Modifier.align(Alignment.BottomEnd).padding(end = inset, bottom = if (fullBleed) 16.dp else 34.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(pages) { i ->
                Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (i == page) Color.White else MeghColors.TextTertiary.copy(alpha = .45f)))
            }
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = inset, end = inset, bottom = if (fullBleed) 8.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // One height for every title, so the buttons below never jump when the hero moves on.
            val textHeight = if (compact) 98.dp else if (fullBleed) heroTextHeight(storyLines) else HeroTextHeight
            androidx.compose.animation.Crossfade(title, Modifier.fillMaxWidth().height(textHeight), animationSpec = fade, label = "hero text") { shown ->
                val info = shown.info
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
                    // Without title art, the name on one line: two lines of headline pushed the story down.
                    TitleArt(info.displayTitle, TmdbImages.logo(info.logoPath), images, Modifier.fillMaxWidth(.38f), height = if (compact) 40.dp else if (fullBleed) 60.dp else 72.dp,
                        maxLines = 1, style = MaterialTheme.typography.headlineMedium)
                    val meta = listOfNotNull(
                        contextLine?.takeIf { shown == title },
                        shown.browseMeta().takeIf { it.isNotBlank() },
                    ).joinToString("   ·   ")
                    if (meta.isNotBlank()) Text(
                        meta, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(.5f),
                    )
                    if (info.overview.isNotBlank()) Text(
                        info.overview, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .9f),
                        maxLines = if (fullBleed) storyLines else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(if (compact) .6f else if (fullBleed) .45f else .5f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                // Coming up from the rows (or down from the bar) lands on Play, as on Netflix.
                Modifier.focusProperties { onEnter = { play.requestFocus() } }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MeghButton({ onPlay(title) }, Modifier.focusRequester(play), variant = ButtonVariant.Primary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(R.drawable.ic_play, size = 16.dp, tint = androidx.tv.material3.LocalContentColor.current)
                        Spacer(Modifier.width(8.dp))
                        Text(action)
                    }
                }
                MeghButton({ onOpen(title) }) { Text("More info") }
                extra()
            }
        }
    }
}
