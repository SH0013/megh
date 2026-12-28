package dev.megh.tv.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.media.*
import dev.megh.tv.ui.*
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghType
import androidx.compose.foundation.focusGroup
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowseLandingScreen(
    titles: List<Title>, rows: List<BrowseRow>, images: ImageLoader?, watch: Map<String, WatchEntry>,
    savedHero: String?, onHero: (String?) -> Unit,
    onTitle: (Title) -> Unit, onPlay: (Title) -> Unit, onGrid: (LibraryFilter, Boolean) -> Unit,
    active: Boolean, selectedTab: FocusRequester,
    navigation: @Composable ((Boolean) -> Unit) -> Unit,
    reselect: Int = 0,
    /** Movies and TV Shows: the page's name and its tools under the bar ("Movies  Genres â–¾  All films  Filters"). Home has none. */
    tools: PageTools? = null,
    /** Home's own files after the titles: Your videos, Photos. */
    driveRows: List<DriveRow> = emptyList(),
    homeCatalog: Catalog? = null,
    homeFeature: Title? = null,
) {
    // Read once per library: the saved hero starts the turn, and stays put when coming back.
    val featured = remember(titles, rows) { featuredTitles(savedHero, titles, rows) }
    var page by remember(featured) { mutableIntStateOf(0) }
    val home = homeCatalog != null
    val opening = homeFeature ?: if (home) rows.firstOrNull { it.key == "continue" }?.titles?.firstOrNull() else null
        ?: (if (home) null else featured.getOrNull(page))
    var highlighted by remember { mutableStateOf<Title?>(null) }
    var preview by remember { mutableStateOf<Title?>(null) }
    LaunchedEffect(highlighted) {
        val target = highlighted
        if (target != null) kotlinx.coroutines.delay(145)
        preview = target
    }
    val hero = preview?.takeIf { home } ?: opening
    val next = remember(hero, watch) {
        (hero as? Title.Series)?.let { Watch.upNext(it.show, watch) }
    }
    val resume = remember(hero, watch) {
        when (hero) {
            is Title.Film -> Watch.movieResume(hero.files, watch)
            else -> next?.let { watch[it.file.id]?.takeIf { entry -> entry.resumable } }
        }
    }
    val action = if (home && resume != null) "Resume" else "Play"
    val contextLine = if (home) listOfNotNull(
        next?.episode?.label,
        resume?.takeIf { it.durationMs > it.positionMs }?.let {
            dev.megh.core.drive.MediaLabels.duration(it.durationMs - it.positionMs) + " left"
        },
    ).joinToString("   ·   ").ifBlank { null } else null
    LaunchedEffect(hero?.info?.key) { onHero(hero?.info?.key) }
    var heroFocused by remember { mutableStateOf(false) }
    var holdsFocus by remember { mutableStateOf(false) }
    val list = rememberLazyListState(cacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = .5f, behindFraction = .2f)
    })
    val scope = rememberCoroutineScope()
    val play = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    var browsing by remember { mutableStateOf(false) }
    var atTop by remember { mutableStateOf(false) }
    // Back from anywhere below the bar: to the top, onto the current tab. On the bar, Back leaves as before.
    BackHandler(enabled = active && !atTop) {
        scope.launch {
            highlighted = null
            browsing = false
            list.scrollToItem(0)
            selectedTab.focusWhenPlaced()
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The list's items: the bar, the tools line (if any), the hero, then the rows.
    val heroIndex = if (tools != null) 2 else 1
    // Scrolling is by whole rows, not by the focused card: the landing view (bar, tools, hero,
    // first row, all whole) while focus is up there, and below it the focused row moves to the top.
    fun show(item: Int) {
        browsing = home && item > heroIndex + 1
        scope.launch {
            if (home) list.animateScrollToItem((item - heroIndex - 1).coerceAtLeast(0))
            else if (item <= heroIndex + 1) list.animateScrollToItem(0)
            else list.animateScrollToItem(item, with(density) { -RowTopGap.roundToPx() })
        }
    }
    val landing by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
            BoxWithConstraints(Modifier.fillMaxSize().onFocusChanged { holdsFocus = it.hasFocus }) {
                val width = maxWidth
                val height = maxHeight
                // Reserve exactly one shelf beneath the opening artwork on Home.
                val gap = 8.dp
                val headingHeight = with(density) { MeghType.SectionTitle.lineHeight.toDp() }
                val shelfHeight = headingHeight + 28.dp + cardHeight(homeCardWidth(width))
                val homeHero = height - NavHeight - gap * 2 - shelfHeight
                val twoRows = homeHero - shelfHeight - gap
                val shrink = browsing && twoRows >= 166.dp
                val compact = home && (shrink || homeHero < heroBlockHeight(2))
                val heroHeight by androidx.compose.animation.core.animateDpAsState(
                    if (shrink) twoRows else homeHero, animationSpec = androidx.compose.animation.core.tween(180),
                    label = "Home artwork height",
                )
                HeroBackdrop(hero, images, visible = home || landing)
                val shelves: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                    rows.forEachIndexed { index, row ->
                        item(row.key) {
                            TitleRow(row, width, images, watch, onTitle, { onGrid(row.seeAll, false) },
                                if (index == 0) first else null,
                                Modifier.onFocusChanged { if (it.hasFocus) show(index + heroIndex + 1) },
                                onHighlight = { if (home) highlighted = it }, compact = home)
                        }
                    }
                    driveRows.forEachIndexed { index, row ->
                        item(row.key) {
                            DriveRowView(row, width, images, if (rows.isEmpty() && index == 0) first else null,
                                Modifier.onFocusChanged { if (it.hasFocus) show(rows.size + index + heroIndex + 1) })
                        }
                    }
                }
                val above = NavHeight + LandingGap + (if (tools != null) ToolsHeight + LandingGap else 0.dp)
                val room = height - above - LandingGap - rowBlockHeight(width)
                val storyLines = if (tools != null || compact) 1 else 2
                val header: @Composable () -> Unit = {
                    if (hero != null) {
                        BrowseHero(
                            hero, images, onPlay, onTitle, play,
                            Modifier.fillMaxWidth().height(if (home) heroHeight else maxOf(room, heroBlockHeight(storyLines)))
                                .onFocusChanged {
                                    heroFocused = it.hasFocus
                                    if (it.hasFocus) {
                                        if (home) preview = highlighted
                                        show(heroIndex)
                                    }
                                },
                            page = page, pages = if (home) 1 else featured.size, fullBleed = true,
                            storyLines = storyLines, action = action, contextLine = contextLine, compact = compact,
                        )
                    } else Spacer(Modifier.height(0.dp))
                }
                if (home) {
                    val homeGap = gap
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(homeGap)) {
                        navigation { atTop = it; if (it) highlighted = null }
                        header()
                        LazyColumn(
                            Modifier.fillMaxWidth().weight(1f), state = list,
                            verticalArrangement = Arrangement.spacedBy(homeGap), content = shelves,
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(), state = list,
                        contentPadding = PaddingValues(bottom = height * .4f),
                        verticalArrangement = Arrangement.spacedBy(LandingGap),
                    ) {
                        item("navigation") { navigation { atTop = it } }
                        if (tools != null) item("tools") { ToolsLine(tools, titles, watch, onGrid) }
                        item("hero") { header() }
                        shelves()
                    }
                }
            }
        }
    }
    // The hero takes turns while it's in view and being looked at (focus on it or the bar),
    // and stops once the rows are being browsed. The next picture is fetched first, so the
    // fade goes picture to picture, never through an empty frame.
    val context = androidx.compose.ui.platform.LocalContext.current
    val rotating = !home && active && (!heroFocused && atTop) && featured.size > 1
    LaunchedEffect(rotating, page, featured) {
        if (!rotating) return@LaunchedEffect
        kotlinx.coroutines.delay(HERO_TURN_MS)
        val next = (page + 1) % featured.size
        val url = dev.megh.core.tmdb.TmdbImages.backdropLarge(featured[next].info.backdropPath)
        if (url != null && images != null) images.execute(largeImageRequest(context, url))
        page = next
    }
    // Do not steal focus on return from an overlay or when metadata arrives.
    val heroNow by rememberUpdatedState(hero)
    // Again when the hero arrives (the library comes in stages at launch), unless the remote is in the rows.
    LaunchedEffect(reselect, hero != null) {
        if (!active) return@LaunchedEffect
        if (!holdsFocus || atTop || reselect > 0) (if (heroNow != null) play else first).focusWhenPlaced()
        // A cold launch: the window takes focus a moment after the page is placed, and the
        // library (so the hero) may come later still. Keep at it until the page has focus.
        repeat(30) {
            // The shell puts the remote on the bar's tab as it starts: that isn't the page yet.
            if (holdsFocus && !atTop) return@LaunchedEffect
            kotlinx.coroutines.delay(100)
            if (!holdsFocus || atTop) (if (heroNow != null) play else first).focusWhenPlaced()
        }
    }
}

/** How long each featured title stays in the hero. */
private const val HERO_TURN_MS = 8_000L

/** The top bar's height ([TopNavBar]) and the gap between the page's blocks. */
private val NavHeight = 64.dp
/** The tools line: the page's name beside small buttons. */
private val ToolsHeight = 36.dp
private val LandingGap = 18.dp

/** Above a row moved to the top: room for the card's focus lift. */
private val RowTopGap = 16.dp

/** Focus never scrolls this list by itself: [BrowseLandingScreen] moves it a row at a time. */
@OptIn(ExperimentalFoundationApi::class)
private object NoAutoScroll : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** What a library page puts under the bar: its name, and the way into all of it. */
internal class PageTools(val heading: String, val allLabel: String)

/**
 * "Movies   Genres â–¾   All films   Filters", as on Netflix's Movies page: at
 * the page's left margin under the bar, not on the hero. A genre opens the
 * grid narrowed to it.
 */
@Composable
private fun ToolsLine(tools: PageTools, titles: List<Title>, watch: Map<String, WatchEntry>, onGrid: (LibraryFilter, Boolean) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val genres = remember(titles) { LibraryQuery.genres(titles) }
    val all = LibraryFilter(sort = SortOrder.TITLE)
    val genreButton = remember { FocusRequester() }
    Row(
        Modifier.height(ToolsHeight).padding(horizontal = RowStart)
            .focusProperties { onEnter = { genreButton.requestFocus() } }.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tools.heading, style = MeghType.PageTitle, color = Color.White, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        if (genres.isNotEmpty()) MeghButton({ picking = true }, Modifier.focusRequester(genreButton), size = ButtonSize.Small) {
            IconText("Genres", trailing = dev.megh.tv.R.drawable.ic_chevron_down)
        }
        MeghButton({ onGrid(all, false) }, if (genres.isEmpty()) Modifier.focusRequester(genreButton) else Modifier, size = ButtonSize.Small) {
            Text(tools.allLabel)
        }
        MeghButton({ onGrid(all, true) }, size = ButtonSize.Small) { Text("Filters") }
    }
    if (picking) OptionPanel(
        "Genres",
        genres.map { Choice(it, it, LibraryQuery.apply(titles, all.copy(genre = it), watch).size) },
        null, { genre -> picking = false; onGrid(all.copy(genre = genre), false) }, { picking = false },
    )
}

/** A row of Drive's own files on Home: the same 16:9 cards, Drive's pictures. */
internal class DriveRow(val key: String, val title: String, val files: List<dev.megh.core.drive.DriveFile>, val onOpen: (dev.megh.core.drive.DriveFile) -> Unit)

@Composable
private fun DriveRowView(row: DriveRow, screenWidth: androidx.compose.ui.unit.Dp, images: ImageLoader?, first: FocusRequester?, modifier: Modifier) {
    val width = rowCardWidth(screenWidth)
    Column(modifier.fillMaxWidth()) {
        SectionTitle(row.title, Modifier.padding(start = RowStart))
        CardRow(Modifier.focusRestorer().focusGroup(), spacing = 16.dp) {
            items(row.files.size, key = { row.files[it].id }) { i ->
                val file = row.files[i]
                DriveCard(file, images, { row.onOpen(file) }, width, if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier)
            }
        }
    }
}