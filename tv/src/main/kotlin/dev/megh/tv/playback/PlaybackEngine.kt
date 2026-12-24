package dev.megh.tv.playback

import android.view.View
import dev.megh.tv.settings.SubtitleStyle

enum class Backend { MEDIA3, MPV }

enum class TrackKind { AUDIO, SUBTITLE }

/** One selectable audio or subtitle track, in a backend-neutral form. */
data class TrackOption(
    val kind: TrackKind,
    /** Backend-specific handle; [OFF_ID] means "subtitles off". */
    val id: String,
    val label: String,
    val selected: Boolean,
) {
    companion object {
        const val OFF_ID = "off"
    }
}

/** Keep the first label compatible with old saves and number duplicates within each track kind. */
fun distinctTracks(options: List<TrackOption>): List<TrackOption> {
    val seen = mutableMapOf<Pair<TrackKind, String>, Int>()
    return options.map { option ->
        val key = option.kind to option.label
        val n = (seen[key] ?: 0) + 1
        seen[key] = n
        if (n == 1) option else option.copy(label = "${option.label} ($n)")
    }
}

enum class VideoFit(val label: String, val explanation: String) {
    FIT("Fit", "Show the entire picture in its original proportions"),
    ZOOM("Zoom", "Crop to fill, including widescreen films in a 16:9 frame"),
    STRETCH("Stretch", "Fill the screen by changing the proportions"),
    FILL("Fill", "Crop to the screen edges without extra zoom"),
    CUSTOM("Custom zoom", "Adjust magnification in Settings"),
}

/**
 * Both engines already crop a scope file to fill. When the encoded frame is
 * itself screen-shaped, that operation does nothing, even if the black bars
 * are part of the pixels. Crop a typical 2.40:1 cinema picture in that case.
 */
internal fun VideoFit.extraZoom(videoAspect: Float, screenAspect: Float): Float {
    if (this != VideoFit.ZOOM || videoAspect <= 0f || screenAspect <= 0f) return 1f
    return if (kotlin.math.abs(videoAspect / screenAspect - 1f) < 0.05f) 1.35f else 1f
}

/**
 * The player surface PlayerActivity drives. Two implementations:
 * [Media3Engine] (hardware decoders, HDR/DV, passthrough — the default) and
 * [MpvEngine] (libmpv + FFmpeg + libass — the fallback for everything else).
 * All methods are called on the main thread; listener callbacks arrive there.
 */
interface PlaybackEngine {
    val backend: Backend

    /** The view to show; the activity adds it to its container. */
    val view: View

    var listener: Listener?

    /** Opens the Drive file paused; [Listener.onReady] fires once it is open. */
    fun load(fileId: String, startPositionMs: Long)

    fun play()

    fun pause()

    fun setVideoFit(mode: VideoFit)

    fun applyTuning(value: PlaybackTuning)

    /** Current decoder formats, when reported by the backend. */
    fun technicalInfo(): List<String>

    fun seekBy(deltaMs: Long)

    fun seekTo(positionMs: Long)

    fun positionMs(): Long

    /** 0 until known. */
    fun durationMs(): Long

    fun isPlaying(): Boolean

    /** Waiting for data rather than playing. */
    fun isBuffering(): Boolean

    fun tracks(): List<TrackOption>

    fun select(track: TrackOption)

    /** Takes effect immediately, including on subtitles already showing. */
    fun setSubtitleStyle(style: SubtitleStyle)

    fun release()

    /** The controls are over the bottom of the picture: subtitles should clear them. */
    fun setControlsShown(shown: Boolean) = Unit

    interface Listener {
        /**
         * The file is open and its tracks are known. Media3 reports what it
         * found so the caller can hand off to mpv before playback starts; mpv
         * passes null.
         */
        fun onReady(probe: ProbeReport?)

        fun onTracksChanged()

        fun onError(message: String, category: ErrorCategory, positionMs: Long)

        fun onEnded()

        /** The first picture is on screen: the loading screen can go. */
        fun onFirstFrame() = Unit

        /** The video's frame rate, once known, so the TV can switch to match it. */
        fun onVideoFrameRate(fps: Float) = Unit
    }
}
