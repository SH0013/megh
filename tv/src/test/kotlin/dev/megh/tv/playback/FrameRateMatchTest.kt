package dev.megh.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateMatchTest {
    // The Fire TV Stick 4K's 4K modes.
    private val modes = listOf(
        DisplayModeSpec(3, 3840, 2160, 59.94f),
        DisplayModeSpec(5, 3840, 2160, 50f),
        DisplayModeSpec(6, 3840, 2160, 60.000004f),
        DisplayModeSpec(7, 3840, 2160, 30f),
        DisplayModeSpec(8, 3840, 2160, 29.97f),
        DisplayModeSpec(9, 3840, 2160, 25f),
        DisplayModeSpec(10, 3840, 2160, 24f),
        DisplayModeSpec(11, 3840, 2160, 23.976f),
        DisplayModeSpec(14, 1920, 1080, 23.976f),
    )
    private val current = modes.first()

    @Test
    fun `films get their own rate`() {
        assertEquals(11, FrameRateMatch.pick(modes, current, 24000f / 1001)?.id)
        assertEquals(10, FrameRateMatch.pick(modes, current, 24f)?.id)
    }

    @Test
    fun `PAL goes to 50, not 25`() {
        assertEquals(5, FrameRateMatch.pick(modes, current, 25f)?.id)
    }

    @Test
    fun `a rate the screen already suits stays`() {
        assertNull(FrameRateMatch.pick(modes, current, 29.97f))
        assertNull(FrameRateMatch.pick(modes, current, 59.94f))
    }

    @Test
    fun `nearly 25 still finds 50, and junk rates change nothing`() {
        assertEquals(5, FrameRateMatch.pick(modes, current, 949f / 38)?.id)
        assertNull(FrameRateMatch.pick(modes, current, 0f))
        assertNull(FrameRateMatch.pick(modes, current, 17.3f))
    }

    @Test
    fun `resolution never changes`() {
        val hd = DisplayModeSpec(1, 1920, 1080, 60f)
        assertEquals(14, FrameRateMatch.pick(modes + hd, hd, 23.976f)?.id)
    }
}
