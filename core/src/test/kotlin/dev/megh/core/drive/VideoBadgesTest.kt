package dev.megh.core.drive

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoBadgesTest {
    private fun badges(name: String, width: Int? = null, height: Int? = null) =
        VideoBadges.of(DriveFile("x", name, "video/x-matroska", videoMediaMetadata = if (height != null) VideoMediaMetadata(width, height) else null))

    @Test
    fun `a Telugu web release`() {
        assertEquals(listOf("1080p", "DD+ 5.1", "Telugu"), badges("Tholi Prema (2018) Telugu WEB-DL - 1080p - [DD+5.1].mkv"))
    }

    @Test
    fun `a 4K remux, Drive's size first`() {
        assertEquals(
            listOf("4K", "Dolby Vision", "TrueHD Atmos 7.1", "English"),
            badges("Dune.Part.Two.2024.2160p.UHD.BluRay.REMUX.DV.HDR10.TrueHD.Atmos.7.1.English.mkv", 3840, 2160),
        )
        assertEquals(listOf("4K", "HDR"), badges("Kalki 2898 AD 2024 2160p HDR10+ WEB-DL.mkv"))
    }

    @Test
    fun `several languages, short names in brackets, subtitles`() {
        assertEquals(listOf("720p", "Tamil, Telugu, Hindi", "Subtitles"), badges("Leo (2023) [Tam + Tel + Hin] 720p ESub.mkv"))
        assertEquals(listOf("1080p", "DD+", "Telugu, Hindi", "Subtitles"), badges("RRR.2022.1080p.Telugu.Hindi.DDP.MSubs.mkv"))
        assertEquals(listOf("Dual audio"), badges("Some Film Dual Audio.mkv"))
    }

    @Test
    fun `a year next to the resolution isn't 5_1, and a plain name has only Drive's numbers`() {
        assertEquals(listOf("1080p"), badges("Some.Movie.2015.1080p.BluRay.x264.mkv"))
        assertEquals(listOf("720p"), badges("Wedding video.mp4", 1280, 720))
        assertEquals(emptyList<String>(), badges("clip.mp4"))
    }

    @Test
    fun `the audio badge names the format and channels, never the bitrate or uploader`() {
        assertEquals("DD+ 5.1", badges("Chatrapathi (2005) Telugu HD-DVD9 - 1080p - AVC - [DD+5.1 - 448kbps] - 6.7GB.mkv")[1])
        assertEquals("AAC 2.0", badges("Mahanadhi.1994.Tamil.1080p.ATGO.WEB-DL.AAC.2.0.H.264-WarX.mkv")[1])
        assertEquals("DTS-HD MA 7.1", badges("Film.2019.1080p.BluRay.DTS-HD.MA.7.1.x264-GROUP.mkv")[1])
        assertEquals("DTS 5.1", badges("Film.2019.720p.BluRay.DTS.5.1-GROUP.mkv")[1])
        assertEquals("DD 5.1", badges("Film (2010) 1080p DD5.1 x265.mkv")[1])
        assertEquals("DD 5.1", badges("Film.2010.1080p.AC3.5.1.mkv")[1])
        assertEquals("DD+ Atmos 5.1", badges("Film.2024.2160p.WEB-DL.DDP5.1.Atmos.mkv")[1])
        // Channels alone, as before; plain stereo alone says nothing.
        assertEquals(listOf("1080p", "5.1"), badges("Film 2012 1080p 5.1.mkv"))
        assertEquals(listOf("1080p"), badges("Film 2012 1080p 2.0.mkv"))
        // "DD" alone isn't a format: it could be part of a title.
        assertEquals(listOf("720p"), badges("DD Returns 2023 720p.mkv"))
    }
}
