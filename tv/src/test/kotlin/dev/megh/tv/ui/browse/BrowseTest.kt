package dev.megh.tv.ui.browse

import dev.megh.core.drive.DriveFile
import dev.megh.core.media.*
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import org.junit.Assert.*
import org.junit.Test

internal fun sampleFilm(id: Int, art: Boolean = true) = Title.Film(Movie(
    TitleInfo(TitleKind.MOVIE, id, "Film $id", year = 2024, genres = listOf("Drama"),
        backdropPath = if (art) "/$id.jpg" else null),
    listOf(DriveFile("f$id", "Film $id.mkv", "video/x-matroska", createdTime = "2026-01-%02d".format(id))),
))

class BrowseTest {
    @Test fun heroSurvivesReorderingAndFallsBackAfterRemoval() {
        val films = listOf(sampleFilm(1), sampleFilm(2), sampleFilm(3, false))
        val rows = LibraryRows.build(films, emptyMap())
        assertSame(films[1], chooseHero(null, films, rows))
        assertSame(films[0], chooseHero(films[0].info.key, films, rows))
        assertSame(films[1], chooseHero(films[0].info.key, films.drop(1), LibraryRows.build(films.drop(1), emptyMap())))
        assertSame(films[0], chooseHero(null, films, emptyList()))
        assertNull(chooseHero(null, films.takeLast(1), emptyList()))
    }

    @Test fun progressUsesTheLatestResumableCopyAndSkipsUnknownDurations() {
        val film = sampleFilm(1).movie
        val title = Title.Film(film.copy(files = film.files + sampleFilm(2).files))
        val watch = mapOf("f1" to WatchEntry(60000, 600000, 1), "f2" to WatchEntry(300000, 600000, 2))
        assertEquals(.5f, continueProgress(title, watch))
        assertNull(continueProgress(title, mapOf("f2" to WatchEntry(60000, 0, 2))))
    }

    @Test fun seriesProgressFollowsUpNextAcrossFiles() {
        val episodes = (1..2).map { Episode(1, it, null, sampleFilm(it).files) }
        val title = Title.Series(Show(TitleInfo(TitleKind.TV, 3, "Example"), mapOf(1 to episodes)))
        val watch = mapOf("f1" to WatchEntry(600000, 600000, 2), "f2" to WatchEntry(300000, 600000, 1))
        assertEquals(.5f, continueProgress(title, watch))
        assertNull(continueProgress(title, watch - "f2"))
        assertEquals("1 season", title.browseMeta())
    }

    @Test fun featuredPrefersTitleArtAndKeepsTheLastShownFirst() {
        fun withLogo(t: Title.Film) = Title.Film(t.movie.copy(info = t.info.copy(logoPath = "/logo${t.info.key}.png")))
        val films = (1..8).map { if (it % 3 == 0) withLogo(sampleFilm(it)) else sampleFilm(it) } + sampleFilm(9, art = false)
        val rows = LibraryRows.build(films, emptyMap())
        val featured = featuredTitles(null, films, rows)
        assertEquals(FEATURED_COUNT, featured.size)
        // Titles with art first (newest first: 6, then 3), then the rest.
        assertEquals(listOf(films[5], films[2]), featured.take(2))
        assertTrue(featured.none { it.info.backdropPath == null })
        assertEquals(featured.size, featured.distinctBy { it.info.key }.size)
        // Coming back: the one shown last stays first.
        assertSame(films[0], featuredTitles(films[0].info.key, films, rows).first())
    }

    @Test fun fullWidthArtUsesTheLargeBackdrop() {
        assertEquals("https://image.tmdb.org/t/p/w1280/a.jpg", dev.megh.core.tmdb.TmdbImages.backdropLarge("/a.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w780/a.jpg", dev.megh.core.tmdb.TmdbImages.backdrop("/a.jpg"))
        assertNull(dev.megh.core.tmdb.TmdbImages.backdropLarge(null))
    }

    @Test fun metaUsesMiddleDots() {
        assertEquals("Drama  ·  2024", sampleFilm(1).browseMeta())
    }
}
