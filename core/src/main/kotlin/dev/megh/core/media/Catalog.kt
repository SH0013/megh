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
        files = files + other.files,
        titles = titles + other.titles,
        episodes = episodes + other.episodes,
    )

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
    val label: String get() = if (isSpecial) "Special" else "S$season · E$episode"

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
    /** The library's own biggest genres, each with its films. */
    val genres: List<Pair<String, List<Movie>>> = emptyList(),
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

    /** File id → its film or show, built on first use (the folder browser asks for every card). */
    private val byFile: Map<String, Title> by lazy {
        HashMap<String, Title>().also { index ->
            movies.forEach { m -> m.files.forEach { index[it.id] = Title.Film(m) } }
            shows.forEach { s -> s.episodes.forEach { e -> e.files.forEach { index[it.id] = Title.Series(s) } } }
        }
    }

    /** The film or show a file belongs to, for Details. */
    fun titleOf(file: DriveFile): Title? = byFile[file.id]

    companion object {
        fun build(snapshot: LibrarySnapshot, meta: Metadata, genreRows: Int = 5): Catalog {
            val videos = snapshot.files.filter { it.isVideo }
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
            val others = snapshot.files.filter { it.id !in matchedIds && it.id !in inShows }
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
                personalVideos = rows.filter { it.videos.isNotEmpty() },
                photos = rows.filter { it.photos.isNotEmpty() },
                recentlyAdded = titles.sortedByDescending { it.addedAt }.take(30),
                genres = genres,
            )
        }

        /**
         * Unrecognised videos that belong with a show anyway: in a folder (or
         * a season folder's parent) whose recognised videos are mostly one
         * show's episodes. Grand finales, reunions, "Day 45" clips.
         */
        private fun specialsByShow(
            snapshot: LibrarySnapshot,
            unmatched: List<DriveFile>,
            tvFiles: List<Triple<DriveFile, FileMatch, TitleInfo>>,
        ): Map<String, List<DriveFile>> {
            if (tvFiles.isEmpty() || unmatched.isEmpty()) return emptyMap()
            val parents = snapshot.parentsOrFlat
            fun upTwo(folder: String?): List<String> = listOfNotNull(folder, folder?.let(parents::get))
            // Folder → the show most of its recognised episodes belong to.
            val showOf = tvFiles
                .flatMap { (file, _, info) -> upTwo(file.parents?.firstOrNull()).map { it to info.key } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, keys) -> keys.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key }
            return unmatched
                .mapNotNull { f -> upTwo(f.parents?.firstOrNull()).firstNotNullOfOrNull(showOf::get)?.let { it to f } }
                .groupBy({ it.first }, { it.second })
        }

        /** Highest resolution, then biggest file. */
        private val BEST_FIRST = compareByDescending<DriveFile> {
            val meta = it.videoMediaMetadata
            (meta?.width ?: 0).toLong() * (meta?.height ?: 0)
        }.thenByDescending { it.sizeBytes ?: 0 }
    }
}
