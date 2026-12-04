package dev.megh.core.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class TitleKind { MOVIE, TV }

/** A film or show as Megh shows it, from TMDb. Cached per account. */
@Serializable
data class TitleInfo(
    val kind: TitleKind,
    val id: Int,
    /** English title. */
    val title: String,
    /** Telugu title when TMDb has one (a translation, or the original for Telugu films). */
    val localTitle: String? = null,
    val year: Int? = null,
    /** Telugu when TMDb has it, else English. */
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val rating: Double? = null,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    /** ISO 639-1, e.g. "te". Null for titles fetched before Megh asked for it. */
    val originalLanguage: String? = null,
    /** Which way of fetching made this; older ones are fetched again ([CURRENT_DETAILS]). */
    val detailsVersion: Int = 0,
    /** The title's logo (a transparent PNG), shown instead of plain text where there is one. */
    val logoPath: String? = null,
) {
    val key: String get() = keyOf(kind, id)

    /** What to call it on screen: English, the same everywhere. */
    val displayTitle: String get() = title

    /** Fetched before Megh kept everything it now shows (language, English text). */
    val stale: Boolean get() = originalLanguage == null || detailsVersion < CURRENT_DETAILS

    companion object {
        /** 2: everything in English. 3: with the title's logo. */
        const val CURRENT_DETAILS = 3

        fun keyOf(kind: TitleKind, id: Int) = "${kind.name.lowercase()}:$id"
    }
}

@Serializable
data class EpisodeInfo(
    val season: Int,
    val episode: Int,
    val name: String = "",
    val overview: String = "",
    val stillPath: String? = null,
)

/** One search hit, for matching and for "Wrong match? Choose another". */
@Serializable
data class SearchResult(
    val id: Int,
    @SerialName("title") val movieTitle: String? = null,
    @SerialName("name") val showName: String? = null,
    @SerialName("original_title") val originalMovieTitle: String? = null,
    @SerialName("original_name") val originalShowName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
) {
    val title: String get() = movieTitle ?: showName.orEmpty()
    val originalTitle: String get() = originalMovieTitle ?: originalShowName.orEmpty()
    val year: Int? get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
}

object TmdbImages {
    fun poster(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w342$it" }
    fun backdrop(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w780$it" }
    fun still(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w300$it" }
    fun logo(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w500$it" }
}

// --- Wire formats ---

@Serializable
internal data class SearchPage(val results: List<SearchResult> = emptyList())

@Serializable
internal data class Genre(val name: String)

@Serializable
internal data class CastMember(val name: String)

@Serializable
internal data class Credits(val cast: List<CastMember> = emptyList())

@Serializable
internal data class TranslationData(
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
)

@Serializable
internal data class Translation(
    @SerialName("iso_639_1") val language: String,
    val data: TranslationData = TranslationData(),
)

@Serializable
internal data class Translations(val translations: List<Translation> = emptyList())

@Serializable
internal data class Details(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val credits: Credits = Credits(),
    val translations: Translations = Translations(),
    val images: ImagesWire = ImagesWire(),
)

@Serializable
internal data class ImageWire(
    @SerialName("file_path") val filePath: String,
    @SerialName("iso_639_1") val language: String? = null,
    @SerialName("vote_average") val votes: Double = 0.0,
)

@Serializable
internal data class ImagesWire(val logos: List<ImageWire> = emptyList())

@Serializable
internal data class EpisodeWire(
    @SerialName("season_number") val season: Int,
    @SerialName("episode_number") val episode: Int,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
)

@Serializable
internal data class SeasonWire(val episodes: List<EpisodeWire> = emptyList())
