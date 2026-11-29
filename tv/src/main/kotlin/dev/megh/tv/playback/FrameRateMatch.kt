package dev.megh.tv.playback

import kotlin.math.abs
import kotlin.math.roundToInt

/** One display mode, as android.view.Display.Mode describes it. */
data class DisplayModeSpec(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Picks the TV refresh rate a film should play at. A 24 fps film on a
 * 59.94 Hz screen shows frames for alternately 2 and 3 refreshes, which reads
 * as judder on every pan; at 23.976 or 24 Hz each frame lasts equally long.
 */
object FrameRateMatch {

    /** Close enough to show every frame for the same number of refreshes (60.000004 vs 60). */
    private const val EXACT = 0.0005f

    /** Off by about a frame a minute (23.976 content at 24 Hz): still far better than 3:2. */
    private const val NEAR = 0.005f

    /**
     * The mode to switch to for [fps], at the current resolution; null to stay
     * as is (already a good match, or nothing better on offer). Prefers the
     * highest refresh that's a whole multiple, so 25 fps goes to 50 Hz and
     * 29.97 stays at 59.94.
     */
    fun pick(modes: List<DisplayModeSpec>, current: DisplayModeSpec, fps: Float): DisplayModeSpec? {
        if (fps < 10f || fps > 120f) return null
        val sameSize = modes.filter { it.width == current.width && it.height == current.height }
        for (tolerance in listOf(EXACT, NEAR)) {
            if (fits(current.refreshRate, fps, tolerance)) return null
            sameSize.filter { fits(it.refreshRate, fps, tolerance) }
                .maxByOrNull { it.refreshRate }
                ?.let { return it }
        }
        return null
    }

    private fun fits(refresh: Float, fps: Float, tolerance: Float): Boolean {
        val multiple = (refresh / fps).roundToInt()
        return multiple >= 1 && abs(refresh - multiple * fps) / refresh <= tolerance
    }
}
