package dev.megh.core.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLibraryTest {

    private fun file(name: String, mime: String, parent: String?) =
        DriveFile(id = name, name = name, mimeType = mime, parents = parent?.let { listOf(it) })

    private val folders = mapOf("f-movies" to "Movies", "f-trip" to "goa trip", "f-anime" to "Anime")

    @Test
    fun `rows are My Drive, folders A-Z, then Shared with me`() {
        val rows = MediaLibrary.group(
            listOf(
                file("loose.mp4", "video/mp4", "ROOT"),
                file("b.mkv", "video/x-matroska", "f-movies"),
                file("beach.jpg", "image/jpeg", "f-trip"),
                file("ep1.mkv", "video/x-matroska", "f-anime"),
                file("from-friend.mp4", "video/mp4", null),
                file("hidden-parent.jpg", "image/jpeg", "f-not-visible"),
            ),
            folders,
            rootFolderId = "ROOT",
        )
        assertEquals(listOf("My Drive", "Anime", "goa trip", "Movies", "Shared with me"), rows.map { it.title })
        assertEquals(listOf("from-friend.mp4", "hidden-parent.jpg"), rows.last().items.map { it.name })
    }

    @Test
    fun `videos come before photos, each sorted by name`() {
        val row = MediaLibrary.group(
            listOf(
                file("z.jpg", "image/jpeg", "f-trip"),
                file("B.mp4", "video/mp4", "f-trip"),
                file("a.png", "image/png", "f-trip"),
                file("a.mp4", "video/mp4", "f-trip"),
            ),
            folders,
            "ROOT",
        ).single()
        assertEquals(listOf("a.mp4", "B.mp4", "a.png", "z.jpg"), row.items.map { it.name })
        assertEquals(2, row.videos.size)
        assertEquals(2, row.photos.size)
    }

    @Test
    fun `mislabelled videos are kept by extension, other binaries and SVGs dropped`() {
        val row = MediaLibrary.group(
            listOf(
                file("Movie.2160p.MKV", "application/octet-stream", "f-movies"),
                file("backup.zip", "application/octet-stream", "f-movies"),
                file("logo.svg", "image/svg+xml", "f-movies"),
            ),
            folders,
            "ROOT",
        ).single()
        assertEquals(listOf("Movie.2160p.MKV"), row.items.map { it.name })
    }

    @Test
    fun `recent is newest first, capped`() {
        val files = listOf(
            DriveFile("old", "old.mp4", "video/mp4", createdTime = "2019-01-01T00:00:00.000Z"),
            DriveFile("new", "new.mp4", "video/mp4", createdTime = "2026-10-30T09:00:00.000Z"),
            DriveFile("mid", "mid.mp4", "video/mp4", modifiedTime = "2023-05-05T00:00:00.000Z"),
        )
        assertEquals(listOf("new", "mid"), MediaLibrary.recent(files, limit = 2).map { it.id })
    }

    @Test
    fun `empty library has no rows`() {
        assertTrue(MediaLibrary.group(emptyList(), folders, "ROOT").isEmpty())
    }

    @Test
    fun `media type helpers`() {
        assertTrue(DriveFile("1", "x.webm", "application/octet-stream").isVideo)
        assertTrue(DriveFile("2", "IMG_1.HEIC", "image/heic").isImage)
        assertFalse(DriveFile("3", "doc.pdf", "application/pdf").isVideo)
        assertFalse(DriveFile("4", "doc.pdf", "application/pdf").isImage)
    }
}
