package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.drive.VideoMediaMetadata
import dev.megh.core.tmdb.SearchResult
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbMatching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogTest {
    private fun video(id: String, height: Int = 1080, size: Long = 1, created: String = "2026-01-01", parent: String = "p") =
        DriveFile(
            id, "$id.mkv", "video/x-matroska", size = size.toString(), createdTime = created, parents = listOf(parent),
            videoMediaMetadata = VideoMediaMetadata(height * 16 / 9, height),
        )

    private val ranam = TitleInfo(TitleKind.MOVIE, 80922, "Ranam", "రణం", 2006, genres = listOf("Action", "Drama"))
    private val show = TitleInfo(TitleKind.TV, 7, "Panchayat")

    @Test
    fun `copies of a film become one film, best copy first`() {
        val snapshot = LibrarySnapshot(listOf(video("a", 720, 2), video("b", 1080, 1), video("c", 1080, 5)), mapOf("p" to "Movies"), null)
        val meta = Metadata(files = listOf("a", "b", "c").associateWith { FileMatch(TitleKind.MOVIE, 80922) }, titles = mapOf(ranam.key to ranam))
        val catalog = Catalog.build(snapshot, meta)
        assertEquals(1, catalog.movies.size)
        assertEquals(listOf("c", "b", "a"), catalog.movies.single().files.map { it.id })
        assertEquals("Ranam", catalog.movies.single().info.displayTitle)
    }

    @Test
    fun `episodes group into seasons in order, the rest are personal`() {
        val files = listOf(video("e3"), video("e1"), video("s2e1"), video("home", parent = "q"))
        val meta = Metadata(
            files = mapOf(
                "e3" to FileMatch(TitleKind.TV, 7, 1, 3),
                "e1" to FileMatch(TitleKind.TV, 7, 1, 1),
                "s2e1" to FileMatch(TitleKind.TV, 7, 2, 1),
                "home" to null,
            ),
            titles = mapOf(show.key to show),
        )
        val catalog = Catalog.build(LibrarySnapshot(files, mapOf("p" to "Panchayat", "q" to "Family"), null), meta)
        val seasons = catalog.shows.single().seasons
        assertEquals(listOf(1, 2), seasons.keys.toList())
        assertEquals(listOf(1, 3), seasons.getValue(1).map { it.episode })
        assertEquals(listOf("Family"), catalog.personalVideos.map { it.title })
    }

    @Test
    fun `unrecognised videos next to a show's episodes become its specials`() {
        val files = listOf(video("e1", parent = "s8"), video("e2", parent = "s8"), video("finale", parent = "s8"), video("home", parent = "q"))
        val meta = Metadata(
            files = mapOf("e1" to FileMatch(TitleKind.TV, 7, 8, 1), "e2" to FileMatch(TitleKind.TV, 7, 8, 2), "finale" to null, "home" to null),
            titles = mapOf(show.key to show),
        )
        val catalog = Catalog.build(LibrarySnapshot(files, mapOf("s8" to "Season 8", "q" to "Family"), null), meta)
        val seasons = catalog.shows.single().seasons
        assertEquals(listOf(8, 0), seasons.keys.toList())
        assertEquals(listOf("finale"), seasons.getValue(0).map { it.best.id })
        assertEquals(listOf("Family"), catalog.personalVideos.map { it.title })
    }

    @Test
    fun `the Telugu show wins for a Telugu file, not the Tamil one with the plainer name`() {
        val results = listOf(
            SearchResult(72908, showName = "Bigg Boss", originalShowName = "Bigg Boss Season 9", originalLanguage = "ta"),
            SearchResult(73085, showName = "Bigg Boss Telugu", originalShowName = "బిగ్ బాస్", originalLanguage = "te"),
        )
        assertEquals(73085, TmdbMatching.best("Bigg Boss", null, results, language = "te")?.id)
        val guess = TitleParser.guess(DriveFile("x", "Bigg Boss Telugu S08E01 1080p.mkv", "video/x-matroska"))
        assertEquals("te", guess?.language)
    }

    @Test
    fun `a Telugu file never wears a Chinese film's poster, but a dub of an English film is fine`() {
        val chinese = SearchResult(898801, movieTitle = "Bodyguard", releaseDate = "2012-01-01", originalLanguage = "zh")
        val telugu = SearchResult(86719, movieTitle = "Bodyguard", releaseDate = "2012-01-14", originalLanguage = "te")
        assertEquals(86719, TmdbMatching.best("Bodyguard", 2012, listOf(chinese, telugu), language = "te")?.id)
        assertNull(TmdbMatching.best("Bodyguard", 2012, listOf(chinese), language = "te"))
        val avatar = SearchResult(19995, movieTitle = "Avatar", releaseDate = "2009-12-15", originalLanguage = "en")
        assertEquals(19995, TmdbMatching.best("Avatar", 2009, listOf(avatar), language = "te")?.id)
        // No language in the name: anything that fits.
        assertEquals(898801, TmdbMatching.best("Bodyguard", 2012, listOf(chinese))?.id)
    }

    @Test
    fun `matching wants the same title and a close year`() {
        val results = listOf(
            SearchResult(1, movieTitle = "Ranam 2", releaseDate = "2014-01-01"),
            SearchResult(2, movieTitle = "Ranam", releaseDate = "2006-02-10", originalMovieTitle = "రణం"),
        )
        assertEquals(2, TmdbMatching.best("Ranam", 2006, results)?.id)
        assertNull(TmdbMatching.best("Ranam", 1990, results))
        assertNull(TmdbMatching.best("Completely Different", 2006, results))
    }
}
