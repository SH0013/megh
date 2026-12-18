package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    private val film = 2 * 60 * 60_000L // 2 h
    private val episode = 22 * 60_000L

    @Test
    fun `a film is finished once the credits start`() {
        assertFalse(Watch.isFinished(film - 6 * 60_000, film))
        assertTrue(Watch.isFinished(film - 4 * 60_000, film))
    }

    @Test
    fun `a short episode is finished in its last 8 percent`() {
        assertFalse(Watch.isFinished(episode - 2 * 60_000, episode))
        assertTrue(Watch.isFinished(episode - 60_000, episode))
    }

    @Test
    fun `unknown length is never finished`() {
        assertFalse(Watch.isFinished(10_000, 0))
    }

    @Test
    fun `the first seconds aren't worth resuming`() {
        assertFalse(WatchEntry(10_000, film, 1).resumable)
        assertTrue(WatchEntry(20 * 60_000, film, 1).resumable)
        assertFalse(WatchEntry(film - 60_000, film, 1).resumable)
    }

    @Test
    fun `continue watching is newest first, unfinished, and still in Drive`() {
        val files = listOf("a", "b", "c", "d").map { DriveFile(it, "$it.mkv", "video/x-matroska") }
        val entries = mapOf(
            "a" to WatchEntry(20 * 60_000, film, updatedAt = 1),
            "b" to WatchEntry(30 * 60_000, film, updatedAt = 3),
            "c" to WatchEntry(film, film, updatedAt = 4), // finished
            "gone" to WatchEntry(20 * 60_000, film, updatedAt = 5), // deleted from Drive
            "d" to WatchEntry(5_000, film, updatedAt = 2), // barely started
        )
        assertEquals(listOf("b", "a"), Watch.continueWatching(entries, files).map { it.id })
    }

    private val show = run {
        fun ep(s: Int, e: Int) = Episode(s, e, null, listOf(DriveFile("s${s}e$e", "Show.S0${s}E$e.mkv", "video/x-matroska")))
        Show(dev.megh.core.tmdb.TitleInfo(dev.megh.core.tmdb.TitleKind.TV, 7, "Show"),mapOf(1 to (1..3).map { ep(1, it) }, 2 to (1..2).map { ep(2, it) }))
    }

    @Test
    fun `a show picks up where it was last watched, not at the first unwatched episode`() {
        // E17 of season 1 in Continue watching, the episodes before it never played.
        val up = Watch.upNext(show, mapOf("s1e3" to WatchEntry(10 * 60_000, episode, updatedAt = 5)))
        assertEquals("s1e3", up.file.id)
        assertEquals(10 * 60_000L, up.positionMs)
    }

    @Test
    fun `after a finished episode comes the next, across seasons`() {
        val entries = mapOf(
            "s1e1" to WatchEntry(5 * 60_000, episode, updatedAt = 1), // part-watched long ago
            "s1e3" to WatchEntry(episode, episode, updatedAt = 9), // just finished
        )
        assertEquals("s2e1", Watch.upNext(show, entries).file.id)
        assertEquals(0L, Watch.upNext(show, entries).positionMs)
    }

    @Test
    fun `a new show, or one watched to the end, starts at the first episode`() {
        assertEquals("s1e1", Watch.upNext(show, emptyMap()).file.id)
        assertEquals("s1e1", Watch.upNext(show, mapOf("s2e2" to WatchEntry(episode, episode, updatedAt = 1))).file.id)
    }

    @Test fun homePrefersNextSeasonThenSimilarUnwatchedFilmAfterFinale() {
        val series = show.copy(info = show.info.copy(genres = listOf("Talk")),
            seasons = show.seasons + (0 to listOf(Episode(0, 1, null, listOf(DriveFile("extra", "Extra.mkv", "video/x-matroska"))))))
        fun film(id: Int, genre: String) = Title.Film(Movie(
            dev.megh.core.tmdb.TitleInfo(dev.megh.core.tmdb.TitleKind.MOVIE, id, "Film $id", genres = listOf(genre)),
            listOf(DriveFile("f$id", "Film.mkv", "video/x-matroska"))))
        val recent = film(1, "Drama")
        val similar = film(2, "Talk")
        val catalog = Catalog(listOf(recent.movie, similar.movie), listOf(series), recentlyAdded = listOf(recent, similar))
        val completed = WatchEntry(episode, episode, 10)
        val endSeason = mapOf("s1e3" to completed)
        assertEquals(Title.Series(series), catalog.homePick(endSeason))
        assertEquals("s2e1", Watch.upNext(series, endSeason).file.id)
        assertEquals(similar, catalog.homePick(mapOf("s2e2" to completed)))
        assertEquals(recent, catalog.homePick(emptyMap()))
        assertEquals(recent, catalog.homePick(mapOf("s2e2" to completed, "f2" to completed.copy(updatedAt = 1))))
        assertEquals(Title.Series(series), catalog.homePick(mapOf("f2" to completed)))
    }
}
