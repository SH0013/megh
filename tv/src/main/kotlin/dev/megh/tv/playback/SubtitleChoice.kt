package dev.megh.tv.playback

import java.util.Locale

/**
 * Which subtitle track Megh picks on its own. Track labels come from the
 * player ("English", "Telugu, Stereo", mpv's "ENG · subrip"), so languages are
 * matched by name, ISO 639-2 code or ISO 639-1 code as whole words.
 */
object SubtitleChoice {

    /** Whether [label] names the language with ISO 639-1 [code] (e.g. "te"). */
    fun isLanguage(label: String, code: String): Boolean {
        val locale = Locale(code)
        val names = listOf(
            locale.getDisplayLanguage(Locale.ENGLISH),
            runCatching { locale.isO3Language }.getOrDefault(""),
            code,
        ).filter { it.isNotEmpty() }.map { it.lowercase() }.toSet()
        return label.lowercase().split(Regex("[^a-z]+")).any { it in names }
    }

    /**
     * The track "Subtitles: On" switches to: the one chosen last time
     * ([remembered] label), else English, else the first there is.
     */
    fun fallback(tracks: List<TrackOption>, saved: String): TrackOption? {
        val base = saved.replace(Regex(""" \(\d+\)$"""), "")
        return tracks.firstOrNull { it.kind == TrackKind.SUBTITLE && it.label == base }
    }

    fun toTurnOn(tracks: List<TrackOption>, remembered: String?): TrackOption? {
        val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLE && it.id != TrackOption.OFF_ID }
        return subtitles.firstOrNull { it.label == remembered }
            ?: remembered?.let { fallback(subtitles, it) }
            ?: english(subtitles)
            ?: subtitles.firstOrNull()
    }

    /** An English track, preferring a full one over "Forced" (signs and songs only) or "SDH". */
    fun english(tracks: List<TrackOption>): TrackOption? {
        val english = tracks.filter { it.kind == TrackKind.SUBTITLE && it.id != TrackOption.OFF_ID && isLanguage(it.label, "en") }
        return english.firstOrNull { !it.label.contains("forced", ignoreCase = true) && !it.label.contains("sdh", ignoreCase = true) }
            ?: english.firstOrNull { !it.label.contains("forced", ignoreCase = true) }
            ?: english.firstOrNull()
    }

    /**
     * English subtitles start on for a title in another language than the
     * viewer's ([home], e.g. "te"), unless the audio playing is in [home]
     * (a dub). Unknown titles (personal videos) are left alone.
     */
    fun wantsEnglish(originalLanguage: String?, home: String, audioLabel: String?): Boolean =
        !originalLanguage.isNullOrBlank() &&
            originalLanguage != home &&
            (audioLabel == null || !isLanguage(audioLabel, home))
}
