package dev.megh.core.media

/** One row on the Movies or TV Shows page; [seeAll] opens the full, filtered grid. */
data class BrowseRow(val key: String, val title: String, val titles: List<Title>, val seeAll: LibraryFilter, val canExpand: Boolean = true)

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

    /** Home keeps a short selection. Full filters remain on Movies and TV Shows. */
    fun home(catalog: Catalog, titles: List<Title>, watch: Map<String, WatchEntry>, personal: Personal = Personal(),
             discovery: List<Title> = personal.discover(titles, watch, System.currentTimeMillis() / 86400000L)): List<BrowseRow> {
        val rows = build(titles, watch, perRow = 40)
        val result = mutableListOf<BrowseRow>()
        val seen = mutableSetOf<String>()
        fun include(row: BrowseRow) {
            result.add(row)
            row.titles.mapTo(seen) { it.info.key }
        }
        rows.find { it.key == "continue" }?.let { include(it.copy(titles = it.titles.take(20))) }
        personal.shelves(titles, watch).forEach(::include)
        val recent = rows.find { it.key == "recent" }
        val fresh = recent?.titles.orEmpty().filterNot { it.info.key in seen }
        val seeds = watch.entries.asSequence().filter { it.value.resumable || it.value.finished }
            .sortedByDescending { it.value.updatedAt }.mapNotNull { catalog.titleOf(it.key) }
            .distinctBy { it.info.key }.take(3).toList()
        val picks = if (seeds.isEmpty() && personal.keys("rating/").isEmpty()) emptyList() else
            discovery
            .distinctBy { it.info.key }.filter { LibraryQuery.state(it, watch) == WatchFilter.UNWATCHED && personal["rating/${it.info.key}"] == null }
        // Reserve space for discovery even in small libraries, keeping the newest titles first.
        val latest = fresh.take(if (picks.isEmpty()) 10 else minOf(10, maxOf(1, fresh.size / 2)))
        if (recent != null && latest.isNotEmpty()) include(recent.copy(titles = latest))
        val recommendations = picks.filterNot { it.info.key in seen }.take(10)
        if (recommendations.isNotEmpty()) {
            include(BrowseRow("picks", "Picked for you", recommendations, LibraryFilter(), canExpand = false))
        }
        val day = System.currentTimeMillis() / 86400000L
        if (titles.none { it is Title.Film && LibraryQuery.state(it, watch) == WatchFilter.UNWATCHED &&
                personal["rating/${it.info.key}"] == null && personal["list/Hidden/${it.info.key}"] == null }) {
            val again = discovery.filter { LibraryQuery.state(it, watch) == WatchFilter.WATCHED ||
                personal["rating/${it.info.key}"] != null }.take(12)
            if (again.isNotEmpty()) include(BrowseRow("again", "Worth watching again", again, LibraryFilter(), false))
            val themes = titles.filter { personal["list/Hidden/" + it.info.key] == null }
                .flatMap { t -> (t.info.directors.map { it.name } + t.info.genres).map { it to t } }
                .groupBy({ it.first }, { it.second }).filterValues { it.size >= 2 }.entries.sortedBy { it.key }
            if (themes.isNotEmpty()) {
                val theme = themes[(day % themes.size).toInt()]
                include(BrowseRow("rediscover", "Rediscover · " + theme.key, theme.value.distinctBy { it.info.key }, LibraryFilter(), false))
            }
        }
        val groups = mutableSetOf<String>()
        val decades = listOf(Decade.D2000, Decade.D2010, Decade.D1990, Decade.D2020, Decade.EARLIER)
        val collections = rows.filter { it.key.startsWith("decade:") }.sortedBy { decades.indexOf(it.seeAll.decade) } +
            rows.filter { it.key.startsWith("genre:") || it.key.startsWith("actor:") }
        for (row in collections) {
            val group = if (row.key.startsWith("decade:")) row.key else row.key.substringBefore(':')
            if (group in groups) continue
            val unique = row.titles.filterNot { it.info.key in seen || personal["list/Hidden/${it.info.key}"] != null }.take(8)
            if (unique.size < MIN_FOR_ROW) continue
            include(row.copy(titles = unique, title = if (group == "actor") "Starring ${row.title}" else row.title))
            groups.add(group)
            if (groups.size == 4) break
        }
        return result
    }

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
