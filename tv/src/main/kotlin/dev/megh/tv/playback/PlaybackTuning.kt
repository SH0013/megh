package dev.megh.tv.playback

import android.content.Context
import androidx.core.content.edit
import dev.megh.core.media.Chapter
import dev.megh.tv.settings.parseEnum

/** Media time in milliseconds. A positive delay presents that track later. */
data class PlaybackTuning(
    val audioMs: Int = 0,
    val subtitleMs: Int = 0,
    val speed: Int = 100,
    val fit: VideoFit = VideoFit.FIT,
    val zoom: Int = 110,
) {
    // Audio is ExoPlayer's clock. To delay audio, advance picture and captions together.
    fun videoTimeUs(clock: Long) = clock + audioMs * 1000L
    fun textTimeUs(clock: Long) = videoTimeUs(clock) - subtitleMs * 1000L
}

class TuningStore(context: Context, id: String) {
    private val prefs = context.getSharedPreferences("megh_playback", Context.MODE_PRIVATE)
    private val prefix = "$id."
    fun read() = PlaybackTuning(
        prefs.getInt(prefix + "audio", 0).coerceIn(-3000, 3000),
        prefs.getInt(prefix + "text", 0).coerceIn(-3000, 3000),
        prefs.getInt(prefix + "speed", 100).coerceIn(50, 200),
        parseEnum(prefs.getString(prefix + "fit", null), VideoFit.FIT),
        prefs.getInt(prefix + "zoom", 110).coerceIn(100, 200),
    )
    fun save(value: PlaybackTuning) {
        prefs.edit {
            putInt(prefix + "audio", value.audioMs)
            putInt(prefix + "text", value.subtitleMs)
            putInt(prefix + "speed", value.speed)
            putInt(prefix + "zoom", value.zoom)
            putString(prefix + "fit", value.fit.name)
        }
    }
}

internal data class SkipSegment(val label: String, val endMs: Long)

internal fun skipSegment(chapters: List<Chapter>, position: Long, duration: Long): SkipSegment? {
    val index = chapters.indexOfLast { it.startMs <= position }
    if (index < 0) return null
    val next = chapters.getOrNull(index + 1)?.startMs
    val label = when (chapters[index].name.trim().lowercase()) {
        "intro", "opening", "opening credits", "opening titles", "opening theme", "op" -> "Skip intro"
        "credits", "end credits", "closing credits", "ending", "ending theme", "ed" -> "Skip credits"
        else -> return null
    }
    if (next == null && label == "Skip intro") return null
    val end = next ?: duration
    return SkipSegment(label, end).takeIf { end > position + 1500 && end <= duration }
}

internal fun bitrateLabel(bits: Long): String? = if (bits <= 0) null else
    if (bits < 1_000_000) "${bits / 1000} kb/s" else "%.1f Mb/s".format(bits / 1_000_000.0)
