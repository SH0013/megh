package dev.megh.tv.ui.browse

import dev.megh.tv.ui.theme.MeghShapes
import android.os.SystemClock
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.megh.tv.ui.theme.MeghColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import dev.megh.core.media.*
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.BuildConfig
import dev.megh.tv.ui.*
import kotlinx.coroutines.delay

private val Corners = MeghShapes.Card

/** Same return-focus and Menu-key contract as Tile, without its scale or caption space. */
@Composable
internal fun BrowseTile(
    title: Title?, onClick: () -> Unit, modifier: Modifier,
    onFocus: (Boolean) -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val self = remember { FocusRequester() }
    val origin = LocalReturnFocus.current
    val opener = LocalCardOpener.current
    val fileMenu = LocalCardMenu.current
    val menu: (() -> Unit)? = if (title == null || opener == null) fileMenu?.let { action ->
        { origin.lastClicked = self; action() }
    } else ({
        origin.lastClicked = self
        opener(CardTarget(title.info.displayTitle, title.files, title))
    })
    var focused by remember { mutableStateOf(false) }
    if (focused && menu != null) {
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            val prefs = context.getSharedPreferences("megh_hints", android.content.Context.MODE_PRIVATE)
            if (!prefs.getBoolean("cardMenu", false)) {
                delay(1200)
                android.widget.Toast.makeText(context, "Hold Select for options", android.widget.Toast.LENGTH_SHORT).show()
                prefs.edit().putBoolean("cardMenu", true).apply()
            }
        }
    }
    Surface(
        onClick = { origin.lastClicked = self; onClick() }, onLongClick = menu,
        modifier = modifier.focusRequester(self).onFocusChanged {
            focused = it.isFocused
            onFocus(it.isFocused)
        }.onKeyEvent {
            if (menu == null || it.key != Key.Menu || it.type != KeyEventType.KeyUp) false
            else { menu(); true }
        }.then(if (focused) Modifier.border(3.dp, Color.White, Corners) else Modifier),
        shape = ClickableSurfaceDefaults.shape(Corners),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MeghColors.Surface, focusedContainerColor = MeghColors.Surface,
            contentColor = Color.White, focusedContentColor = Color.White,
        ),
    ) { Box(Modifier.fillMaxSize(), content = content) }
}

internal fun continueProgress(title: Title, watch: Map<String, WatchEntry>): Float? {
    val entry = when (title) {
        is Title.Film -> title.files.mapNotNull { watch[it.id] }.filter { it.resumable }.maxByOrNull { it.updatedAt }
        is Title.Series -> Watch.upNext(title.show, watch).takeIf { it.positionMs > 0 }?.let { watch[it.file.id] }
    }
    return entry?.takeIf { it.resumable && it.durationMs > 0 }?.progress
}

/** A row from its heading to below its cards' caption line: what the home page leaves room for. */
internal fun homeCardWidth(screenWidth: Dp): Dp = (screenWidth - RowStart * 2 - 16.dp * 4) / 5

internal fun rowBlockHeight(screenWidth: Dp): Dp = 26.dp + 28.dp + cardHeight(rowCardWidth(screenWidth)) + CardCaptionHeight

/**
 * A row of the library, as on Netflix's TV app: its heading, then the same
 * 16:9 [TitleCard] for every title, focused or not. Coming back into the row
 * returns to the card left there. Long rows end in a See all card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TitleRow(
    row: BrowseRow, screenWidth: Dp, images: ImageLoader?, watch: Map<String, WatchEntry>,
    onOpen: (Title) -> Unit, onAll: () -> Unit, first: FocusRequester?,
    modifier: Modifier = Modifier,
    onHighlight: (Title) -> Unit = {},
    compact: Boolean = false,
) {
    val width = if (compact) homeCardWidth(screenWidth) else rowCardWidth(screenWidth)
    var last by rememberSaveable { mutableStateOf<String?>(null) }
    val restore = remember { FocusRequester() }
    val state = rememberLazyListState(cacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = .6f, behindFraction = .3f)
    })
    val continuing = row.key == "continue"
    // A slower account can prepend several newer movies. LazyRow otherwise keeps
    // its previous first card in view, leaving the newest ones offscreen to the left.
    if (continuing) {
        LaunchedEffect(row.titles.firstOrNull()?.info?.key) {
            if (last == null && row.titles.isNotEmpty()) state.scrollToItem(0)
        }
    }
    Column(modifier.fillMaxWidth()) {
        SectionTitle(row.title, Modifier.padding(start = RowStart))
        CardRow(
            modifier = Modifier.focusProperties {
                onEnter = {
                    // Coming in from above or below: back to the card left here, or the first in view,
                    // never the card at index 0 if it has scrolled away (nothing would take focus).
                    val target = last
                    if (target != null && (target == "all" || row.titles.any { it.info.key == target })) {
                        restore.requestFocus()
                    }
                }
            }.focusGroup(),
            state = state, spacing = 16.dp,
        ) {
            items(row.titles.size, key = { row.titles[it].info.key }) { index ->
                val title = row.titles[index]
                val id = title.info.key
                // Derived, so a focus move rebuilds only the cards that change, not the whole row.
                val isLast by remember(id) { derivedStateOf { last == id } }
                val progress = remember(title, watch) { if (continuing) continueProgress(title, watch) else null }
                val caption = remember(title, watch) { if (continuing && !compact) continueCaption(title, watch) else null }
                val watched = remember(title, watch) { LibraryQuery.state(title, watch) == WatchFilter.WATCHED }
                TitleCard(
                    title, images, { onOpen(title) }, width,
                    Modifier
                        .then(if (isLast) Modifier.focusRequester(restore) else Modifier)
                        .then(if (first != null && index == 0) Modifier.focusRequester(first) else Modifier),
                    progress = progress, watched = watched && !continuing, caption = caption, showCaption = !compact,
                    onFocus = { if (it) { last = id; onHighlight(title) } },
                )
            }
            // Only when the row runs past the screen: after two films a big empty tile looks unfinished.
            if (row.canExpand && row.titles.size >= SEE_ALL_MIN) item("all") {
                Column(Modifier.width(width)) {
                    BrowseTile(null, onAll, Modifier.size(width, cardHeight(width))
                        .then(if (last == "all") Modifier.focusRequester(restore) else Modifier),
                        onFocus = { if (it) last = "all" }) {
                        androidx.tv.material3.ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                            IconText("See all", trailing = dev.megh.tv.R.drawable.ic_chevron_right, iconSize = 22.dp,
                                modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
        }
    }
}

/** Rows shorter than this show all their titles on screen, so they end without a See all card. */
internal const val SEE_ALL_MIN = 6
