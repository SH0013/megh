package dev.megh.tv.ui

import kotlinx.coroutines.launch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.LocalContentColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.drive.VideoBadges
import dev.megh.tv.playback.PlayWarmup
import androidx.compose.ui.focus.onFocusChanged
import dev.megh.core.media.Decade
import dev.megh.core.media.Episode
import dev.megh.core.media.LibraryFilter
import dev.megh.core.media.LibraryQuery
import dev.megh.core.media.Title
import dev.megh.core.media.WatchFilter
import dev.megh.tv.settings.next
import dev.megh.core.media.WatchEntry
import dev.megh.core.tmdb.SearchResult
import dev.megh.core.media.SortOrder
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghShapes
import dev.megh.tv.ui.theme.MeghSpacing
import dev.megh.tv.ui.theme.MeghType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.widthIn

/** "Action · Telugu · 2000s", or [all] when nothing is narrowed: names a filtered grid. */
fun describe(filter: LibraryFilter, all: String): String = listOfNotNull(
    filter.actor,
    filter.genre,
    filter.language?.let(LibraryQuery::languageName),
    filter.decade.takeIf { it != Decade.ALL }?.label,
    filter.watch.takeIf { it != WatchFilter.ALL }?.label,
).joinToString(" · ").ifEmpty { all }


/** Shared completion badge for title and episode artwork. */
@Composable
fun WatchedMark(modifier: Modifier = Modifier) {
    Text(
        "Watched",
        modifier = modifier.padding(7.dp)
            .background(MeghColors.Band, MeghShapes.Badge)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        maxLines = 1,
    )
}

/**
 * A film or show's page, as on Netflix's TV app: the artwork full screen,
 * the logo, facts and story on its dark side, and the choices as a stack of
 * buttons (Up and Down). Cast and More like this sit below, a press down.
 * Shows add their seasons and episodes (see [SeriesPage]).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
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
    /** A file picked in a folder: Play plays that copy, not the best one. */
    chosenFileId: String? = null,
    onWrongMatch: () -> Unit,
) {
    val info = title.info
    if (title is Title.Series) return SeriesPage(title, images, watch, onPlay, onWrongMatch, chosenFileId)
    val film = title as Title.Film
    val files = film.movie.files
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = remember(context) { dev.megh.tv.settings.AppSettings(context) }
    var selectedId by remember(info.key, chosenFileId, watch) { mutableStateOf(chosenFileId) }
    val file = settings.movieCopy(film, watch, selectedId)
    val version = files.indexOf(file)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(MeghColors.Night)) {
        val screen = maxHeight
        DetailsBackdrop(info, images)
        val scroll = androidx.compose.foundation.rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val logoPx = with(density) { (80 + 34).dp.roundToPx() } // the logo and the year line under it: the header takes over only once both are gone, so the line never shows twice
        var logoBottom by remember { mutableStateOf(Float.MAX_VALUE) }
        // Below the first screen the artwork dims, as on Netflix: faces and white rings read on any picture.
        val dim by androidx.compose.animation.core.animateFloatAsState(
            if (scroll.value > 0) 0.82f else 0f, androidx.compose.animation.core.tween(dev.megh.tv.ui.theme.MeghMotion.MS), label = "dim",
        )
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim }.background(Color.Black))
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides OnlyWhenNeeded) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                // The first screen: everything about the film, at the bottom left, over the artwork.
                // When there's more below, its heading peeks in at the foot, so it's plain there's more.
                val more = info.id > 0 || info.cast.isNotEmpty() || similar.isNotEmpty()
                Column(
                    // The words keep to the left half; the row of buttons may run wider.
                    Modifier.height(if (more) screen - PeekHeight else screen).padding(start = DetailsMargin, bottom = if (more) 20.dp else 40.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    // Where the logo is: once it has gone under the pinned header's band, the header takes over.
                    Column(Modifier.fillMaxWidth(0.48f).onGloballyPositioned { logoBottom = it.positionInRoot().y + it.size.height.coerceAtMost(logoPx) }) {
                        DetailsHeading(title, images, VideoBadges.of(file, includeAudio = false) + listOfNotNull(VideoBadges.codec(file)))
                    }
                    Spacer(Modifier.height(24.dp))
                    // Back on the buttons (Up from the cast): the whole first screen again, not the row peeking under the header.
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    Box(Modifier.onFocusChanged { if (it.hasFocus && scroll.value > 0) scope.launch { scroll.animateScrollTo(0) } }) {
                        FilmActions(film, watch, onPlay, onWrongMatch, version) { selectedId = files[it].id }
                    }
                }
                if (info.cast.isNotEmpty()) {
                    SectionHeading("Cast")
                    // Each name opens everything of theirs in the library.
                    // Down from the buttons lands on the first name, as rows do, not whichever is nearest.
                    val firstPerson = remember { FocusRequester() }
                    // The same row as More like this: the focused face slides to the start, never off the edge.
                    CardRow(Modifier.focusProperties { onEnter = { firstPerson.requestFocus() } }.focusGroup(), spacing = 18.dp) {
                        items(info.cast.take(8).withIndex().toList()) { (i, name) ->
                            PersonCard(name, TmdbImages.profile(info.castPhoto(i)), images, if (i == 0) Modifier.focusRequester(firstPerson) else Modifier, info.characters.getOrNull(i)) { onOpenPerson(name) }
                        }
                    }
                }
                if (info.crew.isNotEmpty()) {
                    SectionHeading("Behind the camera")
                    CardRow(spacing = 18.dp) {
                        items(info.crew) { person ->
                            PersonCard(person.name, TmdbImages.profile(person.photo), images, Modifier, person.job) {
                                onOpenPerson(person.name)
                            }
                        }
                    }
                }
                FilmDiscovery(film, file, images, onOpenTitle, onPlay)
                if (similar.isNotEmpty()) {
                    SectionHeading("More like this")
                    // The same cards as every row.
                    androidx.compose.foundation.layout.BoxWithConstraints {
                        val width = rowCardWidth(maxWidth)
                        CardRow(spacing = 16.dp) {
                            items(similar, key = { it.info.key }) { other -> TitleCard(other, images, { onOpenTitle(other) }, width) }
                        }
                    }
                }
                Spacer(Modifier.height(48.dp))
            }
        }
        // Scrolled down past the film's logo, its name stays pinned at the top: never two logos at once.
        val pinned = scroll.value > 0 && logoBottom < with(density) { MiniHeaderHeight.toPx() }
        MiniHeader(title, images, pinned)
    }
}

/**
 * A slim band at the top of a scrolled title page: its logo (or name) and
 * "2004 · 2h 21m", so it's always plain which film this is.
 */
@Composable
private fun MiniHeader(title: Title, images: ImageLoader?, visible: Boolean) {
    androidx.compose.animation.AnimatedVisibility(
        visible,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(dev.megh.tv.ui.theme.MeghMotion.MS)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(dev.megh.tv.ui.theme.MeghMotion.MS)),
    ) {
        val info = title.info
        Column(
            // Solid where the words are, so nothing scrolling underneath shows through; soft at the foot.
            Modifier.fillMaxWidth().height(MiniHeaderHeight + 36.dp)
                // Solid past the foot of the buttons it covers, so they never show through the fade.
                .background(Brush.verticalGradient(0f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent))
                .padding(start = DetailsMargin, end = DetailsMargin, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TitleArt(
                info.displayTitle, TmdbImages.logoCard(info.logoPath), images, Modifier.widthIn(max = 220.dp),
                height = 28.dp, maxLines = 1, style = MaterialTheme.typography.titleMedium,
            )
            val meta = listOfNotNull(
                info.year?.toString(),
                when (title) {
                    is Title.Film -> info.runtimeMinutes?.takeIf { it > 0 }?.let { MediaLabels.duration(it * 60_000L) }
                    is Title.Series -> title.show.seasons.keys.count { it > 0 }.takeIf { it > 0 }?.let { if (it == 1) "1 season" else "$it seasons" }
                },
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, style = MeghType.Meta, color = MeghColors.TextSecondary, maxLines = 1)
        }
    }
}

private val MiniHeaderHeight = 64.dp

/** The page's left margin: the same for text, buttons and the start of rows. */
private val DetailsMargin = MeghSpacing.Page

/** How much of the next section ("Cast") shows at the foot of the first screen. */
private val PeekHeight = 44.dp

/** The artwork across the whole screen, darkened on the left and at the bottom so the text reads. */
@Composable
private fun DetailsBackdrop(info: dev.megh.core.tmdb.TitleInfo, images: ImageLoader?) {
    Box(Modifier.fillMaxSize()) {
        // A touch larger than the screen: some backdrops carry thin black bars in the picture itself.
        WideArt(
            TmdbImages.backdropLarge(info.backdropPath), TmdbImages.posterLarge(info.posterPath), null, images,
            Modifier.fillMaxSize().graphicsLayer { scaleX = 1.04f; scaleY = 1.04f }, large = true,
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.92f), 0.38f to Color.Black.copy(alpha = 0.7f), 0.68f to Color.Transparent,
        )))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black)))
    }
}

/** Logo (or name), "2014 · 2h 42m · Comedy, Action", the rating and format chips, then the story. */
@Composable
private fun DetailsHeading(title: Title, images: ImageLoader?, formats: List<String>, overviewLines: Int = 3) {
    val info = title.info
    TitleArt(info.displayTitle, TmdbImages.logo(info.logoPath), images, Modifier.fillMaxWidth(0.75f), height = 80.dp, style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(16.dp))
    // The rating is a judgement, not a fact like the year: it sits with the chips, not in the line.
    val preferences = currentPreferences()
    val badges = listOfNotNull(
        info.rating?.takeIf { it > 0 }?.let { "TMDB ★ " + String.format(java.util.Locale.US, "%.1f", it) },
        preferences["rating/" + info.key]?.let { "My ★ $it/5" },
        preferences["list/Watchlist/" + info.key]?.takeIf { it == "New episodes" }
    ) + formats
    val meta = listOfNotNull(
        info.year?.toString(),
        when (title) {
            is Title.Film -> info.runtimeMinutes?.takeIf { it > 0 }?.let { MediaLabels.duration(it * 60_000L) }
            is Title.Series -> title.show.seasons.keys.count { it > 0 }.takeIf { it > 0 }?.let { if (it == 1) "1 season" else "$it seasons" }
        },
        info.genres.take(2).joinToString(", ").ifEmpty { null },
    ).joinToString("  ·  ")
    if (meta.isNotEmpty()) Text(
        meta, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    if (badges.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        if (badges.sumOf { it.length + 3 } > 48) {
            Badges(badges.take(2))
            Spacer(Modifier.height(4.dp))
            Badges(badges.drop(2))
        } else Badges(badges)
    }
    if (info.directors.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        val names = info.directors.map { it.name }
        val by = names.joinToString().takeIf { it.length < 39 } ?: (names.first() + " + " + names.lastIndex)
        Text("Directed by $by", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (info.overview.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Text(info.overview, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), maxLines = overviewLines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionHeading(text: String) {
    // The same heading as every row in the app.
    SectionTitle(text, Modifier.padding(start = DetailsMargin, top = 20.dp, bottom = 4.dp))
}

/**
 * A cast member as on Apple TV: their TMDb portrait in a circle, the name
 * under it. A white ring in focus. Without a portrait, their initials on grey.
 */
@Composable
private fun PersonCard(name: String, photo: String?, images: ImageLoader?, modifier: Modifier, role: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val circle = androidx.compose.foundation.shape.CircleShape
    val self = remember { FocusRequester() }
    val origin = LocalReturnFocus.current
    Column(Modifier.width(PortraitSize + 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = { origin.lastClicked = self; onClick() },
            modifier = modifier.focusRequester(self).size(PortraitSize).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(circle),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            // The ring is the Surface's own, so it grows with the photo, and it stands a few dp
            // off the face (as on Apple TV) instead of cutting into it.
            border = ClickableSurfaceDefaults.border(
                focusedBorder = androidx.tv.material3.Border(
                    androidx.compose.foundation.BorderStroke(2.5.dp, Color.White), inset = 4.dp, shape = circle,
                ),
            ),
            colors = ClickableSurfaceDefaults.colors(containerColor = MeghColors.Disc, focusedContainerColor = MeghColors.Disc),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(initials(name), style = MaterialTheme.typography.titleLarge, color = MeghColors.TextSecondary)
                if (photo != null && images != null) coil.compose.AsyncImage(
                    model = photo, imageLoader = images, contentDescription = name,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    // Portraits are 2:3; the face sits in the upper part.
                    alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = if (focused) Color.White else MeghColors.TextSecondary,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (!role.isNullOrBlank()) Text(role, style = MaterialTheme.typography.bodySmall,
            color = MeghColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

private val PortraitSize = 96.dp

/** "Allu Arjun" → "AA"; one name → its first letter. */
internal fun initials(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.let { words ->
        if (words.size == 1) words[0].take(1) else words.first().take(1) + words.last().take(1)
    }.uppercase()

/** How far through: a short white bar and "2h 20m left", on its own line above the buttons. */
@Composable
private fun TimeLeft(progress: Float, leftMs: Long, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(200.dp).height(4.dp).clip(MeghShapes.Pill).background(Color.White.copy(alpha = 0.3f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
        }
        Spacer(Modifier.width(12.dp))
        Text("${MediaLabels.duration(leftMs)} left", style = MeghType.Meta, color = MeghColors.TextSecondary)
    }
}

/**
 * A film's buttons, one row of the same pills as Home's hero: Resume (or
 * Play) in white, then From beginning, Choose version and More. One height
 * for all; how far through sits on its own line above them, not inside one.
 */
@Composable
private fun FilmActions(
    film: Title.Film, watch: Map<String, WatchEntry>, onPlay: (DriveFile, Long) -> Unit, onWrongMatch: () -> Unit,
    version: Int, onVersion: (Int) -> Unit,
) {
    val files = film.movie.files
    val file = files[version.coerceIn(files.indices)]
    val resume = dev.megh.core.media.Watch.movieResume(files, watch)
    val play = remember { FocusRequester() }
    val openMenu = LocalCardOpener.current
    val spread = files.mapNotNull { f -> f.account }.distinct().size > 1
    var showVersions by remember(film.info.key) { mutableStateOf(false) }
    if (showVersions && files.size > 1) {
        VersionMenu(film.info.displayTitle, files, file.id, onDismiss = { showVersions = false }) { copy ->
            showVersions = false
            onVersion(files.indexOf(copy))
            onPlay(copy, resume?.positionMs ?: 0)
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (resume != null) TimeLeft(resume.progress, (resume.durationMs - resume.positionMs).coerceAtLeast(0))
        Row(
            // Up from the cast comes back to Resume, as Up from a row comes back to the hero's Play.
            Modifier.focusProperties { onEnter = { play.requestFocus() } }.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MeghButton(
                { onPlay(file, resume?.positionMs ?: 0) },
                // Highlighted Play: get the film ready, so Select starts it sooner.
                Modifier.focusRequester(play).onFocusChanged { if (it.isFocused) PlayWarmup.warm(context, file) },
                variant = ButtonVariant.Primary, size = ButtonSize.Large,
            ) { IconText(if (resume != null) "Resume" else "Play", leading = R.drawable.ic_play, iconSize = 18.dp) }
            if (resume != null) MeghButton({ onPlay(file, 0) }, size = ButtonSize.Large) {
                IconText("From beginning", leading = R.drawable.ic_restart, iconSize = 18.dp)
            }
            if (files.size > 1) MeghButton({ showVersions = true }, size = ButtonSize.Large) { IconText("Versions (${files.size})", leading = R.drawable.ic_versions, iconSize = 18.dp) }
            // Watched, folder and "Wrong match?" live behind More.
            MeghButton({
                if (openMenu != null) openMenu(CardTarget(film.info.displayTitle, files, film)) else onWrongMatch()
            }, size = ButtonSize.Large) { IconText("More", leading = R.drawable.ic_more, iconSize = 18.dp) }
        }
        if (files.size > 1) {
            val summary = listOfNotNull(VideoBadges.codec(file), file.sizeBytes?.let(MediaLabels::bytes),
                file.account?.takeIf { spread }?.substringBefore('@')).joinToString(" · ")
            Text("Version ${version + 1} of ${files.size}   $summary", style = MaterialTheme.typography.bodySmall,
                color = MeghColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    LaunchedEffect(Unit) { runCatching { play.requestFocus() } }
}
/**
 * A show, Netflix-style: its details and a row of seasons at the top, and the
 * season's episodes as a list underneath, starting at the next one to watch.
 */
@Composable
private fun SeriesPage(series: Title.Series, images: ImageLoader?, watch: Map<String, WatchEntry>, onPlay: (DriveFile, Long) -> Unit, onWrongMatch: () -> Unit, chosenFileId: String?) {
    val info = series.info
    val seasons = series.show.seasons
    // An episode file picked in a folder: open at that episode, and play that file.
    val chosen = remember(series, chosenFileId) {
        series.show.episodes.firstNotNullOfOrNull { e -> e.files.firstOrNull { it.id == chosenFileId }?.let { e to it } }
    }
    // What Resume / Play plays: the picked file, else where the show was left (see Watch.upNext).
    val preferences = currentPreferences()
    val restored = preferences["list/Watchlist/" + info.key] == "New episodes"
    fun fileFor(ep: Episode) = chosen?.takeIf { it.first == ep }?.second
        ?: ep.files.filter { it.id in watch }.maxByOrNull { watch[it.id]!!.updatedAt } ?: ep.best
    val firstUnwatched = series.show.episodes.firstOrNull { !it.isSpecial && watch[fileFor(it).id]?.finished != true }
    val up = remember(series, watch, chosen, restored) {
        chosen?.let { (e, f) -> dev.megh.core.media.Watch.UpNext(e, f, watch[f.id]?.takeIf { it.resumable }?.positionMs ?: 0) }
            ?: firstUnwatched?.takeIf { restored }?.let { ep ->
                val copy = fileFor(ep)
                dev.megh.core.media.Watch.UpNext(ep, copy, watch[copy.id]?.takeIf { it.resumable }?.positionMs ?: 0)
            }
            ?: dev.megh.core.media.Watch.upNext(series.show, watch)
    }
    val nextUp = up.episode
    val playButton = remember { FocusRequester() }
    var focusedOnce by remember(series) { mutableStateOf(false) }
    var season by remember(series) { mutableIntStateOf(nextUp.season) }
    val episodes = seasons[season].orEmpty()
    val selectedSeason = remember(info.key) { FocusRequester() }
    val seasonRow = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = (seasons.keys.indexOf(season) - 2).coerceAtLeast(0),
    )
    var seasonSelection by remember(info.key) { mutableIntStateOf(0) }
    var browsingEpisodes by remember(info.key) { mutableStateOf(false) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val focusOn = remember { FocusRequester() }
    // The next episode in this season (or its first), scrolled to and focused.
    val positions = remember(info.key) { mutableMapOf<Int, Int>() }
    val target = remember(season, seasonSelection, episodes, nextUp) {
        episodes.firstOrNull { it.episode == positions[season] } ?: if (nextUp.season == season) nextUp else episodes.firstOrNull()
    }

    Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
        // The same full-screen artwork as a film's page, darker: the episodes sit over it.
        DetailsBackdrop(info, images)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (browsingEpisodes) 0.74f else 0.25f)))
        // As on a film's page: text keeps the margin, the season row runs edge to edge.
        Column(Modifier.fillMaxSize().padding(top = if (browsingEpisodes) 18.dp else 40.dp)) {
            if (browsingEpisodes) {
                Text(info.displayTitle, modifier = Modifier.padding(horizontal = RowStart),
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Column(Modifier.padding(horizontal = RowStart).fillMaxWidth(0.55f)) {
                DetailsHeading(series, images, emptyList(), overviewLines = 2)
                // As on a film's page: Resume (or Play) up front, no scrolling down the episodes.
                Spacer(Modifier.height(14.dp))
                val context = androidx.compose.ui.platform.LocalContext.current
                val returnFocus = LocalReturnFocus.current
                // As on a film's page: how far through on its own line, then the white Resume.
                val entry = watch[up.file.id]?.takeIf { up.positionMs > 0 && it.durationMs > 0 }
                if (entry != null) {
                    TimeLeft(entry.progress, (entry.durationMs - entry.positionMs).coerceAtLeast(0))
                    Spacer(Modifier.height(14.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MeghButton(
                    onClick = { returnFocus.lastClicked = playButton; onPlay(up.file, up.positionMs) },
                    modifier = Modifier.focusRequester(playButton).onFocusChanged { if (it.isFocused) PlayWarmup.warm(context, up.file) },
                    variant = ButtonVariant.Primary, size = ButtonSize.Large,
                ) {
                    IconText(
                        if (up.positionMs > 0) "Resume ${up.episode.label}" else "Play ${up.episode.label}",
                        leading = R.drawable.ic_play, iconSize = 18.dp,
                    )
                }
                val openMenu = LocalCardOpener.current
                MeghButton({
                    if (openMenu != null) openMenu(CardTarget(info.displayTitle, series.files, series)) else onWrongMatch()
                }) { IconText("More", leading = R.drawable.ic_more) }
                if (firstUnwatched != null && firstUnwatched != nextUp) {
                    MeghButton({
                        val copy = fileFor(firstUnwatched)
                        onPlay(copy, watch[copy.id]?.takeIf { it.resumable }?.positionMs ?: 0)
                    }) { Text("First unwatched") }
                }
                }
            }
            Spacer(Modifier.height(if (browsingEpisodes) 4.dp else 14.dp))
            LazyRow(
                state = seasonRow,
                modifier = Modifier.focusProperties {
                    onEnter = { runCatching { selectedSeason.requestFocus() } }
                }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = RowStart, vertical = 6.dp),
            ) {
                items(seasons.keys.toList()) { s ->
                    val label = if (s == 0) "Specials" else "Season $s"
                    MeghButton(
                        onClick = { season = s; seasonSelection++ },
                        modifier = if (s == season) Modifier.focusRequester(selectedSeason) else Modifier,
                        variant = if (s == season) ButtonVariant.Primary else ButtonVariant.Secondary,
                    ) {
                        val group = seasons[s].orEmpty()
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconText(label)
                            Text("${group.count { watch[fileFor(it).id]?.finished == true }}/${group.size}")
                        }
                    }
                }

            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                state = list,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = RowStart, bottom = 12.dp),
                modifier = Modifier.fillMaxWidth(0.8f).weight(1f)
                    .onFocusChanged { browsingEpisodes = it.hasFocus }.focusGroup(),
            ) {
                items(episodes, key = { "${it.season}:${it.episode}:${it.best.id}" }) { episode ->
                    val file = fileFor(episode)
                    val entry = watch[file.id]
                    EpisodeRow(
                        episode, images,
                        progress = entry?.takeIf { it.resumable }?.progress,
                        watched = entry?.finished == true,
                        onClick = { onPlay(file, entry?.takeIf { it.resumable }?.positionMs ?: 0) },
                        modifier = (if (episode == target) Modifier.focusRequester(focusOn) else Modifier)
                            .onFocusChanged { if (it.isFocused) positions[season] = episode.episode },
                    )
                }
            }
        }
    }
    LaunchedEffect(season, seasonSelection) {
        val at = episodes.indexOf(target).coerceAtLeast(0)
        list.scrollToItem(at)
        // Opening the page: Resume has focus. Picking a season: its episodes do.
        val first = !focusedOnce
        focusedOnce = true
        repeat(10) {
            val to = if (first) playButton else focusOn
            if (runCatching { to.requestFocus(androidx.compose.ui.focus.FocusDirection.Enter) }.getOrDefault(false)) return@LaunchedEffect
            kotlinx.coroutines.delay(50)
        }
    }
}

/** One episode in the list: its picture, number and name, length, and a line of story. */
@Composable
private fun EpisodeRow(episode: Episode, images: ImageLoader?, progress: Float?, watched: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val returnFocus = LocalReturnFocus.current
    val self = remember { FocusRequester() }
    val context = androidx.compose.ui.platform.LocalContext.current
    Surface(
        onClick = { returnFocus.lastClicked = self; onClick() },
        // A highlighted episode is got ready to play (see PlayWarmup).
        modifier = modifier.focusRequester(self).fillMaxWidth().onFocusChanged { if (it.isFocused) PlayWarmup.warm(context, episode.best) },
        // A list row like every other: white with black text in focus.
        shape = ClickableSurfaceDefaults.shape(MeghShapes.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = MeghColors.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(128.dp, 72.dp).clip(MeghShapes.Card)) {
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
                // Quiet text follows the row's colour, so it reads on white in focus too.
                if (length != null) Text(length, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = .7f))
                episode.info?.overview?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    episodeCount: Int = 0,
    onPick: suspend (TitleKind, SearchResult?, Boolean) -> Boolean,
) {
    var searchKind by remember { mutableStateOf(kind) }
    var term by remember(query) { mutableStateOf(query) }
    var draft by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var results by remember(searchKind, term) { mutableStateOf<List<SearchResult>?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val edit = remember { FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var pendingShow by remember { mutableStateOf<SearchResult?>(null) }
    fun pick(result: SearchResult?, entireShow: Boolean? = null) {
        if (result != null && searchKind == TitleKind.TV && episodeCount > 1 && entireShow == null) {
            if (!saving) pendingShow = result
            return
        }
        if (saving) return
        val selectedKind = searchKind
        saving = true
        failed = false
        scope.launch {
            try {
                failed = !onPick(selectedKind, result, entireShow == true)
            } catch (e: java.io.IOException) {
                failed = true
            } finally {
                saving = false
            }
        }
    }
    pendingShow?.let { show ->
        OptionPanel(
            title = "Apply match to",
            choices = listOf(Choice(false, "This episode"), Choice(true, "Entire show", episodeCount)),
            selected = false,
            onPick = { all -> pick(show, all) },
            onDismiss = { pendingShow = null },
        )
    }
    fun finishEdit() {
        keyboard?.hide()
        term = draft.trim().ifBlank { term }
        editing = false
        failed = false
    }
    androidx.activity.compose.BackHandler(enabled = editing) {
        keyboard?.hide()
        editing = false
    }
    LaunchedEffect(searchKind, term) { results = search(searchKind, term) }
    val first = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().padding(start = MeghSpacing.Page, top = 32.dp, end = MeghSpacing.Page)) {
        Text("Which is it?", style = MeghType.PageTitle)
        Text(when {
            saving -> "Saving your choice…"
            failed -> "Couldn’t save the match. Select the title to try again."
            editing -> "Enter a film or TV show title"
            else -> "Results for \"$term\" on TMDb"
        }, style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        if (editing) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = Color.White),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { finishEdit() }, onNext = { finishEdit() }, onDone = { finishEdit() }),
                    modifier = Modifier.weight(1f).focusRequester(field)
                        .semantics { contentDescription = "Film or TV show title" }
                        .background(MeghColors.Surface, MeghShapes.Surface)
                        .border(2.dp, Color.White, MeghShapes.Surface).padding(12.dp),
                )
                MeghButton(onClick = ::finishEdit) { Text("Search") }
            }
            LaunchedEffect(Unit) {
                field.requestFocus()
                keyboard?.show()
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MeghButton(onClick = {
                if (!saving) { draft = term; failed = false; editing = true }
            }, modifier = Modifier.focusRequester(edit)) { Text("Edit search") }
            MeghButton(onClick = {
                if (!saving) {
                    failed = false
                    searchKind = if (searchKind == TitleKind.MOVIE) TitleKind.TV else TitleKind.MOVIE
                }
            }) {
                Text(if (searchKind == TitleKind.MOVIE) "Search TV shows instead" else "Search films instead")
            }
            MeghButton(onClick = { pick(null) }) { Text("Not a film or show") }
        }
        Spacer(Modifier.height(16.dp))
        val found = results
        when {
            found == null -> Text("Searching…", color = MeghColors.TextMuted)
            found.isEmpty() -> Text("Nothing found.", color = MeghColors.TextMuted)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
                items(found, key = { it.id }) { result ->
                    ListRow(
                        onClick = { pick(result) },
                        title = result.title,
                        subtitle = listOfNotNull(result.year?.toString(), result.originalTitle.takeIf { it != result.title }).joinToString(" · ").ifEmpty { null },
                        modifier = (if (result == found.first()) Modifier.focusRequester(first) else Modifier).fillMaxWidth(0.7f),
                        onPanel = false,
                        leading = { RemoteImage(TmdbImages.poster(result.posterPath), images, result.title, Modifier.size(48.dp, 72.dp).clip(MeghShapes.Card)) },
                    )
                }
            }
        }
    }
    LaunchedEffect(results, editing) {
        if (!editing && results != null) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { (if (results.isNullOrEmpty()) edit else first).requestFocus() }
        }
    }
}


@Composable
private fun FilmDiscovery(
    film: Title.Film, file: DriveFile, images: ImageLoader?,
    open: (Title) -> Unit, play: (DriveFile, Long) -> Unit,
) {
    val catalog = LocalLibrary.current?.catalog?.collectAsState()?.value ?: dev.megh.core.media.Catalog()
    val preferences = currentPreferences()
    val info = film.info
    val others = remember(catalog, info, preferences) {
        catalog.movies.filter { it.info.key != info.key && preferences["list/Hidden/" + it.info.key] == null }
    }
    val extras = catalog.extras[info.key].orEmpty()
    var link by remember(info.key) { mutableStateOf<Pair<String, String>?>(null) }
    val story = when (info.id) {
        157336 -> "DNEG and physicist Kip Thorne simulated a black hole before one was photographed. · DNEG" to
            "https://www.dneg.com/news/new-black-hole-imagery"
        579974 -> "Prem Rakshith tried about 100 variations for the Naatu Naatu dance. · The Indian Express" to
            "https://indianexpress.com/article/entertainment/telugu/naatu-naatu-choreographer-prem-rakshith-more-than-100-hook-steps-tried-before-moves-finalised-8380278/"
        else -> null
    }
    val facts = remember(others, info) {
        buildList {
            for (director in info.directors) {
                val count = others.count { m -> m.info.directors.any { it.id == director.id && director.id > 0 } }
                if (count > 0) add("${director.name} directed $count other " + if (count == 1) "film in your library." else "films in your library.")
            }
            val usd = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.US).apply { maximumFractionDigits = 0 }
            info.budget?.takeIf { it > 0 }?.let { add("Production budget · ${usd.format(it)} · TMDB") }
            info.revenue?.takeIf { it > 0 }?.let { add("Box office · ${usd.format(it)} · TMDB") }
            info.releaseDate?.let { add("Release date · $it · TMDB") }
        }
    }
    if (facts.isNotEmpty() || story != null) {
        SectionHeading("Did you know?")
        CardRow {
            if (story != null) item {
                MeghButton({ link = "Production story" to story.second }) {
                    Text(story.first, modifier = Modifier.width(400.dp), maxLines = 2, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(facts) { fact -> MeghButton({ link = "TMDB" to "https://www.themoviedb.org/movie/${info.id}" }) { Text(fact) } }
        }
    }
    val groups = remember(others, info) {
        buildList {
            info.franchise?.let { series ->
                val titles = (others.filter { it.info.franchise?.id == series.id } + film.movie)
                    .sortedBy { it.info.releaseDate ?: it.info.year?.toString() ?: "9999" }
                if (titles.size > 1) add(series.name to titles)
            }
            info.directors.forEach { director ->
                val titles = others.filter { m -> m.info.directors.any { it.id == director.id && director.id > 0 } }
                if (titles.isNotEmpty()) add("More by " + director.name to titles)
            }
        }
    }
    groups.forEach { (label, movies) ->
        SectionHeading(label)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = rowCardWidth(maxWidth)
            CardRow {
                items(movies, key = { it.info.key }) { movie ->
                    val title = Title.Film(movie)
                    TitleCard(title, images, { open(title) }, width)
                }
            }
        }
    }
    if (extras.isNotEmpty()) {
        SectionHeading("Extras")
        CardRow {
            items(extras) { extra ->
                MeghButton({ play(extra, 0) }) { Text(MediaLabels.title(extra), maxLines = 1) }
            }
        }
    }
    SectionHeading("Explore further")
    CardRow {
        info.featurette?.let { key ->
            item { MeghButton({ link = "Official featurette · YouTube" to "https://www.youtube.com/watch?v=$key" }) { Text("Behind the scenes") } }
        }
        item { MeghButton({ link = "TMDB" to "https://www.themoviedb.org/movie/${info.id}" }) { Text("TMDB") } }
        item { MeghButton({ link = "Letterboxd" to "https://letterboxd.com/tmdb/${info.id}" }) { Text("Letterboxd") } }
        item { MeghButton({ link = "Selected file" to "" }) { Text("File details") } }
    }
    link?.let { (label, url) ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { link = null }) {
            Column(Modifier.background(MeghColors.Surface, MeghShapes.Surface).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = MaterialTheme.typography.titleLarge)
                if (url.isNotEmpty()) {
                    QrCode(remember(url) { qrBitmap(url) }, label, 210.dp)
                    Text(android.net.Uri.parse(url).host.orEmpty())
                } else {
                    Text(file.name, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text((VideoBadges.of(file) + listOfNotNull(VideoBadges.codec(file),
                        file.sizeBytes?.let(MediaLabels::bytes))).distinct().joinToString(" · "))
                }
                MeghButton({ link = null }) { Text("Close") }
            }
        }
    }
}
