package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleParserTest {
    private fun video(name: String, parent: String? = null) =
        DriveFile("id", name, "video/x-matroska", parents = parent?.let { listOf(it) })

    private fun movie(name: String) = TitleParser.guess(video(name)) as TitleGuess.Movie

    @Test
    fun `films from real Drive names`() {
        assertEquals(TitleGuess.Movie("Tholi Prema", 2018, "te"), movie("Tholi Prema (2018) Telugu WEB-DL - 1080p - [DD+5.1].mkv"))
        assertEquals(TitleGuess.Movie("Mahanadhi", 1994, "ta"), movie("Mahanadhi.1994.Tamil.1080p.ATGO.WEB-DL.AAC.2.0.H.264-WarX.mkv"))
        assertEquals(TitleGuess.Movie("Ranam", 2006), movie("Ranam (2006).mkv"))
        assertEquals(TitleGuess.Movie("Some Movie", 2016), movie("Some.Movie.2016.1080p.BluRay.x264.mkv"))
    }

    @Test
    fun `films without a year`() {
        assertEquals(TitleGuess.Movie("Aadarsha Kutumbam House No 47", null, "te"), movie("Aadarsha Kutumbam House No 47 Telugu HDRip.mkv"))
    }

    @Test
    fun `episodes in the usual forms`() {
        assertEquals(TitleGuess.Episode("Breaking Bad", 2, 5), TitleParser.guess(video("Breaking.Bad.S02E05.720p.WEB.mkv")))
        assertEquals(TitleGuess.Episode("Kota Factory", 1, 3), TitleParser.guess(video("Kota Factory 1x03.mp4")))
        assertEquals(TitleGuess.Episode("Panchayat", 3, 2, "hi"), TitleParser.guess(video("Panchayat S03 E02 [Hindi].mkv")))
    }

    @Test
    fun `an episode named only by number takes its show and season from the folder`() {
        val guess = TitleParser.guess(video("Episode 4.mkv", "f1"), mapOf("f1" to "Scam 1992 Season 1"))
        assertEquals(TitleGuess.Episode("Scam 1992", 1, 4), guess)
    }

    @Test
    fun `recordings and captures are personal`() {
        assertNull(TitleParser.guess(video("VID_20230514_181502.mp4")))
        assertNull(TitleParser.guess(video("PXL_20240101_101010123.mp4")))
        assertNull(TitleParser.guess(video("WhatsApp Video 2023-05-14 at 18.15.02.mp4")))
        assertNull(TitleParser.guess(video("Screen Recording 2024-02-02.mov")))
        assertNull(TitleParser.guess(video("20230514_181502.mp4")))
    }

    @Test
    fun `copies of one film share a key, whatever their quality`() {
        assertEquals(movie("Ranam (2006) 720p.mkv").key, movie("Ranam.2006.1080p.WEB-DL.mkv").key)
    }
}
