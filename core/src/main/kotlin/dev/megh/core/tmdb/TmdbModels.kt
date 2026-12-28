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
    /**
     * A second backdrop for Continue watching cards, so a card never repeats
     * the picture the hero above it shows. Null when TMDb has only one.
     */
    val cardBackdropPath: String? = null,
    /** The main backdrop has the title painted in (TMDb gives it a language). */
    val backdropTitled: Boolean = false,
    /**
     * "2025-09-25": a film's release, or a show's latest episode (so a new
     * season counts as new). For New releases; null for older details.
     */
    val releaseDate: String? = null,
    /** Each of [cast]'s TMDb portrait, in the same order; null where TMDb has none. Empty before details 7. */
    val castPhotos: List<String?> = emptyList(),
    val characters: List<String> = emptyList(),
    val crew: List<Credit> = emptyList(),
    val franchise: Franchise? = null,
    val featurette: String? = null,
    val budget: Long? = null,
    val revenue: Long? = null,
) {
    /** The portrait of [cast]'s member [index], if TMDb has one. */
    fun castPhoto(index: Int): String? = castPhotos.getOrNull(index)

    val key: String get() = keyOf(kind, id)

    /** What to call it on screen: English, the same everywhere. */
    val displayTitle: String get() = title

    val directors get() = crew.filter { it.job == "Director" }
    val people get() = (cast + crew.map { it.name }).distinct()
    /** Fetched before Megh kept everything it now shows (language, English text). */
    val stale: Boolean get() = originalLanguage == null || detailsVersion < (if (kind == TitleKind.TV) 7 else CURRENT_DETAILS)

    companion object {
        /** 2: everything in English. 3: the title's logo. 5: a wordless card backdrop. 6: the release date. 7: cast portraits. */
        const val CURRENT_DETAILS = 8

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
    /** For art across (nearly) the whole 1920-pixel screen: w780 there is blown up 2.4× and looks soft. */
    fun backdropLarge(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w1280$it" }
    /** A poster sharp enough to stand in for a missing backdrop at full height. */
    fun posterLarge(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w780$it" }
    fun still(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w300$it" }
    fun logo(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w500$it" }
    /** A logo small enough for a card's foot (about 160 dp wide), half the bytes of [logo]. */
    fun logoCard(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w300$it" }
    /** A cast portrait (2:3), sharp in a round frame up to about 120 dp on the 4K screen. */
    fun profile(path: String?): String? = path?.let { "https://image.tmdb.org/t/p/w185$it" }
}

// --- Wire formats ---

@Serializable
internal data class SearchPage(val results: List<SearchResult> = emptyList())

@Serializable
internal data class Genre(val name: String)

@Serializable
data class Credit(val name: String, val job: String, val id: Int = 0, @SerialName("profile_path") val photo: String? = null)

@Serializable
data class Franchise(val id: Int, val name: String)

@Serializable
internal data class CastMember(val name: String, val character: String? = null, @SerialName("profile_path") val profilePath: String? = null)

@Serializable
internal data class Credits(val cast: List<CastMember> = emptyList(), val crew: List<Credit> = emptyList())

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
internal data class VideoClip(val site: String = "", val key: String = "", val type: String = "", val official: Boolean = false)

@Serializable
internal data class Videos(val results: List<VideoClip> = emptyList())

@Serializable
internal data class Details(
    val videos: Videos = Videos(),
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<Genre> = emptyList(),
    @SerialName("belongs_to_collection") val franchise: Franchise? = null,
    val budget: Long? = null,
    val revenue: Long? = null,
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
internal data class ImagesWire(
    val logos: List<ImageWire> = emptyList(),
    val backdrops: List<ImageWire> = emptyList(),
)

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
