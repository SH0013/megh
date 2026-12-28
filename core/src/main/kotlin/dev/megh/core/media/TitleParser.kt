package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels

/** What a video file is probably of, worked out from its name and folder. */
sealed interface TitleGuess {
    /** Same for every file of the same title, so each title is looked up once. */
    val key: String
    val title: String

    /**
     * The language the name says it's in (ISO 639-1), e.g. "te" for "Bigg
     * Boss Telugu S08E01": tells the Telugu show from the Tamil one.
     */
    val language: String?

    data class Movie(override val title: String, val year: Int?, override val language: String? = null) : TitleGuess {
        override val key: String get() = "m:${TitleParser.normalize(title)}:${year ?: ""}:${language.orEmpty()}"
    }

    data class Episode(override val title: String, val season: Int, val episode: Int, override val language: String? = null) : TitleGuess {
        override val key: String get() = "tv:${TitleParser.normalize(title)}:${language.orEmpty()}"
    }
}

/**
 * File names to titles: "Tholi Prema (2018) Telugu WEB-DL 1080p.mkv" is the
 * film Tholi Prema from 2018, "Breaking.Bad.S02E05.720p.mkv" is episode 5 of
 * season 2. Phone recordings and screen captures are nobody's film: null.
 */
object TitleParser {

    fun guess(file: DriveFile, folderNames: Map<String, String> = emptyMap()): TitleGuess? {
        if (!file.isVideo) return null
        val base = MediaLabels.baseName(file)
        if (PERSONAL.containsMatchIn(base)) return null
        val folder = file.parents?.firstOrNull()?.let(folderNames::get)
        val language = languageIn(base) ?: folder?.let(::languageIn)

        episode(base, folder)?.let { return it.copy(language = language) }

        val cleaned = MediaLabels.title(file)
        val year = YEAR_SUFFIX.find(cleaned)
        val title = tidy(if (year != null) cleaned.substring(0, year.range.first) else cleaned)
        if (title.length < 2 || title.all { it.isDigit() || !it.isLetterOrDigit() }) return null
        return TitleGuess.Movie(title, year?.groupValues?.get(1)?.toInt(), language)
    }

    /** The first language word in a name ("Telugu", "Tamil"…), as an ISO code. */
    fun languageIn(name: String): String? =
        LANGUAGE_WORD.find(name)?.groupValues?.get(1)?.lowercase()?.let(LANGUAGES::get)

    /** Every language word in a name, in order, as ISO codes ("Telugu + Hindi" → te, hi). */
    fun languagesIn(name: String): List<String> =
        LANGUAGE_WORD.findAll(name).mapNotNull { LANGUAGES[it.groupValues[1].lowercase()] }.distinct().toList()

    /** "te" → "Telugu", for searching "Bigg Boss Telugu". */
    fun languageWord(code: String): String? =
        LANGUAGES.entries.firstOrNull { it.value == code }?.key?.replaceFirstChar { it.uppercase() }

    private val LANGUAGES = mapOf(
        "telugu" to "te", "tamil" to "ta", "hindi" to "hi", "malayalam" to "ml",
        "kannada" to "kn", "marathi" to "mr", "bengali" to "bn", "english" to "en",
    )
    private val LANGUAGE_WORD = Regex("""\b(Telugu|Tamil|Hindi|Malayalam|Kannada|Marathi|Bengali|English)\b""", RegexOption.IGNORE_CASE)

    private fun episode(base: String, folder: String?): TitleGuess.Episode? {
        val spaced = if (!base.contains(' ')) base.replace('.', ' ').replace('_', ' ') else base
        val match = SEASON_EPISODE.find(spaced) ?: CROSS.find(spaced)
        val (show, season, episode) = when {
            match != null -> Triple(spaced.substring(0, match.range.first), match.groupValues[1].toInt(), match.groupValues[2].toInt())
            else -> {
                // "Episode 4.mkv" inside "Show Name Season 2" or "Show Name".
                val only = EPISODE_ONLY.find(spaced) ?: return null
                val folderSeason = folder?.let { FOLDER_SEASON.find(it)?.groupValues?.get(1)?.toInt() } ?: 1
                Triple(spaced.substring(0, only.range.first), folderSeason, only.groupValues[1].toInt())
            }
        }
        // "Show 2019 S01E01": the year is the release's; a folder's "Scam 1992" is the title.
        val name = tidy(show, stripYear = true).ifEmpty { folder?.let { tidy(FOLDER_SEASON.replace(it, "")) }.orEmpty() }
        if (name.length < 2) return null
        return TitleGuess.Episode(name, season, episode)
    }

    /** A host name distinguishes shows that otherwise have nearly identical names. */
    fun hostMissing(title: String, candidate: String): Boolean {
        val host = normalize(title).substringAfterLast(" with ", "")
        return host.isNotBlank() && !(" " + normalize(candidate) + " ").contains(" $host ")
    }

    /** Lowercase letters and digits only, any script: for comparing titles. */
    fun normalize(title: String): String =
        title.lowercase()
            .replace('&', ' ')
            .filter { it.isLetterOrDigit() || it.isWhitespace() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK }
            .split(Regex("\\s+")).filter { it.isNotEmpty() && it !in ARTICLES }
            .joinToString(" ")

    /** Strips brackets, language tags and separators, and optionally a trailing year. */
    private fun tidy(raw: String, stripYear: Boolean = false): String {
        var name = raw.replace(Regex("[\\[(][^\\])]*[\\])]"), " ")
        name = name.replace('.', ' ').replace('_', ' ')
        name = name.replace(LANGUAGE_TAIL, "")
        if (stripYear) name = name.replace(Regex("\\s+(?:19|20)\\d{2}\\s*$"), "")
        return name.replace(Regex("\\s+"), " ").trim().trim('-', ' ', ':')
    }

    private val YEAR_SUFFIX = Regex("""\s*\(((?:19|20)\d{2})\)\s*$""")
    private val SEASON_EPISODE = Regex("""\bS(\d{1,2})\s?[-.]?\s?E(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val CROSS = Regex("""\b(\d{1,2})x(\d{2,3})\b""")
    private val EPISODE_ONLY = Regex("""\b(?:Episode|Ep|E)\s?[-.]?\s?(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val FOLDER_SEASON = Regex("""(?:Season|S)\s?(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val LANGUAGE_TAIL = Regex(
        """(?:\s+(?:Telugu|Tamil|Hindi|Malayalam|Kannada|English|Dual\s?Audio|Multi|Uncut|Remastered|HQ|Org|Original))+\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /** Camera and screen recordings, messaging app saves. */
    private val PERSONAL = Regex(
        """^(?:VID|IMG|PXL|MVI|MOV|DSC|GOPR|GH\d)[_-]?\d|^\d{8}[_-]\d{6}|Screen ?Record|WhatsApp|^video[_-]?\d|^\d+$""",
        RegexOption.IGNORE_CASE,
    )

    private val ARTICLES = setOf("the", "a", "an")
}
