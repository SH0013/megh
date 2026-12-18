package dev.megh.tv.ui

import dev.megh.tv.ui.theme.MeghColors
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.tv.auth.OAuthClients
import dev.megh.core.drive.DriveClient
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.tv.BuildConfig
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.auth.TvTokenProvider
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

/**
 * Full-screen photo viewer. D-pad Left/Right pages, Back exits; the caption
 * fades after a moment. Photos come as Drive-rendered JPEGs at screen size
 * (see [fetchForScreen]); originals are the fallback, decoded downsampled to
 * the screen (a 12 MP photo at full size is ~48 MB of bitmap — too much for a
 * 2 GB TV stick) and rotated by their EXIF orientation.
 */
class PhotoActivity : ComponentActivity() {

    companion object {
        internal fun availablePhotos(files: List<DriveFile>) = files.filter { it.isImage && it.isDownloadable }

        private const val EXTRA_INDEX = "index"
        private const val EXTRA_EMAIL = "email"
        private const val CAPTION_VISIBLE_MS = 3_000L

        /**
         * The folder's photos, held in memory rather than in the intent: a
         * large folder's file list could exceed the ~1 MB Binder limit.
         * Empty after process death — the viewer then just closes.
         */
        private var album: List<DriveFile> = emptyList()

        private const val EXTRA_SLIDESHOW = "slideshow"
        private const val SLIDE_MS = 5_000L

        /** [slideshow]: moves on every 5 seconds, round and round; Select pauses. */
        fun intent(context: Context, photos: List<DriveFile>, index: Int, email: String, slideshow: Boolean = false): Intent {
            album = photos
            return Intent(context, PhotoActivity::class.java)
                .putExtra(EXTRA_INDEX, index)
                .putExtra(EXTRA_EMAIL, email)
                .putExtra(EXTRA_SLIDESHOW, slideshow)
        }
    }

    private var sliding by mutableStateOf(false)

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var defaultEmail: String

    /** One Drive client per account: an album can mix photos from several (combined libraries). */
    private val clients = java.util.concurrent.ConcurrentHashMap<String, DriveClient>()

    private fun clientFor(photo: DriveFile): DriveClient {
        val email = photo.account ?: defaultEmail
        return clients.getOrPut(email) {
            DriveClient(OkHttpClient(), TvTokenProvider(SecureTokenStore(this), OAuthClients.refresher(OkHttpClient()), email))
        }
    }
    private lateinit var photos: List<DriveFile>

    private var index by mutableIntStateOf(0)
    private var bitmap by mutableStateOf<Bitmap?>(null)
    private var loading by mutableStateOf(true)
    private var failed by mutableStateOf(false)
    private var captionVisible by mutableStateOf(true)
    private var captionNonce by mutableIntStateOf(0)

    /** Bumped per navigation; a load whose number is stale is discarded. */
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        photos = album
        val email = intent.getStringExtra(EXTRA_EMAIL)
        if (photos.isEmpty() || email == null) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        defaultEmail = email
        sliding = intent.getBooleanExtra(EXTRA_SLIDESHOW, false)
        setContent { MeghTheme { Viewer() } }
        val start = intent.getIntExtra(EXTRA_INDEX, 0)
        if (start !in photos.indices) return finish()
        show(start)
    }

    @androidx.compose.runtime.Composable
    private fun Viewer() {
        // Each photo gets its full five seconds once it has loaded.
        LaunchedEffect(sliding, index, loading) {
            if (sliding && !loading) {
                delay(SLIDE_MS)
                show(if (index < photos.lastIndex) index + 1 else 0)
            }
        }
        LaunchedEffect(captionNonce) {
            captionVisible = true
            delay(CAPTION_VISIBLE_MS)
            captionVisible = false
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            bitmap?.let {
                Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            if (loading) {
                AndroidView(factory = { c -> ProgressBar(c) }, modifier = Modifier.size(48.dp).align(Alignment.Center))
            }
            AnimatedVisibility(captionVisible || failed, Modifier.align(Alignment.BottomStart).fillMaxWidth(), fadeIn(), fadeOut()) {
                Column(
                    Modifier
                        .background(Brush.verticalGradient(listOf(Color.Transparent, MeghColors.Band)))
                        .padding(start = 40.dp, end = 40.dp, top = 40.dp, bottom = 24.dp),
                ) {
                    Text(MediaLabels.title(photos[index]), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                    val details = MediaLabels.photoDetails(photos[index])
                    Text(
                        if (failed) "This photo can't be shown" else listOfNotNull(
                            details.ifEmpty { null },
                            "${index + 1} of ${photos.size}",
                            if (intent.getBooleanExtra(EXTRA_SLIDESHOW, false)) (if (sliding) "Slideshow · Select to pause" else "Paused · Select to play") else null,
                        ).joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MeghColors.TextSecondary,
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
            if (index < photos.lastIndex) show(index + 1)
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND -> {
            if (index > 0) show(index - 1)
            true
        }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
            if (intent.getBooleanExtra(EXTRA_SLIDESHOW, false)) sliding = !sliding
            captionNonce++
            true
        }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
            captionNonce++
            true
        }
        else -> super.onKeyDown(keyCode, event)
    }

    private fun show(position: Int) {
        index = position
        val photo = photos[position]
        val ticket = ++generation
        captionNonce++
        loading = true
        failed = false
        val maxWidth = resources.displayMetrics.widthPixels
        val maxHeight = resources.displayMetrics.heightPixels
        io.execute {
            if (ticket != generation) return@execute // moved on before this started
            val result = try {
                Result.success(decode(fetchForScreen(photo, maxOf(maxWidth, maxHeight)), maxWidth, maxHeight))
            } catch (e: Throwable) {
                Result.failure(e)
            }
            main.post {
                if (ticket != generation || isDestroyed) return@post
                loading = false
                result
                    .onSuccess { bitmap = it }
                    .onFailure {
                        bitmap = null
                        failed = true
                    }
            }
        }
    }

    /**
     * Drive's own rendering first: a screen-sized, upright JPEG that Google
     * makes from any format — HEIC/HEIF included, which Android only decodes
     * from 9.0 — and ~200 KB instead of a multi-MB original. The original
     * is the fallback when Drive has no rendering.
     */
    private fun fetchForScreen(photo: DriveFile, longestSidePx: Int): ByteArray {
        val rendered = MediaLabels.sizedThumbnail(photo, longestSidePx)
        if (rendered != null) {
            try {
                return clientFor(photo).downloadRendered(rendered)
            } catch (_: Exception) {
                // e.g. an expired thumbnail link; the original still works.
            }
        }
        return clientFor(photo).download(photo.id)
    }

    override fun onDestroy() {
        generation++
        io.shutdownNow()
        super.onDestroy()
    }
}

/** Decodes [bytes] no larger than needed for the screen, upright per EXIF. */
private fun decode(bytes: ByteArray, maxWidth: Int, maxHeight: Int): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        error("unsupported image format (${bounds.outMimeType ?: "unknown"})")
    }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxWidth || bounds.outHeight / (sample * 2) >= maxHeight) {
        sample *= 2
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: error("could not decode image")
    val orientation = try {
        ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
    if (degrees == 0) return bitmap
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}
