package dev.megh.tv.ui.browse

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.media.Catalog
import dev.megh.core.media.Metadata
import dev.megh.core.tmdb.SearchResult
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TitleInfo
import dev.megh.tv.library.MetadataStore
import dev.megh.core.media.WatchEntry
import dev.megh.core.drive.DriveClient
import dev.megh.core.drive.TokenProvider
import dev.megh.tv.library.WatchHistory
import dev.megh.tv.playback.VideoFit
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import dev.megh.tv.library.LibraryRepository
import dev.megh.tv.library.WatchSyncer
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.ui.*
import dev.megh.tv.ui.theme.MeghTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [25], qualifiers = "w960dp-h540dp-land-xhdpi")
class UsabilityTest {
    @get:Rule val compose = tvComposeRule()
    private val photo = DriveFile("a", "Alpine.jpg", "image/jpeg")
    private val files = listOf(photo, photo.copy(id = "b", name = "Ocean.jpg"))
    private val catalog = Catalog()
    private var opened = ""

    @Test fun secondSubtitleFollowsOnlyTheSelectedSeason() {
        val store = dev.megh.tv.library.ShowTracks(compose.activity)
        store.save("tv:1", null, "English (2)", season = 1)
        val restored = dev.megh.tv.library.ShowTracks(compose.activity)
        assertEquals("English (2)", restored.seasonSubtitle("tv:1", 1))
        assertNull(restored.seasonSubtitle("tv:1", 2))
        assertNull(restored.seasonSubtitle("tv:2", 1))
    }

    @Test fun subtitleSettingsPersistAndResetOnFireTv() {
        compose.setContent { MeghTheme { SubtitleSettingsScreen {} } }
        fun saved() = AppSettings(compose.activity).subtitleStyle
        val initial = saved()
        assertTrue(initial.overrideStyle)
        assertEquals("Transparent", initial.background.label)
        fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        repeat(2) { press(Key.DirectionDown) }
        for (label in listOf("Weight", "Colour", "Outline", "Shadow", "Background")) {
            compose.onNodeWithText(label).assertIsFocused()
            press(Key.DirectionCenter)
            press(Key.DirectionDown)
        }
        compose.waitForIdle()
        assertNotEquals(initial.weight, saved().weight)
        assertNotEquals(initial.outline, saved().outline)
        assertNotEquals(initial.shadow, saved().shadow)
        assertNotEquals(initial.background, saved().background)
        repeat(7) { press(Key.DirectionUp) }
        press(Key.DirectionCenter)
        compose.onNodeWithText("Outline").assertDoesNotExist()
        assertFalse(saved().overrideStyle)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.waitForIdle()
        assertEquals(initial, saved())
    }

    @Test fun versionsFocusSavedCopyAndKeepFullAccount() {
        val copies = (1..9).map {
            DriveFile("$it", "Film.4K.HEVC.HDR.Telugu.mkv", "video/x-matroska",
                account = "long-library-account-number-$it@example.com")
        }
        compose.setContent {
            MeghTheme { VersionMenu("Movie", copies, "8", {}) { opened = it.id } }
        }
        compose.onNodeWithText(copies[7].account!!).assertIsSelected().assertIsFocused().assertIsDisplayed()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText(copies[8].account!!).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals("9", opened) }
    }

    @Test fun selectedCopySurvivesReloadReorderingAndOtherAccounts() {
        val a = DriveFile("one", "Film.4K.mkv", "video/x-matroska", account = "a")
        val b = a.copy(id = "two", name = "Film.x265.mkv", account = "b")
        val film = sampleFilm(88).let { it.copy(movie = it.movie.copy(files = listOf(a, b))) }
        val watch = mapOf(a.id to WatchEntry(120000, 9000000, 12))
        AppSettings(compose.activity).rememberMovieCopy(film, b)
        val settings = AppSettings(compose.activity)
        assertEquals("HEVC", dev.megh.core.drive.VideoBadges.codec(b))
        assertEquals(b, settings.movieCopy(film, watch))
        assertEquals(b, settings.movieCopy(film.copy(movie = film.movie.copy(files = listOf(b, a))), watch))
        assertEquals(a, settings.movieCopy(film, watch, a.id))
        assertEquals(a, settings.movieCopy(sampleFilm(88).copy(movie = film.movie.copy(files = listOf(a))), watch))
        assertEquals(b, settings.movieCopy(film, watch))
        compose.setContent {
            MeghTheme {
                TitleDetailsScreen(film, null, watch, { file, ms -> assertEquals(120000L, ms); opened = file.id }, {}, onWrongMatch = {})
            }
        }
        compose.onNodeWithText("Resume").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(b.id, opened) }
    }

    @Test fun languageTaggedBackdropStillGetsATitle() {
        val film = sampleFilm(25)
        val tagged = film.copy(movie = film.movie.copy(info = film.info.copy(backdropTitled = true)))
        compose.setContent { MeghTheme { TitleCardArt(tagged, null) } }
        compose.onNodeWithText(tagged.info.displayTitle).assertIsDisplayed()
    }

    @Test fun compactSeriesShowsFourRowsAtTheEndOfASeason() {
        val season = (1..11).map { dev.megh.core.media.Episode(1, it, null, sampleFilm(it).files) }
        val series = dev.megh.core.media.Title.Series(dev.megh.core.media.Show(
            TitleInfo(TitleKind.TV, 1, "Example"), mapOf(
                1 to listOf(season.first().copy(files = sampleFilm(20).files)),
                2 to season.map { it.copy(season = 2) },
            )))
        compose.setContent {
            MeghTheme {
                TitleDetailsScreen(series, null, mapOf("f11" to WatchEntry(120000, 3600000, 1)),
                    { _, _ -> }, {}, onWrongMatch = {})
            }
        }
        fun press(key: Key) {
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        press(Key.DirectionDown)
        compose.onNodeWithText("Season 2").assertIsFocused()
        press(Key.DirectionCenter)
        for (i in 8..11) compose.onNodeWithText("$i.  ", substring = true).assertIsDisplayed()
        compose.onNodeWithText("11.  ", substring = true).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("10.  ", substring = true).assertIsFocused()
        repeat(10) { press(Key.DirectionUp) }
        compose.onNodeWithText("Season 2").assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        compose.onNodeWithText("1.  ", substring = true).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Season 1").assertIsFocused()
    }

    @Test fun folderMatchDefaultsToOneEpisode() = chooseShowScope(false)

    @Test fun folderMatchCanChangeEverySeason() = chooseShowScope(true)

    private fun chooseShowScope(entireShow: Boolean) {
        var chosen: Boolean? = null
        compose.setContent {
            MeghTheme {
                WrongMatchScreen(TitleKind.TV, "Show", null, { _, _ ->
                    listOf(SearchResult(154823, showName = "Unstoppable with NBK"))
                }, episodeCount = 36) { _, result, all ->
                    assertEquals(154823, result?.id)
                    chosen = all
                    true
                }
            }
        }
        compose.onNodeWithText("Unstoppable with NBK").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(null, chosen) }
        compose.onNodeWithText("This episode").assertIsFocused()
        if (entireShow) compose.onNodeWithText("This episode").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText(if (entireShow) "Entire show" else "This episode")
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(entireShow, chosen) }
    }

    @Test fun editWrongMatchAndSelectTheSecondFilm() {
        var selected = 0
        compose.setContent {
            MeghTheme {
                WrongMatchScreen(TitleKind.MOVIE, "Wrong", null, { _, query ->
                    if (query == "Correct") listOf(
                        SearchResult(1, movieTitle = "First film"),
                        SearchResult(2, movieTitle = "Second film"),
                    ) else emptyList()
                }) { _, choice, all -> assertEquals(false, all); selected = choice!!.id; false }
            }
        }
        compose.onNodeWithText("Edit search").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNode(hasSetTextAction()).performTextReplacement("Correct")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("First film").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("Second film").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(2, selected) }
        compose.onNodeWithText("Couldn’t save", substring = true).assertExists()
    }

    @Test fun manualMatchSurvivesReloadAndShowsSelectedFilm() {
        val file = DriveFile("video", "Wrong.mkv", "video/x-matroska")
        val store = MetadataStore(compose.activity, "rematch")
        val selected = TitleInfo(TitleKind.MOVIE, 22, "Correct movie", year = 2020)
        store.save(Metadata().withSelection(listOf(file.id), selected))
        val snapshot = LibrarySnapshot(listOf(file), emptyMap(), "root")
        val title = Catalog.build(snapshot, store.load()).titleOf(file)!!
        assertEquals(selected, title.info)
        compose.setContent {
            MeghTheme {
                TitleDetailsScreen(title, null, emptyMap(), { _, _ -> }, {}, chosenFileId = file.id, onWrongMatch = {})
            }
        }
        compose.onNodeWithText("Correct movie").assertIsDisplayed()
        compose.onNodeWithText("Play").assertIsFocused()
    }

    private fun search() {
        compose.setContent {
            MeghTheme {
                SearchScreen(catalog, files, null, null, listOf("Ocean"), {}, {}, {}, {}, {},
                    { file, _ -> opened = file.id })
            }
        }
    }

    private fun selectResult(id: String) {
        compose.waitUntil(5000) {
            compose.onAllNodes(isFocused() and hasClickAction() and !hasSetTextAction())
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(id, opened) }
    }

    @Test fun submitBeforeDebounceOpensNewResult() {
        search()
        val input = compose.onNode(hasSetTextAction())
        input.performTextReplacement("Alpine")
        compose.waitUntil(5000) { compose.onAllNodesWithText("Alpine", substring = true).fetchSemanticsNodes().size > 1 }
        input.performTextReplacement("Ocean")
        input.performImeAction()
        selectResult("b")
    }

    @Test fun recentSearchMovesToMatchingItem() {
        search()
        compose.onNodeWithText("Ocean").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        selectResult("b")
    }

    @Test fun noMatchCanBeCleared() {
        search()
        val input = compose.onNode(hasSetTextAction())
        input.performTextReplacement("Nothinghere")
        input.performImeAction()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Nothing in your library", substring = true).fetchSemanticsNodes().isNotEmpty() }
        input.assertIsFocused()
        compose.onNodeWithText("Clear search").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        input.assertIsFocused()
        compose.onNodeWithText("Recent searches").assertExists()
    }

    @Test fun photoMenuUsesTheSelectedFile() {
        var target: CardTarget? = null
        compose.setContent {
            MeghTheme {
                CompositionLocalProvider(LocalCardOpener provides { target = it }) {
                    DriveCard(photo, null, {}, 200.dp)
                }
            }
        }
        compose.onNode(hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        compose.runOnIdle { assertEquals(listOf(photo), target?.files) }
    }

    @Test fun disablingHistoryClearsAndStopsRecording() {
        val settings = AppSettings(compose.activity)
        settings.saveSearches = true
        settings.addRecentSearch("Ocean")
        assertEquals("Ocean", settings.recentSearches.first())
        settings.saveSearches = false
        settings.addRecentSearch("Alpine")
        assertTrue(settings.recentSearches.isEmpty())
    }

    @Test fun restrictedPhotosAndPdfsAreExcludedFromTheAlbum() {
        val restricted = photo.copy(id = "private", capabilities = dev.megh.core.drive.Capabilities(false))
        val document = DriveFile("p", "Notes.pdf", "application/pdf")
        val album = PhotoActivity.availablePhotos(listOf(restricted, document, photo))
        assertEquals(listOf(photo), album)
        assertEquals(-1, album.indexOfFirst { it.id == restricted.id })
        assertEquals(-1, PhotoActivity.intent(compose.activity, album, -1, "test").getIntExtra("index", 0))
    }

    @Test fun sameSizeRefreshDetectsRenamesReplacementsAndMoves() {
        val original = LibrarySnapshot(files, mapOf("a" to "A", "b" to "B"), "root", mapOf("a" to "root"))
        assertFalse(original.copy(files = files.map { it.copy(name = "New name") }).sameApartFromThumbnails(original))
        assertFalse(original.copy(files = files.map { it.copy(id = "new-" + it.id) }).sameApartFromThumbnails(original))
        assertFalse(original.copy(folderParents = mapOf("a" to "b")).sameApartFromThumbnails(original))
        assertTrue(original.copy(files = files.map { it.copy(thumbnailLink = "new") }).sameApartFromThumbnails(original))
    }

    @Test fun pdfFolderStartsOnSort() {
        val pdf = DriveFile("p", "Notes.pdf", "application/pdf", parents = listOf("docs"))
        val tree = dev.megh.core.media.FolderTree(LibrarySnapshot(listOf(pdf), mapOf("docs" to "Documents"), "root"))
        compose.setContent {
            MeghTheme {
                FolderBrowserScreen(tree, "docs", catalog, null, emptyMap(), {}, { _, _ -> }, {}, {}, true)
            }
        }
        compose.onNodeWithText("Sort:", substring = true).assertIsFocused()
    }

    @Test fun accountConfirmationDefaultsToCancel() {
        var removed = false
        compose.setContent {
            MeghTheme {
                SettingsScreen(listOf("test@example.org"), "test@example.org", {}, { removed = true }, {}, {}, true)
            }
        }
        compose.onNodeWithText("test@example.org").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNodeWithText("Remove account").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNodeWithText("Cancel").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertFalse(removed) }
    }

    @Test fun pdfOnlyLibraryIsVisible() {
        val pdf = DriveFile("p", "Notes.pdf", "application/pdf")
        val snapshot = LibrarySnapshot(listOf(pdf), emptyMap(), "root")
        assertFalse(LibraryRepository.stateFrom(snapshot, false).isEmpty)
    }

    @Test fun malformedRemoteHistoryLeavesBothCopiesAlone() {
        val account = "history-test"
        val history = WatchHistory(compose.activity, account)
        val saved = WatchEntry(40000, 1200000, System.currentTimeMillis())
        history.save("movie", saved)
        val methods = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            methods.add(request.method)
            val body = if (request.url.encodedPath.endsWith("/files")) """{"files":[{"id":"history"}]}""" else "{broken"
            okhttp3.Response.Builder().request(request).code(200).protocol(okhttp3.Protocol.HTTP_1_1)
                .message("OK").body(body.toResponseBody()).build()
        }.build()
        val drive = DriveClient(http, object : TokenProvider {
            override fun accessToken() = "test"
            override fun refresh(rejected: String) = error("Unexpected refresh")
        })
        assertEquals(WatchSyncer.Result.FAILED, WatchSyncer.sync(compose.activity, account, drive))
        assertEquals(listOf("GET", "GET"), methods)
        assertEquals(saved, history.get("movie"))
        assertEquals(WatchSyncer.Result.FAILED, WatchSyncer.lastResult(compose.activity, account))
    }

    @Test fun remoteAdjustsTimingResetsAndReachesVersions() {
        val value = androidx.compose.runtime.mutableStateOf(dev.megh.tv.playback.PlaybackTuning())
        compose.setContent {
            MeghTheme {
                PlaybackPanel(androidx.compose.ui.Modifier, value.value, true, false,
                    { value.value = it }, { opened = "versions" }, null, null, listOf("HEVC"), true, { opened = "autoplay" })
            }
        }
        fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.onNodeWithText("Audio delay").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("50 ms earlier").assertIsDisplayed()
        press(Key.DirectionCenter)
        compose.runOnIdle { assertEquals(0, value.value.audioMs) }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.onNodeWithText("50 ms later").assertIsDisplayed()
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        compose.runOnIdle { assertEquals("versions", opened) }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.runOnIdle { assertEquals("autoplay", opened) }
    }

    @Test fun playbackSettingsPersistSeparatelyPerCopy() {
        val saved = dev.megh.tv.playback.PlaybackTuning(-150, 50, 125, VideoFit.CUSTOM, 120)
        dev.megh.tv.playback.TuningStore(compose.activity, "a").save(saved)
        assertEquals(saved, dev.megh.tv.playback.TuningStore(compose.activity, "a").read())
        assertEquals(dev.megh.tv.playback.PlaybackTuning(), dev.megh.tv.playback.TuningStore(compose.activity, "b").read())
    }

    @Test fun remoteCanChooseStretchFromFit() {
        var selected = VideoFit.FIT
        compose.setContent { MeghTheme { ScreenSizeOptions(selected) { selected = it } } }
        compose.onNodeWithText("Fit").assertIsFocused()
        repeat(2) { compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) } }
        compose.onNodeWithText("Stretch").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(VideoFit.STRETCH, selected) }
    }
}
