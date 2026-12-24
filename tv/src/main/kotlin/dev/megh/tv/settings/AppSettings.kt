package dev.megh.tv.settings

import android.content.Context
import dev.megh.core.drive.DriveFile
import dev.megh.core.media.Title
import dev.megh.core.media.WatchEntry
import dev.megh.core.media.Decade
import dev.megh.core.media.LibraryFilter
import dev.megh.core.media.SortOrder
import dev.megh.core.media.WatchFilter

enum class SubtitleSize(val label: String, val fraction: Float, val mpvFontSize: Int) {
    SMALL("Small", 0.042f, 30),
    MEDIUM("Medium", 0.053f, 38),
    LARGE("Large", 0.067f, 48),
    EXTRA_LARGE("Extra large", 0.085f, 61),
}

enum class SubtitleColor(val label: String, val argb: Long) {
    WHITE("White", 0xFFFFFFFF),
    YELLOW("Yellow", 0xFFFFE600),
    CYAN("Cyan", 0xFF00E5FF),
    GREEN("Green", 0xFF6CFF6C),
}

enum class SubtitleWeight(val label: String) { REGULAR("Regular"), BOLD("Bold") }
enum class SubtitleOutline(val label: String, val width: Float) {
    NONE("Off", 0f), THIN("Thin", 1.5f), MEDIUM("Medium", 3f), THICK("Thick", 4f)
}
enum class SubtitleShadow(val label: String, val offset: Int) {
    NONE("Off", 0), SOFT("Soft", 2), STRONG("Strong", 4)
}

enum class SubtitleBackground(val label: String) {
    NONE("Transparent"),
    BLACK("Solid black"),
}

/** Below the picture keeps the image clear; falls back to low on screen if there's no room. */
enum class SubtitlePosition(val label: String) {
    BELOW_PICTURE("Below the picture"),
    ON_PICTURE("On the picture"),
}

data class SubtitleStyle(
    val size: SubtitleSize = SubtitleSize.MEDIUM,
    val color: SubtitleColor = SubtitleColor.WHITE,
    val background: SubtitleBackground = SubtitleBackground.NONE,
    val position: SubtitlePosition = SubtitlePosition.ON_PICTURE,
    val weight: SubtitleWeight = SubtitleWeight.BOLD,
    val outline: SubtitleOutline = SubtitleOutline.THIN,
    val shadow: SubtitleShadow = SubtitleShadow.SOFT,
    val overrideStyle: Boolean = true,
) {
    fun mpvOptions(): Map<String, String> {
        val solid = background == SubtitleBackground.BLACK
        return mapOf(
            "sub-ass-override" to if (overrideStyle) "strip" else "no",
            "sub-bold" to if (weight == SubtitleWeight.BOLD) "yes" else "no",
            "sub-font-size" to size.mpvFontSize.toString(),
            "sub-color" to "#%08X".format(color.argb),
            "sub-border-style" to if (solid) "background-box" else "outline-and-shadow",
            "sub-back-color" to if (solid) "#FF000000" else if (shadow == SubtitleShadow.NONE) "#00000000" else "#AA000000",
            "sub-border-color" to "#FF000000",
            "sub-border-size" to if (solid) "0" else outline.width.toString(),
            "sub-shadow-offset" to if (solid) "0" else shadow.offset.toString(),
            // mpv's own placement into real bars (bars baked into the frame are not detected).
            "sub-use-margins" to if (position == SubtitlePosition.BELOW_PICTURE) "yes" else "no",
        )
    }
}

/** The next value, wrapping round: each settings row steps through its choices. */
inline fun <reified T : Enum<T>> T.next(): T {
    val all = enumValues<T>()
    return all[(ordinal + 1) % all.size]
}

/** An enum saved by name; anything unknown (e.g. from a newer version) gives [default]. */
inline fun <reified T : Enum<T>> parseEnum(name: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default

/** Device-wide viewing preferences. Small and read on the main thread. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("megh_ui", Context.MODE_PRIVATE)

    // Drive IDs are stable across sorting and unique across accounts. A shared file
    // appears only once in LibrarySnapshot.combine, even if several accounts own it.
    fun rememberMovieCopy(film: Title.Film, file: DriveFile) {
        prefs.edit().putString("movieCopy.${film.info.key}", file.id).apply()
    }

    fun movieCopy(film: Title.Film, watch: Map<String, WatchEntry>, explicitId: String? = null): DriveFile {
        val saved = prefs.getString("movieCopy.${film.info.key}", null)
        return film.files.firstOrNull { it.id == explicitId }
            ?: film.files.firstOrNull { it.id == saved }
            ?: film.files.filter { watch[it.id]?.resumable == true }.maxByOrNull { watch.getValue(it.id).updatedAt }
            ?: film.files.first()
    }

    var subtitleStyle: SubtitleStyle
        get() = SubtitleStyle(
            parseEnum(prefs.getString(KEY_SUB_SIZE, null), SubtitleSize.MEDIUM),
            parseEnum(prefs.getString(KEY_SUB_COLOR, null), SubtitleColor.WHITE),
            parseEnum(prefs.getString(KEY_SUB_BACKGROUND, null), SubtitleBackground.NONE),
            parseEnum(prefs.getString(KEY_SUB_POSITION, null), SubtitlePosition.ON_PICTURE),
            parseEnum(prefs.getString(KEY_SUB_WEIGHT, null), SubtitleWeight.BOLD),
            parseEnum(prefs.getString(KEY_SUB_OUTLINE, null), SubtitleOutline.THIN),
            parseEnum(prefs.getString(KEY_SUB_SHADOW, null), SubtitleShadow.SOFT),
            prefs.getBoolean(KEY_SUB_OVERRIDE, true),
        )
        set(value) = prefs.edit()
            .putString(KEY_SUB_SIZE, value.size.name)
            .putString(KEY_SUB_COLOR, value.color.name)
            .putString(KEY_SUB_BACKGROUND, value.background.name)
            .putString(KEY_SUB_POSITION, value.position.name)
            .putString(KEY_SUB_WEIGHT, value.weight.name)
            .putString(KEY_SUB_OUTLINE, value.outline.name)
            .putString(KEY_SUB_SHADOW, value.shadow.name)
            .putBoolean(KEY_SUB_OVERRIDE, value.overrideStyle)
            .apply()

    /**
     * Audio language to start in when a file has several (ISO 639-1, e.g.
     * "te"); null keeps the file's own default. A choice made for a file wins.
     */
    var audioLanguage: String?
        get() = prefs.getString(KEY_AUDIO_LANGUAGE, null)
        set(value) = prefs.edit().putString(KEY_AUDIO_LANGUAGE, value).apply()

    /**
     * Switch the TV to the video's frame rate while it plays: smoother pans,
     * but the TV goes black for a couple of seconds at the start and the end,
     * as it renegotiates HDMI. Off by default, as on Netflix; a new key, so
     * the old default (on) doesn't carry over.
     */
    var matchFrameRate: Boolean
        get() = prefs.getBoolean(KEY_MATCH_FRAME_RATE, false)
        set(value) = prefs.edit().putBoolean(KEY_MATCH_FRAME_RATE, value).apply()

    /** English subtitles start on for films and shows in another language than the audio language (Telugu if unset). */
    var autoplayNext: Boolean
        get() = prefs.getBoolean("autoplay_next", true)
        set(value) = prefs.edit().putBoolean("autoplay_next", value).apply()

    var englishSubtitles: Boolean
        get() = prefs.getBoolean(KEY_ENGLISH_SUBTITLES, true)
        set(value) = prefs.edit().putBoolean(KEY_ENGLISH_SUBTITLES, value).apply()

    /** The last few searches, newest first. */
    var recentSearches: List<String>
        get() = prefs.getString(KEY_RECENT_SEARCHES, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        set(value) = prefs.edit().putString(KEY_RECENT_SEARCHES, value.joinToString("\n")).apply()

    var saveSearches: Boolean
        get() = prefs.getBoolean("saveSearches", true)
        set(value) {
            prefs.edit().putBoolean("saveSearches", value).apply()
            if (!value) recentSearches = emptyList()
        }

    fun addRecentSearch(query: String) {
        if (!saveSearches || query.isBlank()) return
        recentSearches = (listOf(query) + recentSearches.filterNot { it.equals(query, ignoreCase = true) }).take(8)
    }

    /** Sort and filters chosen on a Movies or TV Shows tab ([tab] names it), kept between visits. */
    fun libraryFilter(tab: String): LibraryFilter = LibraryFilter(
        sort = parseEnum(prefs.getString("$tab.sort", null), SortOrder.TITLE),
        genre = prefs.getString("$tab.genre", null),
        language = prefs.getString("$tab.language", null),
        decade = parseEnum(prefs.getString("$tab.decade", null), Decade.ALL),
        watch = parseEnum(prefs.getString("$tab.watch", null), WatchFilter.ALL),
    )

    fun setLibraryFilter(tab: String, filter: LibraryFilter) {
        prefs.edit()
            .putString("$tab.sort", filter.sort.name)
            .putString("$tab.genre", filter.genre)
            .putString("$tab.language", filter.language)
            .putString("$tab.decade", filter.decade.name)
            .putString("$tab.watch", filter.watch.name)
            .apply()
    }

    companion object {
        /** The audio choices offered, in order; null is "as the file has it". */
        val AUDIO_LANGUAGES = listOf(null, "te", "ta", "hi", "en", "ml", "kn")

        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_AUDIO_LANGUAGE = "audio_language"
        private const val KEY_MATCH_FRAME_RATE = "match_frame_rate_v2"
        private const val KEY_ENGLISH_SUBTITLES = "english_subtitles"
        private const val KEY_SUB_WEIGHT = "subtitle_weight"
        private const val KEY_SUB_OUTLINE = "subtitle_outline"
        private const val KEY_SUB_SHADOW = "subtitle_shadow"
        private const val KEY_SUB_OVERRIDE = "subtitle_override"
        private const val KEY_SUB_SIZE = "subtitle_size"
        private const val KEY_SUB_COLOR = "subtitle_color"
        private const val KEY_SUB_BACKGROUND = "subtitle_background"
        private const val KEY_SUB_POSITION = "subtitle_position"
    }
}
