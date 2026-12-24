package dev.megh.tv.ui.browse

import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import dev.megh.core.media.*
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
class BrowseRemoteTest {
    @get:Rule val compose = tvComposeRule()
    private val titles = (1..24).map { sampleFilm(it) }
    private var opened: Title? = null
    private var played: Title? = null
    private var filters: Boolean? = null
    private var gridFilter: LibraryFilter? = null
    private var accounts = 0

    private fun landing(items: List<Title> = titles) {
        val rows = LibraryRows.build(items, emptyMap())
        compose.setContent {
            MeghTheme {
                val current = remember { FocusRequester() }
                BrowseLandingScreen(items, rows, null, emptyMap(), null, {},
                    { opened = it }, { played = it }, { f, first -> gridFilter = f; filters = first }, true, current, navigation = { onFocus ->
                    TopNavBar(listOf("Search", "Home", "Movies", "TV Shows", "Folders"),
                        "Movies", "All accounts", current, onFocus, onAccount = { accounts++ }) {}
                }, tools = PageTools("Movies", "All films"))
            }
        }
    }

    /** The bar's Movies tab (the tools line's "Movies" heading is plain text, not a control). */
    private fun moviesTab() = compose.onNode(hasText("Movies") and isFocusable())

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun homeResumesThenFollowsFocusWithoutPlayingCards() {
        val history = mapOf("f3" to WatchEntry(120000, 3600000, 10))
        val rows = LibraryRows.build(titles, history)
        val catalog = Catalog(movies = titles.map { it.movie }, recentlyAdded = titles.reversed())
        compose.setContent {
            MeghTheme {
                val current = remember { FocusRequester() }
                BrowseLandingScreen(titles, rows, null, history, null, {},
                    { opened = it }, { played = it }, { _, _ -> }, true, current, navigation = { onFocus ->
                        TopNavBar(listOf("Search", "Home", "Movies"), "Home", "All accounts", current, onFocus, onAccount = {}) {}
                    }, homeCatalog = catalog)
            }
        }
        compose.onNodeWithText("Resume").assertIsFocused()
        compose.onNodeWithText("Continue watching").assertIsDisplayed()
        compose.onNodeWithText("Recently added").assertIsNotDisplayed()
        compose.onNodeWithText("Home").assertIsSelected().assertIsNotFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Home").assertIsSelected().assertIsFocused()
        compose.onNodeWithText("Resume").assertIsNotFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Movies").assertIsFocused()
        compose.onNodeWithText("Home").assertIsSelected().assertIsNotFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        compose.onNodeWithText("Resume").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(titles[2], played)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(titles[2], opened)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.mainClock.advanceTimeBy(650)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Recently added").assertIsDisplayed()
        assertEquals(titles[22], opened)
        assertEquals(titles[2], played)
        press(Key.DirectionUp)
        compose.mainClock.advanceTimeBy(650)
        compose.onNodeWithText("Recently added").assertIsNotDisplayed()
        press(Key.DirectionUp)
        compose.onNodeWithText("Resume").assertIsFocused()
    }

    @Test fun lateAccountShowsNewestUntilViewerNavigates() {
        val visible = androidx.compose.runtime.mutableStateOf(titles.drop(10))
        compose.setContent {
            MeghTheme {
                val current = remember { FocusRequester() }
                val row = BrowseRow("continue", "Continue watching", visible.value, LibraryFilter())
                BrowseLandingScreen(titles, listOf(row), null, emptyMap(), null, {},
                    { opened = it }, {}, { _, _ -> }, true, current, navigation = { onFocus ->
                        TopNavBar(listOf("Search", "Home", "Movies", "TV Shows", "Folders"),
                            "Home", "All accounts", current, onFocus, onAccount = {}) {}
                    })
            }
        }
        compose.onNodeWithText("Play").assertIsFocused()
        compose.runOnIdle { visible.value = titles.drop(2) }
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertSame(titles[2], opened)
        press(Key.DirectionRight)
        compose.runOnIdle { visible.value = titles }
        compose.waitForIdle()
        press(Key.DirectionCenter)
        assertSame(titles[3], opened)
    }

    @Test fun heroPlaysAndOpensTheOriginalTitle() {
        landing()
        compose.onNodeWithText("Play").assertIsFocused()
        press(Key.DirectionCenter)
        assertSame(titles.last(), played)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertSame(titles.last(), opened)
    }

    @Test fun rowAndTopBarAreReachable() {
        landing()
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertSame(titles[17], opened)
        // Up from the first row: the hero's buttons, the page's tools, then the bar.
        press(Key.DirectionUp)
        compose.onNodeWithText("Play").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Genres", substring = true).assertIsFocused()
        press(Key.DirectionUp)
        moviesTab().assertIsFocused()
    }

    @Test fun theAvatarOpensAccounts() {
        landing()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        moviesTab().assertIsFocused()
        // Movies, Home, Search, then the avatar at the far left.
        repeat(3) { press(Key.DirectionLeft) }
        compose.onNodeWithContentDescription("Accounts and settings").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, accounts)
    }

    @Test fun downFromTheHeroReturnsToTheCardLeftInAScrolledRow() {
        landing()
        press(Key.DirectionDown)
        repeat(5) { press(Key.DirectionRight) }
        press(Key.DirectionUp)
        compose.onNodeWithText("Play").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertSame(titles[18], opened)
    }

    @Test fun theHeroHasOnlyPlayAndMoreInfo() {
        landing()
        press(Key.DirectionRight)
        compose.onNodeWithText("More info").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("More info").assertIsFocused()
    }

    @Test fun theToolsLineOpensAGenreTheGridAndFilters() {
        landing()
        press(Key.DirectionUp)
        compose.onNodeWithText("Genres", substring = true).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(false, filters)
        assertNull(gridFilter?.genre)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(true, filters)
        // Genres: a list of the library's genres; one picked opens the grid narrowed to it.
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        // The panel is its own window: press on its choice.
        val drama = compose.onNode(hasText("Drama", substring = true) and isFocusable())
        drama.assertIsFocused()
        drama.performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals("Drama", gridFilter?.genre)
        assertEquals(false, filters)
    }

    @Test fun anActorsPageStartsOnTheirFirstTitle() {
        val cast = titles.mapIndexed { i, t ->
            Title.Film(dev.megh.core.media.Movie(t.info.copy(cast = if (i % 3 == 0) listOf("Somebody") else emptyList(), year = 2000 + i), t.files))
        }
        val filter = LibraryFilter(sort = SortOrder.NEWEST, actor = "Somebody")
        compose.setContent {
            MeghTheme { LibraryGridScreen("Somebody", cast, null, emptyMap(), filter, {}, { opened = it }, false) }
        }
        press(Key.DirectionCenter)
        assertSame(LibraryQuery.apply(cast, filter, emptyMap()).first(), opened)
    }

    @Test fun backFromLowerRowsScrollsToTheActiveTab() {
        landing()
        repeat(3) { press(Key.DirectionDown) }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        moviesTab().assertIsFocused()
    }

    @Test fun noArtworkStartsOnFirstPoster() {
        val film = sampleFilm(1, false)
        landing(listOf(film))
        press(Key.DirectionCenter)
        assertSame(film, opened)
    }

    @Test fun gridCanStartOnGenres() {
        compose.setContent {
            MeghTheme {
                LibraryGridScreen("All films", titles, null, emptyMap(), LibraryFilter(), {}, {}, true)
            }
        }
        compose.onNodeWithText("Genres", substring = true).assertIsFocused()
    }

    @Test fun seriesRowsOpenTheOriginalShowAndRestoreHorizontalFocus() {
        val shows = titles.map { film ->
            val ep = Episode(1, 1, null, film.files)
            Title.Series(Show(film.info.copy(kind = dev.megh.core.tmdb.TitleKind.TV), mapOf(1 to listOf(ep))))
        }
        landing(shows)
        press(Key.DirectionDown)
        repeat(5) { press(Key.DirectionRight) }
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertSame(shows[18], opened)
    }

    @Test fun gridHasFourColumnsAndOpensTheSelectedFilm() {
        val filter = LibraryFilter(sort = SortOrder.TITLE)
        compose.setContent {
            MeghTheme {
                LibraryGridScreen("All films", titles, null, emptyMap(), filter, {}, { opened = it }, false)
            }
        }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertSame(LibraryQuery.apply(titles, filter, emptyMap())[4], opened)
    }
    @Test fun lastTileOpensTheRowsFilter() {
        landing()
        press(Key.DirectionDown)
        repeat(20) { press(Key.DirectionRight) }
        compose.onNodeWithText("See all", substring = true).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(false, filters)
    }

    @Test fun everyCardIsLandscapeFocusedOrNot() {
        landing()
        press(Key.DirectionDown)
        // The focused card and the one after it: both 16:9, the same size. No poster that widens.
        val focused = compose.onNode(isFocused()).getBoundsInRoot()
        press(Key.DirectionRight)
        val next = compose.onNode(isFocused()).getBoundsInRoot()
        for (b in listOf(focused, next)) {
            assertEquals(16f / 9f, (b.right - b.left).value / (b.bottom - b.top).value, 0.03f)
        }
        assertEquals((focused.right - focused.left).value, (next.right - next.left).value, 0.5f)
    }
    @Test fun shortRowsEndWithoutSeeAll() {
        // Fewer titles than fill the screen: they're all there, so no tile after them.
        landing(titles.take(SEE_ALL_MIN - 1))
        compose.onAllNodesWithText("See all", substring = true).assertCountEquals(0)
    }

    @Test fun gridFilterPillsShowTheirWords() {
        // In a scrolling row the labels once measured at zero width: only the arrows showed.
        compose.setContent {
            MeghTheme {
                LibraryGridScreen("All films", titles, null, emptyMap(), LibraryFilter(actor = "Somebody"), {}, {}, false)
            }
        }
        for (label in listOf("Genres", "Year", "Watch status", "Somebody")) {
            val size = compose.onNodeWithText(label, substring = true).fetchSemanticsNode().size
            assert(size.width > 20 && size.height > 0) { "$label is $size" }
        }
    }
}
