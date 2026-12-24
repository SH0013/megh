package dev.megh.tv.playback

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import dev.jdtech.mpv.MPVLib
import dev.megh.tv.settings.SubtitleStyle
import java.io.File

/**
 * libmpv backend: FFmpeg demuxers and decoders for what Media3 can't play
 * (WMV/ASF, FLV, RealMedia, VC-1, MPEG-2 without a hardware decoder, …) and
 * libass for fully styled ASS/SSA subtitles.
 *
 * Streams through [DriveStreamProxy], which owns Drive auth. Video is decoded
 * by MediaCodec when the device can (direct, then copy-back), else in
 * software.
 */
class MpvEngine(
    context: Context,
    private val proxy: DriveStreamProxy,
) : PlaybackEngine, MPVLib.EventObserver, MPVLib.LogObserver, SurfaceHolder.Callback {

    override val backend = Backend.MPV
    override var listener: PlaybackEngine.Listener? = null

    private val surfaceView = SurfaceView(context)
    override val view: View get() = surfaceView

    private val main = Handler(Looper.getMainLooper())
    private val mpv: MPVLib = MPVLib.create(context)
        ?: error("libmpv failed to initialize")

    private var surfaceReady = false
    private var pendingUrl: String? = null
    private var loaded = false
    private var released = false

    // Written on mpv's event thread, read on main.
    @Volatile private var timePosSec = 0.0
    @Volatile private var durationSec = 0.0
    @Volatile private var paused = true
    @Volatile private var lastError: String? = null

    init {
        val fonts = ensureSubtitleFont(context)
        with(mpv) {
            setOptionString("profile", "fast")
            setOptionString("vo", "gpu")
            setOptionString("gpu-context", "android")
            setOptionString("opengl-es", "yes")
            setOptionString("hwdec", "mediacodec,mediacodec-copy")
            setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
            setOptionString("ao", "audiotrack,opensles")
            setOptionString("force-window", "no")
            setOptionString("idle", "yes")
            setOptionString("input-default-bindings", "no")
            // Controls are Megh's own overlay, shared with Media3.
            setOptionString("osd-level", "0")
            setOptionString("user-agent", Media3Engine.USER_AGENT)
            setOptionString("network-timeout", "30")
            // TV sticks have 1–2 GB RAM: bound the read-ahead cache.
            setOptionString("cache", "yes")
            setOptionString("demuxer-max-bytes", "64MiB")
            setOptionString("demuxer-max-back-bytes", "16MiB")
            if (fonts != null) {
                // mpv uses <config-dir>/subfont.ttf as libass's default font.
                setOptionString("config-dir", fonts.parent!!)
            }
            // Subtitles only when chosen: no falling back to the file's
            // default-flagged track. Forced tracks still show (subs-fallback-forced).
            setOptionString("subs-fallback", "no")
            // Start paused: PlayerActivity calls play() from onReady, like Media3.
            setOptionString("pause", "yes")
            init()
            addObserver(this@MpvEngine)
            addLogObserver(this@MpvEngine)
            observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            observeProperty("track-list", MPVLib.MpvFormat.MPV_FORMAT_NONE)
        }
        surfaceView.holder.addCallback(this)
    }

    override fun load(fileId: String, startPositionMs: Long) {
        loaded = false
        lastError = null
        mpv.setOptionString("start", if (startPositionMs > 0) "${startPositionMs / 1000.0}" else "none")
        val url = proxy.urlFor(fileId)
        if (surfaceReady) mpv.command(arrayOf("loadfile", url)) else pendingUrl = url
    }

    override fun play() {
        mpv.setPropertyBoolean("pause", false)
    }

    override fun pause() {
        mpv.setPropertyBoolean("pause", true)
    }

    private var tuning = PlaybackTuning()

    override fun applyTuning(value: PlaybackTuning) {
        tuning = value
        mpv.setPropertyString("audio-delay", (value.audioMs / 1000.0).toString())
        mpv.setPropertyString("sub-delay", (value.subtitleMs / 1000.0).toString())
        mpv.setPropertyString("speed", (value.speed / 100.0).toString())
        setVideoFit(value.fit)
    }

    override fun technicalInfo() = listOfNotNull(
        mpv.getPropertyString("video-format"),
        mpv.getPropertyString("video-params/w")?.let { "$it × ${mpv.getPropertyString("video-params/h")}" },
        mpv.getPropertyString("audio-codec-name"),
        mpv.getPropertyString("video-bitrate")?.toDoubleOrNull()?.let { bitrateLabel(it.toLong()) },
    )

    private var videoFit = VideoFit.FIT

    override fun setVideoFit(mode: VideoFit) {
        videoFit = mode
        mpv.setPropertyBoolean("keepaspect", mode != VideoFit.STRETCH)
        mpv.setPropertyString("panscan", if (mode == VideoFit.ZOOM || mode == VideoFit.FILL) "1" else "0")
        if (loaded && surfaceView.height > 0) {
            val aspect = mpv.getPropertyString("video-params/aspect")?.toFloatOrNull() ?: 0f
            val factor = if (mode == VideoFit.CUSTOM) tuning.zoom / 100f else mode.extraZoom(aspect, surfaceView.width.toFloat() / surfaceView.height)
            mpv.setPropertyString("video-zoom", kotlin.math.log2(factor).toString())
        }
    }

    override fun seekBy(deltaMs: Long) {
        mpv.command(arrayOf("seek", "${deltaMs / 1000.0}", "relative"))
    }

    override fun seekTo(positionMs: Long) {
        mpv.command(arrayOf("seek", "${positionMs / 1000.0}", "absolute"))
    }

    override fun positionMs(): Long = (timePosSec * 1000).toLong()

    override fun durationMs(): Long = (durationSec * 1000).toLong()

    override fun isPlaying(): Boolean = !paused

    override fun isBuffering(): Boolean = !loaded || mpv.getPropertyString("paused-for-cache") == "yes"

    override fun tracks(): List<TrackOption> {
        val options = mutableListOf<TrackOption>()
        var subSelected = false
        val count = mpv.getPropertyInt("track-list/count") ?: 0
        for (i in 0 until count) {
            val kind = when (mpv.getPropertyString("track-list/$i/type")) {
                "audio" -> TrackKind.AUDIO
                "sub" -> TrackKind.SUBTITLE
                else -> continue
            }
            val id = mpv.getPropertyInt("track-list/$i/id") ?: continue
            val selected = mpv.getPropertyBoolean("track-list/$i/selected") == true
            if (kind == TrackKind.SUBTITLE && selected) subSelected = true
            val channels = mpv.getPropertyInt("track-list/$i/demux-channel-count")
            val label = if (kind == TrackKind.AUDIO) {
                // Format only, never the track's title: that's where release groups put their tags.
                dev.megh.core.drive.AudioLabel.of(
                    mpv.getPropertyString("track-list/$i/lang"),
                    mpv.getPropertyString("track-list/$i/codec"),
                    channels,
                )
            } else {
                listOfNotNull(
                    mpv.getPropertyString("track-list/$i/lang")?.uppercase(),
                    mpv.getPropertyString("track-list/$i/title"),
                    mpv.getPropertyString("track-list/$i/codec"),
                ).distinct().joinToString(" · ").ifEmpty { "Track $id" }
            }
            options += TrackOption(kind, id.toString(), label, selected)
        }
        if (options.any { it.kind == TrackKind.SUBTITLE }) {
            options += TrackOption(TrackKind.SUBTITLE, TrackOption.OFF_ID, "Off", !subSelected)
        }
        return distinctTracks(options)
    }

    override fun select(track: TrackOption) {
        val property = if (track.kind == TrackKind.AUDIO) "aid" else "sid"
        mpv.setPropertyString(property, if (track.id == TrackOption.OFF_ID) "no" else track.id)
    }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        style.mpvOptions().forEach { (key, value) -> mpv.setPropertyString(key, value) }
    }

    override fun release() {
        if (released) return
        released = true
        listener = null
        surfaceView.holder.removeCallback(this)
        mpv.removeObserver(this)
        mpv.removeLogObserver(this)
        mpv.destroy()
    }

    // --- Surface: mpv renders with OpenGL ES into the SurfaceView. ---

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (released) return
        mpv.attachSurface(holder.surface)
        mpv.setOptionString("force-window", "yes")
        surfaceReady = true
        val url = pendingUrl
        if (url != null) {
            pendingUrl = null
            mpv.command(arrayOf("loadfile", url))
        } else {
            mpv.setPropertyString("vo", "gpu")
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (released) return
        mpv.setPropertyString("android-surface-size", "${width}x$height")
        if (loaded) setVideoFit(videoFit)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        if (released) return
        mpv.setPropertyString("vo", "null")
        mpv.setOptionString("force-window", "no")
        mpv.detachSurface()
    }

    // --- mpv callbacks: mpv's event thread. ---

    override fun event(eventId: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> main.post {
                if (released) return@post
                loaded = true
                applyTuning(tuning)
                listener?.onReady(null)
                listener?.onTracksChanged()
            }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                val nearEnd = durationSec > 0 && timePosSec >= durationSec - END_SLACK_SEC
                val position = positionMs()
                val error = lastError
                main.post {
                    if (released) return@post
                    when {
                        !loaded -> listener?.onError(
                            "mpv could not open the file${error?.let { ": $it" }.orEmpty()}",
                            ErrorCategory.FORMAT,
                            position,
                        )
                        nearEnd -> listener?.onEnded()
                        else -> listener?.onError(
                            "playback stopped${error?.let { ": $it" }.orEmpty()}",
                            ErrorCategory.OTHER,
                            position,
                        )
                    }
                }
            }
        }
    }

    override fun eventProperty(property: String) {
        if (property == "track-list") main.post { if (!released) listener?.onTracksChanged() }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> timePosSec = value
            "duration" -> durationSec = value
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        if (property == "pause") paused = value
    }

    override fun eventProperty(property: String, value: Long) = Unit

    override fun eventProperty(property: String, value: String) = Unit

    override fun logMessage(prefix: String, level: Int, text: String) {
        if (level <= MPVLib.MpvLogLevel.MPV_LOG_LEVEL_ERROR) lastError = "[$prefix] ${text.trim()}"
    }

    companion object {
        /**
         * libmpv-android requires Android 8.0 (API 26): its MediaCodec
         * interop uses AImageReader. On Fire OS 6 (API 25) mpv is off and
         * Media3 plays everything it can.
         */
        val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        private const val END_SLACK_SEC = 5.0

        /** Candidates for libass's fallback font, newest Android first. */
        private val SYSTEM_FONTS = listOf(
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/RobotoStatic-Regular.ttf",
            "/system/fonts/NotoSans-Regular.ttf",
            "/system/fonts/DroidSans.ttf",
        )

        /**
         * libass has no fontconfig on Android. It uses fonts embedded in the
         * file (common in anime MKVs) and falls back to one copied system
         * font. Not the whole of /system/fonts: libass loads a fonts dir into
         * memory, and CJK fonts alone run to hundreds of MB.
         */
        private fun ensureSubtitleFont(context: Context): File? {
            val target = File(context.filesDir, "mpv-fonts/subfont.ttf")
            if (target.isFile) return target
            val source = SYSTEM_FONTS.map(::File).firstOrNull { it.canRead() } ?: return null
            return try {
                target.parentFile!!.mkdirs()
                source.copyTo(target, overwrite = true)
            } catch (_: Exception) {
                null
            }
        }
    }
}
