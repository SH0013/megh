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
    fun `manual film beats late automatic reports and shared account guesses`() {
        val file = video("movie")
        val snapshot = LibrarySnapshot(listOf(file), emptyMap(), "root")
        val before = Metadata(files = mapOf(file.id to FileMatch(TitleKind.TV, show.id, 2, 4)),
            titles = mapOf(show.key to show))
        val chosen = before.withSelection(listOf(file.id), ranam)
        val late = before.copy(files = before.files + ("other" to null))
        val merged = late.preservingSelections(before, chosen)
        assertEquals(FileMatch(TitleKind.MOVIE, ranam.id, manual = true), merged.files[file.id])
        for (meta in listOf(merged, merged + before, before + merged)) {
            val catalog = Catalog.build(snapshot, meta)
            assertEquals(ranam, catalog.titleOf(file)?.info)
            assertNull(catalog.title(show.key))
        }
    }

    @Test
    fun `clearing a match survives a late automatic report`() {
        val start = Metadata()
        val automatic = Metadata(files = mapOf("video" to FileMatch(TitleKind.MOVIE, 1)))
        val cleared = automatic.withSelection(listOf("video"), null)
        assertNull(automatic.preservingSelections(start, cleared).files["video"])
    }

    @Test
    fun `title badges omit audio while versions retain it`() {
        val file = video("Example.Telugu.AAC.5.1")
        val versions = dev.megh.core.drive.VideoBadges.of(file)
        val heading = dev.megh.core.drive.VideoBadges.of(file, includeAudio = false)
        assertEquals(true, versions.any { it.contains("AAC") })
        assertEquals(true, versions.any { it.contains("Telugu") })
        assertEquals(listOf("1080p"), heading)
    }

    private fun film(id: Int, date: String?, year: Int? = date?.take(4)?.toInt()) =
        Title.Film(Movie(TitleInfo(TitleKind.MOVIE, id, "Film $id", year = year, releaseDate = date), listOf(video("f$id"))))

    @Test
    fun `new releases are the last three years, newest first, never future or old`() {
        val titles = listOf(
            film(1, "2025-09-25"), // They Call Him OG
            film(2, "2026-03-01"),
            film(3, "2024-01-14"),
            film(4, null, year = 2026), // details not refreshed yet: the year still counts
            film(5, "2013-09-27"), // too old
            film(6, "2027-01-01"), // not out yet
        )
        val rows = Catalog.newReleases(titles, today = "2026-12-04").map { it.info.id }
        assertEquals(listOf(2, 4, 1, 3), rows)
    }

    @Test
    fun `too few new releases and the row is left out`() {
        val titles = listOf(film(1, "2026-03-01"), film(2, "2025-01-01"), film(3, "2001-01-01"))
        assertEquals(emptyList<Title>(), Catalog.newReleases(titles, today = "2026-12-04"))
    }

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
    fun `the highest-bitrate copy comes first, whatever its resolution`() {
        fun timed(id: String, height: Int, gb: Double) = video(id, height, (gb * 1e9).toLong())
            .let { it.copy(videoMediaMetadata = it.videoMediaMetadata!!.copy(durationMillis = "9000000")) }
        // A 2.5-hour film: a 6 GB 4K web rip, a 24 GB 1080p remux, a 2 GB 1080p, and a copy with no length.
        val files = listOf(timed("web4k", 2160, 6.0), timed("remux", 1080, 24.0), timed("small", 1080, 2.0), video("unknown", 2160, 30_000_000_000))
        val meta = Metadata(files = files.associate { it.id to FileMatch(TitleKind.MOVIE, 80922) }, titles = mapOf(ranam.key to ranam))
        val catalog = Catalog.build(LibrarySnapshot(files, mapOf("p" to "Movies"), null), meta)
        assertEquals(listOf("remux", "web4k", "small", "unknown"), catalog.movies.single().files.map { it.id })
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
    fun rematchingFromFolderPreservesEpisodeNumbersAndExcludesOtherTitles() {
        val files = listOf(video("a"), video("b"), video("movie"))
        val old = TitleInfo(TitleKind.TV, 80, "Wrong show")
        val movie = TitleInfo(TitleKind.MOVIE, 81, "Other title")
        val snapshot = LibrarySnapshot(files, mapOf("p" to "GDFlix"), null)
        val before = Metadata(
            files = mapOf("a" to FileMatch(TitleKind.TV, old.id, 1, 3),
                "b" to FileMatch(TitleKind.TV, old.id, 2, 4), "movie" to FileMatch(TitleKind.MOVIE, movie.id)),
            titles = mapOf(old.key to old, movie.key to movie),
        )
        val series = Catalog.build(snapshot, before).titleOf(files[1]) as Title.Series
        val single = before.withSelection(listOf(files[1].id), show)
        assertEquals(before.files["a"], single.files["a"])
        val all = before.withSelection(series.files.map { it.id }, show)
        assertEquals(FileMatch(TitleKind.TV, show.id, 1, 3, manual = true), all.files["a"])
        assertEquals(FileMatch(TitleKind.TV, show.id, 2, 4, manual = true), all.files["b"])
        assertEquals(before.files["movie"], all.files["movie"])
    }

    @Test
    fun nestedFeaturettesStayOutOfTheCatalogEvenWithCachedMatches() {
        val clip = video("Caballo sin Nombre", parent = "inside")
        val episode = video("Breaking Bad S03E02", parent = "season")
        val film = video("Featurettes", parent = "movies")
        val files = listOf(clip, episode, film)
        val snapshot = LibrarySnapshot(files, mapOf("bonus" to "Featurettes", "inside" to "Inside Breaking Bad",
            "season" to "Season 3", "movies" to "Movies"), null, mapOf("inside" to "bonus"))
        val wrong = TitleInfo(TitleKind.MOVIE, 1, "Caballo sin Nombre")
        val meta = Metadata(files = mapOf(clip.id to FileMatch(TitleKind.MOVIE, 1),
            episode.id to FileMatch(TitleKind.TV, show.id, 3, 2)),
            titles = mapOf(wrong.key to wrong, show.key to show))
        val catalog = Catalog.build(snapshot, meta)
        assertEquals(setOf(clip.id), catalog.bonusVideoIds)
        assertNull(catalog.titleOf(clip))
        assertEquals(show, catalog.infoOf(episode))
        assertEquals(listOf(show), catalog.recentlyAdded.map { it.info })
        assertEquals(listOf(film), catalog.personalVideos.flatMap { it.videos })
        val manual = meta.withSelection(listOf(clip.id), wrong)
        assertEquals(wrong, Catalog.build(snapshot, manual).infoOf(clip))
    }

    @Test
    fun hostedSeriesKeepsItsHostAndReadableEpisodeLabel() {
        val file = video("Unstoppable with NBK (2021) - s01e01")
        val guess = TitleParser.guess(file) as TitleGuess.Episode
        assertEquals("Unstoppable with NBK", guess.title)
        assertEquals(true, TitleParser.hostMissing(guess.title, "The Unstoppables"))
        assertEquals(false, TitleParser.hostMissing(guess.title, "Unstoppable with NBK"))
        assertEquals("S1 \u00b7 E1", Episode(1, 1, null, listOf(file)).label)
    }

    @Test
    fun `shared folders do not turn movies into show specials`() {
        val files = listOf(video("episode"), video("movie"), video("bonus"))
        val meta = Metadata(files = mapOf("episode" to FileMatch(TitleKind.TV, 7, 1, 1)),
            titles = mapOf(show.key to show))
        val catalog = Catalog.build(LibrarySnapshot(files, mapOf("p" to "GD Flix"), null), meta)
        assertEquals(listOf("episode"), catalog.shows.single().episodes.map { it.best.id })
        assertNull(catalog.titleOf(files[1]))
    }

    @Test
    fun `switching copies resumes the newest timeline and respects completion`() {
        val files = listOf(video("a"), video("b"))
        val latest = WatchEntry(90000, 800000, 2)
        val history = mapOf("a" to latest, "b" to WatchEntry(40000, 800000, 1))
        assertEquals(latest, Watch.movieResume(files, history))
        assertNull(Watch.movieResume(files, history + ("b" to WatchEntry(800000, 800000, 3))))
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
