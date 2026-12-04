package dev.megh.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.media.BrowseRow
import dev.megh.core.media.LibraryFilter
import dev.megh.core.media.LibraryQuery
import dev.megh.core.media.SortOrder
import dev.megh.core.media.Title
import dev.megh.core.media.WatchEntry
import dev.megh.core.media.WatchFilter
import dev.megh.tv.ui.theme.MeghColors
import kotlinx.coroutines.delay

/**
 * Movies or TV Shows, Netflix-style: rows to browse (see
 * [dev.megh.core.media.LibraryRows]) under a bar of one-press filters. A
 * filter, a row's "See all" or "All films" opens the full grid.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun BrowseRowsScreen(
    heading: String,
    allLabel: String,
    titles: List<Title>,
    rows: List<BrowseRow>,
    images: ImageLoader?,
    watch: Map<String, WatchEntry>,
    onOpenTitle: (Title) -> Unit,
    /** Opens the grid with this filter. */
    onOpenGrid: (LibraryFilter) -> Unit,
    grabFocus: Boolean,
) {
    val first = remember { FocusRequester() }
    // The heading and filter bar stay in view until focus actually goes below the fold.
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides OnlyWhenNeeded) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = rememberLazyListState(cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.2f) }),
        contentPadding = PaddingValues(top = 36.dp, bottom = 240.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("head") {
            Column {
                Text(heading, style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = RowStart))
                Text("${titles.size} in your library", style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted, modifier = Modifier.padding(start = RowStart, bottom = 8.dp))
                // Any pick here opens the grid with it; the rows below stay as they are.
                FilterBar(titles, watch, LibraryFilter(sort = SortOrder.TITLE), onOpenGrid) {
                    MeghButton(onClick = { onOpenGrid(LibraryFilter(sort = SortOrder.TITLE)) }) { Text(allLabel) }
                }
            }
        }
        rows.forEachIndexed { index, row ->
            item(row.key) {
                Column {
                    Text(row.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = RowStart, bottom = 6.dp))
                    CardRow(state = rememberLazyListState(cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.6f, behindFraction = 0.3f) })) {
                        items(row.titles.size, key = { row.titles[it].info.key }) { i ->
                            val title = row.titles[i]
                            Box {
                                TitlePoster(title, images, { onOpenTitle(title) }, if (index == 0 && i == 0) Modifier.focusRequester(first) else Modifier)
                                if (LibraryQuery.state(title, watch) == WatchFilter.WATCHED) WatchedMark(Modifier.align(Alignment.TopEnd))
                            }
                        }
                        item("all") { SeeAllTile { onOpenGrid(row.seeAll) } }
                    }
                }
            }
        }
    }
    }
    LaunchedEffect(grabFocus, rows.isNotEmpty()) {
        if (grabFocus && rows.isNotEmpty()) repeat(10) {
            if (runCatching { first.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) return@LaunchedEffect
            delay(50)
        }
    }
}

/** The last card of a row: everything in it, as a grid. */
@Composable
private fun SeeAllTile(onClick: () -> Unit) {
    Tile(width = PosterWidth, height = PosterWidth * 1.5f, onClick = onClick) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("See all  ›", style = MaterialTheme.typography.titleMedium, color = MeghColors.Text)
        }
    }
}
