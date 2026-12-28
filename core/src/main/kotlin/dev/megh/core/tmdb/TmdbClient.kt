package dev.megh.core.tmdb

import dev.megh.core.media.TitleGuess
import dev.megh.core.media.TitleParser
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.abs

/**
 * TMDb's API, read-only, with a v4 Read Access Token. Details come in English
 * with every translation attached, so one call gives both the English and the
 * Telugu title and overview. Blocking: call off the main thread.
 */
class TmdbClient(
    private val http: OkHttpClient,
    private val token: String,
    private val baseUrl: String = "https://api.themoviedb.org/3",
    /** ISO 639-1 language for titles and overviews; English reads the same everywhere. */
    private val preferred: String = "en",
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Throws(IOException::class)
    fun search(kind: TitleKind, query: String, year: Int? = null): List<SearchResult> {
        val url = url(if (kind == TitleKind.MOVIE) "search/movie" else "search/tv") {
            addQueryParameter("query", query)
            addQueryParameter("include_adult", "false")
            if (year != null) addQueryParameter(if (kind == TitleKind.MOVIE) "year" else "first_air_date_year", year.toString())
        }
        return get(url, SearchPage.serializer()).results
    }

    @Throws(IOException::class)
    fun details(kind: TitleKind, id: Int): TitleInfo {
        val url = url("${if (kind == TitleKind.MOVIE) "movie" else "tv"}/$id") {
            addQueryParameter("language", "en-US")
            addQueryParameter("append_to_response", if (kind == TitleKind.MOVIE) "credits,translations,images,videos" else "credits,translations,images")
            // Logos only come back in the languages asked for; null is "no text".
            addQueryParameter("include_image_language", "en,null,te,ta,hi,ml,kn")
        }
        val d = get(url, Details.serializer())
        // English first (Megh is in English), then wordless, then the film's own language; best rated within each.
        val logo = listOf("en", null, d.originalLanguage).firstNotNullOfOrNull { lang ->
            d.images.logos.filter { it.language == lang }.maxByOrNull { it.votes }
        }
        // Another picture than the hero's for Continue watching. Wordless only:
        // the card puts the logo on it, and a picture with the title painted
        // in showed the name twice (Andhrawala).
        val cardBackdrop = d.images.backdrops
            .filter { it.filePath != d.backdropPath && it.language == null }
            .maxByOrNull { it.votes }
        val local = d.translations.translations.firstOrNull { it.language == preferred }?.data
        val localTitle = (local?.title ?: local?.name)?.takeIf { it.isNotBlank() }
            ?: (d.originalTitle ?: d.originalName)?.takeIf { d.originalLanguage == preferred && it.isNotBlank() }
        val english = d.title ?: d.name ?: localTitle.orEmpty()
        return TitleInfo(
            kind = kind,
            id = d.id,
            title = english,
            localTitle = localTitle?.takeIf { it != english },
            year = (d.releaseDate ?: d.firstAirDate)?.take(4)?.toIntOrNull(),
            overview = local?.overview?.takeIf { it.isNotBlank() } ?: d.overview.orEmpty(),
            posterPath = d.posterPath,
            backdropPath = d.backdropPath,
            rating = d.voteAverage?.takeIf { it > 0 },
            runtimeMinutes = d.runtime ?: d.episodeRunTime.firstOrNull(),
            genres = d.genres.map { it.name },
            cast = d.credits.cast.take(8).map { it.name },
            characters = d.credits.cast.take(8).map { it.character.orEmpty() },
            crew = d.credits.crew.filter { it.job in listOf("Director", "Original Music Composer", "Director of Photography", "Screenplay", "Writer") }
                .distinctBy { it.job to it.name }.sortedBy { it.job != "Director" }.take(14),
            featurette = d.videos.results.firstOrNull { it.official && it.site == "YouTube" &&
                it.type in setOf("Behind the Scenes", "Featurette") && it.key.matches(Regex("[a-zA-Z0-9_-]{11}")) }?.key,
            franchise = d.franchise, budget = d.budget, revenue = d.revenue,
            castPhotos = d.credits.cast.take(8).map { it.profilePath },
            originalLanguage = d.originalLanguage,
            detailsVersion = TitleInfo.CURRENT_DETAILS,
            logoPath = logo?.filePath,
            cardBackdropPath = cardBackdrop?.filePath,
            backdropTitled = d.images.backdrops.any { it.filePath == d.backdropPath && it.language != null },
            releaseDate = (if (kind == TitleKind.TV) d.lastAirDate ?: d.firstAirDate else d.releaseDate)?.takeIf { it.isNotBlank() },
        )
    }

    @Throws(IOException::class)
    fun season(showId: Int, season: Int): List<EpisodeInfo> {
        val url = url("tv/$showId/season/$season") { addQueryParameter("language", "en-US") }
        return get(url, SeasonWire.serializer()).episodes.map {
            EpisodeInfo(it.season, it.episode, it.name.orEmpty(), it.overview.orEmpty(), it.stillPath)
        }
    }

    /**
     * The film or show a guess is of, or null when nothing is close enough:
     * those stay personal videos rather than wearing someone else's poster.
     */
    @Throws(IOException::class)
    fun match(guess: TitleGuess): SearchResult? {
        val kind = if (guess is TitleGuess.Episode) TitleKind.TV else TitleKind.MOVIE
        val year = (guess as? TitleGuess.Movie)?.year
        // Telugu titles are spelled many ways in English ("Gaalipatam" is
        // TMDb's "Galipatam"), so each step searches more loosely; whatever is
        // found must still sound like the whole title.
        val simple = TmdbMatching.phonetic(guess.title)
        // "Bigg Boss Telugu" first, so the Telugu show isn't lost among the others.
        val withLanguage = guess.language?.let(TitleParser::languageWord)?.let { "${guess.title} $it" }
        val queries = buildList {
            if (withLanguage != null && kind == TitleKind.TV) add(withLanguage to null)
            if (year != null) add(guess.title to year)
            add(guess.title to null)
            if (simple != TitleParser.normalize(guess.title)) {
                if (year != null) add(simple to year)
                add(simple to null)
            }
            val firstWord = simple.substringBefore(' ')
            if (year != null && firstWord.length >= 4 && firstWord != simple) add(firstWord to year)
        }
        for ((query, y) in queries) {
            val results = search(kind, query, y)
            val candidates = if (kind != TitleKind.TV) results else results.filterNot {
                TitleParser.hostMissing(guess.title, it.title) && TitleParser.hostMissing(guess.title, it.originalTitle)
            }
            TmdbMatching.best(guess.title, year, candidates, guess.language)?.let { return it }
        }
        return null
    }

    private fun url(path: String, query: HttpUrl.Builder.() -> Unit): HttpUrl =
        "$baseUrl/$path".toHttpUrl().newBuilder().apply(query).build()

    private fun <T> get(url: HttpUrl, serializer: KSerializer<T>): T {
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("TMDb HTTP ${response.code}: ${body.take(200)}")
            return json.decodeFromString(serializer, body)
        }
    }
}

/** Picking the right search hit. Pure, so it's unit-tested. */
object TmdbMatching {
    private const val ACCEPT = 0.75

    /** Languages Megh's file names name, and English: dubs between these are everyday. */
    val DUB_LANGUAGES = setOf("te", "ta", "hi", "ml", "kn", "mr", "bn", "en")

    /** Whether a file labelled [fileLanguage] can be a title first made in [titleLanguage]. */
    fun plausible(fileLanguage: String, titleLanguage: String): Boolean =
        titleLanguage == fileLanguage || (fileLanguage in DUB_LANGUAGES && titleLanguage in DUB_LANGUAGES)

    /**
     * [language]: what the file name says (ISO 639-1). A result in that
     * language wins over an equally good one in another, and its name may
     * carry the language ("Bigg Boss Telugu" for a file of "Bigg Boss … Telugu").
     */
    fun best(title: String, year: Int?, results: List<SearchResult>, language: String? = null): SearchResult? {
        val wanted = TitleParser.normalize(title)
        val wantedWithLanguage = language?.let(TitleParser::languageWord)?.let { TitleParser.normalize("$title $it") }
        return results
            .mapIndexedNotNull { rank, result ->
                val yearOff = if (year != null && result.year != null) abs(year - result.year!!) else 0
                if (yearOff > 1) return@mapIndexedNotNull null
                // A file that says "[Telugu]" may be a dub of an Indian or English
                // film, but never of a Chinese one with the same name: better the
                // video's own picture than a stranger's poster.
                if (language != null && result.originalLanguage != null && !plausible(language, result.originalLanguage)) {
                    return@mapIndexedNotNull null
                }
                val similarity = listOfNotNull(wanted, wantedWithLanguage).maxOf { w ->
                    maxOf(similarity(w, result.title), similarity(w, result.originalTitle))
                }
                if (similarity < ACCEPT) return@mapIndexedNotNull null
                // TMDb already orders by relevance; an exact title and year win ties,
                // and so does the language the file is in.
                val sameLanguage = if (language != null && result.originalLanguage == language) 0.2 else 0.0
                val otherLanguage = if (language != null && result.originalLanguage != null && result.originalLanguage != language) 0.1 else 0.0
                val score = similarity - yearOff * 0.05 - rank * 0.01 + sameLanguage - otherLanguage
                result to score
            }
            .maxByOrNull { it.second }
            ?.first
    }

    /** 1 for the same words (as spelled, or as they sound), else the share of words in common. */
    fun similarity(normalizedWanted: String, candidate: String): Double {
        val other = TitleParser.normalize(candidate)
        if (other.isEmpty() || normalizedWanted.isEmpty()) return 0.0
        if (other == normalizedWanted || other.replace(" ", "") == normalizedWanted.replace(" ", "")) return 1.0
        val soundsA = phonetic(normalizedWanted)
        val soundsB = phonetic(other)
        val joinedA = soundsA.replace(" ", "")
        val joinedB = soundsB.replace(" ", "")
        if (joinedA == joinedB) return 1.0
        // One letter different in a long title ("Vaikunthapurramloo", "...ramuloo"): close enough.
        if (minOf(joinedA.length, joinedB.length) >= 8 && 1.0 - editDistance(joinedA, joinedB).toDouble() / maxOf(joinedA.length, joinedB.length) >= 0.88) return 0.9
        val a = soundsA.split(' ').toSet()
        val b = soundsB.split(' ').toSet()
        return (a intersect b).size.toDouble() / (a union b).size
    }

    /**
     * A title as it sounds, so English spellings of Indian titles compare
     * equal: long vowels and doubled letters shortened, aspirated consonants
     * plain ("Srirasthu Subamasthu" and "Srirastu Subhamastu" both become
     * "srirastu subamastu").
     */
    fun phonetic(title: String): String {
        var s = TitleParser.normalize(title)
        for ((from, to) in SOUNDS) s = s.replace(from, to)
        // Doubled letters: "pp" → "p", "aa" → "a".
        return s.replace(Regex("([a-z])\\1+"), "$1")
    }

    /** Levenshtein distance: letters to add, remove or change to turn [a] into [b]. */
    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            }
            previous = current
        }
        return previous[b.length]
    }

    private val SOUNDS = listOf(
        "ee" to "i", "oo" to "u",
        "th" to "t", "dh" to "d", "bh" to "b", "kh" to "k", "gh" to "g", "ph" to "p", "jh" to "j", "sh" to "s",
        "w" to "v", "z" to "j",
    )
}
