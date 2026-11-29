package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    private val film = 2 * 60 * 60_000L // 2 h
    private val episode = 22 * 60_000L

    @Test
    fun `a film is finished once the credits start`() {
        assertFalse(Watch.isFinished(film - 6 * 60_000, film))
        assertTrue(Watch.isFinished(film - 4 * 60_000, film))
    }

    @Test
    fun `a short episode is finished in its last 8 percent`() {
        assertFalse(Watch.isFinished(episode - 2 * 60_000, episode))
        assertTrue(Watch.isFinished(episode - 60_000, episode))
    }

    @Test
    fun `unknown length is never finished`() {
        assertFalse(Watch.isFinished(10_000, 0))
    }

    @Test
    fun `the first seconds aren't worth resuming`() {
        assertFalse(WatchEntry(10_000, film, 1).resumable)
        assertTrue(WatchEntry(20 * 60_000, film, 1).resumable)
        assertFalse(WatchEntry(film - 60_000, film, 1).resumable)
    }

    @Test
    fun `continue watching is newest first, unfinished, and still in Drive`() {
        val files = listOf("a", "b", "c", "d").map { DriveFile(it, "$it.mkv", "video/x-matroska") }
        val entries = mapOf(
            "a" to WatchEntry(20 * 60_000, film, updatedAt = 1),
            "b" to WatchEntry(30 * 60_000, film, updatedAt = 3),
            "c" to WatchEntry(film, film, updatedAt = 4), // finished
            "gone" to WatchEntry(20 * 60_000, film, updatedAt = 5), // deleted from Drive
            "d" to WatchEntry(5_000, film, updatedAt = 2), // barely started
        )
        assertEquals(listOf("b", "a"), Watch.continueWatching(entries, files).map { it.id })
    }
}
