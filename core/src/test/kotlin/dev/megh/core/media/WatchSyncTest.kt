package dev.megh.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchSyncTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day
    private fun at(position: Long, updated: Long) = WatchEntry(position, 7_200_000, updated)

    @Test
    fun `the newer change wins, whichever TV made it`() {
        val livingRoom = mapOf("film" to at(600_000, now - 100), "show" to at(60_000, now))
        val bedroom = mapOf("film" to at(3_000_000, now - 10), "other" to at(90_000, now - 5))
        val merged = WatchSync.merge(livingRoom, bedroom, now)
        assertEquals(3_000_000, merged.getValue("film").positionMs)
        assertEquals(60_000, merged.getValue("show").positionMs)
        assertEquals(setOf("film", "show", "other"), merged.keys)
    }

    @Test
    fun `a removal on one TV removes it on the other, unless watched again since`() {
        val removedHere = mapOf("film" to WatchSync.tombstone(now - 50))
        val stillThere = mapOf("film" to at(600_000, now - 100))
        val merged = WatchSync.merge(removedHere, stillThere, now)
        assertTrue(WatchSync.visible(merged).isEmpty())
        // Watched again on the other TV after the removal: back it comes.
        val rewatched = WatchSync.merge(removedHere, mapOf("film" to at(700_000, now - 1)), now)
        assertEquals(700_000, WatchSync.visible(rewatched).getValue("film").positionMs)
    }

    @Test
    fun `old tombstones are dropped once every TV has had time to see them`() {
        val merged = WatchSync.merge(mapOf("gone" to WatchSync.tombstone(now - 61 * day)), emptyMap(), now)
        assertFalse("gone" in merged)
        val recent = WatchSync.merge(mapOf("gone" to WatchSync.tombstone(now - 5 * day)), emptyMap(), now)
        assertTrue("gone" in recent)
    }
}
