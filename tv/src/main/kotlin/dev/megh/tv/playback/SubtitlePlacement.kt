package dev.megh.tv.playback

import kotlin.math.abs
import kotlin.math.min

/**
 * Finds black bars baked into the video frame, which the file's dimensions
 * can't reveal (a film matted inside a 16:9 frame). Fed small samples of the
 * picture during playback, it trusts only what a real letterbox looks like:
 * equal bars top and bottom around a picture filling most of the frame. Dark
 * scenes, and credits on black, are ignored rather than mistaken for bars. The
 * bar is the smallest seen, so one full-frame scene correctly removes it.
 */
class ActiveRegionTracker {
    private var smallestBar = Int.MAX_VALUE
    private var rows = 0
    private var accepted = 0

    /** Bar height at top and bottom, as a fraction of the frame. 0 until sure. */
    val barFraction: Float
        get() = if (accepted < MIN_SAMPLES || rows == 0) 0f else smallestBar.toFloat() / rows

    /** [rowBrightness]: each row's brightest pixel (0–255), top to bottom. */
    fun addSample(rowBrightness: IntArray) {
        val total = rowBrightness.size
        if (total == 0) return
        val top = rowBrightness.takeWhile { it < BLACK }.size
        if (top == total) return // Entirely black.
        val bottom = rowBrightness.reversed().takeWhile { it < BLACK }.size
        val picture = total - top - bottom
        if (picture < total * MIN_PICTURE) return
        if (abs(top - bottom) > total * MAX_ASYMMETRY) return
        rows = total
        smallestBar = min(smallestBar, min(top, bottom))
        accepted++
    }

    private companion object {
        const val BLACK = 28
        const val MIN_SAMPLES = 3
        const val MIN_PICTURE = 0.5f
        const val MAX_ASYMMETRY = 0.04f
    }
}

object SubtitlePlacement {
    /** A line of text takes a little more height than its font size. */
    private const val LINE_HEIGHT = 1.25f
    private const val GAP_BELOW_PICTURE = 0.006f

    /**
     * Where the top of the subtitle goes, as a fraction of screen height, to
     * sit just under the picture. Null when one line wouldn't fit there.
     *
     * @param videoAspect display width / height of the video frame.
     * @param screenAspect width / height of the screen.
     * @param frameBar black bar baked into the frame, per [ActiveRegionTracker].
     * @param textFraction font size as a fraction of screen height.
     */
    fun lineBelowPicture(videoAspect: Float, screenAspect: Float, frameBar: Float, textFraction: Float): Float? {
        if (videoAspect <= 0f || screenAspect <= 0f) return null
        val frameHeight = if (videoAspect > screenAspect) screenAspect / videoAspect else 1f
        val frameBottom = (1f + frameHeight) / 2f
        val pictureBottom = frameBottom - frameHeight * frameBar
        val room = 1f - pictureBottom
        return if (room >= textFraction * LINE_HEIGHT) pictureBottom + GAP_BELOW_PICTURE else null
    }
}
