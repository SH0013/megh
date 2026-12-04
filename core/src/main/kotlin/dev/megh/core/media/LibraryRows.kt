package dev.megh.core.media

/** One row on the Movies or TV Shows page; [seeAll] opens the full, filtered grid. */
data class BrowseRow(val key: String, val title: String, val titles: List<Title>, val seeAll: LibraryFilter)

/**
 * The rows the Movies and TV Shows pages open with, Netflix-style: what's in
 * progress, what's new, the best rated, the library's own stars (this library
 * is organised by actor), its genres and decades, and what's not been seen.
 * Pure, so it's unit-tested.
 */
object LibraryRows {
    /** An actor needs this many titles for a row of their own. */
    const val MIN_FOR_ACTOR = 4

    /** And a genre or decade this many. */
    const val MIN_FOR_ROW = 4

    fun build(titles: List<Title>, watch: Map<String, WatchEntry>, perRow: Int = 20, maxActors: Int = 8, maxGenres: Int = 6): List<BrowseRow> {
        if (titles.isEmpty()) return emptyList()
        fun pick(filter: LibraryFilter) = LibraryQuery.apply(titles, filter, watch)

        val continuing = titles
            .filter { LibraryQuery.state(it, watch) == WatchFilter.IN_PROGRESS }
            .sortedByDescending { t -> t.files.mapNotNull { watch[it.id]?.updatedAt }.maxOrNull() ?: 0L }
        val rated = titles.filter { (it.info.rating ?: 0.0) > 0.0 }
            .sortedWith(compareByDescending<Title> { it.info.rating ?: 0.0 }.thenBy { it.info.displayTitle })

        val actors = titles
            .flatMap { t -> t.info.cast.take(CAST_PER_TITLE).distinct().map { it to t } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size >= MIN_FOR_ACTOR }
            .entries.sortedWith(compareByDescending<Map.Entry<String, List<Title>>> { it.value.size }.thenBy { it.key })
            .take(maxActors)
            .map { (name, _) ->
                val filter = LibraryFilter(sort = SortOrder.NEWEST, actor = name)
                BrowseRow("actor:$name", name, pick(filter), filter)
            }
        val genres = LibraryQuery.genres(titles)
            .map { g -> LibraryFilter(sort = SortOrder.RATING, genre = g) }
            .map { f -> BrowseRow("genre:${f.genre}", f.genre!!, pick(f), f) }
            .filter { it.titles.size >= MIN_FOR_ROW }
            .take(maxGenres)
        val decades = Decade.entries.filter { it != Decade.ALL }
            .map { d -> LibraryFilter(sort = SortOrder.RATING, decade = d) }
            .map { f -> BrowseRow("decade:${f.decade}", if (f.decade == Decade.EARLIER) "Classics" else "From the ${f.decade.label}", pick(f), f) }
            .filter { it.titles.size >= MIN_FOR_ROW }
        val unwatchedFilter = LibraryFilter(sort = SortOrder.RATING, watch = WatchFilter.UNWATCHED)

        val rows = buildList {
            add(BrowseRow("continue", "Continue watching", continuing, LibraryFilter(sort = SortOrder.ADDED, watch = WatchFilter.IN_PROGRESS)))
            add(BrowseRow("recent", "Recently added", pick(LibraryFilter(sort = SortOrder.ADDED)), LibraryFilter(sort = SortOrder.ADDED)))
            add(BrowseRow("top", "Top rated", rated, LibraryFilter(sort = SortOrder.RATING)))
            // Stars and genres alternate, so the page doesn't read as one long list of either.
            for (i in 0 until maxOf(actors.size, genres.size)) {
                actors.getOrNull(i)?.let(::add)
                genres.getOrNull(i)?.let(::add)
            }
            addAll(decades)
            add(BrowseRow("unwatched", "Not watched yet", pick(unwatchedFilter), unwatchedFilter))
        }
        return rows.filter { it.titles.isNotEmpty() }.map { it.copy(titles = it.titles.take(perRow)) }
    }

    /** Leading roles only: the first few names billed. */
    private const val CAST_PER_TITLE = 3
}
