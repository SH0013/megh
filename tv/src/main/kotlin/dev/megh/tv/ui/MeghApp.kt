package dev.megh.tv.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.drawWithContent
import dev.megh.tv.ui.browse.BrowseLandingScreen
import dev.megh.tv.ui.browse.LibraryGridScreen
import dev.megh.tv.ui.browse.TopNavBar
import dev.megh.tv.ui.browse.PageTools
import dev.megh.tv.ui.browse.DriveRow
import dev.megh.tv.ui.browse.focusWhenPlaced
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.media.discover
import dev.megh.core.AccessError
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.FolderRow
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.FolderTree
import dev.megh.core.media.Title
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbImages
import androidx.compose.ui.graphics.graphicsLayer
import dev.megh.tv.BuildConfig
import dev.megh.tv.R
import dev.megh.tv.library.LibraryState
import dev.megh.tv.pairing.SignInActivity
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.ui.theme.MeghColors

private enum class Tab(val label: String, val icon: Int) {
    HOME("Home", R.drawable.ic_home),
    SEARCH("Search", R.drawable.ic_search),
    MOVIES("Movies", R.drawable.ic_movie),
    SHOWS("TV Shows", R.drawable.ic_tv),
    FOLDERS("Folders", R.drawable.ic_folder),
    SETTINGS("Settings", R.drawable.ic_settings),
}

/** Pages opened on top of a tab. */
private sealed interface Page {
    /** One folder in the folder browser. */
    data class Browse(val folderId: String) : Page
    data class Details(val file: DriveFile) : Page
    /** By TMDb key, so it follows the catalog as matches change. */
    /** [fileId]: the copy picked in a folder, which Play plays instead of the best one. */
    data class TitlePage(val key: String, val fileId: String? = null) : Page
    data class WrongMatch(val key: String, val fileId: String? = null) : Page
    /** Everything of one actor's, as the library grid. */
    data class Person(val name: String, val filter: dev.megh.core.media.LibraryFilter = dev.megh.core.media.LibraryFilter(sort = dev.megh.core.media.SortOrder.NEWEST, actor = name)) : Page
    /** Every film ([shows] false), show (true) or both (null, from Home), filtered and sorted; opened from the rows. */
    data class Grid(val shows: Boolean?, val filter: dev.megh.core.media.LibraryFilter, val filtersFirst: Boolean = false) : Page
}

@Composable
fun MeghApp(vm: AppViewModel, rescue: FocusRescue = remember { FocusRescue() }) {
    val accounts by vm.accounts.collectAsState()
    val email by vm.email.collectAsState()
    val library by vm.library.collectAsState()
    val images by vm.images.collectAsState()
    val context = LocalContext.current

    // No background here: the window's own (MeghTheme) is the same black, and
    // painting the 4K screen twice per frame slowed scrolling on the stick.
    Box(Modifier.fillMaxSize().onFocusChanged { rescue.hasFocus = it.hasFocus }) {
        val linked = accounts ?: return@Box
        val addAccount = { context.startActivity(Intent(context, SignInActivity::class.java)) }
        if (linked.isEmpty()) {
            val focus = remember { FocusRequester() }
            MessageScreen(
                title = "Your Drive, on your TV",
                message = "Scan a QR code with your phone or enter a code on your laptop. Use the same Wi-Fi as this TV.",
                action = "Sign in with Google",
                onAction = addAccount,
                focus = Modifier.focusRequester(focus),
            )
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            return@Box
        }
        Shell(vm, library, images, linked, email, addAccount, rescue)
    }
}

@Composable
private fun Shell(
    vm: AppViewModel,
    library: LibraryState,
    images: ImageLoader?,
    accounts: List<String>,
    email: String?,
    addAccount: () -> Unit,
    rescue: FocusRescue,
) {
    val context = LocalContext.current
    val watch by vm.watch.collectAsState()
    val personal by vm.personal.data.collectAsState()
    val feedback by vm.feedback.collectAsState()
    LaunchedEffect(feedback) {
        if (feedback.isNotBlank()) {
            android.widget.Toast.makeText(context, feedback, android.widget.Toast.LENGTH_SHORT).show()
            vm.feedback.value = ""
        }
    }
    val catalog by vm.catalog.collectAsState()
    val tree by vm.tree.collectAsState()
    val view by vm.view.collectAsState()
    val settings = remember { AppSettings(context) }
    val films = remember(catalog) { catalog.movies.map { Title.Film(it) } }
    val shows = remember(catalog) { catalog.shows.map { Title.Series(it) } }
    var tabName by rememberSaveable { mutableStateOf(Tab.HOME.name) }
    val tab = Tab.valueOf(tabName)
    val pages = remember { mutableStateListOf<Page>() }
    var pendingFocus by remember { mutableStateOf<FocusRequester?>(null) }
    val tabEntry = remember { FocusRequester() }
    val currentTab = remember { FocusRequester() }
    val returnFocus = remember { ReturnFocus() }
    /** For each open page, the tile that opened it. */
    val openedFrom = remember { mutableStateListOf<FocusRequester?>() }
    /** Each open page's own way in, for when the tile to return to is gone. */
    val pageEntries = remember { mutableMapOf<Page, FocusRequester>() }
    fun push(page: Page) {
        openedFrom += returnFocus.lastClicked
        pages += page
        // Presses while it eases in wait for it (see FocusRescue).
        rescue.arriving()
    }
    androidx.compose.runtime.DisposableEffect(rescue) {
        rescue.place = {
            val top = pages.lastOrNull()?.let { pageEntries[it] } ?: tabEntry
            runCatching { top.requestFocus(FocusDirection.Enter) }
        }
        onDispose { rescue.place = null }
    }
    fun pop() {
        pages.removeAt(pages.lastIndex)
        val tile = openedFrom.removeAt(openedFrom.lastIndex)
        // After this frame, once the covered layer can take focus again.
        pendingFocus = tile
    }

    /** What the player shows and needs for [file]: its proper name, language and show. */
    fun playItem(file: DriveFile): PlayerActivity.Item = when (val title = catalog.titleOf(file)) {
        is Title.Series -> {
            val episode = title.show.episodes.firstOrNull { e -> e.files.any { it.id == file.id } }
            // A special has no TMDb name: its file's cleaned-up name says what it is.
            val episodeName = episode?.let { if (it.isSpecial) it.name else it.info?.name }?.takeIf { it.isNotBlank() }
            val number = episode?.let { if (it.isSpecial) it.label else "S${it.season}E${it.episode}" }
            val name = listOfNotNull(title.info.displayTitle, number, episodeName)
            // The show's backdrop (the same picture Home shows, so it's cached): an episode still is too small to fill the screen.
            PlayerActivity.Item(file, name.joinToString(" · "), title.info.originalLanguage, title.info.key, TmdbImages.backdropLarge(title.info.backdropPath), logo = TmdbImages.logo(title.info.logoPath), season = episode?.season)
        }
        is Title.Film -> PlayerActivity.Item(
            file,
            title.info.displayTitle + (title.info.year?.let { " ($it)" } ?: ""),
            title.info.originalLanguage,
            backdrop = TmdbImages.backdropLarge(title.info.backdropPath),
            film = title,
            logo = TmdbImages.logo(title.info.logoPath),
        )
        null -> PlayerActivity.Item(file)
    }

    /**
     * Plays [file]. An episode gets its whole show as the playlist (Previous
     * and Next), wherever it was started from; [playlist] overrides that
     * (a folder's "Play all").
     */
    fun play(file: DriveFile, startMs: Long, playlist: List<DriveFile>? = null) {
        val files = playlist
            ?: (catalog.titleOf(file) as? Title.Series)?.show?.episodes?.filter { e -> !e.isSpecial || e.files.any { it.id == file.id } }?.map { e ->
                // This copy, if it's not the episode's best one.
                if (e.files.any { it.id == file.id }) file else e.best
            }
            ?: listOf(file)
        val index = files.indexOfFirst { it.id == file.id }.takeIf { it >= 0 } ?: return
        context.startActivity(PlayerActivity.intent(context, files.map(::playItem), index, file.account ?: email ?: return, startMs))
    }

    fun openTitle(title: Title) = push(Page.TitlePage(title.info.key))

    /**
     * Hero Play uses the same copy and resume position as the details page.
     */
    fun playTitle(title: Title) {
        when (title) {
            is Title.Film -> {
                val file = settings.movieCopy(title, watch)
                play(file, dev.megh.core.media.Watch.movieResume(title.files, watch)?.positionMs ?: 0)
            }
            is Title.Series -> {
                val next = dev.megh.core.media.Watch.upNext(title.show, watch)
                play(next.file, next.positionMs)
            }
        }
    }

    fun openFile(file: DriveFile, album: List<DriveFile>) {
        if (file.isVideo) {
            // A known film or show opens its own page, set to play this very
            // file (a folder pick is a choice of copy); anything else, the file's.
            catalog.titleOf(file)?.let { push(Page.TitlePage(it.info.key, file.id)) } ?: push(Page.Details(file))
        } else if (file.isPdf) {
            context.startActivity(DocumentActivity.intent(context, file.id, file.name, file.account ?: email ?: return))
        } else {
            val photos = PhotoActivity.availablePhotos(album)
            val index = photos.indexOfFirst { it.id == file.id }
            if (index < 0) {
                android.widget.Toast.makeText(context, "This photo is unavailable for download.", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            context.startActivity(PhotoActivity.intent(context, photos, index, email ?: return))
        }
    }

    @Composable
    fun FolderBrowser(tree: FolderTree, folderId: String?) = FolderBrowserScreen(
        tree, folderId, catalog, images, watch,
        onOpenFolder = { push(Page.Browse(it)) },
        onOpenFile = ::openFile,
        onPlayAll = { videos -> play(videos.first(), 0, videos) },
        onSlideshow = { photos -> context.startActivity(PhotoActivity.intent(context, photos, 0, email ?: return@FolderBrowserScreen, slideshow = true)) },
        grabFocus = true,
    )

    BackHandler(enabled = pages.isNotEmpty()) { pop() }
    LaunchedEffect(pendingFocus) {
        pendingFocus?.let { tile ->
            // The card may be gone: after "Wrong match?" the film is another
            // title (and may have left a "2000s" filter). Then focus went
            // nowhere and the remote did nothing. Fall back to the page on
            // top, or the tab, so something always has focus.
            var placed = false
            repeat(3) {
                if (!placed) {
                    placed = runCatching { tile.requestFocus(FocusDirection.Enter) }.getOrDefault(false)
                    if (!placed) kotlinx.coroutines.delay(32)
                }
            }
            if (!placed) {
                val top = pages.lastOrNull()?.let { pageEntries[it] } ?: tabEntry
                runCatching { top.requestFocus(FocusDirection.Enter) }
            }
            pendingFocus = null
        }
    }

    var menuTarget by remember { mutableStateOf<CardTarget?>(null) }
    var manage by remember { mutableStateOf<Title?>(null) }
    manage?.let { ManageTitle(it, vm) { manage = null } }
    menuTarget?.let { target ->
        val entries = target.files.map { watch[it.id] }
        val videos = target.files.filter { it.isVideo }
        CardMenu(
            title = target.label,
            onManage = target.title?.let { title -> { manage = title } },
            watched = videos.isNotEmpty() && entries.all { it?.finished == true },
            inProgress = entries.any { it?.resumable == true },
            onWatched = if (videos.isEmpty()) null else { watched -> vm.setWatched(videos, watched) },
            onRemoveFromContinue = { vm.setWatched(target.files.filter { watch[it.id]?.resumable == true }, false, "Removed from Continue watching") },
            onShowInFolder = tree?.let { t -> { push(Page.Browse(t.folderOf(target.files.first()))) } },
            onWrongMatch = when {
                target.title != null -> ({ push(Page.WrongMatch(target.title.info.key, videos.singleOrNull()?.id)) })
                videos.size == 1 && BuildConfig.TMDB_TOKEN.isNotBlank() -> ({ push(Page.WrongMatch("file:" + videos.single().id)) })
                else -> null
            },
            onDismiss = { menuTarget = null },
        )
    }

    CompositionLocalProvider(LocalLibrary provides vm, LocalReturnFocus provides returnFocus, LocalCardOpener provides { menuTarget = it }) {
    var reselect by remember { mutableStateOf(0) }
    val settled = remember { androidx.compose.runtime.mutableStateMapOf<Page, Boolean>() }
    // A layer under a settled page isn't drawn: at 4K every hidden layer was a full repaint per frame.
    fun Modifier.skipBehind(index: Int): Modifier = drawWithContent {
        val above = pages.getOrNull(index + 1)
        if (above == null || settled[above] != true) drawContent()
    }
    // The one bar, on every tab. Settings (and the accounts in it) is behind the avatar, not a tab.
    val destinations = listOf(Tab.SEARCH, Tab.HOME, Tab.MOVIES, Tab.SHOWS, Tab.FOLDERS)
    val navigation: @Composable ((Boolean) -> Unit) -> Unit = { focused ->
        TopNavBar(destinations.map { it.label }, tab.label,
            if (view == AppViewModel.ALL) "All accounts" else view ?: email.orEmpty(),
            currentTab, focused,
            onAccount = {
                pages.clear(); openedFrom.clear(); pendingFocus = null
                if (tab == Tab.SETTINGS) reselect++
                tabName = Tab.SETTINGS.name
            },
            accountCurrent = tab == Tab.SETTINGS,
        ) { label ->
            val destination = destinations.first { it.label == label }
            pages.clear()
            openedFrom.clear()
            pendingFocus = null
            tabName = destination.name
            if (destination == tab) reselect++
        }
    }
    // Home: films and shows together, then the Drive's own videos and photos.
    val everything = remember(films, shows) { films + shows }
    val full = !library.loading && library.error == null && (accounts.size == 1 || view == AppViewModel.ALL)
    LaunchedEffect(everything, watch, full, personal) {
        vm.personal.edit { it.reconcile(everything, watch, full) }
    }
    val discovery = remember(everything, watch, personal) {
        personal.discover(everything, watch, System.currentTimeMillis() / 86400000L)
    }
    val personalVideos = remember(catalog) {
        catalog.personalVideos.flatMap { it.videos }.sortedByDescending { it.createdTime ?: it.modifiedTime ?: "" }.take(30)
    }
    val homeDrive = remember(catalog, library) {
        listOfNotNull(
            library.recentVideos.filterNot { it.id in catalog.bonusVideoIds }.takeIf { everything.isEmpty() && it.isNotEmpty() }?.let { v -> DriveRow("recentFiles", "Recently added", v.take(30)) { openFile(it, v) } },
            personalVideos.takeIf { it.isNotEmpty() }?.let { v -> DriveRow("personal", "Your videos", v) { openFile(it, v) } },
            library.recentPhotos.takeIf { it.isNotEmpty() }?.let { v -> DriveRow("photos", "Photos", v.take(30)) { openFile(it, v) } },
        )
    }
    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            val covered = pages.isNotEmpty()
            Box(
                Modifier
                    .fillMaxSize()
                    .skipBehind(-1)
                    .focusRequester(tabEntry)
                    // Coming back from a page returns to the card you left.
                    .focusRestorer()
                    .focusGroup(),
            ) {
                // Each screen takes focus once, when it first appears.
                val active = true
                val isShow = tab == Tab.SHOWS
                val collection = when (tab) { Tab.SHOWS -> shows; Tab.MOVIES -> films; else -> everything }
                // Home, Movies and TV Shows with something in them: the full-bleed page, bar included.
                val landing = !library.isEmpty && when (tab) {
                    Tab.HOME -> everything.isNotEmpty() || homeDrive.isNotEmpty()
                    Tab.MOVIES, Tab.SHOWS -> collection.isNotEmpty()
                    else -> false
                }
                val heroes = remember { mutableMapOf<Tab, String?>() }
                if (!landing) {
                    navigation {}
                    // Nothing on the page to take focus: the bar does.
                    val focusless = tab == Tab.HOME || tab == Tab.MOVIES || tab == Tab.SHOWS
                    LaunchedEffect(tab, library.loading, reselect) {
                        if (!covered && focusless) currentTab.focusWhenPlaced()
                    }
                }
                Box(if (landing) Modifier.fillMaxSize() else Modifier.fillMaxSize().padding(top = BarHeight)) {
                when {
                    tab == Tab.SETTINGS -> androidx.compose.runtime.key(reselect) {
                        SettingsScreen(accounts, view, vm::select, vm::remove, addAccount, {
                            context.startActivity(Intent(context, LicensesActivity::class.java))
                        }, active)
                    }
                    library.isEmpty && library.loading -> LoadingScreen()
                    library.isEmpty && library.error != null -> ErrorScreen(library.error, addAccount, vm::retry)
                    library.isEmpty -> MessageScreen(
                        "Nothing here yet",
                        "No videos or photos were found in this Google Drive.",
                        action = "Check again",
                        onAction = vm::retry,
                    )
                    landing -> androidx.compose.runtime.key(tab, view) {
                        val rows = remember(collection, watch, catalog, personal) {
                            if (tab == Tab.HOME) dev.megh.core.media.LibraryRows.home(catalog, collection, watch, personal, discovery)
                            else if (isShow) dev.megh.core.media.LibraryRows.build(collection, watch, maxActors = 4, maxGenres = 4)
                            else dev.megh.core.media.LibraryRows.build(collection, watch)
                        }
                        BrowseLandingScreen(
                            collection, rows, images, watch,
                            heroes[tab], { heroes[tab] = it }, ::openTitle,
                            { title -> playTitle(title) },
                            { filter, filters -> push(Page.Grid(if (tab == Tab.HOME) null else isShow, filter, filters)) },
                            !covered && menuTarget == null, currentTab, navigation, reselect,
                            tools = when (tab) {
                                Tab.MOVIES -> PageTools("Movies", "All films")
                                Tab.SHOWS -> PageTools("TV Shows", "All shows")
                                else -> null
                            },
                            homeFeature = if (tab == Tab.HOME) discovery.firstOrNull() else null,
                            homeCatalog = if (tab == Tab.HOME) catalog else null,
                            driveRows = if (tab == Tab.HOME) homeDrive else emptyList(),
                        )
                    }
                    library.loading && (tab == Tab.MOVIES || tab == Tab.SHOWS) -> MessageScreen(
                        if (tab == Tab.MOVIES) "Finding films…" else "Finding TV shows…",
                        "Checking ${library.videos.size} videos. You can browse Folders while titles appear.",
                        action = "Open Folders", onAction = { tabName = Tab.FOLDERS.name })
                    tab == Tab.MOVIES -> MessageScreen("No films yet", "Films appear here as Megh recognises them. Everything else is in Folders.",
                        action = "Open Folders", onAction = { tabName = Tab.FOLDERS.name })
                    tab == Tab.SHOWS -> MessageScreen("No TV shows yet", "Episodes named like \"Show S01E02\" appear here, grouped by season.",
                        action = "Open Folders", onAction = { tabName = Tab.FOLDERS.name })
                    tab == Tab.HOME -> MessageScreen("Nothing here yet", "Browse documents in Folders. Videos and photos will appear here.",
                        action = "Open Folders", onAction = { tabName = Tab.FOLDERS.name })
                    tab == Tab.FOLDERS -> tree?.let { FolderBrowser(it, null) } ?: LoadingScreen()
                    tab == Tab.SEARCH -> {
                        val files by vm.files.collectAsState()
                        var recent by remember { mutableStateOf(settings.recentSearches) }
                        SearchScreen(
                            catalog, files, tree, images, recent,
                            onSearched = { settings.addRecentSearch(it); recent = settings.recentSearches },
                            clearHistory = { settings.recentSearches = emptyList(); recent = emptyList() },
                            onOpenTitle = ::openTitle,
                            onOpenPerson = { push(Page.Person(it)) },
                            onOpenFolder = { push(Page.Browse(it)) },
                            onOpenFile = ::openFile,
                        )
                    }
                }
                }
                // A failed refresh over a saved library: keep showing it, say why.
                val error = library.error
                if (error != null && !library.isEmpty && tab != Tab.SETTINGS) {
                    NoticeBar(
                        title = error.title,
                        message = error.message,
                        action = if (error == AccessError.RECONNECT) "Reconnect" else "Retry",
                        onAction = if (error == AccessError.RECONNECT) addAccount else vm::retry,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = BarHeight)
                            .padding(horizontal = dev.megh.tv.ui.theme.MeghSpacing.Page, vertical = 12.dp),
                    )
                }
            }
            // Lower pages stay composed, so Back can return to the tile that opened the next one.
            pages.forEachIndexed { index, page ->
                val enter = remember(page) { FocusRequester() }
                androidx.compose.runtime.DisposableEffect(page) {
                    pageEntries[page] = enter
                    onDispose { pageEntries.remove(page); settled.remove(page) }
                }
                var holdsFocus by remember(page) { mutableStateOf(false) }
                // Pages ease in (a short fade and slide from the right), as on Netflix, rather than cutting in.
                val appear = remember(page) { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(page) {
                    appear.animateTo(1f, androidx.compose.animation.core.tween(220))
                    settled[page] = true
                }
                val slidePx = with(androidx.compose.ui.platform.LocalDensity.current) { 36.dp.toPx() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .skipBehind(index)
                        .graphicsLayer {
                            alpha = appear.value
                            translationX = (1f - appear.value) * slidePx
                        }
                        .background(MeghColors.Night)
                        // Only the top page holds focus in (the tab's rows are still
                        // there underneath); a lower one must let it go to the page
                        // just opened over it.
                        .focusProperties {
                            onExit = { if (index == pages.lastIndex) cancelFocusChange() }
                        }
                        .focusRequester(enter)
                        .onFocusChanged {
                            holdsFocus = it.hasFocus
                            if (it.hasFocus && index == pages.lastIndex) rescue.arrived()
                        }
                        // ▶ from the menu comes back to the card that was left.
                        .focusRestorer()
                        .focusGroup(),
                ) {
                    // Recheck on Back and when a refresh removes the focused item.
                    // Covered pages must never pull the remote onto a hidden row.
                    val needsFocus = index == pages.lastIndex && !holdsFocus &&
                        pendingFocus == null && menuTarget == null && manage == null
                    LaunchedEffect(page, needsFocus) {
                        if (!needsFocus) return@LaunchedEffect
                        repeat(12) {
                            kotlinx.coroutines.delay(60)
                            if (holdsFocus) return@LaunchedEffect
                            runCatching { enter.requestFocus(FocusDirection.Enter) }
                        }
                    }
                    when (page) {
                        is Page.Browse -> tree?.let { FolderBrowser(it, page.folderId) }
                        is Page.Details -> DetailsScreen(
                            page.file, images, watch[page.file.id],
                            // A personal video can be told which film it is.
                            onFindTitle = if (BuildConfig.TMDB_TOKEN.isNotBlank()) ({ push(Page.WrongMatch("file:" + page.file.id)) }) else null,
                        ) { startMs -> play(page.file, startMs) }
                        is Page.TitlePage -> catalog.title(page.key)?.let { title ->
                            val similar = remember(title.info.key, catalog, personal) { catalog.similarTo(title).filter { personal["list/Hidden/" + it.info.key] == null } }
                            TitleDetailsScreen(
                                title, images, watch,
                                // An episode gets its show as the playlist (see play()).
                                { file, start -> play(file, start) },
                                onOpenPerson = { push(Page.Person(it)) },
                                similar = similar,
                                onOpenTitle = ::openTitle,
                                chosenFileId = page.fileId,
                            ) { push(Page.WrongMatch(page.key)) }
                        }
                        // Everything of one person's: the library grid, narrowed to them, newest first.
                        is Page.Person -> LibraryGridScreen(
                            heading = page.name,
                            titles = everything, images = images, watch = watch, filter = page.filter,
                            onFilter = { filter ->
                                if (pages.getOrNull(index) == page) pages[index] = page.copy(filter = filter)
                            },
                            onOpen = ::openTitle, startOnFilters = false,
                        )
                        is Page.Grid -> LibraryGridScreen(
                            heading = describe(page.filter, when (page.shows) { true -> "All shows"; false -> "All films"; null -> "Everything" }),
                            titles = when (page.shows) { true -> shows; false -> films; null -> everything },
                            images = images, watch = watch, filter = page.filter,
                            onFilter = { filter ->
                                if (pages.getOrNull(index) == page) {
                                    pages[index] = page.copy(filter = filter, filtersFirst = false)
                                }
                            },
                            onOpen = ::openTitle, startOnFilters = page.filtersFirst,
                        )
                        is Page.WrongMatch -> {
                            // Keep the source stable as the old title disappears from the catalog.
                            val title = remember(page) { catalog.title(page.key) }
                            val file = remember(page) {
                                page.key.removePrefix("file:").takeIf { page.key.startsWith("file:") }
                                    ?.let { id -> library.videos.firstOrNull { it.id == id } }
                            }
                            val previous = pages.getOrNull(index - 1)
                            val sourceId = page.fileId ?: (previous as? Page.TitlePage)
                                ?.takeIf { it.key == page.key }?.fileId
                            val allFiles = remember(page) { title?.files ?: listOfNotNull(file) }
                            val selectedFiles = if (sourceId == null) allFiles else allFiles.filter { it.id == sourceId }
                            val show = (title as? Title.Series)?.show?.takeIf { sourceId != null && selectedFiles.isNotEmpty() }
                            WrongMatchScreen(
                                kind = title?.info?.kind ?: TitleKind.MOVIE,
                                query = title?.info?.title ?: file?.let { MediaLabels.title(it).substringBefore(" (") }.orEmpty(),
                                images = images,
                                search = vm::candidates,
                                episodeCount = show?.episodes?.size ?: 0,
                            ) { kind, choice, entireShow ->
                                val files = if (entireShow && show != null) allFiles else selectedFiles
                                val saved = vm.rematch(files, kind, choice)
                                if (saved && pages.lastOrNull() === page) {
                                    val fromDetails = (previous is Page.TitlePage && previous.key == page.key) ||
                                        (previous is Page.Details && previous.file.id == file?.id)
                                    if (fromDetails) pop()
                                    if (choice == null) {
                                        pop()
                                    } else {
                                        // Replace just the picker or the obsolete details page.
                                        // Keep the originating folder, grid or search on the stack.
                                        pendingFocus = null
                                        pages[pages.lastIndex] = Page.TitlePage(
                                            dev.megh.core.tmdb.TitleInfo.keyOf(kind, choice.id), sourceId ?: files.first().id,
                                        )
                                        rescue.arriving()
                                    }
                                }
                                saved
                            }
                        }
                    }
                }
            }
            // "Marked as watched · Undo": the last change, for a few seconds.
            val undo by vm.undo.collectAsState()
            undo?.let { u -> androidx.compose.runtime.key(u) {
                fun back() = runCatching { returnFocus.lastClicked?.requestFocus() }
                UndoBar(
                    label = u.label,
                    onUndo = { u.revert(); back() },
                    onDismiss = { vm.dismissUndo(); back() },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp),
                )
            } }
        }
    }
    content()
    }
}

/** The top bar's height: pages without their own (Search, Folders, Settings) start below it. */
private val BarHeight = 64.dp

@Composable
private fun LoadingScreen() {
    Column(Modifier.fillMaxSize().padding(start = 40.dp, top = 64.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        MeghLogo(markSize = 40.dp)
        Text("Loading your Drive…", color = MeghColors.TextMuted)
        Spacer(Modifier.height(16.dp))
        SkeletonRow()
        SkeletonRow(cards = 6, width = PhotoCardWidth, height = PhotoCardWidth * 3f / 4f)
    }
}

@Composable
private fun ErrorScreen(error: AccessError, addAccount: () -> Unit, retry: () -> Unit) {
    val focus = remember { FocusRequester() }
    val reconnect = error == AccessError.RECONNECT
    MessageScreen(
        title = error.title,
        message = error.message,
        action = if (reconnect) "Reconnect" else "Try again",
        onAction = if (reconnect) addAccount else retry,
        focus = Modifier.focusRequester(focus),
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
