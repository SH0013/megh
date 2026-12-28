package dev.megh.tv.ui.browse

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import dev.megh.core.drive.DriveFile
import dev.megh.core.media.Title
import dev.megh.core.media.WatchEntry
import dev.megh.tv.ui.TitleDetailsScreen
import dev.megh.tv.ui.theme.MeghTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The film page's row of buttons: Left and Right walk it, Down goes to the cast, and each button does its one thing. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [25], qualifiers = "w960dp-h540dp-land-xhdpi")
class MoviePageTest {
    @get:Rule val compose = tvComposeRule()
    private val film: Title.Film = sampleFilm(1).let { f ->
        f.copy(movie = f.movie.copy(info = f.info.copy(cast = listOf("Ada Lovelace", "Alan Turing"))))
    }
    private var played: Pair<DriveFile, Long>? = null
    private var person: String? = null
    private var wrong = 0

    private fun page(watch: Map<String, WatchEntry>) {
        compose.setContent {
            MeghTheme {
                TitleDetailsScreen(
                    film, null, watch,
                    onPlay = { file, at -> played = file to at },
                    onOpenPerson = { person = it },
                    onWrongMatch = { wrong++ },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun backFromDirectorRestoresThePortraitInsteadOfTheUnderlyingMovieCard() {
        val origin = dev.megh.tv.ui.ReturnFocus()
        val info = film.info.copy(crew = listOf(dev.megh.core.tmdb.Credit("A Director", "Director", 77)))
        compose.setContent {
            MeghTheme {
                androidx.compose.runtime.CompositionLocalProvider(dev.megh.tv.ui.LocalReturnFocus provides origin) {
                    TitleDetailsScreen(Title.Film(film.movie.copy(info = info)), null, emptyMap(),
                        { _, _ -> }, { person = it }, onWrongMatch = {})
                }
            }
        }
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("A Director", person)
        val portrait = requireNotNull(origin.lastClicked)
        press(Key.DirectionDown)
        compose.runOnIdle { portrait.requestFocus() }
        person = null
        press(Key.DirectionCenter)
        assertEquals("A Director", person)
    }

    @Test fun remoteDownReachesSaveAfterNamingCollection() {
        var saved = ""
        // The focused editor continuously schedules cursor animation frames.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MeghTheme { dev.megh.tv.ui.CollectionEditor({}) { saved = it } }
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNode(hasSetTextAction()).performTextReplacement("Weekend")
        compose.mainClock.advanceTimeBy(100)
        press(Key.DirectionDown)
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Save collection").assertIsFocused()
        press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(100)
        assertEquals("Weekend", saved)
    }

    @Test fun creditsAndCodesAreReachableWithTheRemote() {
        val details = film.info.copy(
            title = "Example", crew = listOf(dev.megh.core.tmdb.Credit("Test Director", "Director", 77)),
            characters = listOf("Pilot", "Professor"), budget = 1000000L, rating = 8.4
        )
        compose.setContent {
            MeghTheme {
                TitleDetailsScreen(Title.Film(film.movie.copy(info = details)), null, emptyMap(),
                    { _, _ -> }, { person = it }, onWrongMatch = {})
            }
        }
        compose.onNodeWithText("Directed by Test Director").assertIsDisplayed()
        compose.onNodeWithText("TMDB ★ 8.4").assertIsDisplayed()
        compose.onNodeWithText("Play").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Pilot").assertIsDisplayed()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("Test Director", person)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithText("TMDB").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Letterboxd").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("letterboxd.com").assertIsDisplayed()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun resumeIsFocusedAndTheRowWalksRightThenDownToTheCast() {
        page(mapOf("f1" to WatchEntry(positionMs = 600_000, durationMs = 6_000_000, updatedAt = 1)))
        compose.onNodeWithText("Resume").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(600_000L, played?.second)
        press(Key.DirectionRight)
        compose.onNodeWithText("From beginning").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(0L, played?.second)
        press(Key.DirectionRight)
        compose.onNodeWithText("More").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, wrong)
        // Down from any button: the first face. Up from the cast: back to Resume.
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("Ada Lovelace", person)
        press(Key.DirectionUp)
        compose.onNodeWithText("Resume").assertIsFocused()
    }

    @Test fun theFilmsButtonsAreOneHeight() {
        page(mapOf("f1" to WatchEntry(positionMs = 600_000, durationMs = 6_000_000, updatedAt = 1)))
        // How far through is its own line, not inside Resume.
        compose.onNodeWithText("left", substring = true).assertExists()
        val heights = listOf("Resume", "From beginning", "More").map { label ->
            compose.onNode(hasText(label) and isFocusable()).getBoundsInRoot().let { it.bottom - it.top }
        }
        // Laid out the same (focus only lifts the drawing, never the layout).
        for (h in heights) assertEquals(heights[0].value, h.value, 0.5f)
    }
    @Test fun aFullCastStillStartsAtTheFirstFace() {
        val names = (1..8).map { "Actor Number $it" }
        val big = film.copy(movie = film.movie.copy(info = film.info.copy(cast = names, castPhotos = names.map { "/$it.jpg" })))
        compose.setContent {
            MeghTheme { TitleDetailsScreen(big, null, emptyMap(), { _, _ -> }, { person = it }, onWrongMatch = {}) }
        }
        compose.waitForIdle()
        press(Key.DirectionDown) // the cast, straight from the row of buttons
        press(Key.DirectionCenter)
        assertEquals("Actor Number 1", person)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals("Actor Number 2", person)
    }

    @Test fun scrolledDownTheFilmStillSaysWhichFilm() {
        val names = (1..8).map { "Actor Number $it" }
        val big = film.copy(movie = film.movie.copy(info = film.info.copy(cast = names)))
        compose.setContent {
            MeghTheme {
                TitleDetailsScreen(big, null, emptyMap(), { _, _ -> }, { person = it }, onWrongMatch = {},
                    similar = (2..9).map { sampleFilm(it) })
            }
        }
        compose.waitForIdle()
        val name = big.info.displayTitle
        // At the top, the page's heading names it; the pinned header isn't there.
        compose.onAllNodesWithText(name, useUnmergedTree = true).assertCountEquals(1)
        press(Key.DirectionDown) // the cast: the heading is still in view, so no header yet
        compose.onAllNodesWithText(name, useUnmergedTree = true).assertCountEquals(1)
        press(Key.DirectionDown) // Explore further
        compose.onNodeWithText("TMDB").assertIsFocused()
        press(Key.DirectionDown) // More like this: the heading has scrolled away
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onAllNodesWithText(name, useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun unwatchedFilmOffersPlayOnly() {
        page(emptyMap())
        compose.onNodeWithText("Play").assertIsFocused()
        compose.onNodeWithText("From beginning").assertDoesNotExist()
        press(Key.DirectionCenter)
        assertEquals(0L, played?.second)
    }
}
