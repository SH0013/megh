package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.FolderRow
import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.drive.MediaLibrary
import dev.megh.core.tmdb.EpisodeInfo
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import kotlinx.serialization.Serializable

/** Which TMDb title a file is. */
@Serializable
data class FileMatch(
    val kind: TitleKind,
    val id: Int,
    val season: Int? = null,
    val episode: Int? = null,
    /** Chosen by hand ("Wrong match?"): never replaced by automatic matching. */
    val manual: Boolean = false,
) {
    val titleKey: String get() = TitleInfo.keyOf(kind, id)
}

/**
 * Everything learned from TMDb for one account. Files mapped to null were
 * looked up and matched nothing: personal videos, not asked about again
 * until the parser changes ([version]).
 */
@Serializable
data class Metadata(
    /** Which matching made this; 0 when unknown (saved before versions were recorded). */
    val version: Int = 0,
    val files: Map<String, FileMatch?> = emptyMap(),
    val titles: Map<String, TitleInfo> = emptyMap(),
    val episodes: Map<String, EpisodeInfo> = emptyMap(),
) {
    /** Another account's metadata merged in: files, titles and episodes are all keyed uniquely. */
    operator fun plus(other: Metadata) = Metadata(
        version = minOf(version, other.version),
        // A shared Drive file may also have an automatic match in a second account.
        files = files + other.files.filterNot { (id, _) -> files[id]?.manual == true },
        titles = titles + other.titles,
        episodes = episodes + other.episodes,
    )

    /** Keep edits made while a background matcher was working on [start]. */
    fun preservingSelections(start: Metadata, current: Metadata): Metadata {
        if (current === start) return this
        val edits = current.files.filter { (id, match) ->
            (match?.manual == true && match != start.files[id]) ||
                (match == null && files[id] != null)
        }
        if (edits.isEmpty()) return this
        val selected = edits.values.mapNotNull { it?.titleKey }.toSet()
        return copy(files = files + edits, titles = titles + current.titles.filterKeys { it in selected })
    }

    fun withSelection(ids: List<String>, info: TitleInfo?): Metadata {
        val picks = ids.associateWith { id ->
            info?.let {
                val episode = files[id]?.takeIf { it.kind == TitleKind.TV && info.kind == TitleKind.TV }
                FileMatch(info.kind, info.id, episode?.season, episode?.episode, manual = true)
            }
        }
        return copy(files = files + picks, titles = if (info == null) titles else titles + (info.key to info))
    }

    companion object {
        /** Raise when [TitleParser] or matching improves, so unmatched files are looked up again. */
        const val VERSION = 6

        /** Before this, shows were matched without the file's language (a Telugu file could get the Tamil show). */
        const val LANGUAGE_AWARE = 5

        /**
         * Before this, a "[Telugu]" film could match a Chinese one of the same
         * name ("Bodyguard"): automatic matches to titles outside
         * [dev.megh.core.tmdb.TmdbMatching.DUB_LANGUAGES] are looked up again.
         */
        const val LANGUAGE_CHECKED = 6

        fun episodeKey(showId: Int, season: Int, episode: Int) = "$showId:$season:$episode"
    }
}

/** A film, with every copy of it in Drive, best first. */
data class Movie(val info: TitleInfo, val files: List<DriveFile>) {
    val best: DriveFile get() = files.first()
}

data class Episode(val season: Int, val episode: Int, val info: EpisodeInfo?, val files: List<DriveFile>) {
    val best: DriveFile get() = files.first()

    /** Season 0 holds specials, which TMDb doesn't list. */
    val isSpecial: Boolean get() = season == 0
    val label: String get() = if (isSpecial) "Special" else "S$season \u00b7 E$episode"

    /** TMDb's episode name, or for a special the file's cleaned-up name. */
    val name: String get() = info?.name?.takeIf { it.isNotBlank() } ?: dev.megh.core.drive.MediaLabels.title(best)
}

data class Show(val info: TitleInfo, val seasons: Map<Int, List<Episode>>) {
    val episodes: List<Episode> get() = seasons.values.flatten()
}

/** Something with a poster: a film or a show. */
sealed interface Title {
    val info: TitleInfo

    /** Every Drive file of it: a film's copies, or all of a show's episodes. */
    val files: List<DriveFile>
    val addedAt: String get() = files.maxOf { it.createdTime ?: it.modifiedTime ?: "" }

    data class Film(val movie: Movie) : Title {
        override val info get() = movie.info
        override val files get() = movie.files
    }

    data class Series(val show: Show) : Title {
        override val info get() = show.info
        override val files get() = show.episodes.flatMap { it.files }
    }
}

/** The library as Megh presents it: films, shows, and everything else. */
data class Catalog(
    val movies: List<Movie> = emptyList(),
    val shows: List<Show> = emptyList(),
    /** Videos TMDb doesn't know, by folder. */
    val personalVideos: List<FolderRow> = emptyList(),
    val photos: List<FolderRow> = emptyList(),
    /** Newest first: films and shows. */
    val recentlyAdded: List<Title> = emptyList(),
    /**
     * New releases, newest first: films out (and shows with an episode aired)
     * in the last [NEW_RELEASE_YEARS] years. Empty under [NEW_RELEASE_MIN],
     * so a library of classics doesn't get a two-card row.
     */
    val newReleases: List<Title> = emptyList(),
    /** The library's own biggest genres, each with its films. */
    val genres: List<Pair<String, List<Movie>>> = emptyList(),
    val bonusVideoIds: Set<String> = emptySet(),
    val extras: Map<String, List<DriveFile>> = emptyMap(),
) {
    val isEmpty: Boolean get() = movies.isEmpty() && shows.isEmpty() && personalVideos.isEmpty() && photos.isEmpty()

    /** A film or show by [TitleInfo.key]. */
    fun title(key: String): Title? =
        movies.firstOrNull { it.info.key == key }?.let { Title.Film(it) }
            ?: shows.firstOrNull { it.info.key == key }?.let { Title.Series(it) }

    /**
     * Films and shows in the library most like [title]: a shared actor counts
     * twice a shared genre; ties go to the better rated.
     */
    fun similarTo(title: Title, limit: Int = 12): List<Title> {
        val genres = title.info.genres.toSet()
        val cast = title.info.cast.take(5).toSet()
        return (movies.map { Title.Film(it) } + shows.map { Title.Series(it) })
            .filter { it.info.key != title.info.key }
            .map { other -> other to (other.info.genres.count { it in genres } + 2 * other.info.cast.take(5).count { it in cast }) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Title, Int>> { it.second }.thenByDescending { it.first.info.rating ?: 0.0 })
            .take(limit)
            .map { it.first }
    }

    /** The TMDb details for a file, when it's a known film or show. */
    fun infoOf(file: DriveFile): TitleInfo? = titleOf(file)?.info

    /** File id â†’ its film or show, built on first use (the folder browser asks for every card). */
    private val byFile: Map<String, Title> by lazy {
        HashMap<String, Title>().also { index ->
            movies.forEach { m -> m.files.forEach { index[it.id] = Title.Film(m) } }
            shows.forEach { s -> s.episodes.forEach { e -> e.files.forEach { index[it.id] = Title.Series(s) } } }
        }
    }

    /** Home never wraps a completed series to its premiere. */
    fun homePick(entries: Map<String, WatchEntry>): Title? {
        val latest = entries.asSequence()
            .filter { (id, entry) -> (entry.resumable || entry.finished) && id in byFile }
            .maxByOrNull { it.value.updatedAt }
        val last = latest?.let { byFile[it.key] }
        if (last != null) {
            if (latest.value.resumable) return last
            if (last is Title.Series) {
                val regular = last.show.episodes.filterNot { it.isSpecial }
                val index = regular.indexOfFirst { episode -> episode.files.any { it.id == latest.key } }
                if (index >= 0 && index < regular.lastIndex) return last
            }
            val similar = similarTo(last, limit = Int.MAX_VALUE)
            similar.firstOrNull { LibraryQuery.state(it, entries) == WatchFilter.UNWATCHED }?.let { return it }
            similar.firstOrNull { LibraryQuery.state(it, entries) == WatchFilter.IN_PROGRESS }?.let { return it }
        }
        return recentlyAdded.firstOrNull { it != last && LibraryQuery.state(it, entries) == WatchFilter.UNWATCHED }
            ?: recentlyAdded.firstOrNull { it != last }
    }

    /** The film or show a file belongs to, for Details. */
    fun titleOf(file: DriveFile): Title? = byFile[file.id]
    internal fun titleOf(fileId: String): Title? = byFile[fileId]

    companion object {
        /** How far back counts as new: this year and the two before. */
        const val NEW_RELEASE_YEARS = 3
        const val NEW_RELEASE_MIN = 4

        /** Newest first, within the window; [today] is "yyyy-MM-dd". */
        fun newReleases(titles: List<Title>, today: String, limit: Int = 30): List<Title> {
            val fromYear = (today.take(4).toIntOrNull() ?: return emptyList()) - (NEW_RELEASE_YEARS - 1)
            // A bare year sorts after dated titles of the same year ("2025" < "2025-09-25").
            fun date(t: Title) = t.info.releaseDate ?: t.info.year?.toString()
            return titles
                .filter { t -> date(t)?.let { it.take(4).toIntOrNull()?.let { y -> y >= fromYear } == true && it <= today } == true }
                .sortedByDescending { date(it) }
                .take(limit)
                .takeIf { it.size >= NEW_RELEASE_MIN }
                .orEmpty()
        }

        private fun today(): String {
            val c = java.util.Calendar.getInstance()
            return String.format(java.util.Locale.US, "%04d-%02d-%02d", c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
        }

        fun build(snapshot: LibrarySnapshot, meta: Metadata, genreRows: Int = 5, today: String = today()): Catalog {
            // Suppress old automatic matches on the first cached render, even offline.
            val bonus = snapshot.bonusVideoIds()
            val videos = snapshot.files.filter { it.isVideo && (it.id !in bonus || meta.files[it.id]?.manual == true) }
            val matched = videos.mapNotNull { file ->
                val match = meta.files[file.id] ?: return@mapNotNull null
                val info = meta.titles[match.titleKey] ?: return@mapNotNull null
                Triple(file, match, info)
            }
            val matchedIds = matched.map { it.first.id }.toSet()

            val movies = matched.filter { it.second.kind == TitleKind.MOVIE }
                .groupBy { it.third.key }
                .map { (_, group) -> Movie(group.first().third, group.map { it.first }.sortedWith(BEST_FIRST)) }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.info.displayTitle })

            val tvFiles = matched.filter { it.second.kind == TitleKind.TV }
            val specials = specialsByShow(snapshot, videos.filter { it.id !in matchedIds }, tvFiles)

            val shows = tvFiles
                .groupBy { it.third.key }
                .map { (key, group) ->
                    val info = group.first().third
                    val episodes = group
                        .groupBy { (it.second.season ?: 1) to (it.second.episode ?: 0) }
                        .map { (se, files) ->
                            Episode(se.first, se.second, meta.episodes[Metadata.episodeKey(info.id, se.first, se.second)], files.map { it.first }.sortedWith(BEST_FIRST))
                        }
                        .sortedWith(compareBy({ it.season }, { it.episode }))
                    // Specials (season 0) last, numbered in name order.
                    val extra = specials[key].orEmpty()
                        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                        .mapIndexed { i, f -> Episode(0, i + 1, null, listOf(f)) }
                    val seasons = (episodes + extra).groupBy { it.season }
                    Show(info, seasons.toSortedMap(compareBy { if (it == 0) Int.MAX_VALUE else it }))
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.info.displayTitle })

            val inShows = specials.values.flatten().map { it.id }.toSet()
            val others = snapshot.files.filter { it.id !in matchedIds && it.id !in inShows && it.id !in bonus }
            val rows = MediaLibrary.group(others, snapshot.folderNames, snapshot.rootFolderId, snapshot.accountRoots.keys)

            val titles: List<Title> = movies.map { Title.Film(it) } + shows.map { Title.Series(it) }
            val genres = movies.flatMap { m -> m.info.genres.map { it to m } }
                .groupBy({ it.first }, { it.second })
                .entries
                .sortedByDescending { it.value.size }
                .filter { it.value.size >= 3 }
                .take(genreRows)
                .map { (genre, films) -> genre to films.sortedByDescending { it.info.rating ?: 0.0 } }

            return Catalog(
                movies = movies,
                shows = shows,
                bonusVideoIds = bonus,
                extras = snapshot.extrasByTitle(titles, bonus - matchedIds),
                personalVideos = rows.filter { it.videos.isNotEmpty() },
                photos = rows.filter { it.photos.isNotEmpty() },
                recentlyAdded = titles.sortedByDescending { it.addedAt }.take(30),
                newReleases = newReleases(titles, today),
                genres = genres,
            )
        }

        private fun specialsByShow(
            snapshot: LibrarySnapshot,
            unmatched: List<DriveFile>,
            tvFiles: List<Triple<DriveFile, FileMatch, TitleInfo>>,
        ): Map<String, List<DriveFile>> {
            if (tvFiles.isEmpty() || unmatched.isEmpty()) return emptyMap()
            // Never inherit a show from a shared download folder or its parent.
            val seasonFolder = Regex("""(?i)(?:season|s)\s*\d{1,3}""")
            val extras = Regex("""(?i)\b(?:specials?|extras?|finale|behind the scenes|making of|bonus)\b""")
            val shows = tvFiles.groupBy { it.first.parents?.firstOrNull() }
                .mapValues { (_, episodes) -> episodes.map { it.third.key }.distinct().singleOrNull() }
            return unmatched.mapNotNull { file ->
                val folder = file.parents?.firstOrNull() ?: return@mapNotNull null
                if (!seasonFolder.matches(snapshot.folderNames[folder].orEmpty().trim()) ||
                    !extras.containsMatchIn(dev.megh.core.drive.MediaLabels.title(file))) return@mapNotNull null
                shows[folder]?.let { it to file }
            }.groupBy({ it.first }, { it.second })
        }

        /**
         * Highest bitrate first (size over running time): the copy with the
         * most picture and sound in it. Copies whose length Drive doesn't know
         * go after, by resolution then size.
         */
        private val BEST_FIRST = compareByDescending<DriveFile> { bitrate(it) ?: -1L }
            .thenByDescending { (it.videoMediaMetadata?.width ?: 0).toLong() * (it.videoMediaMetadata?.height ?: 0) }
            .thenByDescending { it.sizeBytes ?: 0 }

        /** Bits per second, if Drive knows both the size and the length. */
        internal fun bitrate(file: DriveFile): Long? {
            val bytes = file.sizeBytes ?: return null
            val ms = file.videoMediaMetadata?.durationMillis?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            return bytes * 8_000 / ms
        }
    }
}
