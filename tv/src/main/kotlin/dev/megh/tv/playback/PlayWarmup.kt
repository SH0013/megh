package dev.megh.tv.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.megh.core.drive.DriveFile
import dev.megh.core.media.Chapter
import dev.megh.core.media.MkvChapters
import dev.megh.tv.auth.OAuthClients
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.auth.TvTokenProvider
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Gets a video ready while its Play button (or episode, or Continue watching
 * card) is highlighted, so Select starts it sooner:
 * - reads its first 64 KB from Drive, which renews an expired sign-in and
 *   leaves a signed-in connection open for the player's first request;
 * - for an MKV, reads its chapters, so the player has them from the start.
 * The player runs in this process, so it shares both. Never in the way: a
 * failure just means the player does it all itself, as before.
 */
object PlayWarmup {
    private const val TAG = "MeghWarmup"
    private const val SETTLE_MS = 400L
    private const val AGAIN_AFTER_MS = 10 * 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "megh-warmup").apply { isDaemon = true } }
    private val warmedAt = ConcurrentHashMap<String, Long>()
    private val tokens = ConcurrentHashMap<String, TvTokenProvider>()
    private val chapters = object : LinkedHashMap<String, List<Chapter>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Chapter>>?) = size > 40
    }
    private var pending: Runnable? = null

    /** [file] is highlighted: once it has been for a moment, get it ready. Main thread. */
    fun warm(context: Context, file: DriveFile) {
        val email = file.account ?: return
        if (!file.isVideo) return
        pending?.let(main::removeCallbacks)
        val app = context.applicationContext
        pending = Runnable {
            val last = warmedAt[file.id]
            if (last != null && System.currentTimeMillis() - last < AGAIN_AFTER_MS) return@Runnable
            warmedAt[file.id] = System.currentTimeMillis()
            worker.execute { prepare(app, file, email) }
        }.also { main.postDelayed(it, SETTLE_MS) }
    }

    /** The chapters read ahead for [fileId]; null when it hasn't been read. */
    fun chapters(fileId: String): List<Chapter>? = synchronized(chapters) { chapters[fileId] }

    private fun prepare(context: Context, file: DriveFile, email: String) {
        val started = System.currentTimeMillis()
        try {
            val provider = tokens.getOrPut(email) { TvTokenProvider(SecureTokenStore(context), OAuthClients.refresher(OkHttpClient()), email) }
            val ranges = DriveRanges(provider)
            val header = ranges.read(file.id, 0, MkvChapters.HEADER_BYTES)
            if (isMkv(file)) {
                val found = MkvChapters.read(header) { at, length -> ranges.read(file.id, at, length) }
                synchronized(chapters) { chapters[file.id] = found }
            }
            Log.i(TAG, "ready in ${System.currentTimeMillis() - started} ms")
        } catch (e: Exception) {
            // Next time it's highlighted, try again.
            warmedAt.remove(file.id)
            Log.w(TAG, "couldn't get ready: ${e.message}")
        }
    }

    fun isMkv(file: DriveFile): Boolean =
        file.mimeType.contains("matroska") || file.name.endsWith(".mkv", ignoreCase = true) || file.name.endsWith(".webm", ignoreCase = true)
}
