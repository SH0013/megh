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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import dev.megh.tv.playback.DriveStreamProxy
import dev.megh.tv.playback.ErrorCategory
import dev.megh.tv.playback.FrameRateMatch
import dev.megh.tv.playback.Media3Engine
import dev.megh.tv.playback.MpvEngine
import dev.megh.tv.playback.PlaybackEngine
import dev.megh.tv.playback.ProbeReport
import dev.megh.tv.playback.SubtitleChoice
import dev.megh.tv.playback.TrackKind
import dev.megh.tv.playback.TrackOption
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.settings.SubtitleStyle
import dev.megh.tv.settings.next
import dev.megh.tv.ui.theme.MeghColors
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

        private const val SEEK_SHORT_MS = 10_000L
        private const val SEEK_LONG_MS = 30_000L

        /** Quiet time after the last press before the player actually jumps. */
        private const val SEEK_SETTLE_MS = 700L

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
    enum class PlayerButton { PREVIOUS, SUBTITLES, AUDIO, NEXT }

    data class Item(
        val file: DriveFile,
        val title: String? = null,
        val originalLanguage: String? = null,
        val showKey: String? = null,
        /** A picture for the loading screen: the episode's still or the title's backdrop (TMDb). */
        val backdrop: String? = null,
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

    /** The audio playing ("Telugu") and how many tracks there are; refreshed by the overlay. */
    private var audioNow by mutableStateOf<String?>(null)
    private var audioCount by mutableIntStateOf(0)

    private fun openPanel(kind: TrackKind) {
        panelKind = kind
        onButtons = false
        tracksOpen = true
    }
    private var failure by mutableStateOf<Pair<String, String>?>(null)
    private var engineGeneration by mutableIntStateOf(0)
    private val settings by lazy { AppSettings(this) }
    private var modeSwitchAt = 0L

    /** A picture is on screen; until then the loading screen covers the black. */
    private var started by mutableStateOf(false)

    override fun onFirstFrame() {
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
    private var subtitleStyle by mutableStateOf(SubtitleStyle())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
    }

    override fun onStop() {
        handler.removeCallbacks(saveTick)
        handler.removeCallbacks(nextTick)
        handler.removeCallbacks(openTimeout)
        handler.removeCallbacks(commitSeek)
        handler.removeCallbacks(endSeek)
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

    private fun releaseEngine() {
        engine?.release()
        engine = null
        container.removeAllViews()
    }

    // --- PlaybackEngine.Listener ---

    override fun onReady(probe: ProbeReport?) {
        handler.removeCallbacks(openTimeout)
        val current = engine ?: return
        if (current.backend == Backend.MEDIA3 && probe != null && !triedMpv && !userChoseBackend &&
            MpvEngine.isSupported
        ) {
            if (BackendSelector.afterProbe(probe) is Decision.SwitchToMpv) {
                start(Backend.MPV, current.positionMs())
                return
            }
        }
        restoreTracks(current)
        // Not into a black screen: wait out a refresh-rate switch that's under way.
        val wait = modeSwitchAt + MODE_SWITCH_MS - android.os.SystemClock.uptimeMillis()
        if (wait > 0) handler.postDelayed({ if (engine === current) current.play() }, wait) else current.play()
        showControls()
    }

    /**
     * The audio and subtitles chosen last time for this video, matched by
     * label. With no audio chosen yet, the preferred language from Settings.
     */
    private fun restoreTracks(current: PlaybackEngine) {
        val tracks = current.tracks()
        // This video's own choice, else the one made in this show's other episodes.
        val showKey = item.showKey
        val audio = chosenAudio ?: showKey?.let(showTracks::audio)
        val subtitle = chosenSubtitle ?: showKey?.let(showTracks::subtitle)
        subtitle?.takeIf { it != OFF_LABEL }?.let { lastSubtitle = it }
        // Selection applies asynchronously: remember what audio is now meant to play.
        var audioNow = tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.selected }?.label
        listOf(TrackKind.AUDIO to audio, TrackKind.SUBTITLE to subtitle).forEach { (kind, label) ->
            val match = tracks.firstOrNull { it.kind == kind && it.label == label } ?: return@forEach
            if (!match.selected) current.select(match)
            if (kind == TrackKind.AUDIO) audioNow = match.label
        }
        val preferred = settings.audioLanguage
        if (audio == null && preferred != null) {
            // Media3 labels audio "Telugu, Stereo"; mpv "TEL · aac · 2ch".
            val match = tracks.firstOrNull { it.kind == TrackKind.AUDIO && SubtitleChoice.isLanguage(it.label, preferred) }
            if (match != null) {
                if (!match.selected) current.select(match)
                audioNow = match.label
            }
        }
        // English subtitles for a film or show in another language, unless dubbed.
        if (subtitle == null && settings.englishSubtitles &&
            SubtitleChoice.wantsEnglish(item.originalLanguage, preferred ?: "te", audioNow)
        ) {
            SubtitleChoice.english(tracks)?.let { if (!it.selected) current.select(it) }
        }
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
        // The rest of the show follows this choice.
        item.showKey?.let {
            showTracks.save(it, audio = chosenAudio.takeIf { track.kind == TrackKind.AUDIO }, subtitle = chosenSubtitle.takeIf { track.kind == TrackKind.SUBTITLE })
        }
        saveProgress()
    }

    /** Off the main thread; skipped until the length is known. */
    private fun saveProgress(finished: Boolean = false) {
        val current = engine ?: return
        val duration = current.durationMs()
        if (duration <= 0 || !::history.isInitialized) return
        val entry = WatchEntry(
            positionMs = if (finished) duration else current.positionMs(),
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

    override fun onTracksChanged() = Unit

    override fun onError(message: String, category: ErrorCategory, positionMs: Long) {
        handler.removeCallbacks(openTimeout)
        val current = engine ?: return
        val wantsMpv = current.backend == Backend.MEDIA3 && !triedMpv && BackendSelector.fallbackOnError(category)
        if (wantsMpv && MpvEngine.isSupported) {
            start(Backend.MPV, positionMs)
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
        val wasPlaying = current.isPlaying()
        if (wasPlaying) current.togglePause()
        window.attributes = window.attributes.apply { preferredDisplayModeId = target.id }
        modeSwitchAt = android.os.SystemClock.uptimeMillis()
        if (wasPlaying) {
            handler.postDelayed({ if (engine === current && !current.isPlaying()) current.togglePause() }, MODE_SWITCH_MS)
        }
    }

    override fun onEnded() {
        saveProgress(finished = true)
        if (upNext.isEmpty()) return finish()
        // Up next: a 10-second countdown; Select plays at once, Back stops.
        nextIn = NEXT_COUNTDOWN_S
        handler.post(nextTick)
    }

    private val nextTick = object : Runnable {
        override fun run() {
            if (nextIn <= 0) return playNext()
            nextIn--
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

    private fun showControls() {
        controlsVisible = true
        controlsNonce++
    }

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
        if (tracksOpen) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) tracksOpen = false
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
            // ▲ and Menu open the subtitles list (the one reached for most); the audio key, audio.
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_MENU,
            -> if (once) openPanel(if (subtitlesNow != null) TrackKind.SUBTITLE else TrackKind.AUDIO)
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
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            -> if (once) {
                current.togglePause()
                showControls()
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> seek(current, event, -SEEK_SHORT_MS)
            KeyEvent.KEYCODE_DPAD_RIGHT -> seek(current, event, SEEK_SHORT_MS)
            KeyEvent.KEYCODE_MEDIA_REWIND -> seek(current, event, -SEEK_LONG_MS)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> seek(current, event, SEEK_LONG_MS)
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
        val to = (from + stepMs * speed).coerceIn(0, if (duration > 0) duration - 1_000 else Long.MAX_VALUE)
        seekTarget = to
        handler.removeCallbacks(commitSeek)
        handler.postDelayed(commitSeek, SEEK_SETTLE_MS)
        showControls()
    }

    private val commitSeek = Runnable {
        val target = seekTarget ?: return@Runnable
        engine?.seekTo(target)
        // Keep showing the target until the player has caught up.
        handler.postDelayed(endSeek, 600)
    }

    private val endSeek = Runnable { seekTarget = null }

    /** Where the current run of presses started, for the "+30 s" in the middle. */
    private var seekFrom = 0L

    /** "» +30 s" / "« −1:20" in the middle of the screen while skipping, as on Netflix. */
    @Composable
    private fun SeekBadge(target: Long, modifier: Modifier) {
        val delta = target - seekFrom
        val amount = kotlin.math.abs(delta)
        val text = if (amount < 60_000) "${amount / 1000} s" else MediaLabels.clock(amount)
        Column(
            modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x99000000))
                .padding(horizontal = 28.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                (if (delta >= 0) "»  +" else "«  −") + text,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(MediaLabels.clock(target), style = MaterialTheme.typography.bodyMedium, color = Color(0xCCFFFFFF))
        }
    }

    /** The buttons under the bar, in order; only the ones that do something here. */
    private fun buttons(): List<PlayerButton> = buildList {
        if (hasPrevious) add(PlayerButton.PREVIOUS)
        if (subtitlesNow != null) add(PlayerButton.SUBTITLES)
        // Always there, as on Netflix, even with one track: looking for it and not finding it is worse.
        if (audioCount > 0 || MpvEngine.isSupported) add(PlayerButton.AUDIO)
        if (upNext.isNotEmpty()) add(PlayerButton.NEXT)
    }

    private fun press(current: PlaybackEngine, button: PlayerButton) = when (button) {
        PlayerButton.PREVIOUS -> playPrevious()
        PlayerButton.SUBTITLES -> openPanel(TrackKind.SUBTITLE)
        PlayerButton.AUDIO -> openPanel(TrackKind.AUDIO)
        PlayerButton.NEXT -> playNext()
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
                        if (it.positionMs() - startedAt > 1_500) started = true
                    }
                    position = it.positionMs()
                    duration = it.durationMs()
                    playing = it.isPlaying()
                    buffering = it.isBuffering()
                    // Tracks can read as empty for a moment while the stream reopens:
                    // keep the Subtitles button rather than let the row shift under the cursor.
                    subtitleState(it)?.let { state -> subtitlesNow = state }
                    val audio = it.tracks().filter { t -> t.kind == TrackKind.AUDIO }
                    if (audio.isNotEmpty()) {
                        audioCount = audio.size
                        audioNow = audio.firstOrNull { t -> t.selected }?.label
                    }
                    it.setControlsShown(controlsVisible)
                }
                val now = android.os.SystemClock.uptimeMillis()
                if (buffering) {
                    if (since == 0L) since = now
                    bufferingMs = now - since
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
            // Netflix-style: the film's picture and name while it opens, not a black screen.
            AnimatedVisibility(!started && failure == null, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
                LoadingScreen()
            }
            if (buffering && failure == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    AndroidView(factory = { ProgressBar(it) }, modifier = Modifier.size(56.dp))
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
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            AnimatedVisibility(controlsVisible && started && failure == null, Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
                Controls(seekTarget ?: position, duration, playing)
            }
            seekTarget?.let { if (failure == null) SeekBadge(it, Modifier.align(Alignment.Center)) }
            failure?.let { (title, message) ->
                Box(Modifier.fillMaxSize().background(MeghColors.Night)) {
                    MessageScreen(title, message)
                }
            }
            if (tracksOpen) {
                TracksPanel(Modifier.align(Alignment.CenterEnd))
            }
            if (nextIn >= 0) upNext.firstOrNull()?.let { UpNext(it.title ?: MediaLabels.title(it.file), Modifier.align(Alignment.BottomEnd)) }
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
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xE6000000))))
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
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xE6141414))
                .padding(20.dp),
        ) {
            Text("Up next in $nextIn", style = MaterialTheme.typography.labelMedium, color = MeghColors.TextMuted)
            Spacer(Modifier.height(4.dp))
            Text(name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Text("Select to play now · Back to stop", style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted)
        }
    }

    @Composable
    private fun Controls(position: Long, duration: Long, playing: Boolean) {
        val name = remember { item.title ?: MediaLabels.title(item.file) }
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                    .padding(start = 48.dp, end = 48.dp, top = 72.dp, bottom = 32.dp),
            ) {
                Text(name, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                // The bar, then the time left: nothing else, as on Netflix.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, size = 20.dp, tint = Color.White)
                    Spacer(Modifier.width(14.dp))
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x40FFFFFF))) {
                        val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(if (onButtons) Color(0xB3FFFFFF) else MeghColors.Indigo))
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (duration > 0) MediaLabels.clock((duration - position).coerceAtLeast(0)) else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                }
                Spacer(Modifier.height(18.dp))
                // Centred under the bar, as on Netflix.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                    buttons().forEach { button ->
                        ControlButton(buttonLabel(button), selected = onButtons && button == selectedButton)
                    }
                }
            }
        }
    }

    private fun buttonLabel(button: PlayerButton): String = when (button) {
        PlayerButton.PREVIOUS -> if (item.showKey != null) "⏮  Previous episode" else "⏮  Previous"
        // "English, Forced" → "English": the language is what matters on a button.
        PlayerButton.SUBTITLES -> "Subtitles: " + when (val now = subtitlesNow?.substringBefore(',')?.substringBefore(" · ")) {
            null -> OFF_LABEL
            // A track without a language tag ("Unknown (und)"): just say it's on.
            else -> if (now.contains("Unknown", ignoreCase = true) || now.contains("(und)")) "On" else now
        }
        PlayerButton.AUDIO -> "Audio: " + (audioNow?.substringBefore(',')?.substringBefore(" · ")?.takeUnless { it.contains("Unknown", ignoreCase = true) } ?: "Default")
        PlayerButton.NEXT -> if (item.showKey != null) "Next episode  ⏭" else "Next  ⏭"
    }

    /** A pill: white with black text when selected, like the rest of Megh's buttons. */
    @Composable
    private fun ControlButton(label: String, selected: Boolean) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) Color.Black else Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (selected) Color.White else Color(0x33FFFFFF))
                .padding(horizontal = 18.dp, vertical = 9.dp),
        )
    }

    /** Applies to the showing subtitles at once, and is remembered for next time. */
    private fun restyle(style: SubtitleStyle) {
        subtitleStyle = style
        settings.subtitleStyle = style
        engine?.setSubtitleStyle(style)
    }

    /** Subtitles (with their style) or audio, one list at a time, opening on the current choice. */
    @Composable
    private fun TracksPanel(modifier: Modifier) {
        val current = engine ?: return
        val kind = panelKind
        val tracks = remember(current, kind) { current.tracks().filter { it.kind == kind } }
        // Off first among subtitles, as on Netflix.
        val ordered = if (kind == TrackKind.SUBTITLE) tracks.sortedBy { it.id != TrackOption.OFF_ID } else tracks
        val first = remember { FocusRequester() }
        val focusOn = ordered.firstOrNull { it.selected } ?: ordered.firstOrNull()
        Column(
            modifier
                .fillMaxHeight()
                .padding(vertical = 24.dp)
                .width(400.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
                .background(Color(0xF2141414))
                .padding(top = 36.dp, start = 28.dp, end = 28.dp),
        ) {
            Text(if (kind == TrackKind.AUDIO) "Audio" else "Subtitles", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 32.dp, top = 4.dp)) {
                items(ordered, key = { "${it.kind}:${it.id}" }) { track ->
                    PanelRow(
                        label = track.label,
                        selected = track.selected,
                        onClick = { choose(current, track); tracksOpen = false },
                        modifier = if (track == focusOn) Modifier.focusRequester(first) else Modifier,
                    )
                }
                if (kind == TrackKind.SUBTITLE && tracks.isNotEmpty()) {
                    item("hstyle") { Text("Subtitle style", style = MaterialTheme.typography.labelMedium, color = MeghColors.TextMuted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) }
                    item("size") { PanelRow("Size: ${subtitleStyle.size.label}", false, { restyle(subtitleStyle.copy(size = subtitleStyle.size.next())) }, Modifier) }
                    item("colour") { PanelRow("Colour: ${subtitleStyle.color.label}", false, { restyle(subtitleStyle.copy(color = subtitleStyle.color.next())) }, Modifier) }
                    item("position") { PanelRow("Position: ${subtitleStyle.position.label}", false, { restyle(subtitleStyle.copy(position = subtitleStyle.position.next())) }, Modifier) }
                    item("background") { PanelRow("Background: ${subtitleStyle.background.label}", false, { restyle(subtitleStyle.copy(background = subtitleStyle.background.next())) }, Modifier) }
                }
                if (kind == TrackKind.AUDIO && MpvEngine.isSupported) {
                    item("player") {
                        val other = if (current.backend == Backend.MEDIA3) "mpv" else "Media3"
                        Spacer(Modifier.height(10.dp))
                        PanelRow(
                            label = "Having trouble? Switch player to $other",
                            selected = false,
                            onClick = {
                                userChoseBackend = true
                                tracksOpen = false
                                start(if (current.backend == Backend.MEDIA3) Backend.MPV else Backend.MEDIA3, current.positionMs())
                            },
                            modifier = if (tracks.isEmpty()) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                }
            }
        }
        LaunchedEffect(kind) {
            repeat(5) {
                if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(50)
            }
        }
    }

    @Composable
    private fun PanelRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = MeghColors.Text,
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                Text(if (selected) "✓  $label" else label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
