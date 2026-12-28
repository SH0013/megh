package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.tmdb.TmdbMatching
import java.util.Locale

enum class SortOrder(val label: String) {
    TITLE("A–Z"),
    NEWEST("Year: newest"),
    OLDEST("Year: oldest"),
    ADDED("Recently added"),
    RATING("Rating"),
}

enum class Decade(val label: String, val from: Int, val until: Int) {
    ALL("Any year", Int.MIN_VALUE, Int.MAX_VALUE),
    D2020("2020s", 2020, 2030),
    D2010("2010s", 2010, 2020),
    D2000("2000s", 2000, 2010),
    D1990("1990s", 1990, 2000),
    EARLIER("Before 1990", Int.MIN_VALUE, 1990),
}

enum class WatchFilter(val label: String) {
    ALL("All"),
    UNWATCHED("Unwatched"),
    IN_PROGRESS("In progress"),
    WATCHED("Watched"),
}

/** What a Movies or TV Shows grid shows. Null genre or language means any. */
@kotlinx.serialization.Serializable
data class LibraryFilter(
    val sort: SortOrder = SortOrder.TITLE,
    val genre: String? = null,
    val language: String? = null,
    val decade: Decade = Decade.ALL,
    val watch: WatchFilter = WatchFilter.ALL,
    /** Only films and shows with this actor (from a "Your stars" row). */
    val actor: String? = null,
    val moviesOnly: Boolean? = null,
    val afterYear: Int? = null,
) {
    /** Nothing narrowed: the whole library, only sorted. */
    val isEmpty: Boolean get() = genre == null && language == null && decade == Decade.ALL && watch == WatchFilter.ALL && actor == null
}

/** Sorting and narrowing films and shows. Pure, so it's unit-tested. */
object LibraryQuery {

    fun apply(titles: List<Title>, filter: LibraryFilter, watch: Map<String, WatchEntry>): List<Title> =
        titles
            .filter { filter.moviesOnly == null || (it is Title.Film) == filter.moviesOnly }
            .filter { filter.afterYear == null || (it.info.year ?: 0) > filter.afterYear }
            .filter { filter.genre == null || filter.genre in it.info.genres }
            .filter { filter.language == null || it.info.originalLanguage == filter.language }
            .filter { t -> filter.decade == Decade.ALL || t.info.year?.let { it >= filter.decade.from && it < filter.decade.until } == true }
            .filter { filter.watch == WatchFilter.ALL || state(it, watch) == filter.watch }
            .filter { filter.actor == null || filter.actor in it.info.people }
            .sortedWith(
                when (filter.sort) {
                    SortOrder.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.info.displayTitle }
                    SortOrder.NEWEST -> compareByDescending<Title> { it.info.year ?: 0 }.thenBy { it.info.displayTitle }
                    SortOrder.OLDEST -> compareBy<Title> { it.info.year ?: Int.MAX_VALUE }.thenBy { it.info.displayTitle }
                    SortOrder.ADDED -> compareByDescending { it.addedAt }
                    SortOrder.RATING -> compareByDescending<Title> { it.info.rating ?: 0.0 }.thenBy { it.info.displayTitle }
                },
            )

    /** Watched when every episode (or any copy of a film) is finished; in progress once anything's started. */
    fun state(title: Title, watch: Map<String, WatchEntry>): WatchFilter {
        val entries = when (title) {
            is Title.Film -> listOf(title.movie.files.mapNotNull { watch[it.id] }.maxByOrNull { it.updatedAt })
            is Title.Series -> title.show.episodes.map { e -> e.files.mapNotNull { watch[it.id] }.maxByOrNull { it.updatedAt } }
        }
        return when {
            entries.all { it?.finished == true } -> WatchFilter.WATCHED
            entries.any { it != null && (it.resumable || it.finished) } -> WatchFilter.IN_PROGRESS
            else -> WatchFilter.UNWATCHED
        }
    }

    /** Genres in this library, most titles first. */
    fun genres(titles: List<Title>): List<String> =
        titles.flatMap { it.info.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    /** Original languages in this library (ISO codes), most titles first. */
    fun languages(titles: List<Title>): List<String> =
        titles.mapNotNull { it.info.originalLanguage }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    /** "te" → "Telugu". */
    fun languageName(code: String): String =
        Locale(code).getDisplayLanguage(Locale.ENGLISH).ifEmpty { code }
}

/** One person, with every film or show of theirs in the library. */
data class Person(val name: String, val titles: List<Title>)

data class SearchResults(
    val titles: List<Title> = emptyList(),
    val people: List<Person> = emptyList(),
    val files: List<DriveFile> = emptyList(),
    val folders: List<FolderNode> = emptyList(),
    val collaborators: List<Person> = emptyList(),
) {
    val isEmpty: Boolean get() = titles.isEmpty() && people.isEmpty() && files.isEmpty() && folders.isEmpty()
}

/** Searching the library: titles in either language, cast, file and folder names. */
object LibrarySearch {

    fun search(query: String, catalog: Catalog, files: List<DriveFile>, tree: FolderTree?, limit: Int = 40): SearchResults {
        val q = TitleParser.normalize(query)
        if (q.isEmpty()) return SearchResults()
        val titles = catalog.movies.map { Title.Film(it) } + catalog.shows.map { Title.Series(it) }

        val foundTitles = titles
            .map { t -> t to maxOf(score(q, t.info.localTitle.orEmpty()), score(q, t.info.title),
                t.info.characters.maxOfOrNull { score(q, it) } ?: 0) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Title, Int>> { it.second }.thenByDescending { it.first.info.year ?: 0 })
            .map { it.first }
            .take(limit)

        val people = titles
            .flatMap { t -> t.info.people.map { it to t } }
            .filter { score(q, it.first) >= WORD }
            .groupBy({ it.first }, { it.second })
            .map { (name, theirs) -> Person(name, theirs.distinctBy { it.info.key }.sortedByDescending { it.info.year ?: 0 }) }
            .sortedByDescending { it.titles.size }
            .take(10)

        val subject = people.singleOrNull { TitleParser.normalize(it.name) == q } ?: people.singleOrNull()
        val collaborators = subject?.titles.orEmpty()
            .flatMap { title -> title.info.people.distinct().filter { it != subject?.name }.map { it to title } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size >= 2 }
            .map { (name, shared) -> Person(name, shared) }
            .sortedByDescending { it.titles.size }.take(10)

        val inTitles = foundTitles.flatMap { it.files }.map { it.id }.toSet()
        val episodeHits = catalog.shows.flatMap { show ->
            val series = TitleParser.normalize(show.info.title)
            show.episodes.filter { ep ->
                val number = "s" + ep.season.toString().padStart(2, '0') + "e" + ep.episode.toString().padStart(2, '0')
                score(q, ep.name) >= WORD || q == number || q == "s${ep.season}e${ep.episode}" ||
                    q == "season ${ep.season}" || q == "$series $number"
            }.map { it.best }
        }
        val foundFiles = files
            .filter { it.id !in inTitles }
            .map { it to score(q, it.name) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(limit)

        val foundFolders = tree?.let(::allFolders).orEmpty()
            .map { it to score(q, it.name) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(20)
        return SearchResults(foundTitles, people, (episodeHits + foundFiles).distinctBy { it.id }.take(limit), foundFolders, collaborators)
    }

    private fun allFolders(tree: FolderTree): List<FolderNode> {
        val out = ArrayList<FolderNode>()
        fun walk(id: String) {
            tree.folders(id).forEach { out += it; walk(it.id) }
        }
        tree.roots.forEach { walk(it.id) }
        return out
    }

    private const val START = 3
    private const val WORD = 2
    private const val INSIDE = 1

    /** 3 when [text] starts with the query, 2 when a word does, 1 when it's inside (as spelled or as it sounds), else 0. */
    fun score(normalizedQuery: String, text: String): Int {
        val t = TitleParser.normalize(text)
        if (t.isEmpty()) return 0
        return when {
            t.startsWith(normalizedQuery) -> START
            t.split(' ').any { it.startsWith(normalizedQuery) } -> WORD
            t.contains(normalizedQuery) -> INSIDE
            TmdbMatching.phonetic(normalizedQuery).let { it.isNotBlank() && TmdbMatching.phonetic(t).contains(it) } -> INSIDE
            else -> 0
        }
    }
}
