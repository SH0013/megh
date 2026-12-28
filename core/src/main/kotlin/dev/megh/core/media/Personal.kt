package dev.megh.core.media

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Independent list edits merge across TVs. A null value is an explicit removal. */
@Serializable
data class Change(val time: Long, val value: String?)

@Serializable
data class Personal(val changes: Map<String, Change> = emptyMap()) {
    operator fun get(key: String) = changes[key]?.value
    fun set(key: String, value: String?, now: Long = System.currentTimeMillis()): Personal {
        if (this[key] == value) return this
        return Personal(changes + (key to Change(maxOf(now, (changes[key]?.time ?: 0) + 1), value)))
    }
    fun merge(other: Personal): Personal {
        val result = changes.toMutableMap()
        other.changes.forEach { (key, update) ->
            val old = result[key]
            if (old == null || update.time > old.time || (old.time == update.time &&
                    old.value != null && (update.value == null || update.value > old.value))) result[key] = update
        }
        return Personal(result)
    }
    fun keys(prefix: String) = changes.filter { it.key.startsWith(prefix) && it.value.value != null }.keys
    fun transfer(from: String, to: String, keepOld: Boolean): Personal {
        if (from == to) return this
        var result = this
        for (key in keys("list/").filter { it.endsWith("/" + from) }) {
            val dest = key.removeSuffix(from) + to
            if (result[dest] == null) result = result.set(dest, this[key])
            if (!keepOld) result = result.set(key, null)
        }
        return result
    }
    fun reconcile(titles: List<Title>, watch: Map<String, WatchEntry>, complete: Boolean): Personal {
        if (!complete) return this
        var result = this
        for (title in titles) {
            val id = title.info.key
            val active = "list/Watchlist/$id"
            val archive = "list/Watchlist history/$id"
            if (this[active] == null && this[archive] == null) continue
            val episodes = (title as? Title.Series)?.show?.episodes.orEmpty().filterNot { it.isSpecial }
            val known = episodes.joinToString(",") { it.label }
            val previous = this[archive]?.split(",").orEmpty().toSet()
            if (this[active] != null && LibraryQuery.state(title, watch) == WatchFilter.WATCHED) {
                result = result.set(active, null).set(archive, known)
            } else if (this[archive] != null && episodes.any { ep ->
                ep.label !in previous && ep.files.none { watch[it.id]?.finished == true }
            }) result = result.set(archive, null).set(active, "New episodes")
        }
        return result
    }

    fun shelves(titles: List<Title>, watch: Map<String, WatchEntry>): List<BrowseRow> {
        val byId = titles.associateBy { it.info.key }
        val rows = mutableListOf<BrowseRow>()
        fun add(name: String, items: List<Title>) {
            if (items.isNotEmpty()) rows += BrowseRow("saved/${rows.size}/$name", name, items, LibraryFilter(), false)
        }
        val groups = keys("list/").groupBy { it.substringBeforeLast("/") }
        for ((key, members) in groups) {
            if (key == "list/Hidden") continue
            add(key.removePrefix("list/"), members.sortedByDescending { changes[it]?.time }
                .mapNotNull { byId[it.substringAfterLast("/")] })
        }
        for (key in keys("smart/")) {
            val filter = runCatching { Json.decodeFromString<LibraryFilter>(this[key]!!) }.getOrNull() ?: continue
            add(key.removePrefix("smart/"), LibraryQuery.apply(titles, filter, watch))
        }
        return rows
    }
}

fun Personal.discover(titles: List<Title>, watch: Map<String, WatchEntry>, day: Long): List<Title> {
    val usable = titles.filter { this["list/Hidden/${it.info.key}"] == null }
    val state = usable.associate { it.info.key to LibraryQuery.state(it, watch) }
    fun stars(t: Title) = this["rating/${t.info.key}"]?.toDoubleOrNull() ?: 0.0
    fun fresh(t: Title) = state[t.info.key] == WatchFilter.UNWATCHED && stars(t) == 0.0
    fun date(t: Title) = t.files.maxOf { watch[it.id]?.updatedAt ?: 0L }
    val seeds = usable.filter { !fresh(it) && (stars(it) == 0.0 || stars(it) >= 3.5) }
        .sortedWith(compareByDescending<Title> { stars(it) }.thenByDescending { date(it) }).take(8)
    val pool = usable.filter { it is Title.Film && fresh(it) }
    if (pool.isEmpty()) return usable.filter { state[it.info.key] != WatchFilter.IN_PROGRESS }
        .sortedWith(compareByDescending<Title> { stars(it) >= 4 || this["list/Favorites/${it.info.key}"] != null }
            .thenBy { date(it) }).shuffled(kotlin.random.Random(day)).sortedByDescending {
                (if (stars(it) >= 4 || this["list/Favorites/${it.info.key}"] != null) 2 else 0) +
                    (if (date(it) < (day - 90) * 86400000L) 1 else 0)
            }
    val shuffled = pool.shuffled(kotlin.random.Random(day))
    val ranked = shuffled.map { film ->
        val info = film.info
        val score = seeds.sumOf { seed ->
            val s = seed.info
            info.genres.count { it in s.genres } + info.cast.count { it in s.cast } +
                3 * info.directors.count { a -> s.directors.any { b -> a.id == b.id && a.id > 0 } } +
                (if (info.originalLanguage != null && info.originalLanguage == s.originalLanguage) 1 else 0)
        } + (info.rating ?: 0.0) / 5
        film to score
    }.sortedByDescending { it.second }.map { it.first }
    val top = ranked.take(3).map { it.info.key }
    val surprise = shuffled.filter { it.info.key !in top }.iterator()
    return buildList {
        ranked.forEachIndexed { i, film ->
            if (i % 4 == 3 && surprise.hasNext()) add(surprise.next())
            add(film)
        }
    }.distinctBy { it.info.key }
}

/** Letterboxd ratings.csv. Never guess between two titles with the same name and year. */
fun letterboxd(csv: String, movies: List<Movie>): Map<String, String> {
    val fields = Regex("""(?:^|,)("(?:[^"]|"")*"|[^,]*)""")
    fun columns(line: String) = fields.findAll(line).map { it.groupValues[1].trim('"').replace("\"\"", "\"") }.toList()
    val header = columns(csv.removePrefix("\uFEFF").lineSequence().first())
    require(header.containsAll(listOf("Name", "Year", "Rating")))
    val index = movies.groupBy { it.info.title.lowercase() to it.info.year }
    return buildMap {
        csv.lineSequence().drop(1).forEach { line ->
            val values = columns(line)
            fun field(key: String) = values.getOrNull(header.indexOf(key)).orEmpty()
            val score = field("Rating").toDoubleOrNull() ?: return@forEach
            if (score !in 0.5..5.0 || score * 2 % 1 != 0.0) return@forEach
            val year = field("Year").toIntOrNull() ?: return@forEach
            val match = index[field("Name").lowercase() to year]?.singleOrNull() ?: return@forEach
            put("rating/" + match.info.key, score.toString())
        }
    }
}
