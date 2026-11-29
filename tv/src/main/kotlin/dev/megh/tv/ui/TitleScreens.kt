package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.Decade
import dev.megh.core.media.Episode
import dev.megh.core.media.LibraryFilter
import dev.megh.core.media.LibraryQuery
import dev.megh.core.media.Title
import dev.megh.core.media.WatchFilter
import dev.megh.tv.settings.next
import dev.megh.core.media.WatchEntry
import dev.megh.core.tmdb.SearchResult
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors

/**
 * Films or shows as a poster grid, under a bar of sort and filter buttons:
 * each press moves to the next choice, and the count follows.
 */
@Composable
fun PosterGridScreen(
    heading: String,
    titles: List<Title>,
    images: ImageLoader?,
    watch: Map<String, WatchEntry>,
    filter: LibraryFilter,
    onFilter: (LibraryFilter) -> Unit,
    onOpen: (Title) -> Unit,
    grabFocus: Boolean,
) {
    val shown = remember(titles, filter, watch) { LibraryQuery.apply(titles, filter, watch) }
    val genres = remember(titles) { listOf<String?>(null) + LibraryQuery.genres(titles).take(12) }
    val languages = remember(titles) { listOf<String?>(null) + LibraryQuery.languages(titles).take(10) }
    val noun = if (titles.firstOrNull() is Title.Series) "show" else "film"
    val described = listOfNotNull(
        "${shown.size} ${filter.language?.let(LibraryQuery::languageName).orEmpty()} $noun${if (shown.size == 1) "" else "s"}".replace("  ", " "),
        filter.genre,
        filter.decade.takeIf { it != Decade.ALL }?.label,
        filter.watch.takeIf { it != WatchFilter.ALL }?.label?.lowercase(),
    ).joinToString(", ")
    // Focus goes to the first poster when the tab opens; after a filter press it stays on the button.
    GridPage(heading, described, PosterWidth, grabFocus, header = {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
        ) {
            item { MeghButton(onClick = { onFilter(filter.copy(sort = filter.sort.next())) }) { Text("Sort: ${filter.sort.label}") } }
            item { MeghButton(onClick = { onFilter(filter.copy(genre = genres.after(filter.genre))) }) { Text("Genre: ${filter.genre ?: "All"}") } }
            if (languages.size > 2) {
                item {
                    MeghButton(onClick = { onFilter(filter.copy(language = languages.after(filter.language))) }) {
                        Text("Language: ${filter.language?.let(LibraryQuery::languageName) ?: "All"}")
                    }
                }
            }
            item { MeghButton(onClick = { onFilter(filter.copy(decade = filter.decade.next())) }) { Text("Year: ${filter.decade.label}") } }
            item { MeghButton(onClick = { onFilter(filter.copy(watch = filter.watch.next())) }) { Text("Show: ${filter.watch.label}") } }
            if (filter != LibraryFilter(sort = filter.sort)) {
                item { MeghButton(onClick = { onFilter(LibraryFilter(sort = filter.sort)) }) { Text("Clear filters") } }
            }
        }
    }) { first ->
        if (shown.isEmpty()) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text("Nothing matches these filters.", color = MeghColors.TextMuted)
            }
        }
        items(shown, key = { it.info.key }) { title ->
            Box {
                TitlePoster(title, images, { onOpen(title) }, if (title == shown.first()) Modifier.focusRequester(first) else Modifier)
                if (LibraryQuery.state(title, watch) == WatchFilter.WATCHED) WatchedMark(Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

/** The next item in a list of choices, round and round. */
private fun <T> List<T>.after(current: T): T = this[(indexOf(current) + 1) % size]

/** A small ✓ on posters of things already watched. */
@Composable
fun WatchedMark(modifier: Modifier = Modifier) {
    Box(
        modifier.padding(6.dp).size(22.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xE6FFFFFF)),
        contentAlignment = Alignment.Center,
    ) { Text("✓", style = MaterialTheme.typography.labelMedium, color = Color.Black) }
}

/**
 * A film or show's page. Films: Resume / Play from start, and Versions when
 * Drive has more than one copy. Shows: a season picker and its episodes.
 */
@Composable
fun TitleDetailsScreen(
    title: Title,
    images: ImageLoader?,
    watch: Map<String, WatchEntry>,
    onPlay: (DriveFile, Long) -> Unit,
    onOpenPerson: (String) -> Unit,
    /** Films and shows like this one, from the library. */
    similar: List<Title> = emptyList(),
    onOpenTitle: (Title) -> Unit = {},
    onWrongMatch: () -> Unit,
) {
    val info = title.info
    if (title is Title.Series) return SeriesPage(title, images, watch, onPlay, onWrongMatch)
    Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
        Box(Modifier.fillMaxWidth(0.82f).fillMaxHeight(0.75f).align(Alignment.TopEnd)) {
            RemoteImage(TmdbImages.backdrop(info.backdropPath), images, "", Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to MeghColors.Night, 0.5f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to MeghColors.Night)))
        }
        // Scrolls as focus moves down to the cast and More like this.
        Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 48.dp, top = 48.dp, end = 48.dp, bottom = 48.dp)) {
            Text(info.displayTitle, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.6f))
            Spacer(Modifier.height(8.dp))
            Text(info.metaLine(), style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
            if (info.overview.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(info.overview, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.55f))
            }
            if (info.cast.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Starring " + info.cast.take(4).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.55f))
            }
            Spacer(Modifier.height(20.dp))
            if (title is Title.Film) FilmActions(title, watch, onPlay, onWrongMatch)
            if (info.cast.isNotEmpty()) {
                // Each name opens everything of theirs in the library.
                Spacer(Modifier.height(14.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(info.cast.take(6)) { name -> MeghButton(onClick = { onOpenPerson(name) }) { Text(name) } }
                }
            }
            if (similar.isNotEmpty() && title is Title.Film) {
                Spacer(Modifier.height(14.dp))
                Text("More like this", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                    items(similar, key = { it.info.key }) { other -> TitlePoster(other, images, { onOpenTitle(other) }) }
                }
            }
        }
    }
}

@Composable
private fun FilmActions(film: Title.Film, watch: Map<String, WatchEntry>, onPlay: (DriveFile, Long) -> Unit, onWrongMatch: () -> Unit) {
    val files = film.movie.files
    var version by remember(files) { mutableIntStateOf(0) }
    val file = files[version.coerceIn(files.indices)]
    val resume = watch[file.id]?.takeIf { it.resumable }
    val play = remember { FocusRequester() }
    if (resume != null) {
        ProgressBar(resume.progress, Modifier.width(240.dp).clip(RoundedCornerShape(2.dp)))
        Spacer(Modifier.height(16.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        MeghButton(onClick = { onPlay(file, resume?.positionMs ?: 0) }, modifier = Modifier.focusRequester(play)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.ic_play, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(if (resume != null) "Resume ${MediaLabels.clock(resume.positionMs)}" else "Play")
            }
        }
        if (resume != null) MeghButton(onClick = { onPlay(file, 0) }) { Text("Play from start") }
        if (files.size > 1) {
            // Best copy first; each press moves to the next one.
            MeghButton(onClick = { version = (version + 1) % files.size }) {
                // Which account a copy is in, when they're spread over several.
                val where = file.account?.takeIf { files.mapNotNull { f -> f.account }.distinct().size > 1 }?.substringBefore('@')
                Text("Version ${version + 1} of ${files.size}: ${listOfNotNull(MediaLabels.videoDetails(file), where).joinToString(" · ")}")
            }
        }
        MeghButton(onClick = onWrongMatch) { Text("Wrong match?") }
    }
    LaunchedEffect(Unit) { runCatching { play.requestFocus() } }
}

/**
 * A show, Netflix-style: its details and a row of seasons at the top, and the
 * season's episodes as a list underneath, starting at the next one to watch.
 */
@Composable
private fun SeriesPage(series: Title.Series, images: ImageLoader?, watch: Map<String, WatchEntry>, onPlay: (DriveFile, Long) -> Unit, onWrongMatch: () -> Unit) {
    val info = series.info
    val seasons = series.show.seasons
    val nextUp = remember(series, watch) {
        series.show.episodes.firstOrNull { e -> watch[e.best.id]?.finished != true } ?: series.show.episodes.first()
    }
    var season by remember(series) { mutableIntStateOf(nextUp.season) }
    val episodes = seasons[season].orEmpty()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val focusOn = remember { FocusRequester() }
    // The next episode in this season (or its first), scrolled to and focused.
    val target = if (nextUp.season == season) nextUp else episodes.firstOrNull()

    Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
        Box(Modifier.fillMaxWidth(0.7f).fillMaxHeight(0.55f).align(Alignment.TopEnd)) {
            RemoteImage(TmdbImages.backdrop(info.backdropPath), images, "", Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to MeghColors.Night, 0.5f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to MeghColors.Night)))
        }
        Column(Modifier.fillMaxSize().padding(start = 48.dp, top = 40.dp, end = 48.dp)) {
            Text(info.displayTitle, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.6f))
            Spacer(Modifier.height(6.dp))
            Text(info.metaLine(), style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
            if (info.overview.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(info.overview, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.55f))
            }
            Spacer(Modifier.height(14.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(seasons.keys.toList()) { s ->
                    val label = if (s == 0) "Specials" else "Season $s"
                    MeghButton(onClick = { season = s }) { Text(if (s == season) "● $label" else label) }
                }
                item { MeghButton(onClick = onWrongMatch) { Text("Wrong match?") } }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 48.dp), modifier = Modifier.fillMaxWidth(0.8f)) {
                items(episodes, key = { "${it.season}:${it.episode}:${it.best.id}" }) { episode ->
                    val entry = watch[episode.best.id]
                    EpisodeRow(
                        episode, images,
                        progress = entry?.takeIf { it.resumable }?.progress,
                        watched = entry?.finished == true,
                        onClick = { onPlay(episode.best, entry?.takeIf { it.resumable }?.positionMs ?: 0) },
                        modifier = if (episode == target) Modifier.focusRequester(focusOn) else Modifier,
                    )
                }
            }
        }
    }
    LaunchedEffect(season) {
        val at = episodes.indexOf(target).coerceAtLeast(0)
        list.scrollToItem(at)
        repeat(10) {
            if (runCatching { focusOn.requestFocus(androidx.compose.ui.focus.FocusDirection.Enter) }.getOrDefault(false)) return@LaunchedEffect
            kotlinx.coroutines.delay(50)
        }
    }
}

/** One episode in the list: its picture, number and name, length, and a line of story. */
@Composable
private fun EpisodeRow(episode: Episode, images: ImageLoader?, progress: Float?, watched: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val returnFocus = LocalReturnFocus.current
    val self = remember { FocusRequester() }
    Surface(
        onClick = { returnFocus.lastClicked = self; onClick() },
        modifier = modifier.focusRequester(self).fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = MeghColors.Text,
            focusedContainerColor = MeghColors.SurfaceHigh,
            focusedContentColor = Color.White,
        ),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(176.dp, 99.dp).clip(RoundedCornerShape(6.dp))) {
                val still = TmdbImages.still(episode.info?.stillPath)
                if (still != null) RemoteImage(still, images, episode.name, Modifier.fillMaxSize()) else Thumbnail(episode.best, images, Modifier.fillMaxSize())
                if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
                if (watched) WatchedMark(Modifier.align(Alignment.TopEnd))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                val number = if (episode.isSpecial) "Special" else "${episode.episode}."
                Text("$number  ${episode.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val length = episode.best.videoMediaMetadata?.durationMillis?.toLongOrNull()?.let(MediaLabels::duration)
                if (length != null) Text(length, style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted)
                episode.info?.overview?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * "Wrong match?": TMDb's results for a search (the file's own title to start
 * with), or "Not a film or show" to move it among personal videos.
 */
@Composable
fun WrongMatchScreen(
    kind: TitleKind,
    query: String,
    images: ImageLoader?,
    search: suspend (TitleKind, String) -> List<SearchResult>,
    onPick: (TitleKind, SearchResult?) -> Unit,
) {
    var results by remember { mutableStateOf<List<SearchResult>?>(null) }
    var searchKind by remember { mutableStateOf(kind) }
    LaunchedEffect(searchKind) { results = null; results = search(searchKind, query) }
    val first = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().padding(start = 48.dp, top = 32.dp, end = 48.dp)) {
        Text("Which is it?", style = MaterialTheme.typography.displaySmall)
        Text("Results for \"$query\" on TMDb", style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MeghButton(onClick = { searchKind = if (searchKind == TitleKind.MOVIE) TitleKind.TV else TitleKind.MOVIE }) {
                Text(if (searchKind == TitleKind.MOVIE) "Search TV shows instead" else "Search films instead")
            }
            MeghButton(onClick = { onPick(searchKind, null) }) { Text("Not a film or show") }
        }
        Spacer(Modifier.height(16.dp))
        val found = results
        when {
            found == null -> Text("Searching…", color = MeghColors.TextMuted)
            found.isEmpty() -> Text("Nothing found.", color = MeghColors.TextMuted)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
                items(found, key = { it.id }) { result ->
                    Surface(
                        onClick = { onPick(searchKind, result) },
                        modifier = (if (result == found.first()) Modifier.focusRequester(first) else Modifier).fillMaxWidth(0.7f),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = MeghColors.Surface,
                            contentColor = MeghColors.Text,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black,
                        ),
                    ) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RemoteImage(TmdbImages.poster(result.posterPath), images, result.title, Modifier.size(48.dp, 72.dp).clip(RoundedCornerShape(4.dp)))
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(result.title, style = MaterialTheme.typography.titleSmall)
                                Text(listOfNotNull(result.year?.toString(), result.originalTitle.takeIf { it != result.title }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(results) { if (!results.isNullOrEmpty()) runCatching { first.requestFocus() } }
}
