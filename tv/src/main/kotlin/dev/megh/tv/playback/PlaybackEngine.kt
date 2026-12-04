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

    fun togglePause()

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
