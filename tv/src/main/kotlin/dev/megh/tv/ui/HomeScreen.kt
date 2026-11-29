package dev.megh.tv.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.Catalog
import dev.megh.core.media.Title
import dev.megh.core.media.Watch
import dev.megh.core.media.WatchEntry
import dev.megh.tv.library.LibraryState
import dev.megh.tv.ui.theme.MeghColors
import kotlinx.coroutines.delay

/**
 * Home, Netflix-style: a hero for whatever has focus, then rows. Continue
 * watching, Recently added, TV shows, the library's biggest genres, personal
 * videos and recent photos. Until TMDb has matched anything, Recently added
 * shows Drive's own files.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    catalog: Catalog,
    library: LibraryState,
    images: ImageLoader?,
    watch: Map<String, WatchEntry>,
    onOpenTitle: (Title) -> Unit,
    onOpenFile: (DriveFile, List<DriveFile>) -> Unit,
    /** Continue watching plays straight from where it was left. */
    onResume: (DriveFile) -> Unit,
    isActive: Boolean,
) {
    // One card per show, as on Netflix: its most recently watched episode
    // (the list is newest first, so the first of each show is the one to keep).
    val continuing = remember(watch, library.videos, catalog) {
        Watch.continueWatching(watch, library.videos, limit = 60)
            .distinctBy { file -> (catalog.titleOf(file) as? Title.Series)?.info?.key ?: file.id }
            .take(20)
    }
    val personal = remember(catalog) {
        catalog.personalVideos.flatMap { it.videos }.sortedByDescending { it.createdTime ?: it.modifiedTime ?: "" }.take(30)
    }
    // Built once per catalog, not on every recomposition.
    val shows = remember(catalog) { catalog.shows.map { Title.Series(it) } }
    val genres = remember(catalog) { catalog.genres.map { (genre, films) -> genre to films.map { Title.Film(it) } } }
    // A file or a Title. Kept as the thing itself, not its details, so the
    // hero catches up when TMDb's details arrive after focus does. Held in a
    // state object that only the header reads: moving focus then redraws the
    // header alone, not every row and card (which made scrolling stutter).
    val focusedState = remember { mutableStateOf<Any?>(null) }
    val featuredOf: (Any?) -> Featured? = remember(catalog) {
        { item ->
            when (item) {
                is Title -> catalog.title(item.info.key)?.featured() ?: item.featured()
                is DriveFile -> catalog.titleOf(item)?.featured()?.copy(file = item) ?: item.featured()
                else -> null
            }
        }
    }
    val first = continuing.firstOrNull() ?: catalog.recentlyAdded.firstOrNull() ?: library.recentVideos.firstOrNull()
    val focus: (Any) -> Unit = remember { { item -> focusedState.value = item } }

    Box(Modifier.fillMaxSize()) {
        Header(focusedState, first, featuredOf, images)
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(236.dp))
            val rowScroll = LocalBringIntoViewSpec.current
            val headingPx = with(LocalDensity.current) { RowHeading.toPx() }
            val toTop = remember(headingPx) { RowToTop(headingPx) }
            // The focused row moves to the top and the one above leaves
            // entirely, rather than hanging half-cut under the hero.
            CompositionLocalProvider(LocalBringIntoViewSpec provides toTop) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    // The next row is ready before focus moves down to it.
                    state = rememberLazyListState(cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.2f) }),
                    contentPadding = PaddingValues(bottom = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    var grabbed = false
                    fun grab(): Boolean = (isActive && !grabbed).also { if (it) grabbed = true }

                    row("continue", "Continue watching", continuing, rowScroll, ::grab) { file, mod ->
                        val title = catalog.titleOf(file)
                        // An episode says which: "Modern Family · S1 · E8".
                        val episode = (title as? Title.Series)?.show?.episodes?.firstOrNull { e -> e.files.any { it.id == file.id } }
                        val caption = listOfNotNull(title?.info?.displayTitle ?: MediaLabels.title(file), episode?.label).joinToString(" · ")
                        WithCardMenu(CardTarget(caption, listOf(file), title)) {
                            BackdropTile(
                                file, title?.info, caption, images, { onResume(file) }, mod,
                                onFocused = { focus(file) },
                                progress = watch[file.id]?.progress,
                            )
                        }
                    }
                    if (catalog.recentlyAdded.isNotEmpty()) {
                        row("recent", "Recently added", catalog.recentlyAdded, rowScroll, ::grab) { title, mod ->
                            TitlePoster(title, images, { onOpenTitle(title) }, mod, onFocused = { focus(title) })
                        }
                    } else {
                        row("recentFiles", "Recently added", library.recentVideos, rowScroll, ::grab) { file, mod ->
                            MediaTile(file, images, { onOpenFile(file, library.recentVideos) }, mod, onFocused = { focus(file) })
                        }
                    }
                    row("shows", "TV shows", shows, rowScroll, ::grab) { title, mod ->
                        TitlePoster(title, images, { onOpenTitle(title) }, mod, onFocused = { focus(title) })
                    }
                    genres.forEach { (genre, films) ->
                        row("g:$genre", genre, films, rowScroll, ::grab) { title, mod ->
                            TitlePoster(title, images, { onOpenTitle(title) }, mod, onFocused = { focus(title) })
                        }
                    }
                    row("personal", "Other new videos", personal, rowScroll, ::grab) { file, mod ->
                        MediaTile(file, images, { onOpenFile(file, personal) }, mod, onFocused = { focus(file) })
                    }
                    row("photos", "Recent photos", library.recentPhotos, rowScroll, ::grab) { file, mod ->
                        MediaTile(file, images, { onOpenFile(file, library.recentPhotos) }, mod, onFocused = { focus(file) })
                    }
                }
            }
        }
    }
}

/**
 * The title, details and picture of whatever has focus. The only part of
 * Home that reads focus, so moving it redraws this and nothing else.
 */
@Composable
private fun Header(focusedState: androidx.compose.runtime.State<Any?>, first: Any?, featuredOf: (Any?) -> Featured?, images: ImageLoader?) {
    val focused = focusedState.value
    // The backdrop is the expensive part; wait for focus to settle before fetching it.
    var hero by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(focused) {
        if (hero != null) delay(250)
        hero = focused
    }
    val shown = featuredOf(focused ?: first)
    featuredOf(hero ?: focused ?: first)?.let { Hero(it, images) }
    Column(Modifier.fillMaxWidth(0.5f).height(236.dp).padding(start = 48.dp, top = 44.dp)) {
        if (shown != null) {
            Text(
                shown.title,
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 40.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (shown.subtitle != null) {
                Text(shown.subtitle, style = MaterialTheme.typography.titleMedium, color = MeghColors.TextMuted, maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))
            Text(shown.meta, style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted, maxLines = 1)
            if (shown.overview.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(shown.overview, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The picture fills the top right and fades into black. */
@Composable
private fun Hero(featured: Featured, images: ImageLoader?) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        // Picture and shading kept as one ready-made layer: while the rows
        // scroll over it, the chip copies it once instead of redrawing both.
        Box(
            Modifier.fillMaxWidth(0.8f).fillMaxHeight(0.68f)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen },
        ) {
            when {
                featured.backdrop != null -> RemoteImage(featured.backdrop, images, "", Modifier.fillMaxSize())
                featured.file != null -> Thumbnail(featured.file, images, Modifier.fillMaxSize(), sizePx = BACKDROP_PX)
            }
            // One shading pass, not two: at 4K every full-size layer is millions
            // of pixels repainted on each frame while a row scrolls. Fades to
            // black towards the left and the bottom, out from the top right.
            Box(
                Modifier.fillMaxSize().drawWithCache {
                    val shade = Brush.radialGradient(
                        0.55f to Color.Transparent,
                        1f to MeghColors.Night,
                        center = androidx.compose.ui.geometry.Offset(size.width, 0f),
                        radius = maxOf(size.width, size.height * 1.4f),
                    )
                    onDrawBehind { drawRect(shade) }
                },
            )
        }
    }
}

/** One titled row of cards; empty rows are left out. */
@OptIn(ExperimentalFoundationApi::class)
private fun <T> LazyListScope.row(
    key: String,
    title: String,
    items: List<T>,
    rowScroll: BringIntoViewSpec,
    /** Asked only for rows that show: the first one takes focus. */
    claimFocus: () -> Boolean,
    card: @Composable (T, Modifier) -> Unit,
) {
    if (items.isEmpty()) return
    val grabFocus = claimFocus()
    item(key) {
        val first = remember { FocusRequester() }
        val keys = remember(items) {
            val named = items.mapIndexed { i, item -> itemKey(item) ?: "#$i" }
            // Keys must be unique: a row listing something twice falls back to positions.
            if (named.toSet().size == named.size) named else named.indices.map { "#$it" }
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 48.dp, bottom = 8.dp))
            // Rows keep the normal sideways scrolling.
            CompositionLocalProvider(LocalBringIntoViewSpec provides rowScroll) {
                LazyRow(
                    // Cards just out of view are built in idle moments, so a
                    // press only slides them in (building one on the stick took
                    // up to 100 ms, a visible hitch).
                    state = rememberLazyListState(cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.6f, behindFraction = 0.3f) }),
                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Keyed by what each card is, so focus stays with the film or
                    // show (not the position) when the row reorders, as Continue
                    // watching does after something is watched.
                    items(items.size, key = { i -> keys[i] }) { i ->
                        card(items[i], if (i == 0) Modifier.focusRequester(first) else Modifier)
                    }
                }
            }
        }
        LaunchedEffect(grabFocus) {
            // A row that appears late (Continue watching, read after the library)
            // may not be laid out yet on the first try.
            if (grabFocus) repeat(10) {
                if (runCatching { first.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) return@LaunchedEffect
                delay(50)
            }
        }
    }
}

private fun itemKey(item: Any?): String? = when (item) {
    is DriveFile -> "f:" + item.id
    is Title -> "t:" + item.info.key
    else -> null
}

/** Scrolls a focused card's row to the top of the list, heading included. */
@OptIn(ExperimentalFoundationApi::class)
private class RowToTop(private val headingPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - headingPx
}

/** From a row's top to its cards: the heading, its gap, and the row's top padding. */
private val RowHeading = 40.dp
