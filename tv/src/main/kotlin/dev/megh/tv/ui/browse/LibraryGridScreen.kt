package dev.megh.tv.ui.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.media.*
import dev.megh.tv.R
import dev.megh.tv.ui.*
import dev.megh.tv.ui.theme.MeghColors

@Composable
internal fun LibraryGridScreen(
    heading: String, titles: List<Title>, images: ImageLoader?, watch: Map<String, WatchEntry>,
    filter: LibraryFilter, onFilter: (LibraryFilter) -> Unit, onOpen: (Title) -> Unit,
    startOnFilters: Boolean,
) {
    val shown = remember(titles, filter, watch) { LibraryQuery.apply(titles, filter, watch) }
    val first = remember { FocusRequester() }
    val genres = remember { FocusRequester() }
    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
        Column(Modifier.fillMaxSize()) {
            Text(
                heading, Modifier.padding(start = RowStart, top = 28.dp, end = RowStart),
                style = MaterialTheme.typography.headlineMedium, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val noun = if (titles.firstOrNull() is Title.Series) "show" else "film"
            Text(
                "${shown.size} $noun${if (shown.size == 1) "" else "s"}  ·  ${filter.sort.label}",
                Modifier.padding(start = RowStart, top = 2.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MeghColors.TextMuted,
            )
            GridFilters(titles, watch, filter, onFilter, genres)
            if (shown.isEmpty()) {
                Column(Modifier.padding(RowStart), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Nothing matches these filters.", style = MaterialTheme.typography.titleMedium, color = MeghColors.TextMuted)
                    if (!filter.isEmpty) MeghButton({ onFilter(LibraryFilter(sort = filter.sort)) }, modifier = Modifier.focusRequester(first)) {
                        Text("Clear filters")
                    }
                }
            } else key(filter) {
                // The same 16:9 card as the rows, four across: the title's logo names it, facts under it in focus.
                androidx.compose.foundation.layout.BoxWithConstraints {
                    val cell = (maxWidth - RowStart * 2 - GridGap * (GridColumns - 1)) / GridColumns
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(GridColumns),
                        contentPadding = PaddingValues(horizontal = RowStart, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(GridGap),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(shown, key = { it.info.key }) { title ->
                            TitleCard(
                                title, images, { onOpen(title) }, cell,
                                if (title == shown.first()) Modifier.focusRequester(first) else Modifier,
                                watched = LibraryQuery.state(title, watch) == WatchFilter.WATCHED,
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(filter, shown.isEmpty()) {
        val focusFilters = if (shown.isEmpty()) filter.isEmpty else startOnFilters
        (if (focusFilters) genres else first).focusWhenPlaced()
    }
}

private const val GridColumns = 4
private val GridGap = 14.dp

@Composable
private fun GridFilters(titles: List<Title>, watch: Map<String, WatchEntry>, filter: LibraryFilter, onFilter: (LibraryFilter) -> Unit, first: FocusRequester) {
    var open by remember { mutableStateOf<String?>(null) }
    val genres = remember(titles) { LibraryQuery.genres(titles) }
    val languages = remember(titles) { LibraryQuery.languages(titles) }
    fun count(f: LibraryFilter) = LibraryQuery.apply(titles, f, watch).size
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = RowStart, vertical = 6.dp)) {
        item { MeghButton({ open = "genre" }, Modifier.focusRequester(first), size = ButtonSize.Small) { IconText(filter.genre ?: "Genres", trailing = R.drawable.ic_chevron_down) } }
        if (languages.size > 1) item { MeghButton({ open = "language" }, size = ButtonSize.Small) { IconText(filter.language?.let(LibraryQuery::languageName) ?: "Languages", trailing = R.drawable.ic_chevron_down) } }
        item { MeghButton({ open = "decade" }, size = ButtonSize.Small) { IconText(filter.decade.takeIf { it != Decade.ALL }?.label.orEmpty().ifEmpty { "Year" }, trailing = R.drawable.ic_chevron_down) } }
        item { MeghButton({ open = "sort" }, size = ButtonSize.Small) { IconText("Sort: ${filter.sort.label}", trailing = R.drawable.ic_chevron_down) } }
        item { MeghButton({ open = "watch" }, size = ButtonSize.Small) { IconText(filter.watch.takeIf { it != WatchFilter.ALL }?.label ?: "Watch status", trailing = R.drawable.ic_chevron_down) } }
        item { dev.megh.tv.ui.SaveFilter(filter.copy(moviesOnly = when { titles.all { it is Title.Film } -> true; titles.all { it is Title.Series } -> false; else -> null })) }
        if (filter.actor != null) item { MeghButton({ onFilter(filter.copy(actor = null)) }, size = ButtonSize.Small) { IconText(filter.actor.orEmpty(), trailing = R.drawable.ic_close) } }
        if (!filter.isEmpty) item { MeghButton({ onFilter(LibraryFilter(sort = filter.sort)) }, size = ButtonSize.Small) { Text("Clear") } }
    }
    when (open) {
        "genre" -> OptionPanel(
            "Genres",
            listOf(Choice<String?>(null, "All genres", count(filter.copy(genre = null)))) + genres.map { Choice<String?>(it, it, count(filter.copy(genre = it))) },
            filter.genre, { onFilter(filter.copy(genre = it)) }, { open = null },
        )
        "language" -> OptionPanel(
            "Languages",
            listOf(Choice<String?>(null, "All languages", count(filter.copy(language = null)))) +
                languages.map { Choice<String?>(it, LibraryQuery.languageName(it), count(filter.copy(language = it))) },
            filter.language, { onFilter(filter.copy(language = it)) }, { open = null },
        )
        "decade" -> OptionPanel(
            "Year",
            Decade.entries.map { Choice(it, if (it == Decade.ALL) "Any year" else it.label, count(filter.copy(decade = it))) },
            filter.decade, { onFilter(filter.copy(decade = it)) }, { open = null },
        )
        "sort" -> OptionPanel("Sort by", SortOrder.entries.map { Choice(it, it.label) }, filter.sort, { onFilter(filter.copy(sort = it)) }, { open = null })
        "watch" -> OptionPanel(
            "Watch status",
            WatchFilter.entries.map { Choice(it, if (it == WatchFilter.ALL) "Everything" else it.label, count(filter.copy(watch = it))) },
            filter.watch, { onFilter(filter.copy(watch = it)) }, { open = null },
        )
    }
}
