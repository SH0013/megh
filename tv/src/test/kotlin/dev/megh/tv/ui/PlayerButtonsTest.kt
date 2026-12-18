package dev.megh.tv.ui

import dev.megh.tv.ui.PlayerButton.*
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerButtonsTest {
    @Test fun episodeLabelPreservesTitle() {
        assertEquals("S1 · E1   Fourth Estate", episodeLine("S01E01", "Fourth Estate"))
        assertEquals("Special", episodeLine("Special", null))
    }

    @Test fun controlsOnlyShowAvailableChoices() {
        assertEquals(listOf(AUDIO, VIDEO_FIT, SETTINGS), PlayerButtons.of(1, false, false, 0))
        assertEquals(listOf(VIDEO_FIT, SETTINGS), PlayerButtons.of(0, false, false, 1))
        assertEquals(listOf(SUBTITLES, AUDIO, VIDEO_FIT, CHAPTERS, SETTINGS), PlayerButtons.of(3, true, true, 5))
    }

    @Test fun adjustmentsAreIndependentAndBounded() {
        val base = dev.megh.tv.playback.PlaybackTuning()
        val sooner = Adjustment.AUDIO.change(base, -1)
        assertEquals(950000L, sooner.videoTimeUs(1000000L))
        assertEquals(950000L, sooner.textTimeUs(1000000L))
        val later = Adjustment.SUBTITLE.change(sooner, 1)
        assertEquals(900000L, later.textTimeUs(1000000L))
        assertEquals(sooner, Adjustment.SUBTITLE.change(later, 0))
        assertEquals(200, Adjustment.SPEED.change(base.copy(speed = 200), 1).speed)
        assertEquals(100, Adjustment.ZOOM.change(base.copy(zoom = 100), -1).zoom)
    }

    @Test fun onlyExplicitChapterMarkersCanSkip() {
        val chapters = listOf(dev.megh.core.media.Chapter(0, "Opening credits"),
            dev.megh.core.media.Chapter(30000, "Chapter 1"), dev.megh.core.media.Chapter(90000, "Credits"))
        assertEquals(30000L, dev.megh.tv.playback.skipSegment(chapters, 3000, 100000)?.endMs)
        assertEquals(null, dev.megh.tv.playback.skipSegment(chapters, 40000, 100000))
        assertEquals(100000L, dev.megh.tv.playback.skipSegment(chapters, 95000, 100000)?.endMs)
        assertEquals(null, dev.megh.tv.playback.skipSegment(chapters.take(1), 3000, 100000))
    }

    @Test fun explicitPlaybackKeysAreIdempotent() {
        for (playing in listOf(true, false)) {
            assertEquals(true, requestedPlayback(android.view.KeyEvent.KEYCODE_MEDIA_PLAY, playing))
            assertEquals(false, requestedPlayback(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE, playing))
            assertEquals(!playing, requestedPlayback(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, playing))
        }
    }

    @Test fun noTwoButtonsEverRepeat() {
        for (audio in 0..3) for (subs in listOf(true, false)) for (mpv in listOf(true, false)) {
            val buttons = PlayerButtons.of(audio, subs, mpv, chapters = 3)
            assertEquals(buttons.distinct(), buttons)
            assert(buttons.size <= 5)
        }
    }
}
