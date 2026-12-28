package dev.megh.tv.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.layout
import androidx.tv.material3.LocalContentColor
import dev.megh.tv.ui.theme.MeghMotion
import dev.megh.tv.ui.theme.tabular
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import dev.megh.tv.playback.SeekPreviews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.megh.core.AccessError
import dev.megh.tv.auth.OAuthClients
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.WatchEntry
import dev.megh.core.media.Chapter
import dev.megh.core.media.MkvChapters
import dev.megh.tv.BuildConfig
import dev.megh.tv.R
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.auth.TvTokenProvider
import dev.megh.tv.library.ShowTracks
import dev.megh.tv.library.WatchHistory
import dev.megh.tv.playback.Backend
import dev.megh.tv.playback.BackendSelector
import dev.megh.tv.playback.Decision
import dev.megh.tv.playback.DisplayModeSpec
import dev.megh.tv.playback.DriveRanges
import dev.megh.tv.playback.DriveStreamProxy
import dev.megh.tv.playback.ErrorCategory
import dev.megh.tv.playback.FrameRateMatch
import dev.megh.tv.playback.Media3Engine
import dev.megh.tv.playback.MpvEngine
import dev.megh.tv.playback.PlaybackEngine
import dev.megh.tv.playback.PlaybackTuning
import dev.megh.tv.playback.TuningStore
import dev.megh.tv.playback.skipSegment
import dev.megh.tv.playback.bitrateLabel
import dev.megh.tv.playback.VideoFit
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.semantics.*
import dev.megh.tv.playback.ProbeReport
import dev.megh.tv.playback.SubtitleChoice
import dev.megh.tv.playback.TrackKind
import dev.megh.tv.playback.TrackOption
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.settings.SubtitleStyle
import dev.megh.tv.settings.next
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghShapes
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.Executors

/**
 * Plays one Drive file on one of two backends (see [BackendSelector]):
 * Media3 by default, libmpv for what Media3 can't play. Media3 opens the file
 * paused as a probe; if it reports something mpv handles better, playback
 * moves to mpv before it starts. A Media3 container/decoder error also falls
 * back to mpv once, at the same position.
 *
 * The controls are one Compose overlay over either backend. Remote: Center
 * pauses, Left/Right seek 10 s, Rewind/Fast-forward 30 s, Up or Menu opens
 * audio and subtitles, Back hides the controls and then exits.
 */
class PlayerActivity : ComponentActivity(), PlaybackEngine.Listener {

    companion object {
        private const val EXTRA_FILE_ID = "file_id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_EMAIL = "email"
        private const val EXTRA_MIME = "mime"
        private const val EXTRA_START_MS = "start_ms"
        private const val EXTRA_HEVC_FALLBACK = "hevc_fallback"

        private const val SEEK_SHORT_MS = 10_000L
        private const val SEEK_LONG_MS = 30_000L

        /** Quiet time after the last press before the player actually jumps. */
        private const val SEEK_SETTLE_MS = 440L

        /** A normal file opens in seconds, even over a slow VPN. */
        private const val OPEN_TIMEOUT_MS = 40_000L
        private const val CONTROLS_VISIBLE_MS = 4_000L

        /** Longer on the buttons: reading them takes a moment. */
        private const val CONTROLS_ON_BUTTONS_MS = 8_000L

        /** The "subtitles off" option's label, as the engines name it. */
        private const val OFF_LABEL = "Off"
        private const val SAVE_EVERY_MS = 10_000L
        private const val NEXT_COUNTDOWN_S = 10

        /** How long a TV takes to resync after a refresh-rate change. */
        private const val MODE_SWITCH_MS = 2_500L

        /** Longest playback waits for a restored audio track to take over before starting anyway. */
        private const val AUDIO_SWITCH_WAIT_MS = 2_000L

        private const val EXTRA_INDEX = "index"

        /**
         * The episodes of a show, or a folder's "Play all": Previous and Next
         * move through it. Held in memory, not the intent: a big folder's list
         * could pass Binder's limit.
         */
        private var playlist: List<Item> = emptyList()

        /** [startMs]: where to begin; 0 plays from the start. [index] is the item to play in [list]. */
        fun intent(context: Context, list: List<Item>, index: Int, email: String, startMs: Long = 0): Intent {
            playlist = list
            val file = list[index].file
            return Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_INDEX, index)
                .putExtra(EXTRA_FILE_ID, file.id)
                .putExtra(EXTRA_NAME, file.name)
                .putExtra(EXTRA_EMAIL, email)
                .putExtra(EXTRA_MIME, file.mimeType)
                .putExtra(EXTRA_START_MS, startMs)
        }
    }

    /**
     * One video to play, with what the library knows of it: the name to show,
     * the title's original language (for English subtitles) and the show it
     * belongs to (for remembering tracks per show).
     */
    // PlayerButton and the rule for which ones show: PlayerButtons.kt.

    data class Item(
        val file: DriveFile,
        val title: String? = null,
        val originalLanguage: String? = null,
        val showKey: String? = null,
        /** A picture for the loading screen: the episode's still or the title's backdrop (TMDb). */
        val backdrop: String? = null,
        val film: dev.megh.core.media.Title.Film? = null,
        val logo: String? = null,
        val season: Int? = null,
    )

    private lateinit var container: FrameLayout
    private lateinit var tokens: TvTokenProvider
    private lateinit var fileId: String

    private var engine: PlaybackEngine? = null
    private var proxy: DriveStreamProxy? = null

    /** mpv has been tried for this file: never fall back again (no loops). */
    private var triedMpv = false

    /** The user picked a backend in the panel: stop auto-switching. */
    private var userChoseBackend = false
    private var resumePositionMs = 0L
    private var resumeBackend: Backend? = null

    private val items: List<Item> = playlist
    private val index: Int by lazy { intent.getIntExtra(EXTRA_INDEX, 0) }
    private val item: Item by lazy {
        items.getOrNull(index)?.takeIf { it.file.id == intent.getStringExtra(EXTRA_FILE_ID) }
            ?: Item(DriveFile(intent.getStringExtra(EXTRA_FILE_ID).orEmpty(), intent.getStringExtra(EXTRA_NAME).orEmpty(), intent.getStringExtra(EXTRA_MIME).orEmpty()))
    }
    private val hasPrevious: Boolean get() = index > 0 && items.size > 1
    private val upNext: List<Item> get() = if (items.getOrNull(index)?.file?.id == item.file.id) items.drop(index + 1) else emptyList()
    private val showTracks by lazy { ShowTracks(this) }

    /** Seconds until the next file plays; -1 when not counting down. */
    private var autoplay by mutableStateOf(true)
    private var nextIn by mutableIntStateOf(-1)

    /** Where this video is left, and the tracks chosen for it (restored on resume). */
    private lateinit var history: WatchHistory
    private var chosenAudio: String? = null
    private var chosenSubtitle: String? = null
    private val saver = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val saveTick = object : Runnable {
        override fun run() {
            saveProgress()
            handler.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    // Overlay state.
    private var controlsNonce by mutableIntStateOf(0)
    private var controlsVisible by mutableStateOf(true)
    private var tracksOpen by mutableStateOf(false)

    /** Which list the side panel shows: subtitles (with their style) or audio. */
    private var panelKind by mutableStateOf(TrackKind.SUBTITLE)

    /** Only the track count affects the controls. Track labels belong in the audio panel. */
    private var audioCount by mutableIntStateOf(0)

    private fun openPanel(kind: TrackKind) {
        panelKind = if (kind == TrackKind.SUBTITLE && subtitlesNow == null) TrackKind.AUDIO else kind
        onButtons = false
        chaptersOpen = false
        tracksOpen = true
    }

    /** The video's chapters (MKVs), read in the background once it opens; empty when it has none. */
    private var chapters by mutableStateOf<List<Chapter>>(emptyList())
    private var chaptersOpen by mutableStateOf(false)
    private var chaptersRead = false

    private fun openChapters() {
        onButtons = false
        tracksOpen = false
        chaptersOpen = true
    }

    /**
     * Media3 doesn't read an MKV's chapters, so Megh does: a few KB from the
     * top of the file, and from wherever that says they are. Never in the
     * way of playback; a failure just means no chapters.
     */
    private fun readChapters() {
        if (chaptersRead) return
        // Read already while its Play button was highlighted.
        dev.megh.tv.playback.PlayWarmup.chapters(fileId)?.let {
            chaptersRead = true
            chapters = it
            Log.i("MeghPlayer", "${it.size} chapters (read ahead)")
            return
        }
        val mime = intent.getStringExtra(EXTRA_MIME).orEmpty()
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        if (!mime.contains("matroska") && !name.endsWith(".mkv", ignoreCase = true) && !name.endsWith(".webm", ignoreCase = true)) return
        chaptersRead = true
        val ranges = DriveRanges(tokens)
        val id = fileId
        Thread({
            val found = try {
                MkvChapters.read(ranges.read(id, 0, MkvChapters.HEADER_BYTES)) { at, length -> ranges.read(id, at, length) }
            } catch (e: Exception) {
                Log.w("MeghPlayer", "couldn't read chapters: ${e.message}")
                emptyList()
            }
            Log.i("MeghPlayer", "${found.size} chapters")
            handler.post { if (!isDestroyed) chapters = found }
        }, "megh-chapters").start()
    }

    /** To [ms], through the same settle as ◀ ▶ so quick presses make one jump. */
    private fun jumpTo(ms: Long) {
        handler.removeCallbacks(endSeek)
        handler.removeCallbacks(captureLanding)
        handler.removeCallbacks(commitSeek)
        if (seekTarget == null) seekFrom = engine?.positionMs() ?: ms
        seekTarget = ms
        preview = previews.near(ms)
        handler.postDelayed(commitSeek, SEEK_SETTLE_MS)
        showControls()
    }

    /** Fast-forward and Rewind, in a video with chapters. */
    private fun jumpChapter(current: PlaybackEngine, forward: Boolean) {
        val from = seekTarget ?: current.positionMs()
        val to = if (forward) MkvChapters.next(chapters, from) else MkvChapters.previous(chapters, from)
        if (to == null) showControls() else jumpTo(to)
    }
    private var failure by mutableStateOf<Pair<String, String>?>(null)
    private var engineGeneration by mutableIntStateOf(0)
    private val settings by lazy { AppSettings(this) }
    private val tuningStore by lazy { TuningStore(this, fileId) }
    private var tuning by mutableStateOf(PlaybackTuning())
    private val videoFit get() = tuning.fit
    private var settingsOpen by mutableStateOf(false)
    private var zoomFirst = false
    private var versionsOpen by mutableStateOf(false)
    private var retries = 0
    private var pendingRetry: Runnable? = null

    private fun tune(value: PlaybackTuning) {
        tuning = value
        tuningStore.save(value)
        engine?.applyTuning(value)
    }

    private var redirecting = false

    private fun tryHevc(probe: ProbeReport?, position: Long): Boolean {
        if (redirecting) return true
        if (isFinishing || intent.getBooleanExtra(EXTRA_HEVC_FALLBACK, false)) return false
        val film = item.film ?: return false
        val preferred = settings.movieCopy(film, emptyMap())
        val copy = BackendSelector.hevcAlternative(item.file, film.files, preferred.id, probe) ?: return false
        if (index !in items.indices || (copy.account == null && !intent.hasExtra(EXTRA_EMAIL))) return false
        redirecting = true
        val codec = dev.megh.core.drive.VideoBadges.codec(copy)
        android.widget.Toast.makeText(this, "AV1 unavailable · Opening $codec version", android.widget.Toast.LENGTH_SHORT).show()
        openVersion(copy, position, automatic = true)
        return true
    }

    private fun switchVersion(copy: DriveFile) {
        val position = seekTarget ?: engine?.positionMs()?.takeIf { started || it > 0 } ?: resumePositionMs
        openVersion(copy, position, automatic = false)
    }

    private fun openVersion(copy: DriveFile, position: Long, automatic: Boolean) {
        versionsOpen = false
        if (copy.id == fileId) {
            if (failure != null) engine?.let { start(it.backend, it.positionMs()) }
            return
        }
        val email = copy.account ?: intent.getStringExtra(EXTRA_EMAIL) ?: return
        if (item.film == null) return
        val updated = items.toMutableList()
        if (index !in updated.indices) return
        updated[index] = item.copy(file = copy)
        saveProgress()
        startActivity(intent(this, updated, index, email, position)
            .putExtra(EXTRA_HEVC_FALLBACK, automatic))
        finish()
    }

    private fun retry(current: PlaybackEngine, position: Long): Boolean {
        if (pendingRetry != null) return true
        if (retries >= 2) return false
        retries++
        val attempt = Runnable {
            pendingRetry = null
            if (engine === current) start(current.backend, position)
        }
        pendingRetry = attempt
        handler.postDelayed(attempt, retries * 1000L)
        return true
    }
    private var fitOpen by mutableStateOf(false)
    private var wantsPlayback = true
    private var readyToPlay = false
    private var modeSwitchAt = 0L

    /** A picture is on screen; until then the loading screen covers the black. */
    private var started by mutableStateOf(false)

    override fun onFirstFrame() {
        if (!started) item.film?.let { settings.rememberMovieCopy(it, item.file) }
        started = true
    }

    /** On the button row under the bar, and which button. */
    private var onButtons by mutableStateOf(false)

    /** Kept as the button itself, not a position: the row can change while it's open. */
    private var selectedButton by mutableStateOf(PlayerButton.SUBTITLES)

    /** The subtitle showing, [OFF_LABEL], or null when the video has none; refreshed by the overlay. */
    private var subtitlesNow by mutableStateOf<String?>(null)

    /** The subtitle track used last for this video or show, for "Subtitles: On". */
    private var lastSubtitle: String? = null

    /** Where the presses so far would jump to; null when not seeking. */
    private var seekTarget by mutableStateOf<Long?>(null)
    private val previews = SeekPreviews()
    private var lastSample = -10_000L
    private var preview by mutableStateOf<android.graphics.Bitmap?>(null)
    private var seekAt = 0L
    private var finishedItem = false
    private var subtitleStyle by mutableStateOf(SubtitleStyle())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        autoplay = settings.autoplayNext
        subtitleStyle = settings.subtitleStyle
        container = FrameLayout(this)
        val overlay = ComposeView(this).apply { setContent { MeghTheme { Overlay() } } }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                addView(container, FrameLayout.LayoutParams(match, match))
                addView(overlay, FrameLayout.LayoutParams(match, match))
            },
        )
    }

    override fun onStart() {
        super.onStart()
        fileId = intent.getStringExtra(EXTRA_FILE_ID) ?: run { finish(); return }
        val email = intent.getStringExtra(EXTRA_EMAIL) ?: run { finish(); return }
        tokens = TvTokenProvider(
            SecureTokenStore(this),
            OAuthClients.refresher(OkHttpClient()),
            email,
        )
        if (!::history.isInitialized) {
            tuning = tuningStore.read()
            history = WatchHistory(this, email)
            history.get(fileId)?.let {
                chosenAudio = it.audio
                chosenSubtitle = it.subtitle
            }
            resumePositionMs = intent.getLongExtra(EXTRA_START_MS, 0)
        }
        handler.postDelayed(saveTick, SAVE_EVERY_MS)
        val backend = resumeBackend ?: BackendSelector.initial(
            intent.getStringExtra(EXTRA_MIME).orEmpty(),
            intent.getStringExtra(EXTRA_NAME).orEmpty(),
        )
        // No mpv on this device (Fire OS 6): Media3 tries, and says why if it can't.
        start(if (MpvEngine.isSupported) backend else Backend.MEDIA3, resumePositionMs)
        readChapters()
    }

    override fun onStop() {
        handler.removeCallbacks(saveTick)
        handler.removeCallbacks(nextTick)
        handler.removeCallbacks(openTimeout)
        handler.removeCallbacks(commitSeek)
        handler.removeCallbacks(endSeek)
        handler.removeCallbacks(captureLanding)
        seekTarget = null
        preview = null
        saveProgress()
        // Where this was left, to the account's other TVs (after the save, on the same thread).
        intent.getStringExtra(EXTRA_EMAIL)?.let { email ->
            if (::tokens.isInitialized) {
                val client = dev.megh.core.drive.DriveClient(OkHttpClient(), tokens)
                saver.execute { dev.megh.tv.library.WatchSyncer.sync(applicationContext, email, client) }
            }
        }
        engine?.let {
            resumePositionMs = it.positionMs()
            resumeBackend = it.backend
        }
        releaseEngine()
        proxy?.stop()
        proxy = null
        // Back to the TV's usual rate for the menus.
        if (window.attributes.preferredDisplayModeId != 0) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = 0 }
        }
        super.onStop()
    }

    private fun start(backend: Backend, positionMs: Long) {
        releaseEngine()
        if (backend == Backend.MPV) triedMpv = true
        failure = null
        val next = try {
            when (backend) {
                Backend.MEDIA3 -> Media3Engine(this, tokens)
                Backend.MPV -> MpvEngine(this, ensureProxy())
            }
        } catch (_: Throwable) {
            // UnsatisfiedLinkError lands here if libmpv has no build for this ABI.
            failure = "This video can't play on this TV" to "The player for this format isn't available on this device."
            return
        }
        container.removeAllViews()
        container.addView(
            next.view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        next.listener = this
        next.setSubtitleStyle(subtitleStyle)
        next.applyTuning(tuning)
        engine = next
        engineGeneration++
        handler.removeCallbacks(openTimeout)
        handler.postDelayed(openTimeout, OPEN_TIMEOUT_MS)
        next.load(fileId, positionMs)
    }

    /**
     * Still no tracks long after starting: usually an MKV that keeps its
     * track list at the end, so the player would read gigabytes first.
     */
    private val openTimeout = Runnable {
        if (engine == null || failure != null) return@Runnable
        if (retry(engine ?: return@Runnable, resumePositionMs)) return@Runnable
        releaseEngine()
        failure = "This video takes too long to open" to
            "It may be saved in a way that can't be streamed (its track list is at the end of the file), " +
            "or the connection is very slow. Saving it again on a computer, for example with MKVToolNix, fixes the first."
    }

    private fun ensureProxy(): DriveStreamProxy =
        proxy ?: DriveStreamProxy(tokens).also {
            it.startProxy()
            proxy = it
        }

    /** The audio track [restoreTracks] picked, until the engine reports it playing. */
    private var awaitedAudioId: String? = null
    private var pendingStart: Runnable? = null

    private fun cancelPendingStart() {
        pendingStart?.let(handler::removeCallbacks)
        pendingStart = null
        awaitedAudioId = null
    }

    private fun releaseEngine() {
        pendingRetry?.let(handler::removeCallbacks)
        pendingRetry = null
        readyToPlay = false
        cancelPendingStart()
        engine?.release()
        engine = null
        container.removeAllViews()
    }

    // --- PlaybackEngine.Listener ---

    override fun onReady(probe: ProbeReport?) {
        handler.removeCallbacks(openTimeout)
        val current = engine ?: return
        if (probe != null && BackendSelector.missingPicture(probe, item.film != null) &&
            tryHevc(probe, resumePositionMs)) return
        if (current.backend == Backend.MEDIA3 && probe != null && !triedMpv && !userChoseBackend &&
            MpvEngine.isSupported
        ) {
            if (BackendSelector.afterProbe(probe) is Decision.SwitchToMpv) {
                start(Backend.MPV, current.positionMs().takeIf { started || it > 0 } ?: resumePositionMs)
                return
            }
        }
        if (probe != null && BackendSelector.missingPicture(probe, item.film != null)) {
            val codec = probe.video.firstOrNull()?.mimeType?.substringAfter('/')?.uppercase()
                ?.replace("AV01", "AV1") ?: dev.megh.core.drive.VideoBadges.codec(item.file)
            current.pause()
            failure = "Video unavailable" to
                (if (codec == null) "This TV cannot decode the picture." else "This TV cannot decode $codec video.")
            return
        }
        val awaited = restoreTracks(current)
        // A track choice applies asynchronously. Started at once, the file's default
        // audio plays first and the chosen one cuts in seconds later: wait for it.
        cancelPendingStart()
        val go = Runnable {
            pendingStart = null
            awaitedAudioId = null
            if (engine === current && failure == null) {
                readyToPlay = true
                startPlayback(current)
            }
        }
        if (awaited == null || audioPlaying(current, awaited)) {
            go.run()
        } else {
            awaitedAudioId = awaited
            pendingStart = go
            handler.postDelayed(go, AUDIO_SWITCH_WAIT_MS)
        }
        showControls()
    }

    private fun audioPlaying(current: PlaybackEngine, id: String) =
        current.tracks().any { it.kind == TrackKind.AUDIO && it.id == id && it.selected }

    private fun startPlayback(current: PlaybackEngine) {
        // Not into a black screen: wait out a refresh-rate switch that's under way.
        val wait = modeSwitchAt + MODE_SWITCH_MS - android.os.SystemClock.uptimeMillis()
        if (!wantsPlayback || !readyToPlay || failure != null) return
        if (wait > 0) {
            handler.postDelayed({ if (engine === current) startPlayback(current) }, wait)
        } else current.play()
    }

    /**
     * The audio and subtitles chosen last time for this video, matched by
     * label. With no audio chosen yet, the preferred language from Settings.
     * Returns the id of the audio track switched to, if it wasn't already playing.
     */
    private fun restoreTracks(current: PlaybackEngine): String? {
        var switchedAudio: String? = null
        val tracks = current.tracks()
        // This video's own choice, else the one made in this show's other episodes.
        val showKey = item.showKey
        val audio = chosenAudio ?: showKey?.let(showTracks::audio)
        val subtitle = showKey?.let { showTracks.seasonSubtitle(it, item.season) }
            ?: chosenSubtitle ?: showKey?.let(showTracks::subtitle)
        subtitle?.takeIf { it != OFF_LABEL }?.let { lastSubtitle = it }
        // Selection applies asynchronously: remember what audio is now meant to play.
        var audioNow = tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.selected }?.label
        listOf(TrackKind.AUDIO to audio, TrackKind.SUBTITLE to subtitle).forEach { (kind, label) ->
            val match = tracks.firstOrNull { it.kind == kind && it.label == label }
                ?: label?.takeIf { kind == TrackKind.SUBTITLE }?.let { SubtitleChoice.fallback(tracks, it) }
                // Audio saved under the older label form ("Telugu, 5.1 surround"): the same language still counts.
                ?: label?.takeIf { kind == TrackKind.AUDIO }?.let { saved -> sameLanguage(tracks, saved) }
                ?: return@forEach
            if (!match.selected) {
                current.select(match)
                if (kind == TrackKind.AUDIO) switchedAudio = match.id
            }
            if (kind == TrackKind.AUDIO) audioNow = match.label
        }
        val preferred = settings.audioLanguage
        if (audio == null && preferred != null) {
            // Media3 labels audio "Telugu, Stereo"; mpv "TEL · aac · 2ch".
            val match = tracks.firstOrNull { it.kind == TrackKind.AUDIO && SubtitleChoice.isLanguage(it.label, preferred) }
            if (match != null) {
                if (!match.selected) {
                    current.select(match)
                    switchedAudio = match.id
                }
                audioNow = match.label
            }
        }
        // English subtitles for a film or show in another language, unless dubbed.
        if (subtitle == null && settings.englishSubtitles &&
            SubtitleChoice.wantsEnglish(item.originalLanguage, preferred ?: "te", audioNow)
        ) {
            SubtitleChoice.english(tracks)?.let { if (!it.selected) current.select(it) }
        }
        return switchedAudio
    }

    /** The audio track in the language a saved label starts with ("Telugu, 5.1 surround" → Telugu), if exactly one place to land. */
    private fun sameLanguage(tracks: List<TrackOption>, saved: String): TrackOption? {
        val language = saved.substringBefore(',').substringBefore(" · ").trim()
        if (language.isEmpty() || language.any { it.isDigit() }) return null
        return tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.label.substringBefore(" · ").equals(language, ignoreCase = true) }
    }

    /** One press: off if on; else the track used last, English, or the first. */
    private fun toggleSubtitles(current: PlaybackEngine) {
        val tracks = current.tracks()
        val on = tracks.any { it.kind == TrackKind.SUBTITLE && it.selected && it.id != TrackOption.OFF_ID }
        val target = if (on) {
            tracks.firstOrNull { it.kind == TrackKind.SUBTITLE && it.id == TrackOption.OFF_ID }
        } else {
            SubtitleChoice.toTurnOn(tracks, lastSubtitle)
        }
        target?.let { choose(current, it) }
        subtitlesNow = if (target == null || target.id == TrackOption.OFF_ID) OFF_LABEL else target.label
        showControls()
    }

    private fun choose(current: PlaybackEngine, track: TrackOption) {
        current.select(track)
        if (track.kind == TrackKind.AUDIO) {
            chosenAudio = track.label
        } else {
            chosenSubtitle = track.label
            if (track.id != TrackOption.OFF_ID) lastSubtitle = track.label
        }
        // Audio follows the show. Subtitle ordering can differ from season to season.
        item.showKey?.let {
            showTracks.save(it, audio = chosenAudio.takeIf { track.kind == TrackKind.AUDIO }, subtitle = chosenSubtitle.takeIf { track.kind == TrackKind.SUBTITLE }, season = item.season)
        }
        saveProgress()
    }

    /** Off the main thread; skipped until the length is known. */
    private fun saveProgress(finished: Boolean = false) {
        val current = engine ?: return
        val duration = current.durationMs()
        if (redirecting || duration <= 0 || !::history.isInitialized || !started) return
        val entry = WatchEntry(
            positionMs = if (finished || finishedItem) duration else current.positionMs(),
            durationMs = duration,
            updatedAt = System.currentTimeMillis(),
            audio = chosenAudio,
            subtitle = chosenSubtitle,
        )
        val id = fileId
        saver.execute { history.save(id, entry) }
    }

    override fun onDestroy() {
        saver.shutdown()
        super.onDestroy()
    }

    override fun onTracksChanged() {
        // The restored audio track has taken over: start now rather than at the timeout.
        val id = awaitedAudioId ?: return
        val current = engine ?: return
        if (audioPlaying(current, id)) pendingStart?.let { handler.removeCallbacks(it); it.run() }
    }

    override fun onError(message: String, category: ErrorCategory, positionMs: Long) {
        handler.removeCallbacks(openTimeout)
        val current = engine ?: return
        tracksOpen = false
        fitOpen = false
        settingsOpen = false
        chaptersOpen = false
        if (category == ErrorCategory.NETWORK && retry(current, positionMs)) return
        if ((category == ErrorCategory.FORMAT || category == ErrorCategory.DECODER) &&
            tryHevc(null, positionMs.takeIf { it > 0 } ?: resumePositionMs)) return
        val wantsMpv = current.backend == Backend.MEDIA3 && !triedMpv && BackendSelector.fallbackOnError(category)
        if (wantsMpv && MpvEngine.isSupported) {
            start(Backend.MPV, positionMs.takeIf { started || it > 0 } ?: resumePositionMs)
            return
        }
        failure = when (category) {
            ErrorCategory.NETWORK -> AccessError.NETWORK.title to AccessError.NETWORK.message
            ErrorCategory.FORMAT, ErrorCategory.DECODER ->
                "This video can't play on this TV" to "Its format isn't supported here. It may play on a newer TV or streaming box."
            ErrorCategory.OTHER -> AccessError.UNKNOWN.title to AccessError.UNKNOWN.message
            ErrorCategory.CAMERA_FORMAT ->
                "This is camera footage the TV can't decode" to
                    "It was recorded in a professional format (10-bit 4:2:2 H.264) made for editing, which no TV or streaming stick plays. " +
                    "A copy converted on a computer to ordinary H.264 plays everywhere."
        }
    }

    /**
     * Switches the TV to the film's rate (23.976, 24, 50 Hz…) so every frame
     * shows for the same time. The TV goes black for a moment while it
     * switches, so playback waits for it.
     */
    override fun onVideoFrameRate(fps: Float) {
        if (!settings.matchFrameRate) return
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        val spec = { m: android.view.Display.Mode -> DisplayModeSpec(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate) }
        val target = FrameRateMatch.pick(display.supportedModes.map(spec), spec(display.mode), fps) ?: return
        Log.i("MeghPlayer", "switching TV to ${target.refreshRate} Hz for $fps fps")
        val current = engine ?: return
        if (readyToPlay) current.pause()
        window.attributes = window.attributes.apply { preferredDisplayModeId = target.id }
        modeSwitchAt = android.os.SystemClock.uptimeMillis()
        if (readyToPlay) startPlayback(current)
    }

    override fun onEnded() {
        if (finishedItem) return
        finishedItem = true
        engine?.pause()
        saveProgress(finished = true)
        if (!autoplay || upNext.isEmpty()) return finish()
        // Up next: a 10-second countdown; Select plays at once, Back stops.
        nextIn = NEXT_COUNTDOWN_S
        handler.postDelayed(nextTick, 1000)
    }

    private val nextTick = object : Runnable {
        override fun run() {
            if (--nextIn <= 0) return playNext()
            handler.postDelayed(this, 1000)
        }
    }

    private fun playNext() {
        handler.removeCallbacks(nextTick)
        if (upNext.isEmpty()) return finish()
        playAt(index + 1, fromStart = nextIn >= 0)
    }

    private fun playPrevious() {
        if (hasPrevious) playAt(index - 1, fromStart = false)
    }

    /**
     * Another item of the playlist, in a fresh player: where it was left if
     * part-watched (unless [fromStart], after an episode ended on its own).
     */
    private fun playAt(target: Int, fromStart: Boolean) {
        handler.removeCallbacks(nextTick)
        val next = items.getOrNull(target)?.file ?: return finish()
        saveProgress()
        // The next file may be in another of the combined accounts.
        val email = next.account ?: intent.getStringExtra(EXTRA_EMAIL) ?: return finish()
        val start = if (fromStart) 0 else WatchHistory(this, email).get(next.id)?.takeIf { it.resumable }?.positionMs ?: 0
        startActivity(intent(this, items, target, email, start))
        finish()
    }

    // --- Remote control ---

    private fun setPlaying(current: PlaybackEngine, play: Boolean) {
        wantsPlayback = play
        if (play) startPlayback(current) else current.pause()
        showControls()
    }

    private fun showControls() {
        controlsVisible = true
        controlsNonce++
    }

    // This is the public Activity callback. AndroidX marks its intermediate override restricted.
    // Delegate unhandled events to super so Compose and system shortcuts still receive them.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (nextIn >= 0) {
            if (event.action == KeyEvent.ACTION_UP) when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> playNext()
                KeyEvent.KEYCODE_BACK -> {
                    handler.removeCallbacks(nextTick)
                    finish()
                }
            }
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY || event.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE ||
            event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                engine?.let { setPlaying(it, requestedPlayback(event.keyCode, wantsPlayback)) }
            }
            return true
        }
        if (failure != null && !versionsOpen) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_UP && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER)) {
                if ((item.film?.files?.size ?: 0) > 1) versionsOpen = true
                else engine?.let {
                    retries = 0
                    start(it.backend, it.positionMs())
                }
            }
            return true
        }
        if (tracksOpen || chaptersOpen || fitOpen || settingsOpen || versionsOpen) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    settingsOpen = false
                    versionsOpen = false
                    showControls()
                    fitOpen = false
                    tracksOpen = false
                    chaptersOpen = false
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        val current = engine ?: return super.dispatchKeyEvent(event)
        val down = event.action == KeyEvent.ACTION_DOWN
        val once = down && event.repeatCount == 0
        // The button row under the bar: ◀ ▶ move, Select presses, ▲ goes back up.
        if (onButtons && controlsVisible && failure == null) {
            val buttons = buttons()
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (down && buttons.isNotEmpty()) {
                        val step = if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                        val at = buttons.indexOf(selectedButton).takeIf { it >= 0 } ?: 0
                        selectedButton = buttons[(at + step).coerceIn(0, buttons.lastIndex)]
                        showControls()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    // Only the button that's highlighted, never whatever now sits in its place.
                    if (once && selectedButton in buttons) press(current, selectedButton)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (once) {
                        onButtons = false
                        showControls()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> return true
                KeyEvent.KEYCODE_BACK -> {
                    if (event.action == KeyEvent.ACTION_UP) {
                        onButtons = false
                        controlsVisible = false
                    }
                    return true
                }
            }
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                if (controlsVisible && failure == null) {
                    if (event.action == KeyEvent.ACTION_UP) controlsVisible = false
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (once) openPanel(if (subtitlesNow != null) TrackKind.SUBTITLE else TrackKind.AUDIO)
            KeyEvent.KEYCODE_MENU -> if (once) { zoomFirst = false; settingsOpen = true }
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> if (once) openPanel(TrackKind.AUDIO)
            KeyEvent.KEYCODE_CAPTIONS -> if (once) toggleSubtitles(current)
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (once && upNext.isNotEmpty()) playNext()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (once) playPrevious()
            KeyEvent.KEYCODE_DPAD_DOWN -> if (once) {
                // Straight onto the buttons, starting at Subtitles when there is one.
                val buttons = buttons()
                if (buttons.isNotEmpty()) {
                    onButtons = true
                    selectedButton = if (PlayerButton.SUBTITLES in buttons) PlayerButton.SUBTITLES else buttons.first()
                }
                showControls()
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (once) {
                val skip = if (controlsVisible) null else skipSegment(chapters, current.positionMs(), current.durationMs())
                if (skip == null) setPlaying(current, !wantsPlayback)
                else if (skip.endMs >= current.durationMs()) onEnded() else jumpTo(skip.endMs)
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> seek(current, event, -SEEK_SHORT_MS)
            KeyEvent.KEYCODE_DPAD_RIGHT -> seek(current, event, SEEK_SHORT_MS)
            // With chapters, ⏪ ⏩ go a chapter back or on (⏪ first to the start of this one).
            KeyEvent.KEYCODE_MEDIA_REWIND -> if (chapters.isEmpty()) seek(current, event, -SEEK_LONG_MS) else if (once) jumpChapter(current, forward = false)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (chapters.isEmpty()) seek(current, event, SEEK_LONG_MS) else if (once) jumpChapter(current, forward = true)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    /**
     * Presses add up to one target, shown on the bar, and the player jumps
     * once they stop: each jump reopens the Drive stream, so ten quick
     * presses used to mean ten reconnects in a row. Holding speeds up.
     */
    private fun seek(current: PlaybackEngine, event: KeyEvent, stepMs: Long) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        val speed = when {
            event.repeatCount > 20 -> 6
            event.repeatCount > 6 -> 3
            else -> 1
        }
        val duration = current.durationMs()
        handler.removeCallbacks(endSeek)
        if (seekTarget == null) seekFrom = current.positionMs()
        val from = seekTarget ?: current.positionMs()
        val to = (from + stepMs * speed).coerceIn(0, if (duration > 0) (duration - 1_000).coerceAtLeast(0) else Long.MAX_VALUE)
        seekTarget = to
        preview = previews.near(to)
        handler.removeCallbacks(captureLanding)
        handler.removeCallbacks(commitSeek)
        handler.postDelayed(commitSeek, SEEK_SETTLE_MS)
        showControls()
    }

    private val commitSeek = Runnable {
        val target = seekTarget ?: return@Runnable
        engine?.seekTo(target)
        seekAt = android.os.SystemClock.uptimeMillis()
        handler.removeCallbacks(captureLanding)
        handler.postDelayed(captureLanding, 260)
    }

    private val captureLanding = object : Runnable {
        override fun run() {
            val target = seekTarget ?: return
            val current = engine ?: return
            val elapsed = android.os.SystemClock.uptimeMillis() - seekAt
            if (current.isBuffering() && elapsed < 3500) {
                handler.postDelayed(this, 120)
                return
            }
            if (!current.isBuffering()) previews.capture(current.view, current.positionMs()) {
                if (engine === current && seekTarget == target) preview = it
            }
            handler.postDelayed(endSeek, 850)
        }
    }

    private val endSeek = Runnable { seekTarget = null; preview = null }

    /** Where the current run of presses started, for the "+30 s" in the middle. */
    private var seekFrom = 0L

    /** Where a run of presses will land ("1:12:35"), and by how much ("+30 s"), above the bar's thumb. */
    @Composable
    private fun SeekPill(target: Long, modifier: Modifier) {
        val delta = target - seekFrom
        val amount = kotlin.math.abs(delta)
        val by = (if (delta >= 0) "+" else "−") + if (amount < 60_000) "${amount / 1000} s" else MediaLabels.clock(amount)
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            preview?.let {
                androidx.compose.foundation.Image(it.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.width(158.dp).height(88.dp).clip(MeghShapes.Surface))
                Spacer(Modifier.height(6.dp))
            }
            Row(
            Modifier
                .clip(MeghShapes.Pill)
                .background(MeghColors.Panel)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(MediaLabels.clock(target), style = MaterialTheme.typography.titleMedium.tabular(), color = Color.White, maxLines = 1)
            // Where that is in the film, when it has chapters: "Sweety".
            val list = chapters
            if (list.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    list[MkvChapters.indexAt(list, target)].name, style = MaterialTheme.typography.labelLarge,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(by, style = MaterialTheme.typography.labelLarge.tabular(), color = MeghColors.TextSecondary, maxLines = 1)
            }
        }
    }

    /** The buttons under the bar, in order; only the ones that do something here. */
    private fun buttons(): List<PlayerButton> = PlayerButtons.of(
        audioCount = audioCount, hasSubtitles = subtitlesNow != null, mpv = MpvEngine.isSupported,
        chapters = chapters.size,
    )

    private fun press(current: PlaybackEngine, button: PlayerButton) = when (button) {
        PlayerButton.VIDEO_FIT -> { fitOpen = true }
        PlayerButton.SUBTITLES -> openPanel(TrackKind.SUBTITLE)
        PlayerButton.AUDIO -> openPanel(TrackKind.AUDIO)
        PlayerButton.SETTINGS -> { zoomFirst = false; settingsOpen = true }
        PlayerButton.CHAPTERS -> openChapters()
    }

    /** The subtitle showing ("English"), [OFF_LABEL], or null when the video has none. */
    private fun subtitleState(current: PlaybackEngine): String? {
        val subtitles = current.tracks().filter { it.kind == TrackKind.SUBTITLE && it.id != TrackOption.OFF_ID }
        if (subtitles.isEmpty()) return null
        return subtitles.firstOrNull { it.selected }?.label ?: OFF_LABEL
    }

    // --- Overlay ---

    @Composable
    private fun Overlay() {
        var position by remember { mutableLongStateOf(0L) }
        var duration by remember { mutableLongStateOf(0L) }
        var playing by remember { mutableStateOf(false) }
        var buffering by remember { mutableStateOf(true) }
        var bufferingMs by remember { mutableLongStateOf(0L) }
        LaunchedEffect(engineGeneration) {
            var since = 0L
            var startedAt = -1L
            while (true) {
                engine?.let {
                    // No first-frame signal (mpv, an audio-only file): stand aside once it's playing.
                    if (!started && it.isPlaying() && !it.isBuffering()) {
                        if (startedAt < 0) startedAt = it.positionMs()
                        if (it.positionMs() - startedAt > 1_500) onFirstFrame()
                    }
                    position = it.positionMs()
                    duration = it.durationMs()
                    playing = it.isPlaying()
                    buffering = it.isBuffering()
                    if (playing && !buffering && seekTarget == null && kotlin.math.abs(position - lastSample) >= 8000) {
                        lastSample = position
                        previews.capture(it.view, position)
                    }
                    // Tracks can read as empty for a moment while the stream reopens:
                    // keep the Subtitles button rather than let the row shift under the cursor.
                    subtitleState(it)?.let { state -> subtitlesNow = state }
                    val count = it.tracks().count { t -> t.kind == TrackKind.AUDIO }
                    if (count > 0) audioCount = count
                    it.setControlsShown(controlsVisible)
                }
                val now = android.os.SystemClock.uptimeMillis()
                if (buffering) {
                    if (since == 0L) since = now
                    bufferingMs = now - since
                    if (bufferingMs >= 25_000 && wantsPlayback && started && failure == null) {
                        engine?.let { current ->
                            if (!retry(current, position)) onError("Playback stalled", ErrorCategory.NETWORK, position)
                        }
                        since = now
                    }
                } else {
                    since = 0L
                    bufferingMs = 0L
                }
                delay(500)
            }
        }
        // Controls stay while paused or on the buttons; otherwise they fade after a few seconds.
        LaunchedEffect(controlsNonce, playing, onButtons) {
            if (playing) {
                delay(if (onButtons) CONTROLS_ON_BUTTONS_MS else CONTROLS_VISIBLE_MS)
                controlsVisible = false
                onButtons = false
            } else {
                controlsVisible = true
            }
        }

        Box(Modifier.fillMaxSize()) {
            // End-of-playback replaces the entire overlay, including any fading transport controls.
            if (nextIn >= 0) {
                upNext.firstOrNull()?.let {
                    UpNext(it.title ?: MediaLabels.title(it.file), Modifier.align(Alignment.BottomEnd))
                }
                return@Box
            }
            // Netflix-style: the film's picture and name while it opens, not a black screen.
            AnimatedVisibility(!started && failure == null, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
                LoadingScreen()
            }
            if (buffering && failure == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    AndroidView(factory = { ProgressBar(it) }, modifier = Modifier.size(46.dp))
                    // A long wait says why, rather than looking frozen.
                    val note = when {
                        bufferingMs > 15_000 -> "Still loading. If this TV uses a VPN, it may be slowing Google Drive down."
                        bufferingMs > 3_000 -> "Loading… slow connection"
                        else -> null
                    }
                    note?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            modifier = Modifier.clip(MeghShapes.Pill).background(MeghColors.Veil).padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            // The panels take the controls' place: one thing on screen at a time.
            val panelOpen = settingsOpen || versionsOpen || fitOpen || tracksOpen || (chaptersOpen && chapters.isNotEmpty())
            if (!panelOpen && !controlsVisible && playing && nextIn < 0) {
                skipSegment(chapters, position, duration)?.let {
                    Text("OK   ${it.label}", color = Color.Black, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(40.dp).clip(MeghShapes.Pill)
                            .background(Color.White).padding(horizontal = 18.dp, vertical = 12.dp))
                }
            }
            AnimatedVisibility(
                controlsVisible && started && failure == null && !panelOpen, Modifier.fillMaxSize(),
                fadeIn(androidx.compose.animation.core.tween(MeghMotion.MS)), fadeOut(androidx.compose.animation.core.tween(MeghMotion.MS)),
            ) {
                Controls(seekTarget ?: position, duration, playing, buffering, seeking = seekTarget != null)
            }
            failure?.let { (title, message) ->
                Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
                    val hint = when {
                        (item.film?.files?.size ?: 0) > 1 -> "  Press Select to choose another version."
                        engine != null -> "  Press Select to retry."
                        else -> ""
                    }
                    MessageScreen(title, message + hint)
                }
            }
            if (settingsOpen) {
                val current = engine
                val technical = remember(current, duration, audioCount) {
                    listOfNotNull(current?.backend?.name) + current?.technicalInfo().orEmpty() +
                        listOfNotNull(item.file.sizeBytes?.takeIf { duration > 0 }?.let {
                            bitrateLabel(it * 8000 / duration)?.let { rate -> "$rate average · ${MediaLabels.bytes(it)}" }
                        })
                }
                PlaybackPanel(Modifier.align(Alignment.CenterEnd), tuning, subtitlesNow != null, zoomFirst, ::tune,
                    if ((item.film?.files?.size ?: 0) > 1) ({ settingsOpen = false; versionsOpen = true }) else null,
                    if (hasPrevious) ::playPrevious else null, if (upNext.isNotEmpty()) ::playNext else null, technical, autoplay) {
                    autoplay = !autoplay
                    settings.autoplayNext = autoplay
                }
            }
            if (versionsOpen) item.film?.let { film ->
                VersionMenu(film.info.displayTitle, film.files, fileId, { versionsOpen = false; showControls() }, ::switchVersion)
            }
            if (fitOpen) FitPanel(Modifier.align(Alignment.BottomCenter))
            if (tracksOpen) {
                if (panelKind == TrackKind.SUBTITLE) {
                    SubtitlePreview(subtitleStyle, Modifier.align(Alignment.TopCenter).padding(top = 20.dp).width(480.dp).height(94.dp))
                }
                TracksPanel(Modifier.align(Alignment.BottomCenter))
            }
            if (chaptersOpen && chapters.isNotEmpty()) {
                ChaptersPanel(Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    /**
     * What shows from Play until the first picture: the backdrop, dimmed, and
     * the name, bottom left. The backdrop is the one Home showed, so Coil has
     * it on disk already. Personal videos get the name on black.
     */
    @Composable
    private fun LoadingScreen() {
        val backdrop = item.backdrop
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (backdrop != null) {
                coil.compose.AsyncImage(
                    model = backdrop,
                    imageLoader = loadingImages,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    alpha = 0.45f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to MeghColors.ScrimStrong)))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 64.dp, end = 64.dp, bottom = 72.dp)) {
                Text(
                    item.title ?: MediaLabels.title(item.file),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    /** TMDb pictures need no sign-in; shares Coil's disk cache with the rest of Megh. */
    private val loadingImages by lazy { coil.ImageLoader(this) }

    /** "Up next" over the end of a video, counting down. */
    @Composable
    private fun UpNext(name: String, modifier: Modifier) {
        Column(
            modifier
                .padding(48.dp)
                .width(360.dp)
                .clip(MeghShapes.Surface)
                .background(MeghColors.Panel)
                .padding(20.dp),
        ) {
            Text("Up next in $nextIn", style = MaterialTheme.typography.labelMedium, color = MeghColors.TextMuted)
            Spacer(Modifier.height(4.dp))
            Text(name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Text("Select to play now · Back to stop", style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted)
        }
    }

    /**
     * Netflix's TV player: the name at the top right (an episode's number and
     * name under it), and at the bottom a round play button, then a bar that
     * never moves: time played and the total length sit in fixed-width slots
     * with fixed-width digits. The choices follow as pills. Only the look; the
     * remote works as before.
     */
    @Composable
    private fun Controls(position: Long, duration: Long, playing: Boolean, buffering: Boolean, seeking: Boolean) {
        val parts = remember { (item.title ?: MediaLabels.title(item.file)).split(" · ", limit = 3) }
        val named = remember { Regex("""^(.*) \((\d{4})\)$""").find(parts.first()) }
        val name = named?.groupValues?.get(1) ?: parts.first()
        val list = chapters
        val subtitle = listOfNotNull(
            if (parts.size >= 2) episodeLine(parts[1], parts.getOrNull(2)) else named?.groupValues?.get(2),
            if (parts.size < 2 && duration > 0) MediaLabels.duration(duration) else null,
            list.takeIf { it.isNotEmpty() }?.let { it[MkvChapters.indexAt(it, position)].name },
        ).joinToString("  ·  ").ifBlank { null }
        val clock = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium).tabular()
        val dimmed = onButtons && !seeking
        Box(Modifier.fillMaxSize()) {
            val paused = !playing && !seeking && !buffering
            if (paused) {
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                    listOf(Color.Black.copy(alpha = .64f), Color.Transparent),
                )))
            } else {
                Box(Modifier.fillMaxWidth().height(180.dp).background(Brush.verticalGradient(listOf(MeghColors.Scrim, Color.Transparent))))
            }
            Column(
                modifier = if (paused) Modifier.align(Alignment.CenterStart).padding(start = 64.dp).fillMaxWidth(.6f)
                    else Modifier.align(Alignment.TopStart).padding(top = 40.dp, start = 64.dp).fillMaxWidth(.6f),
            ) {
                if (paused) {
                    TitleArt(name, item.logo, loadingImages, Modifier.fillMaxWidth(.78f), height = 72.dp,
                        style = MaterialTheme.typography.displaySmall.copy(color = Color.White))
                    Spacer(Modifier.height(6.dp))
                } else Text(
                    name,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) Text(
                    subtitle, style = MaterialTheme.typography.bodyMedium,
                    color = if (paused) Color.White else MeghColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.46f), MeghColors.ScrimStrong)))
                    .padding(start = 64.dp, end = 64.dp, top = 128.dp, bottom = 32.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The round button shows what Select does now.
                    Box(
                        Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if (dimmed) MeghColors.TextTertiary else Color.White)
                            .semantics {
                                role = Role.Button
                                contentDescription = if (playing) "Pause" else "Play"
                                onClick { engine?.let { setPlaying(it, !playing) }; true }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, size = 23.dp, tint = Color.Black)
                    }
                    Spacer(Modifier.width(16.dp))
                    // Fixed slots either side: the bar's ends never shift as the digits change.
                    Text(
                        MediaLabels.clock(position.coerceAtLeast(0)), style = clock, color = Color.White, maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(ClockSlot),
                    )
                    Spacer(Modifier.width(16.dp))
                    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
                    Box(Modifier.weight(1f).height(20.dp), contentAlignment = Alignment.CenterStart) {
                        Box(
                            Modifier.fillMaxWidth().height(if (seeking) 9.dp else 6.dp).clip(MeghShapes.Pill).background(MeghColors.Hairline)
                                // A small gap where each chapter starts.
                                .drawWithContent {
                                    drawContent()
                                    if (duration > 0) {
                                        val gap = 2.dp.toPx()
                                        list.drop(1).forEach { c ->
                                            val x = size.width * (c.startMs.toFloat() / duration)
                                            drawRect(Color.Black, topLeft = Offset(x - gap / 2, 0f), size = Size(gap, size.height))
                                        }
                                    }
                                },
                        ) {
                            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(if (dimmed) MeghColors.TextTertiary else Color.White))
                        }
                        // The thumb, only where it means something: seeking or paused.
                        if (seeking || !playing) Box(
                            Modifier.align(Alignment.CenterStart).atFraction(progress, centred = true).size(14.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape).background(Color.White),
                        )
                        // Where a seek will land, above the thumb; takes no room, so nothing moves.
                        if (seeking) SeekPill(position, Modifier.align(Alignment.CenterStart).atFraction(progress, centred = true, above = 18.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (duration > 0) MediaLabels.clock(duration) else "", style = clock,
                        color = MeghColors.TextSecondary, maxLines = 1, modifier = Modifier.width(ClockSlot),
                    )
                }
                Spacer(Modifier.height(18.dp))
                // Equal slots keep Screen centered as the active mode and focus change.
                Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    buttons().forEach { button ->
                        ControlButton(
                            buttonLabel(button),
                            activate = { engine?.let { press(it, button) } },
                            selected = onButtons && button == selectedButton,
                            icon = buttonIcon(button),
                        )
                    }
                }
            }
        }
    }

    /** Keep the timeline steady as the number of digits changes. */
    private val ClockSlot = 78.dp


    /**
     * Places this at [fraction] of the parent's width (its centre there when
     * [centred]), kept inside the parent, [above] the line when given. Takes
     * no space of its own, so the bar never resizes for it.
     */
    private fun Modifier.atFraction(fraction: Float, centred: Boolean, above: androidx.compose.ui.unit.Dp = 0.dp): Modifier =
        layout { measurable, constraints ->
            // Its own height, not the bar's: the seek pill is taller than the 20 dp bar row.
            val placeable = measurable.measure(androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth))
            val width = constraints.maxWidth
            val x = (width * fraction - if (centred) placeable.width / 2f else 0f).toInt()
                .coerceIn(0, (width - placeable.width).coerceAtLeast(0))
            val height = if (above > 0.dp) 0 else placeable.height
            layout(width, height) {
                // Zero height and centred: y 0 is the bar's middle, so the bottom sits [above] it.
                val y = if (above > 0.dp) -placeable.height - above.roundToPx() else 0
                placeable.place(x, y)
            }
        }

    private fun buttonLabel(button: PlayerButton): String = when (button) {
        PlayerButton.SETTINGS -> "Settings"
        PlayerButton.SUBTITLES -> subtitlesNow?.takeUnless { it == OFF_LABEL || it.isBlank() } ?: "Subtitles"
        PlayerButton.VIDEO_FIT -> if (videoFit == VideoFit.CUSTOM) "Screen · ${tuning.zoom}%" else "Screen · ${videoFit.label}"
        PlayerButton.AUDIO -> "Audio"
        PlayerButton.CHAPTERS -> "Chapters"
    }

    /** The drawn icon before a button's words: ✓ on subtitles that are on. */
    private fun buttonIcon(button: PlayerButton): Int = when (button) {
        PlayerButton.AUDIO -> R.drawable.ic_track_controls
        PlayerButton.VIDEO_FIT -> R.drawable.ic_tv
        PlayerButton.SUBTITLES -> R.drawable.ic_subtitles
        PlayerButton.CHAPTERS -> R.drawable.ic_list
        PlayerButton.SETTINGS -> R.drawable.ic_settings
    }

    /** Focus changes the colours only, preserving the row's spacing. */
    @Composable
    private fun ControlButton(label: String, activate: () -> Unit, selected: Boolean, icon: Int) {
        val background by animateColorAsState(if (selected) Color.White else MeghColors.Button, tween(110), label = "Button")
        val color by animateColorAsState(if (selected) Color.Black else MeghColors.Text, tween(110), label = "Label")
        val reveal = remember { BringIntoViewRequester() }
        LaunchedEffect(selected, onButtons) {
            if (selected) reveal.bringIntoView()
        }
        Row(
            Modifier
                .bringIntoViewRequester(reveal)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    this.selected = selected
                    onClick { activate(); true }
                }
                .width(138.dp)
                .height(35.dp)
                .clip(MeghShapes.Pill)
                .background(background)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, 15.dp, tint = color)
            Spacer(Modifier.width(8.dp))
            Text(label, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = color, maxLines = 1)
        }
    }
    /** Applies to the showing subtitles at once, and is remembered for next time. */
    private fun restyle(style: SubtitleStyle) {
        subtitleStyle = style
        settings.subtitleStyle = style
        engine?.setSubtitleStyle(style)
    }

    /**
     * Audio, Subtitles and Subtitle style side by side at the bottom, as on
     * Netflix's TV player. Opens at once (no slide), on the current choice in
     * the column asked for; Left and Right move between columns. A pick applies
     * straight away and the ✓ moves, so it can be heard or seen before Back.
     */
    @Composable
    private fun TracksPanel(modifier: Modifier) {
        val current = engine ?: return
        val all = remember(current) { current.tracks() }
        // Picks show at once; the engine reports them a moment later.
        var picked by remember { mutableStateOf(emptyMap<TrackKind, String>()) }
        fun isOn(track: TrackOption) = picked[track.kind]?.let { it == track.id } ?: track.selected
        val audio = all.filter { it.kind == TrackKind.AUDIO }
        // Off first among subtitles, as on Netflix.
        val subtitles = all.filter { it.kind == TrackKind.SUBTITLE }.sortedBy { it.id != TrackOption.OFF_ID }
        val first = remember { FocusRequester() }
        val focusKind = panelKind.takeIf { kind -> (if (kind == TrackKind.AUDIO) audio else subtitles).isNotEmpty() }
            ?: if (audio.isNotEmpty()) TrackKind.AUDIO else TrackKind.SUBTITLE
        val focusOn = (if (focusKind == TrackKind.AUDIO) audio else subtitles).let { l -> l.firstOrNull { it.selected } ?: l.firstOrNull() }
        val canSwitch = MpvEngine.isSupported
        BottomPanel(modifier.width(if (panelKind == TrackKind.AUDIO) 530.dp else 760.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (panelKind == TrackKind.AUDIO && (audio.isNotEmpty() || canSwitch)) PanelColumn("Audio", Modifier.weight(1f)) {
                    audio.forEach { track ->
                        PanelRow(
                            track.label, isOn(track),
                            onClick = { choose(current, track); picked = picked + (track.kind to track.id) },
                            modifier = if (track == focusOn) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                    if (canSwitch) {
                        val other = if (current.backend == Backend.MEDIA3) "mpv" else "Media3"
                        PanelRow(
                            "Trouble playing? Switch to $other", false,
                            onClick = {
                                userChoseBackend = true
                                tracksOpen = false
                                start(if (current.backend == Backend.MEDIA3) Backend.MPV else Backend.MEDIA3, current.positionMs())
                            },
                            modifier = if (focusOn == null) Modifier.focusRequester(first) else Modifier,
                            muted = true,
                        )
                    }
                }
                if (panelKind == TrackKind.SUBTITLE && subtitles.isNotEmpty()) {
                    PanelColumn("Subtitles", Modifier.weight(1f)) {
                        subtitles.forEach { track ->
                            PanelRow(
                                track.label, isOn(track),
                                onClick = {
                                    choose(current, track)
                                    picked = picked + (track.kind to track.id)
                                    subtitlesNow = if (track.id == TrackOption.OFF_ID) OFF_LABEL else track.label
                                },
                                modifier = if (track == focusOn) Modifier.focusRequester(first) else Modifier,
                            )
                        }
                    }
                    PanelColumn("Subtitle style", Modifier.weight(1f)) {
                        subtitleChoices(subtitleStyle, ::restyle).forEach { option ->
                            ListRow(option.change, option.label, trailing = option.value)
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { focusSoon(first) }
    }

    @Composable
    private fun FitPanel(modifier: Modifier) {
        BottomPanel(modifier.width(670.dp)) {
            ScreenSizeOptions(videoFit) { mode ->
                tune(tuning.copy(fit = mode))
                if (mode == VideoFit.CUSTOM) { zoomFirst = true; settingsOpen = true }
                fitOpen = false
                selectedButton = PlayerButton.VIDEO_FIT
                onButtons = true
                showControls()
            }
        }
    }

    /** The chapters as a table, number | name | start, opening on the one playing; Select jumps there. */
    @Composable
    private fun ChaptersPanel(modifier: Modifier) {
        val current = engine ?: return
        val list = chapters
        val playingAt = remember { MkvChapters.indexAt(list, seekTarget ?: current.positionMs()) }
        val first = remember { FocusRequester() }
        val state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (playingAt - 2).coerceAtLeast(0))
        val number = MaterialTheme.typography.labelLarge.tabular()
        BottomPanel(modifier) {
            Text("Chapters", style = MaterialTheme.typography.headlineSmall, color = Color.White, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
            LazyColumn(
                state = state,
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(list.size, key = { list[it].startMs }) { i ->
                    val c = list[i]
                    // Megh's list row, with fixed columns so numbers, names and times line up row under row.
                    ListRow(
                        onClick = { chaptersOpen = false; jumpTo(c.startMs) },
                        // "Chapter 7" says nothing the number doesn't.
                        title = if (c.name.equals("Chapter ${i + 1}", ignoreCase = true) || c.name.isBlank()) "Chapter ${i + 1}" else c.name,
                        modifier = if (i == playingAt) Modifier.focusRequester(first) else Modifier,
                        trailing = MediaLabels.clock(c.startMs),
                        leading = {
                            Box(Modifier.width(24.dp)) { if (i == playingAt) Icon(R.drawable.ic_play, 16.dp) }
                            Text(
                                "${i + 1}", style = number, maxLines = 1, modifier = Modifier.width(32.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            )
                        },
                    )
                }
            }
        }
        LaunchedEffect(Unit) { focusSoon(first) }
    }

    /** Focus on the next frame the target is laid out: no fixed waits. */
    private suspend fun focusSoon(target: FocusRequester) {
        repeat(6) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { target.requestFocus() }.getOrDefault(false)) return
        }
    }

    /** The dark rounded panel along the bottom, inset from the edges. */
    @Composable
    private fun BottomPanel(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        Column(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 48.dp, vertical = 32.dp)
                .clip(MeghShapes.Surface)
                .background(MeghColors.Panel)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            content = content,
        )
    }

    /** One column of the tracks panel: a heading over its rows, scrolling if long. */
    @Composable
    private fun PanelColumn(title: String, modifier: Modifier, content: @Composable () -> Unit) {
        Column(modifier.focusGroup()) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
            Column(
                Modifier.heightIn(max = 280.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) { content() }
        }
    }

    /** A track or setting: Megh's [ListRow], with its check column and the value under the name. */
    @Composable
    private fun PanelRow(
        label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier,
        trailing: String? = null, muted: Boolean = false, value: String? = null,
    ) {
        ListRow(onClick, label, modifier, subtitle = value, checked = selected, trailing = trailing, muted = muted)
    }
}
