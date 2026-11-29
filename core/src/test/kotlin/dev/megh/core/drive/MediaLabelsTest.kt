package dev.megh.core.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLabelsTest {

    @Test
    fun `photo titles only lose the extension`() {
        assertEquals("IMG_0042", MediaLabels.title(DriveFile("2", "IMG_0042.HEIC", "image/heic")))
        assertEquals("Trip 2019 1080p", MediaLabels.title(DriveFile("5", "Trip 2019 1080p.jpg", "image/jpeg")))
    }

    private fun video(name: String) = MediaLabels.title(DriveFile("v", name, "video/x-matroska"))

    @Test
    fun `video titles lose release clutter`() {
        assertEquals("Tholi Prema (2018)", video("Tholi Prema (2018) Telugu JC WEB-DL - 1080p - AVC - [DD+5.1 - 448kbps] - 7.7GB.mkv"))
        assertEquals("Chatrapathi (2005)", video("Chatrapathi (2005) Telugu HD-DVD9 - 1080p - AVC - [DD+5.1 - 448kbps] - 6.7GB.mkv"))
        assertEquals("Ontari (2008)", video("Ontari (2008) [Hybrid 1080p x264].mkv"))
        assertEquals("Subbu (2001)", video("Copy of Subbu (2001)"))
        assertEquals("Some Movie (2016)", video("Some.Movie.2016.1080p.BluRay.x264.mkv"))
        assertEquals("Movie", video("Movie 6.7GB.mkv"))
        assertEquals("Athadu Maa Tv Remastered", video("Athadu Maa Tv Remastered.TheMbYogi.mkv"))
        assertEquals("Mr. Perfect", video("Mr. Perfect.mkv"))
    }

    @Test
    fun `ordinary video names stay as they are`() {
        assertEquals("cinematic video", video("cinematic video.mp4"))
        assertEquals("2012 The Movie", video("2012 The Movie.mp4"))
        assertEquals("Wedding Highlights", video("Wedding Highlights.mov"))
        assertEquals("IMG 0042", video("IMG_0042.MOV"))
        assertEquals("notes v2", video("notes.v2"))
    }

    @Test
    fun `video details combine resolution, duration and size`() {
        val file = DriveFile(
            "1", "a.mov", "video/quicktime", size = (7_194_000_000L).toString(),
            videoMediaMetadata = VideoMediaMetadata(1920, 1080, "10140000"),
        )
        assertEquals("1080p · 2h 49m · 6.7 GB", MediaLabels.videoDetails(file))
        assertEquals("120 MB", MediaLabels.videoDetails(DriveFile("2", "b.mkv", size = (125_829_120L).toString())))
    }

    @Test
    fun `resolution handles portrait phone video and 4K`() {
        assertEquals("1080p", MediaLabels.resolution(1080, 1920)) // iPhone portrait
        assertEquals("4K", MediaLabels.resolution(3840, 2160))
        assertEquals("720p", MediaLabels.resolution(1280, 720))
        assertEquals("480p", MediaLabels.resolution(854, 480))
        assertNull(MediaLabels.resolution(null, 1080))
    }

    @Test
    fun `photo details use the EXIF date`() {
        val file = DriveFile("1", "IMG.jpg", "image/jpeg", imageMediaMetadata = ImageMediaMetadata(4032, 3024, "2020:07:19 11:51:44"))
        assertEquals("19 Jul 2020 · 4032×3024", MediaLabels.photoDetails(file))
        assertEquals("", MediaLabels.photoDetails(DriveFile("2", "x.png", "image/png")))
    }

    @Test
    fun `thumbnail links are resized`() {
        val file = DriveFile("1", "a.heic", "image/heic", thumbnailLink = "https://lh3.googleusercontent.com/drive-storage/AJQ=s220")
        assertEquals("https://lh3.googleusercontent.com/drive-storage/AJQ=s1920", MediaLabels.sizedThumbnail(file, 1920))
        assertNull(MediaLabels.sizedThumbnail(DriveFile("2", "b.mkv"), 400))
    }

    @Test
    fun `token only goes to Google image hosts`() {
        assertTrue(MediaLabels.isGoogleImageHost("lh3.googleusercontent.com"))
        assertTrue(MediaLabels.isGoogleImageHost("drive-thirdparty.googleusercontent.com"))
        assertFalse(MediaLabels.isGoogleImageHost("googleusercontent.com.evil.example"))
        assertFalse(MediaLabels.isGoogleImageHost("example.com"))
    }
}
