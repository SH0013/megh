package dev.megh.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleChoiceTest {
    @Test fun duplicateEnglishTracksRestoreByOccurrenceAcrossFiles() {
        val first = distinctTracks(listOf(sub("3", "English"), sub("4", "English")))
        val second = distinctTracks(listOf(sub("5", "English"), sub("6", "English")))
        assertEquals("English (2)", first.last().label)
        assertEquals("6", SubtitleChoice.toTurnOn(second, first.last().label)?.id)
        assertEquals("5", SubtitleChoice.fallback(second.take(1), first.last().label)?.id)
    }

    private fun sub(id: String, label: String) = TrackOption(TrackKind.SUBTITLE, id, label, false)
    private val off = TrackOption(TrackKind.SUBTITLE, TrackOption.OFF_ID, "Off", true)
    private val audio = TrackOption(TrackKind.AUDIO, "0:0", "English, Stereo", true)

    @Test
    fun `the remembered track wins`() {
        val tracks = listOf(audio, sub("1", "English"), sub("2", "Tamil"), off)
        assertEquals("2", SubtitleChoice.toTurnOn(tracks, "Tamil")?.id)
    }

    @Test
    fun `English is found among others, full before forced`() {
        val tracks = listOf(sub("1", "Hindi"), sub("2", "English (Forced)"), sub("3", "English"), sub("4", "ENG · subrip"), off)
        assertEquals("3", SubtitleChoice.toTurnOn(tracks, null)?.id)
    }

    @Test
    fun `no English means the first track, and none means nothing`() {
        assertEquals("1", SubtitleChoice.toTurnOn(listOf(sub("1", "Hindi"), sub("2", "Tamil"), off), null)?.id)
        assertNull(SubtitleChoice.toTurnOn(listOf(audio, off), null))
        assertNull(SubtitleChoice.english(listOf(sub("1", "Hindi"))))
    }

    @Test
    fun `English starts on only for other languages, not for a Telugu dub or unknown titles`() {
        assertTrue(SubtitleChoice.wantsEnglish("ta", "te", "Tamil, 5.1"))
        assertTrue(SubtitleChoice.wantsEnglish("en", "te", null))
        assertFalse(SubtitleChoice.wantsEnglish("te", "te", "Telugu, Stereo"))
        assertFalse(SubtitleChoice.wantsEnglish("hi", "te", "Telugu, 5.1"))
        assertFalse(SubtitleChoice.wantsEnglish("hi", "te", "TEL · aac · 2ch"))
        assertFalse(SubtitleChoice.wantsEnglish(null, "te", "Hindi"))
    }

    @Test
    fun `language words match whole words only`() {
        assertTrue(SubtitleChoice.isLanguage("Telugu - Uncensored AAC 2.0", "te"))
        assertFalse(SubtitleChoice.isLanguage("Tamil, Stereo", "te"))
        assertFalse(SubtitleChoice.isLanguage("Kitten", "en"))
    }
}
