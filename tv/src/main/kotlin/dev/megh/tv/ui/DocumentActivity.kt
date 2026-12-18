package dev.megh.tv.ui

import dev.megh.tv.ui.theme.MeghColors
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.core.drive.DriveClient
import dev.megh.tv.auth.OAuthClients
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.auth.TvTokenProvider
import dev.megh.tv.ui.theme.MeghTheme
import dev.megh.tv.ui.theme.applyMeghTheme
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.Executors

/**
 * A PDF from Drive, one page at a time: Left and Right turn pages. The file
 * is copied to the app's cache (PdfRenderer needs a seekable file) and
 * deleted on close. Pages are drawn at screen size, so even big scans fit in
 * a 2 GB stick's memory.
 */
class DocumentActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_FILE_ID = "file_id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_EMAIL = "email"

        fun intent(context: Context, fileId: String, name: String, email: String): Intent =
            Intent(context, DocumentActivity::class.java)
                .putExtra(EXTRA_FILE_ID, fileId)
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_EMAIL, email)
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var renderer: PdfRenderer? = null
    private var copy: File? = null
    @Volatile private var generation = 0
    @Volatile private var closed = false
    private val http = OkHttpClient()

    private var page by mutableIntStateOf(0)
    private var pages by mutableIntStateOf(0)
    private var bitmap by mutableStateOf<Bitmap?>(null)
    private var message by mutableStateOf<String?>("Opening…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val fileId = intent.getStringExtra(EXTRA_FILE_ID)
        val email = intent.getStringExtra(EXTRA_EMAIL)
        if (fileId == null || email == null) {
            finish()
            return
        }
        setContent { MeghTheme { Viewer() } }
        io.execute {
            try {
                val client = DriveClient(http, TvTokenProvider(SecureTokenStore(this), OAuthClients.refresher(http), email))
                val temp = File.createTempFile("megh-", ".pdf", cacheDir)
                copy = temp
                temp.outputStream().use { client.downloadTo(fileId, it) }
                if (closed) return@execute
                val fd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
                val opened = try { PdfRenderer(fd) } catch (error: Exception) {
                    fd.close()
                    throw error
                }
                renderer = opened // PdfRenderer owns the descriptor.
                val count = opened.pageCount
                main.post {
                    if (!closed) {
                        pages = count
                        if (count > 0) render(0) else message = "This PDF has no pages"
                    }
                }
            } catch (_: Exception) {
                main.post { if (!closed) message = "This PDF can't be opened" }
            }
        }
    }

    private fun render(index: Int) {
        if (closed || index !in 0 until pages) return
        val ticket = ++generation
        page = index
        message = "Opening page ${index + 1}…"
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        io.execute {
            if (closed || ticket != generation) return@execute
            try {
                val rendered = checkNotNull(renderer).openPage(index).use { p ->
                    val scale = minOf(screenW.toFloat() / p.width, screenH.toFloat() / p.height)
                    val out = Bitmap.createBitmap((p.width * scale).toInt().coerceAtLeast(1),
                        (p.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    out.eraseColor(AndroidColor.WHITE)
                    p.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out
                }
                main.post {
                    if (closed || ticket != generation) rendered.recycle()
                    else {
                        bitmap = rendered
                        message = null
                    }
                }
            } catch (_: Exception) {
                main.post {
                    if (!closed && ticket == generation) {
                        bitmap = null
                        message = "Can't display page ${index + 1}"
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Viewer() {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            val text = message ?: "${intent.getStringExtra(EXTRA_NAME).orEmpty()}  ·  Page ${page + 1} of $pages"
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                modifier = Modifier.align(if (message != null) Alignment.Center else Alignment.BottomCenter)
                    .background(MeghColors.Veil)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
            if (page < pages - 1) render(page + 1)
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MEDIA_REWIND -> {
            if (page > 0) render(page - 1)
            true
        }
        else -> super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        closed = true
        http.dispatcher.cancelAll()
        io.execute {
            try { renderer?.close() } finally { copy?.delete() }
        }
        io.shutdown()
        super.onDestroy()
    }
}
