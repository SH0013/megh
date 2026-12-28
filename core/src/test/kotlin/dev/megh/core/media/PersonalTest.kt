package dev.megh.core.media

import dev.megh.core.drive.*
import dev.megh.core.tmdb.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PersonalTest {
    private val film = Title.Film(Movie(TitleInfo(TitleKind.MOVIE, 1, "A, B", "ఈగ", 2020,
        crew = listOf(Credit("Director One", "Director", 42)), characters = listOf("Balu")),
        listOf(DriveFile("v", "film.AV01.mkv", "video/x-matroska"))))
    private val done = WatchEntry(1000000, 1000000, 20)
    private val list = "list/Watchlist/movie:1"

    @Test fun removalWinsAcrossDevices() {
        val old = Personal().set(list, "yes", 10)
        val a = old.set(list, null, 12)
        val b = old.set("list/Favorites/movie:1", "yes", 11)
        assertEquals(a.merge(b), b.merge(a))
        assertNull(b.merge(a)[list])
        assertEquals("yes", a.merge(b)["list/Favorites/movie:1"])
    }

    @Test fun importOnlyExactUniqueTitlesAndHalfStars() {
        val csv = "Date,Name,Year,Letterboxd URI,Rating\n2020,\"A, B\",2020,,4.5"
        assertEquals("4.5", letterboxd(csv, listOf(film.movie))["rating/movie:1"])
        assertTrue(letterboxd(csv, listOf(film.movie, film.movie)).isEmpty())
        assertTrue(letterboxd(csv.replace("4.5", "4.7"), listOf(film.movie)).isEmpty())
    }

    @Test fun archivedSeriesOnlyReturnsForANewEpisode() {
        val ep = Episode(1, 1, null, film.files)
        fun series(vararg episodes: Episode) = Title.Series(Show(TitleInfo(TitleKind.TV, 9, "Show"),
            mapOf(1 to episodes.toList())))
        val key = "list/Watchlist/tv:9"
        val saved = Personal().set(key, "yes")
        val watch = mapOf("v" to done)
        val one = listOf(series(ep))
        assertEquals(saved, saved.reconcile(one, watch, false))
        val archived = saved.reconcile(one, watch, true)
        assertNull(archived[key])
        val replaced = ep.copy(files = listOf(DriveFile("new", "other.mkv")))
        assertEquals(archived, archived.reconcile(listOf(series(replaced)), watch, true))
        val next = listOf(series(ep, replaced.copy(episode = 2)))
        assertEquals("New episodes", archived.reconcile(next, watch, true)[key])
    }

    @Test fun rematchKeepsRatingsWithMovie() {
        val original = Personal().set(list, "yes").set("rating/movie:1", "4")
        val corrected = original.transfer("movie:1", "movie:2", false)
        assertNull(corrected[list])
        assertEquals("yes", corrected["list/Watchlist/movie:2"])
        assertNull(corrected["rating/movie:2"])
        assertEquals("4", corrected["rating/movie:1"])
    }

    @Test fun smartListAndDiscoveryRespectState() {
        val other = Title.Film(Movie(TitleInfo(TitleKind.MOVIE, 2, "Two"), listOf(DriveFile("y","y.mp4"))))
        val library = listOf(film, other)
        val prefs = Personal().set("rating/movie:1","5").set("smart/Director", Json.encodeToString(LibraryFilter(actor="Director One")))
        assertEquals(listOf(film), prefs.shelves(library, emptyMap()).single().titles)
        assertEquals(listOf(other), prefs.discover(library, emptyMap(), 4))
        assertEquals(listOf(film), prefs.set("list/Hidden/movie:2", "yes").discover(library, emptyMap(), 4))
    }

    @Test fun frequentCollaboratorsNeedTwoSharedTitles() {
        val one = film.movie.copy(info = film.info.copy(cast = listOf("Recurring", "Guest")))
        val two = film.movie.copy(info = film.info.copy(id = 2, cast = listOf("Recurring")))
        val results = LibrarySearch.search("Director One", Catalog(movies = listOf(one, two)), emptyList(), null)
        assertEquals("Recurring", results.collaborators.single().name)
        assertEquals(2, results.collaborators.single().titles.size)
    }

    @Test fun naturalOrderAndNestedFolderStats() {
        val clips = listOf(10, 2).map { DriveFile("$it", "Part $it.mp4", "video/mp4", parents = listOf("b"), size = "10") }
        val tree = FolderTree(LibrarySnapshot(clips, mapOf("a" to "A", "b" to "B"), "root", mapOf("b" to "a", "a" to "root")))
        assertEquals(listOf("2", "10"), tree.filesBelow("a").map { it.id })
        assertEquals(20L, tree.totalBytes("a"))
        assertEquals(2, tree.videoCount("a"))
        val cycle = FolderTree(LibrarySnapshot(clips, mapOf("a" to "A", "b" to "B"), "root", mapOf("b" to "a", "a" to "b")))
        assertEquals(2, cycle.filesBelow("a").size)
    }

    @Test fun unavailableTitlesKeepFavoritesAndCollectionMembership() {
        val favorites = "list/Favorites/movie:1"
        val collection = "list/Collection · Weekend/movie:1"
        val saved = Personal().set(favorites, "yes").set(collection, "yes")
        assertTrue(saved.shelves(emptyList(), emptyMap()).isEmpty())
        val restored = saved.shelves(listOf(film), emptyMap())
        assertEquals(setOf("Favorites", "Collection · Weekend"), restored.map { it.title }.toSet())
        assertTrue(restored.all { it.titles == listOf(film) })
        val removed = saved.set(favorites, null)
        assertEquals("Collection · Weekend", removed.shelves(listOf(film), emptyMap()).single().title)
    }

    @Test fun finishedMovieArchivesWithoutChangingOtherLists() {
        val favorites = "list/Favorites/movie:1"
        val saved = Personal().set(favorites, "yes").set(list, "yes")
        val archived = saved.reconcile(listOf(film), mapOf("v" to done), true)
        assertNull(archived[list])
        assertNotNull(archived["list/Watchlist history/movie:1"])
        assertEquals("yes", archived[favorites])
        assertEquals(archived, archived.reconcile(listOf(film), emptyMap(), true))
    }

    @Test fun searchAndCodec() {
        val catalog = Catalog(movies = listOf(film.movie))
        for (q in listOf("ఈగ", "Balu")) assertEquals(film, LibrarySearch.search(q,catalog,emptyList(),null).titles.single())
        assertEquals("Director One", LibrarySearch.search("Director",catalog,emptyList(),null).people.single().name)
        assertEquals("AV1", VideoBadges.codec(film.movie.best))
    }
}
