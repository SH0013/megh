package dev.megh.tv.ui

import android.view.KeyEvent

internal fun requestedPlayback(keyCode: Int, playing: Boolean): Boolean = when (keyCode) {
    KeyEvent.KEYCODE_MEDIA_PLAY -> true
    KeyEvent.KEYCODE_MEDIA_PAUSE -> false
    else -> !playing
}

/** The buttons under the player's bar. */
enum class PlayerButton { SUBTITLES, AUDIO, VIDEO_FIT, CHAPTERS, SETTINGS }

/** Only show available actions. Playlist navigation lives in Settings and on media keys. */
object PlayerButtons {
    fun of(
        audioCount: Int, hasSubtitles: Boolean, mpv: Boolean,
        chapters: Int,
    ): List<PlayerButton> = buildList {
        if (hasSubtitles) add(PlayerButton.SUBTITLES)
        if (audioCount > 0 || mpv) add(PlayerButton.AUDIO)
        add(PlayerButton.VIDEO_FIT)
        if (chapters >= 2) add(PlayerButton.CHAPTERS)
        add(PlayerButton.SETTINGS)
    }
}

internal fun episodeLine(label: String, name: String?): String {
    val match = Regex("""S(\d+)\s*E(\d+)""", RegexOption.IGNORE_CASE).matchEntire(label)
    val number = match?.let { "S${it.groupValues[1].toInt()} · E${it.groupValues[2].toInt()}" } ?: label
    return if (name.isNullOrBlank()) number else "$number   $name"
}
