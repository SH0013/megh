package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRowsTest {
    @Test fun homeRecommendsUnwatchedMatchesWithoutRepeatingCards() {
        val catalog = Catalog(movies = films.map { it.movie })
        val rows = LibraryRows.home(catalog, films, watched(9, finished = false))
        assertEquals(listOf("continue", "recent", "picks"), rows.take(3).map { it.key })
        val keys = rows.flatMap { it.titles }.map { it.info.key }
        assertEquals(keys.distinct(), keys)
        assertFalse(rows[2].canExpand)
        assertTrue(rows[2].titles.all { "Chiranjeevi" in it.info.cast || "Drama" in it.info.genres })
        assertFalse(LibraryRows.home(catalog, films, emptyMap()).any { it.key == "picks" })
    }

    @Test fun homeOffersDecadesInsteadOfRatings() {
        val library = (1..30).map { film(it, 2000 + it % 20, 7.0, "Drama") }
        val rows = LibraryRows.home(Catalog(movies = library.map { it.movie }), library, emptyMap())
        assertEquals(listOf("recent", "decade:D2000", "decade:D2010"), rows.take(3).map { it.key })
        assertFalse(rows.any { it.key == "top" })
    }

    private fun film(id: Int, year: Int, rating: Double, genre: String, vararg cast: String) =
        Title.Film(
            Movie(
                TitleInfo(TitleKind.MOVIE, id, "Film $id", year = year, rating = rating, genres = listOf(genre), cast = cast.toList()),
                listOf(DriveFile("f$id", "Film $id.mkv", "video/x-matroska", createdTime = "2026-01-%02d".format(id))),
            ),
        )

    // Chiranjeevi leads 5 films, Venkatesh 3 (too few for a row of his own).
    private val films = (1..5).map { film(it, 2000 + it, 6.0 + it / 10.0, "Action", "Chiranjeevi") } +
        (6..8).map { film(it, 1990 + it, 7.0, "Drama", "Venkatesh") } +
        film(9, 2015, 8.1, "Drama", "Nani", "Chiranjeevi")

    private fun watched(vararg ids: Int, finished: Boolean) = ids.associate { id ->
        "f$id" to WatchEntry(if (finished) 9_900_000 else 600_000, 10_000_000, updatedAt = id.toLong())
    }

    @Test
    fun `stars with enough films get a row, the rest don't`() {
        val rows = LibraryRows.build(films, emptyMap())
        val stars = rows.filter { it.key.startsWith("actor:") }.map { it.title }
        assertEquals(listOf("Chiranjeevi"), stars)
        // Their row: every film they lead, newest first; See all filters on them.
        val chiru = rows.single { it.key == "actor:Chiranjeevi" }
        assertEquals(listOf("Film 9", "Film 5", "Film 4", "Film 3", "Film 2", "Film 1"), chiru.titles.map { it.info.title })
        assertEquals("Chiranjeevi", chiru.seeAll.actor)
    }

    @Test
    fun `continue watching is what's in progress, latest first, and not-watched leaves out the finished`() {
        val watch = watched(2, 4, finished = false) + watched(1, finished = true)
        val rows = LibraryRows.build(films, watch)
        assertEquals(listOf("Film 4", "Film 2"), rows.single { it.key == "continue" }.titles.map { it.info.title })
        val unwatched = rows.single { it.key == "unwatched" }.titles.map { it.info.title }
        assertFalse("Film 1" in unwatched)
        assertFalse("Film 2" in unwatched)
        assertTrue("Film 3" in unwatched)
    }

    @Test
    fun `rows are never empty, never longer than asked, and in Netflix order`() {
        val rows = LibraryRows.build(films, emptyMap(), perRow = 3)
        assertTrue(rows.all { it.titles.isNotEmpty() && it.titles.size <= 3 })
        assertFalse(rows.any { it.key == "continue" }) // nothing started yet
        assertEquals(listOf("recent", "top"), rows.take(2).map { it.key })
        assertEquals("Film 9", rows.single { it.key == "top" }.titles.first().info.title)
        // Genres need 4 titles: Action (5) and Drama (4) both qualify.
        assertEquals(listOf("genre:Action", "genre:Drama"), rows.filter { it.key.startsWith("genre:") }.map { it.key })
        assertTrue(LibraryRows.build(emptyList(), emptyMap()).isEmpty())
    }
}
