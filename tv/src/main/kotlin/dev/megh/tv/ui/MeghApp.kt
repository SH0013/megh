package dev.megh.tv.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.ModalNavigationDrawer
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.NavigationDrawerItemDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.rememberDrawerState
import coil.ImageLoader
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
    data class TitlePage(val key: String) : Page
    data class WrongMatch(val key: String) : Page
    data class Person(val name: String) : Page
    /** Every film ([shows] false) or show, filtered and sorted; opened from the rows. */
    data class Grid(val shows: Boolean, val filter: dev.megh.core.media.LibraryFilter) : Page
}

@Composable
fun MeghApp(vm: AppViewModel) {
    val accounts by vm.accounts.collectAsState()
    val email by vm.email.collectAsState()
    val library by vm.library.collectAsState()
    val images by vm.images.collectAsState()
    val context = LocalContext.current

    // No background here: the window's own (MeghTheme) is the same black, and
    // painting the 4K screen twice per frame slowed scrolling on the stick.
    Box(Modifier.fillMaxSize()) {
        val linked = accounts ?: return@Box
        val addAccount = { context.startActivity(Intent(context, SignInActivity::class.java)) }
        if (linked.isEmpty()) {
            val focus = remember { FocusRequester() }
            MessageScreen(
                title = "Your Drive, on your TV",
                message = "Sign in with Google using a short code on your phone or computer. No app to install, and no server to set up.",
                action = "Get started",
                onAction = addAccount,
                focus = Modifier.focusRequester(focus),
            )
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            return@Box
        }
        Shell(vm, library, images, linked, email, addAccount)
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
) {
    val context = LocalContext.current
    val watch by vm.watch.collectAsState()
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
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val tabEntry = remember { FocusRequester() }
    val currentTab = remember { FocusRequester() }
    val returnFocus = remember { ReturnFocus() }
    /** For each open page, the tile that opened it. */
    val openedFrom = remember { mutableStateListOf<FocusRequester?>() }
    fun push(page: Page) {
        openedFrom += returnFocus.lastClicked
        pages += page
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
            val name = listOfNotNull(title.info.displayTitle, episode?.label, episodeName)
            // The show's backdrop (the same picture Home shows, so it's cached): an episode still is too small to fill the screen.
            PlayerActivity.Item(file, name.joinToString(" · "), title.info.originalLanguage, title.info.key, TmdbImages.backdrop(title.info.backdropPath))
        }
        is Title.Film -> PlayerActivity.Item(
            file,
            title.info.displayTitle + (title.info.year?.let { " ($it)" } ?: ""),
            title.info.originalLanguage,
            backdrop = TmdbImages.backdrop(title.info.backdropPath),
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
            ?: (catalog.titleOf(file) as? Title.Series)?.show?.episodes?.map { e ->
                // This copy, if it's not the episode's best one.
                if (e.files.any { it.id == file.id }) file else e.best
            }
            ?: listOf(file)
        val index = files.indexOfFirst { it.id == file.id }.takeIf { it >= 0 } ?: return
        context.startActivity(PlayerActivity.intent(context, files.map(::playItem), index, file.account ?: email ?: return, startMs))
    }

    fun openTitle(title: Title) = push(Page.TitlePage(title.info.key))

    fun openFile(file: DriveFile, album: List<DriveFile>) {
        if (file.isVideo) {
            // A known film or show opens its own page; anything else, the file's.
            catalog.titleOf(file)?.let { openTitle(it) } ?: push(Page.Details(file))
        } else if (file.isPdf) {
            context.startActivity(DocumentActivity.intent(context, file.id, file.name, file.account ?: email ?: return))
        } else {
            val photos = album.filter { !it.isVideo && it.isDownloadable }
            context.startActivity(PhotoActivity.intent(context, photos, photos.indexOf(file), email ?: return))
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
            runCatching { tile.requestFocus() }
            pendingFocus = null
        }
    }

    var menuTarget by remember { mutableStateOf<CardTarget?>(null) }
    menuTarget?.let { target ->
        val entries = target.files.map { watch[it.id] }
        val videos = target.files.filter { it.isVideo }
        CardMenu(
            title = target.label,
            watched = videos.isNotEmpty() && entries.all { it?.finished == true },
            inProgress = entries.any { it?.resumable == true },
            onWatched = { vm.setWatched(videos, it) },
            onRemoveFromContinue = { vm.setWatched(target.files.filter { watch[it.id]?.resumable == true }, false, "Removed from Continue watching") },
            onShowInFolder = tree?.let { t -> { push(Page.Browse(t.folderOf(target.files.first()))) } },
            onWrongMatch = when {
                target.title != null -> ({ push(Page.WrongMatch(target.title.info.key)) })
                videos.size == 1 && BuildConfig.TMDB_TOKEN.isNotBlank() -> ({ push(Page.WrongMatch("file:" + videos.single().id)) })
                else -> null
            },
            onDismiss = { menuTarget = null },
            actions = target.actions,
        )
    }

    CompositionLocalProvider(LocalReturnFocus provides returnFocus, LocalCardOpener provides { menuTarget = it }) {
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = { value ->
            Column(
                Modifier
                    .fillMaxHeight()
                    .background(MeghColors.Night)
                    // Left from the content lands on the current tab, not the nearest icon.
                    .focusRestorer(currentTab)
                    .focusGroup()
                    // Clear of the edge: many TVs trim (overscan) the outer few percent.
                    .padding(start = 28.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                if (value == DrawerValue.Open) MeghLogo(Modifier.padding(start = 8.dp, bottom = 16.dp), markSize = 30.dp)
                Tab.entries.forEach { item ->
                    NavigationDrawerItem(
                        modifier = if (tab == item) Modifier.focusRequester(currentTab) else Modifier,
                        colors = NavigationDrawerItemDefaults.colors(
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black,
                            selectedContainerColor = MeghColors.SurfaceHigh,
                            selectedContentColor = MeghColors.Text,
                            focusedSelectedContainerColor = Color.White,
                            focusedSelectedContentColor = Color.Black,
                        ),
                        selected = tab == item,
                        onClick = {
                            tabName = item.name
                            pages.clear()
                            openedFrom.clear()
                            drawer.setValue(DrawerValue.Closed)
                            runCatching { tabEntry.requestFocus() }
                        },
                        leadingContent = { Icon(item.icon, size = 22.dp, tint = androidx.tv.material3.LocalContentColor.current) },
                    ) { Text(item.label) }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize().padding(start = 88.dp)) {
            val covered = pages.isNotEmpty()
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(tabEntry)
                    // Coming back from a page returns to the card you left.
                    .focusRestorer()
                    .focusGroup(),
            ) {
                // Each screen takes focus once, when it first appears.
                val active = true
                when {
                    tab == Tab.SETTINGS -> SettingsScreen(accounts, view, vm::select, vm::remove, addAccount, {
                        context.startActivity(Intent(context, LicensesActivity::class.java))
                    }, active)
                    library.isEmpty && library.loading -> LoadingScreen()
                    library.isEmpty && library.error != null -> ErrorScreen(library.error, addAccount, vm::retry)
                    library.isEmpty -> MessageScreen(
                        "Nothing here yet",
                        "No videos or photos were found in this Google Drive.",
                        action = "Check again",
                        onAction = vm::retry,
                    )
                    tab == Tab.HOME -> HomeScreen(catalog, library, images, watch, ::openTitle, ::openFile, { file ->
                        play(file, watch[file.id]?.positionMs ?: 0)
                    }, active)
                    tab == Tab.MOVIES -> if (catalog.movies.isEmpty()) {
                        MessageScreen("No films yet", "Films appear here as Megh recognises them. Everything else is in Folders.")
                    } else {
                        val rows = remember(films, watch) { dev.megh.core.media.LibraryRows.build(films, watch) }
                        BrowseRowsScreen("Movies", "All films", films, rows, images, watch, ::openTitle, { push(Page.Grid(false, it)) }, active)
                    }
                    tab == Tab.SHOWS -> if (catalog.shows.isEmpty()) {
                        MessageScreen("No TV shows yet", "Episodes named like \"Show S01E02\" appear here, grouped by season.")
                    } else {
                        val rows = remember(shows, watch) { dev.megh.core.media.LibraryRows.build(shows, watch, maxActors = 4, maxGenres = 4) }
                        BrowseRowsScreen("TV Shows", "All shows", shows, rows, images, watch, ::openTitle, { push(Page.Grid(true, it)) }, active)
                    }
                    tab == Tab.FOLDERS -> tree?.let { FolderBrowser(it, null) } ?: LoadingScreen()
                    tab == Tab.SEARCH -> {
                        val files by vm.files.collectAsState()
                        var recent by remember { mutableStateOf(settings.recentSearches) }
                        SearchScreen(
                            catalog, files, tree, images, recent,
                            onSearched = { settings.addRecentSearch(it); recent = settings.recentSearches },
                            onOpenTitle = ::openTitle,
                            onOpenPerson = { push(Page.Person(it)) },
                            onOpenFolder = { push(Page.Browse(it)) },
                            onOpenFile = ::openFile,
                        )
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
                        modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 40.dp, vertical = 12.dp),
                    )
                }
            }
            // Lower pages stay composed, so Back can return to the tile that opened the next one.
            pages.forEachIndexed { index, page ->
                val enter = remember(page) { FocusRequester() }
                var holdsFocus by remember(page) { mutableStateOf(false) }
                // Pages ease in (a short fade and slide from the right), as on Netflix, rather than cutting in.
                val appear = remember(page) { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(page) { appear.animateTo(1f, androidx.compose.animation.core.tween(220)) }
                val slidePx = with(androidx.compose.ui.platform.LocalDensity.current) { 36.dp.toPx() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = appear.value
                            translationX = (1f - appear.value) * slidePx
                        }
                        .background(MeghColors.Night)
                        // Only the top page holds focus in; a lower one must let it go
                        // to the page just opened over it.
                        .focusProperties { onExit = { if (index == pages.lastIndex) cancelFocusChange() } }
                        .focusRequester(enter)
                        .onFocusChanged { holdsFocus = it.hasFocus }
                        .focusGroup(),
                ) {
                    // A page that hasn't placed focus itself after a moment still gets it.
                    LaunchedEffect(page) {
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
                            val similar = remember(title.info.key, catalog) { catalog.similarTo(title) }
                            TitleDetailsScreen(
                                title, images, watch,
                                // An episode gets its show as the playlist (see play()).
                                { file, start -> play(file, start) },
                                onOpenPerson = { push(Page.Person(it)) },
                                similar = similar,
                                onOpenTitle = ::openTitle,
                            ) { push(Page.WrongMatch(page.key)) }
                        }
                        is Page.Person -> PersonScreen(page.name, catalog, images, ::openTitle)
                        is Page.Grid -> PosterGridScreen(
                            heading = describe(page.filter, if (page.shows) "All shows" else "All films"),
                            titles = if (page.shows) shows else films,
                            images = images,
                            watch = watch,
                            filter = page.filter,
                            // A new filter replaces this page's, so Back still returns to the rows.
                            onFilter = { f -> pages.indexOf(page).takeIf { it >= 0 }?.let { pages[it] = page.copy(filter = f) } },
                            onOpen = ::openTitle,
                            grabFocus = true,
                        )
                        is Page.WrongMatch -> {
                            val title = catalog.title(page.key)
                            val file = page.key.removePrefix("file:").takeIf { page.key.startsWith("file:") }
                                ?.let { id -> library.videos.firstOrNull { it.id == id } }
                            val files = title?.files ?: listOfNotNull(file)
                            WrongMatchScreen(
                                kind = title?.info?.kind ?: TitleKind.MOVIE,
                                query = title?.info?.title ?: file?.let { MediaLabels.title(it).substringBefore(" (") }.orEmpty(),
                                images = images,
                                search = vm::candidates,
                            ) { kind, choice ->
                                vm.rematch(files, kind, choice)
                                // Back to where "Wrong match?" was pressed from, before the old page.
                                pop()
                                if (pages.isNotEmpty()) pop()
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
    }
}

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
