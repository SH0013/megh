package dev.megh.tv.library

import android.content.Context

/**
 * The audio and subtitles last chosen for each show (by TMDb key, e.g.
 * "tv:1421"), so a choice made in one episode carries on to the next. A
 * file's own choice, when it has one, still wins.
 */
class ShowTracks(context: Context) {
    private val prefs = context.getSharedPreferences("megh_show_tracks", Context.MODE_PRIVATE)

    fun audio(showKey: String): String? = prefs.getString("$showKey:audio", null)

    fun subtitle(showKey: String): String? = prefs.getString("$showKey:subtitle", null)

    fun save(showKey: String, audio: String?, subtitle: String?) {
        prefs.edit().apply {
            audio?.let { putString("$showKey:audio", it) }
            subtitle?.let { putString("$showKey:subtitle", it) }
        }.apply()
    }
}
