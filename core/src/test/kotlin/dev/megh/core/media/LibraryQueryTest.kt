package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryQueryTest {
    private fun film(id: Int, title: String, year: Int, lang: String, rating: Double, added: String, vararg genres: String, cast: List<String> = emptyList()) =
        Title.Film(
            Movie(
                TitleInfo(TitleKind.MOVIE, id, title, year = year, originalLanguage = lang, rating = rating, genres = genres.toList(), cast = cast),
                listOf(DriveFile("f$id", "$title.mkv", "video/x-matroska", createdTime = added)),
            ),
        )

    private val bommarillu = film(1, "Bommarillu", 2006, "te", 6.8, "2026-03", "Drama", "Romance", cast = listOf("Siddharth", "Genelia D'Souza"))
    private val mahanadhi = film(2, "Mahanadhi", 1994, "ta", 7.5, "2026-01", "Drama")
    private val galipatam = film(3, "Galipatam", 2014, "te", 5.9, "2026-02", "Comedy", cast = listOf("Aadi"))
    private val all = listOf(bommarillu, mahanadhi, galipatam)

    private fun ids(list: List<Title>) = list.map { it.info.title }

    @Test
    fun `each sort order`() {
        assertEquals(listOf("Bommarillu", "Galipatam", "Mahanadhi"), ids(LibraryQuery.apply(all, LibraryFilter(SortOrder.TITLE), emptyMap())))
        assertEquals(listOf("Galipatam", "Bommarillu", "Mahanadhi"), ids(LibraryQuery.apply(all, LibraryFilter(SortOrder.NEWEST), emptyMap())))
        assertEquals(listOf("Mahanadhi", "Bommarillu", "Galipatam"), ids(LibraryQuery.apply(all, LibraryFilter(SortOrder.OLDEST), emptyMap())))
        assertEquals(listOf("Bommarillu", "Galipatam", "Mahanadhi"), ids(LibraryQuery.apply(all, LibraryFilter(SortOrder.ADDED), emptyMap())))
        assertEquals(listOf("Mahanadhi", "Bommarillu", "Galipatam"), ids(LibraryQuery.apply(all, LibraryFilter(SortOrder.RATING), emptyMap())))
    }

    @Test
    fun `filters combine`() {
        val teluguDrama = LibraryFilter(genre = "Drama", language = "te")
        assertEquals(listOf("Bommarillu"), ids(LibraryQuery.apply(all, teluguDrama, emptyMap())))
        assertEquals(listOf("Galipatam"), ids(LibraryQuery.apply(all, LibraryFilter(decade = Decade.D2010), emptyMap())))
        assertEquals(listOf("te", "ta"), LibraryQuery.languages(all))
        assertEquals("Telugu", LibraryQuery.languageName("te"))
    }

    @Test
    fun `watched, in progress and unwatched`() {
        val hour = 60 * 60_000L
        val watch = mapOf("f1" to WatchEntry(2 * hour, 2 * hour, 1), "f2" to WatchEntry(hour / 2, 2 * hour, 1))
        assertEquals(listOf("Bommarillu"), ids(LibraryQuery.apply(all, LibraryFilter(watch = WatchFilter.WATCHED), watch)))
        assertEquals(listOf("Mahanadhi"), ids(LibraryQuery.apply(all, LibraryFilter(watch = WatchFilter.IN_PROGRESS), watch)))
        assertEquals(listOf("Galipatam"), ids(LibraryQuery.apply(all, LibraryFilter(watch = WatchFilter.UNWATCHED), watch)))
    }

    private val catalog = Catalog(movies = all.map { it.movie })

    @Test
    fun `more like this prefers shared cast, then shared genres`() {
        val sameStar = film(4, "Oy", 2009, "te", 6.0, "2026-04", "Romance", cast = listOf("Siddharth"))
        val c = Catalog(movies = (all + sameStar).map { it.movie })
        assertEquals(listOf("Oy", "Mahanadhi"), ids(c.similarTo(bommarillu)))
    }

    @Test
    fun `search finds titles by start, word, and sound`() {
        assertEquals(listOf("Bommarillu"), ids(LibrarySearch.search("bomma", catalog, emptyList(), null).titles))
        assertEquals(listOf("Galipatam"), ids(LibrarySearch.search("gaalipatam", catalog, emptyList(), null).titles))
    }

    @Test
    fun `search finds people and their films`() {
        val people = LibrarySearch.search("genelia", catalog, emptyList(), null).people
        assertEquals("Genelia D'Souza", people.single().name)
        assertEquals(listOf("Bommarillu"), ids(people.single().titles))
    }

    @Test
    fun `files already shown as titles aren't repeated`() {
        val files = all.flatMap { it.files } + DriveFile("home", "Bommarillu making of.mp4", "video/mp4")
        assertEquals(listOf("home"), LibrarySearch.search("bommarillu", catalog, files, null).files.map { it.id })
    }
}
