package dev.megh.core.drive

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioLabelTest {
    @Test
    fun `language, format and channels from the stream`() {
        assertEquals("Telugu · DD+ 5.1", AudioLabel.of("te", "audio/eac3", 6))
        assertEquals("Tamil · DD 5.1", AudioLabel.of("tam", "audio/ac3", 6))
        assertEquals("English · DTS-HD 7.1", AudioLabel.of("en", "audio/vnd.dts.hd", 8))
        assertEquals("Hindi · DTS 5.1", AudioLabel.of("hi", "audio/vnd.dts", 6))
        assertEquals("English · TrueHD 7.1", AudioLabel.of("eng", "audio/true-hd", 8))
        assertEquals("Telugu · AAC 2.0", AudioLabel.of("te", "audio/mp4a-latm", 2))
        assertEquals("Malayalam · Opus 2.0", AudioLabel.of("ml", "audio/opus", 2))
    }

    @Test
    fun `mpv's decoder names read the same`() {
        assertEquals("Telugu · DD+ 5.1", AudioLabel.of("tel", "eac3", 6))
        assertEquals("Telugu · AAC 2.0", AudioLabel.of("tel", "aac", 2))
        assertEquals("English · TrueHD 7.1", AudioLabel.of("eng", "truehd", 8))
        assertEquals("English · DTS 5.1", AudioLabel.of("eng", "dts", 6))
    }

    @Test
    fun `unknown parts are left out, never guessed`() {
        assertEquals("DD+ 5.1", AudioLabel.of("und", "audio/eac3", 6))
        assertEquals("Telugu", AudioLabel.of("te", null, null))
        assertEquals("Telugu · 5.1", AudioLabel.of("te", "audio/x-unknown", 6))
        assertEquals("Audio", AudioLabel.of(null, null, 0))
    }

    @Test
    fun `identical tracks are told apart`() {
        assertEquals(
            listOf("Telugu · DD+ 5.1", "Telugu · DD+ 5.1 (2)", "Telugu · AAC 2.0"),
            AudioLabel.distinct(listOf("Telugu · DD+ 5.1", "Telugu · DD+ 5.1", "Telugu · AAC 2.0")),
        )
    }
}
