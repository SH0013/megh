package dev.megh.tv.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.DefaultTrackNameProvider
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import dev.megh.core.drive.DriveClient
import dev.megh.core.media.BytePatch
import dev.megh.core.media.MkvSeekFix
import dev.megh.tv.auth.TvTokenProvider
import dev.megh.tv.settings.SubtitlePosition
import dev.megh.tv.settings.SubtitleStyle

/**
 * Media3 backend. Streams `files/{id}?alt=media` straight from Drive through
 * [RefreshingHttpDataSourceFactory]. Platform decoders come first (hardware
 * video, HDR/DV, AC3/E-AC3/Atmos passthrough); the FFmpeg extension decodes
 * audio the device can't (DTS, DTS-HD, TrueHD, AC3/E-AC3, FLAC, ALAC, MP3,
 * AAC). Opus and Vorbis are left to Android's built-in decoders.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Media3Engine(
    context: Context,
    tokens: TvTokenProvider,
) : PlaybackEngine {

    override val backend = Backend.MEDIA3
    override var listener: PlaybackEngine.Listener? = null

    private val playerView = PlayerView(context)

    /**
     * Subtitles draw here, full-screen, not in PlayerView: its own subtitle
     * layer is confined to the video frame, so it could never reach the bars.
     */
    private val subtitles = SubtitleView(context)
    private val root = FrameLayout(context).apply {
        addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(subtitles, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    override val view: View get() = root

    private var style = SubtitleStyle()
    private var cues: List<Cue> = emptyList()
    private val activeRegion = ActiveRegionTracker()
    private val main = Handler(Looper.getMainLooper())
    private val sample = Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888)
    private var released = false

    private val trackNames = DefaultTrackNameProvider(context.resources)
    private var probed = false

    private var dropped = 0

    /** Audio-output glitches recovered from for this video (see onPlayerError). */
    private var recoveries = 0
    @Volatile private var frameRateKnown = false
    private val frameTimes = ArrayList<Long>(MEASURE_FRAMES)

    /** Frame samples taken so far: often at first, rarely once the bars are known. */
    private var samples = 0

    /** Drive, signed in: for the player and for reading bits of a file to fix its index. */
    private val drive = RefreshingHttpDataSourceFactory(DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT), tokens)

    /** Per file URL: bytes laid over it so Media3 finds its skip index (see [MkvSeekFix]). */
    private val patches = java.util.concurrent.ConcurrentHashMap<String, List<BytePatch>>()

    /** The index fix was looked for in the file playing: once per file. */
    private var seekFixTried = false

    /** The fix is being worked out, and may reopen the file: hold the loading screen. */
    private var fixPending = false
    private var firstFrameShown = false
    private var playing: android.net.Uri? = null

    @Volatile private var tuning = PlaybackTuning()

    // Change the presentation clock at render time, leaving the encoded samples,
    // the playback position and the hardware audio clock untouched.
    private fun timedRenderer(delegate: Renderer): Renderer {
        val kind = delegate.trackType
        if (kind != C.TRACK_TYPE_VIDEO && kind != C.TRACK_TYPE_TEXT) return delegate
        return object : Renderer by delegate {
            private fun time(us: Long) = if (kind == C.TRACK_TYPE_VIDEO) tuning.videoTimeUs(us) else tuning.textTimeUs(us)
            override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
                delegate.render(time(positionUs), elapsedRealtimeUs)

            override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long): Long =
                delegate.getDurationToProgressUs(time(positionUs), elapsedRealtimeUs)
        }
    }

    private val factory = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

    private val player: ExoPlayer = ExoPlayer.Builder(
        context,
        RenderersFactory { handler, video, audio, text, metadata ->
            factory.createRenderers(handler, video, audio, text, metadata).map(::timedRenderer).toTypedArray()
        },
    )
        .setLoadControl(loadControl())
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(context).setDataSourceFactory(
                PatchingDataSourceFactory(drive) { uri -> patches[uri.toString()] },
            ),
        )
        .build()

    init {
        // Controls are Megh's own overlay, shared with mpv.
        playerView.useController = false
        playerView.player = player
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateZoom() }
        // Jump to the nearest keyframe rather than decoding up to 10 s of
        // frames to land exactly: over Drive, every second counts.
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        playerView.subtitleView?.visibility = View.GONE
        // Subtitles only when chosen: a file's "default" flag doesn't switch
        // them on. Forced tracks (foreign-language parts) still show.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        main.postDelayed(::samplePicture, SAMPLE_EVERY_MS)
        player.addListener(object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                cues = cueGroup.cues
                showSubtitles()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                updateZoom()
                showSubtitles()
            }

            override fun onRenderedFirstFrame() {
                firstFrameShown = true
                // While the index fix may still reopen the file, keep the loading screen up.
                if (!fixPending) listener?.onFirstFrame()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                // Known as soon as the file's layout is read, before the first frame.
                if (timeline.isEmpty) return
                val window = timeline.getWindow(0, androidx.media3.common.Timeline.Window())
                if (!window.isPlaceholder && !window.isSeekable && !window.isDynamic) fixSeeking()
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (!probed && !tracks.isEmpty) {
                    probed = true
                    listener?.onReady(probeReport(tracks))
                }
                listener?.onTracksChanged()
            }

            override fun onPlayerError(error: PlaybackException) {
                // The TV switching refresh rate (or an amplifier waking up) resets
                // HDMI and kills the audio output under the player. That isn't
                // the file's fault: reopen at the same spot, a few times at most.
                if (recoverable(error.errorCode) && recoveries < MAX_RECOVERIES) {
                    recoveries++
                    Log.w(TAG, "recovering from ${error.errorCodeName} (${recoveries}/$MAX_RECOVERIES)")
                    player.prepare()
                    return
                }
                val format = (error as? androidx.media3.exoplayer.ExoPlaybackException)
                    ?.takeIf { it.type == androidx.media3.exoplayer.ExoPlaybackException.TYPE_RENDERER }
                    ?.rendererFormat
                listener?.onError(
                    "${error.errorCodeName}: ${error.message}",
                    if (isCameraFormat(format?.sampleMimeType, format?.codecs)) ErrorCategory.CAMERA_FORMAT else category(error.errorCode),
                    player.currentPosition,
                )
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) listener?.onEnded()
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                Log.i(TAG, "audio decoder $decoderName")
            }

            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
                Log.i(TAG, "audio ${format.sampleMimeType} ${format.channelCount}ch ${format.sampleRate}Hz")
            }

            override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                Log.w(TAG, "audio underrun after ${elapsedSinceLastFeedMs}ms, buffer ${bufferSizeMs}ms")
            }

            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                Log.i(TAG, "video decoder $decoderName")
            }

            override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
                Log.i(TAG, "video ${format.sampleMimeType} ${format.codecs} ${format.width}x${format.height} @ ${format.frameRate} fps")
                if (format.frameRate > 0) reportFrameRate(format.frameRate)
            }

            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                dropped += droppedFrames
                Log.i(TAG, "dropped $droppedFrames frames in ${elapsedMs}ms ($dropped total)")
            }
        })
        // Containers that don't state a frame rate: measure it from the first frames.
        player.setVideoFrameMetadataListener { presentationTimeUs, _, _, _ ->
            if (frameRateKnown || frameTimes.size >= MEASURE_FRAMES) return@setVideoFrameMetadataListener
            if (frameTimes.isNotEmpty() && presentationTimeUs <= frameTimes.last()) frameTimes.clear()
            frameTimes += presentationTimeUs
            if (frameTimes.size == MEASURE_FRAMES) {
                val fps = (MEASURE_FRAMES - 1) * 1_000_000f / (frameTimes.last() - frameTimes.first())
                main.post { reportFrameRate(fps) }
            }
        }
    }

    private fun reportFrameRate(fps: Float) {
        if (frameRateKnown || released) return
        frameRateKnown = true
        listener?.onVideoFrameRate(fps)
    }

    override fun load(fileId: String, startPositionMs: Long) {
        probed = false
        frameRateKnown = false
        recoveries = 0
        seekFixTried = false
        fixPending = false
        firstFrameShown = false
        val uri = android.net.Uri.parse(DriveClient.mediaUrl(fileId))
        playing = uri
        player.setMediaItem(MediaItem.fromUri(uri), startPositionMs)
        player.playWhenReady = false
        player.prepare()
    }

    /**
     * The file opened but can't be skipped in. If it's an MKV whose index
     * Media3 missed (see [MkvSeekFix]), read the few KB that say where the
     * index is, then reopen at the same spot with the pointer corrected.
     */
    private fun fixSeeking() {
        val uri = playing ?: return
        if (seekFixTried) return
        seekFixTried = true
        fixPending = true
        // No fix: the frame already shown can come out from behind the loading screen.
        val settled = {
            fixPending = false
            if (firstFrameShown) listener?.onFirstFrame()
        }
        Thread({
            val fix = try {
                MkvSeekFix.patch(readRange(uri, 0, MkvSeekFix.HEADER_BYTES)) { at, length -> readRange(uri, at, length) }
            } catch (e: java.io.IOException) {
                Log.w(TAG, "couldn't read the file to fix skipping: ${e.message}")
                null
            }
            if (fix == null) {
                Log.i(TAG, "can't skip in this file, and no index fix applies")
                main.post { if (!released && playing == uri) settled() }
                return@Thread
            }
            main.post {
                if (released || playing != uri) return@post
                Log.i(TAG, "file's skip index found via its second table: reopening with it")
                patches[uri.toString()] = fix
                val at = player.currentPosition
                // The reopened file's first frame ends the loading screen.
                firstFrameShown = false
                fixPending = false
                player.setMediaItem(MediaItem.fromUri(uri), at)
                player.prepare()
            }
        }, "megh-seek-fix").start()
    }

    private val ranges = DriveRanges(drive)

    /** Up to [length] bytes of the Drive file at [position]; blocking, off the main thread. */
    private fun readRange(uri: android.net.Uri, position: Long, length: Int): ByteArray = ranges.read(uri, position, length)

    override fun play() {
        player.playWhenReady = true
    }

    override fun pause() {
        player.playWhenReady = false
    }

    override fun applyTuning(value: PlaybackTuning) {
        val previous = tuning
        tuning = value
        if (previous.speed != value.speed) player.setPlaybackSpeed(value.speed / 100f)
        setVideoFit(value.fit)
    }

    override fun technicalInfo() = buildList {
        player.videoFormat?.let { v ->
            add(listOfNotNull(v.sampleMimeType?.substringAfter('/')?.uppercase(),
                if (v.width > 0 && v.height > 0) "${v.width} × ${v.height}" else null,
                v.frameRate.takeIf { it > 0 }?.let { "%.2f fps".format(it) },
                bitrateLabel(v.averageBitrate.toLong())).joinToString(" · "))
        }
        player.audioFormat?.let { a ->
            add(listOfNotNull(if (a.sampleMimeType == "audio/mp4a-latm") "AAC" else a.sampleMimeType?.substringAfter('/')?.uppercase(),
                a.channelCount.takeIf { it > 0 }?.let { "$it channels" },
                a.sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
                bitrateLabel(a.averageBitrate.toLong())).joinToString(" · "))
        }
    }.filter { it.isNotBlank() }

    private var videoFit = VideoFit.FIT

    override fun setVideoFit(mode: VideoFit) {
        videoFit = mode
        playerView.resizeMode = when (mode) {
            VideoFit.FIT, VideoFit.CUSTOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            VideoFit.ZOOM, VideoFit.FILL -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            VideoFit.STRETCH -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
        updateZoom()
        showSubtitles()
    }

    private fun updateZoom() {
        if (released || root.width == 0 || root.height == 0) return
        val size = player.videoSize
        val aspect = if (size.height == 0) 0f else size.width * size.pixelWidthHeightRatio / size.height
        val scale = if (videoFit == VideoFit.CUSTOM) tuning.zoom / 100f else videoFit.extraZoom(aspect, root.width.toFloat() / root.height)
        // Resize the surface's parent, keeping the independent subtitle and controls layers intact.
        val width = if (scale == 1f) ViewGroup.LayoutParams.MATCH_PARENT else (root.width * scale).toInt()
        val height = if (scale == 1f) ViewGroup.LayoutParams.MATCH_PARENT else (root.height * scale).toInt()
        val params = playerView.layoutParams
        if (params.width != width || params.height != height) {
            playerView.layoutParams = FrameLayout.LayoutParams(width, height, android.view.Gravity.CENTER)
        }
    }

    override fun seekBy(deltaMs: Long) {
        player.seekTo((player.currentPosition + deltaMs).coerceAtLeast(0))
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0))
    }

    override fun positionMs(): Long = player.currentPosition

    override fun durationMs(): Long = player.duration.coerceAtLeast(0)

    override fun isPlaying(): Boolean = player.playWhenReady

    override fun isBuffering(): Boolean = player.playbackState == Player.STATE_BUFFERING

    override fun tracks(): List<TrackOption> {
        val options = mutableListOf<TrackOption>()
        var textSelected = false
        player.currentTracks.groups.forEachIndexed { groupIndex, group ->
            val kind = when (group.type) {
                C.TRACK_TYPE_AUDIO -> TrackKind.AUDIO
                C.TRACK_TYPE_TEXT -> TrackKind.SUBTITLE
                else -> return@forEachIndexed
            }
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val selected = group.isTrackSelected(i)
                if (kind == TrackKind.SUBTITLE && selected) textSelected = true
                val format = group.getTrackFormat(i)
                val label = if (kind == TrackKind.AUDIO) {
                    // From the stream's format only: a track's title is where release groups put their tags.
                    dev.megh.core.drive.AudioLabel.of(format.language, format.sampleMimeType ?: format.codecs, format.channelCount.takeIf { it > 0 })
                } else {
                    // The name provider can repeat itself ("Stereo, Stereo").
                    trackNames.getTrackName(format).split(", ").distinct().joinToString(", ")
                }
                options += TrackOption(kind, "$groupIndex:$i", label, selected)
            }
        }
        if (options.any { it.kind == TrackKind.SUBTITLE }) {
            options += TrackOption(TrackKind.SUBTITLE, TrackOption.OFF_ID, "Off", !textSelected)
        }
        return distinctAudio(options)
    }

    override fun select(track: TrackOption) {
        val type = if (track.kind == TrackKind.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
        val params = player.trackSelectionParameters.buildUpon()
        if (track.id == TrackOption.OFF_ID) {
            params.setTrackTypeDisabled(type, true)
        } else {
            val (groupIndex, trackIndex) = track.id.split(":").map { it.toInt() }
            val group = player.currentTracks.groups.getOrNull(groupIndex) ?: return
            params.setTrackTypeDisabled(type, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
        }
        player.trackSelectionParameters = params.build()
    }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        this.style = style
        subtitles.applyMeghStyle(style, subtitles.context)
        showSubtitles()
    }

    /**
     * Below the picture when there's room, else low on the screen. Only plain
     * cues move: those the file placed itself (signs, karaoke) and picture
     * subtitles keep their position.
     */
    private var controlsShown = false

    override fun setControlsShown(shown: Boolean) {
        if (shown == controlsShown) return
        controlsShown = shown
        showSubtitles()
    }

    private fun showSubtitles() {
        // Above the title, bar and buttons while they show, like Netflix.
        if (controlsShown) {
            subtitles.setBottomPaddingFraction(ABOVE_CONTROLS)
            subtitles.setCues(cues.map { if (it.bitmap == null && it.line != Cue.DIMEN_UNSET && it.lineType == Cue.LINE_TYPE_FRACTION && it.line > 1 - ABOVE_CONTROLS) it.buildUpon().setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET).build() else it })
            return
        }
        if (style.position == SubtitlePosition.ON_PICTURE) {
            subtitles.setBottomPaddingFraction(SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION)
            subtitles.setCues(cues)
            return
        }
        val size = player.videoSize
        val metrics = subtitles.resources.displayMetrics
        val line = if (size.height == 0 || videoFit != VideoFit.FIT) {
            null
        } else {
            SubtitlePlacement.lineBelowPicture(
                videoAspect = size.width * size.pixelWidthHeightRatio / size.height,
                screenAspect = metrics.widthPixels.toFloat() / metrics.heightPixels,
                frameBar = activeRegion.barFraction,
                textFraction = style.size.fraction,
            )
        }
        if (line == null) {
            subtitles.setBottomPaddingFraction(LOW_ON_SCREEN)
            subtitles.setCues(cues)
            return
        }
        subtitles.setBottomPaddingFraction(0f)
        subtitles.setCues(
            cues.map { cue ->
                if (cue.bitmap == null && cue.line == Cue.DIMEN_UNSET) {
                    cue.buildUpon().setLine(line, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START).build()
                } else {
                    cue
                }
            },
        )
    }

    /**
     * Looks at a tiny copy of the current frame for bars baked into the video.
     * Each copy costs the GPU a full-frame conversion, which can cost a frame
     * on the Fire TV stick, so after the first minute it's twice a minute.
     */
    private fun samplePicture() {
        if (released) return
        main.postDelayed(::samplePicture, if (samples < EARLY_SAMPLES) SAMPLE_EVERY_MS else SAMPLE_LATER_MS)
        val surface = playerView.videoSurfaceView as? SurfaceView ?: return
        if (!player.isPlaying || style.position != SubtitlePosition.BELOW_PICTURE || !surface.holder.surface.isValid) return
        samples++
        try {
            PixelCopy.request(surface, sample, { result ->
                if (!released && result == PixelCopy.SUCCESS) {
                    val before = activeRegion.barFraction
                    activeRegion.addSample(rowBrightness(sample))
                    if (activeRegion.barFraction != before) showSubtitles()
                }
            }, main)
        } catch (_: IllegalArgumentException) {
            // The surface went away between the check and the copy.
        }
    }

    private fun rowBrightness(bitmap: Bitmap): IntArray {
        val row = IntArray(bitmap.width)
        return IntArray(bitmap.height) { y ->
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            row.maxOf { maxOf(Color.red(it), Color.green(it), Color.blue(it)) }
        }
    }

    override fun release() {
        player.videoDecoderCounters?.let {
            it.ensureUpdated()
            Log.i(TAG, "frames shown ${it.renderedOutputBufferCount}, dropped ${it.droppedBufferCount}, skipped ${it.skippedOutputBufferCount}, late max ${it.maxConsecutiveDroppedBufferCount} in a row")
        }
        released = true
        main.removeCallbacksAndMessages(null)
        listener = null
        playerView.player = null
        player.release()
    }

    private fun probeReport(tracks: Tracks): ProbeReport {
        val video = mutableListOf<StreamInfo>()
        val audio = mutableListOf<StreamInfo>()
        val text = mutableListOf<StreamInfo>()
        for (group in tracks.groups) {
            val target = when (group.type) {
                C.TRACK_TYPE_VIDEO -> video
                C.TRACK_TYPE_AUDIO -> audio
                C.TRACK_TYPE_TEXT -> text
                else -> continue
            }
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                target += StreamInfo(
                    mimeType = format.sampleMimeType ?: format.containerMimeType ?: "unknown",
                    codecs = format.codecs,
                    supported = group.isTrackSupported(i) || group.isTrackSelected(i),
                )
            }
        }
        return ProbeReport(video, audio, text)
    }

    companion object {
        const val USER_AGENT = "Megh/0.1"
        private const val TAG = "MeghPlayer"
        private const val MEASURE_FRAMES = 49
        private const val SAMPLE_WIDTH = 64
        private const val SAMPLE_HEIGHT = 36
        private const val SAMPLE_EVERY_MS = 3_000L
        private const val SAMPLE_LATER_MS = 30_000L
        private const val EARLY_SAMPLES = 20
        private const val LOW_ON_SCREEN = 0.04f

        /** The player's controls cover about the bottom quarter of the screen. */
        private const val ABOVE_CONTROLS = 0.27f

        /**
         * Media3 buffers up to 50 s ahead, in the Java heap: for a 4K remux
         * that's over 100 MB, more than the Fire TV stick's app limit leaves
         * once the library is loaded (it froze, out of memory). Cap the bytes
         * at a quarter of the heap; time thresholds give way to it.
         */
        private fun loadControl(): DefaultLoadControl {
            val bytes = (Runtime.getRuntime().maxMemory() / 4).coerceIn(24L shl 20, 96L shl 20).toInt()
            return DefaultLoadControl.Builder()
                .setTargetBufferBytes(bytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        }

        private const val MAX_RECOVERIES = 3

        /**
         * Errors from the audio output going away underneath the player
         * (HDMI reset), and the unspecified runtime error MediaCodec throws
         * when that happens mid-flush: worth reopening, unlike a bad file.
         */
        fun recoverable(errorCode: Int): Boolean = errorCode in setOf(
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )

        /**
         * H.264 High 10, High 4:2:2 or High 4:4:4 (profile_idc 110, 122, 244;
         * "avc1.6E…", "avc1.7A…", "avc1.F4…"): what cameras record for editing.
         * Consumer decoders, TVs' included, stop at 8-bit 4:2:0.
         */
        fun isCameraFormat(mimeType: String?, codecs: String?): Boolean {
            if (mimeType != "video/avc" || codecs == null || !codecs.startsWith("avc1.", ignoreCase = true)) return false
            return codecs.substring(5).take(2).uppercase() in setOf("6E", "7A", "F4")
        }

        /** PlaybackException codes are grouped by thousands: 2xxx I/O, 3xxx parsing, 4xxx decoding, 5xxx audio output. */
        fun category(errorCode: Int): ErrorCategory = when (errorCode) {
            in 2000..2999 -> ErrorCategory.NETWORK
            in 3000..3999 -> ErrorCategory.FORMAT
            in 4000..5999 -> ErrorCategory.DECODER
            else -> ErrorCategory.OTHER
        }
    }
}
