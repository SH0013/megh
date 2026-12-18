package dev.megh.tv.playback

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs

/** Sample the existing decoder instead of opening a second 4K stream on low-memory sticks. */
internal class SeekPreviews {
    private val frames = android.util.LruCache<Long, Bitmap>(72)
    private val main = Handler(Looper.getMainLooper())
    private var copying = false

    fun near(target: Long): Bitmap? {
        val cached = frames.snapshot()
        val nearest = cached.keys.minByOrNull { abs(it - target) } ?: return null
        return cached[nearest].takeIf { abs(nearest - target) <= 4500 }
    }

    private fun surface(view: View): SurfaceView? = when (view) {
        is SurfaceView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { surface(view.getChildAt(it)) }
        else -> null
    }

    fun capture(view: View, time: Long, ready: (Bitmap) -> Unit = {}) {
        if (copying) return
        val source = surface(view) ?: return
        if (!source.holder.surface.isValid || source.width <= 0 || source.height <= 0) return
        val bitmap = createBitmap(224, (224 * source.height / source.width).coerceIn(72, 160))
        copying = true
        try {
            PixelCopy.request(source, bitmap, { result ->
                copying = false
                if (result == PixelCopy.SUCCESS) {
                    frames.put(time, bitmap)
                    ready(bitmap)
                }
            }, main)
        } catch (_: IllegalArgumentException) {
            copying = false
        }
    }
}
