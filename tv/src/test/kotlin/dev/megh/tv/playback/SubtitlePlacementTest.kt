package dev.megh.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitlePlacementTest {

    /** 36 rows of picture, with [top] and [bottom] black rows at the edges. */
    private fun frame(top: Int, bottom: Int) = IntArray(36) { if (it < top || it >= 36 - bottom) 5 else 180 }

    private fun ActiveRegionTracker.feed(sample: IntArray, times: Int = 3) = repeat(times) { addSample(sample) }

    @Test
    fun `baked-in letterbox is found once it's seen repeatedly`() {
        val tracker = ActiveRegionTracker()
        tracker.feed(frame(4, 4), times = 2)
        assertEquals("not sure yet", 0f, tracker.barFraction, 0f)
        tracker.addSample(frame(4, 4))
        assertEquals(4f / 36, tracker.barFraction, 0.001f)
    }

    @Test
    fun `one full-frame scene removes the bar`() {
        val tracker = ActiveRegionTracker()
        tracker.feed(frame(4, 4))
        tracker.addSample(frame(0, 0))
        assertEquals(0f, tracker.barFraction, 0f)
    }

    @Test
    fun `dark scenes and credits on black aren't mistaken for bars`() {
        val tracker = ActiveRegionTracker()
        tracker.feed(IntArray(36) { 5 }) // all black
        tracker.feed(frame(14, 14)) // a line of credits in the middle
        tracker.feed(frame(0, 12)) // bright sky above a dark foreground: one-sided
        assertEquals(0f, tracker.barFraction, 0f)
    }

    @Test
    fun `burned-in subtitles in the bar don't fool it`() {
        val tracker = ActiveRegionTracker()
        tracker.feed(frame(4, 4))
        tracker.addSample(frame(4, 0)) // text in the bottom bar: one-sided, ignored
        assertEquals(4f / 36, tracker.barFraction, 0.001f)
    }

    private val screen = 16f / 9f

    @Test fun `zoom crops cinema bars encoded inside a 4K TV frame without double cropping scope`() {
        assertEquals(1.35f, VideoFit.ZOOM.extraZoom(3840f / 2160, screen), 0.001f)
        assertEquals(1f, VideoFit.ZOOM.extraZoom(3840f / 1600, screen), 0.001f)
        assertEquals(1f, VideoFit.FIT.extraZoom(screen, screen), 0f)
        assertEquals(1f, VideoFit.STRETCH.extraZoom(screen, screen), 0f)
        assertEquals(1f, VideoFit.ZOOM.extraZoom(0f, screen), 0f)
    }
    private val medium = 0.053f

    @Test
    fun `scope film goes in the bar under the picture`() {
        val line = SubtitlePlacement.lineBelowPicture(2.39f, screen, 0f, medium)
        assertNotNull(line)
        val pictureHeight = screen / 2.39f
        assertEquals((1f + pictureHeight) / 2f, line!!, 0.01f)
    }

    @Test
    fun `film matted inside a 16 by 9 frame goes in the baked bar`() {
        val line = SubtitlePlacement.lineBelowPicture(screen, screen, 0.12f, medium)
        assertEquals(0.88f, line!!, 0.01f)
    }

    @Test
    fun `full-screen video has no room`() {
        assertNull(SubtitlePlacement.lineBelowPicture(screen, screen, 0f, medium))
    }

    @Test
    fun `a thin bar that can't hold a line is not used`() {
        // 1.85:1 leaves only about 2% below the picture.
        assertNull(SubtitlePlacement.lineBelowPicture(1.85f, screen, 0f, medium))
    }

    @Test
    fun `bigger text needs more room`() {
        assertNotNull(SubtitlePlacement.lineBelowPicture(2.39f, screen, 0f, medium))
        assertNull(SubtitlePlacement.lineBelowPicture(2.0f, screen, 0f, 0.085f))
    }

    @Test
    fun `unknown video shape falls back`() {
        assertNull(SubtitlePlacement.lineBelowPicture(0f, screen, 0f, medium))
    }
}
