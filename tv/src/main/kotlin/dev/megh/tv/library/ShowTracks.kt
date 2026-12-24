package dev.megh.tv.library

import android.content.Context

/**
 * The audio and subtitles last chosen for each show (by TMDb key, e.g.
 * "tv:1421"), so a choice made in one episode carries on to the next. A
 * season-specific subtitle choice takes precedence over older per-file labels.
 */
class ShowTracks(context: Context) {
    private val prefs = context.getSharedPreferences("megh_show_tracks", Context.MODE_PRIVATE)

    fun audio(showKey: String): String? = prefs.getString("$showKey:audio", null)

    fun subtitle(showKey: String): String? = prefs.getString("$showKey:subtitle", null)

    fun seasonSubtitle(showKey: String, season: Int?): String? =
        season?.let { subtitle("$showKey:season:$it") }

    fun save(showKey: String, audio: String?, subtitle: String?, season: Int? = null) {
        val scope = if (season == null) showKey else "$showKey:season:$season"
        prefs.edit().apply {
            audio?.let { putString("$showKey:audio", it) }
            subtitle?.let { putString("$scope:subtitle", it) }
        }.apply()
    }
}
