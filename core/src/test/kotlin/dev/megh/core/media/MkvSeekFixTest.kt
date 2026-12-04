package dev.megh.core.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class MkvSeekFixTest {
    private fun id(v: Long): ByteArray {
        val n = when {
            v > 0xFFFFFF -> 4
            v > 0xFFFF -> 3
            v > 0xFF -> 2
            else -> 1
        }
        return ByteArray(n) { i -> (v shr (8 * (n - 1 - i))).toByte() }
    }

    /** One element with an 8-byte size, as mkvmerge writes them. */
    private fun el(eid: Long, payload: ByteArray): ByteArray {
        val size = ByteArray(8).also { it[0] = 0x01 }
        for (i in 1..7) size[i] = (payload.size.toLong() shr (8 * (7 - i))).toByte()
        return id(eid) + size + payload
    }

    private fun uint(v: Long, length: Int) = ByteArray(length) { i -> (v shr (8 * (length - 1 - i))).toByte() }

    private fun seek(target: Long, position: Long) =
        el(0x4DBB, el(0x53AB, uint(target, 4)) + el(0x53AC, uint(position, 5)))

    private val unknownSize = byteArrayOf(0x01, -1, -1, -1, -1, -1, -1, -1)

    /** A Segment whose first SeekHead points only at a second one, far away, which lists the Cues. */
    private fun nested(secondAt: Long, cuesAt: Long): Pair<ByteArray, ByteArray> {
        val out = ByteArrayOutputStream()
        out.write(el(0x1A45DFA3, ByteArray(0)))
        out.write(id(0x18538067) + unknownSize)
        out.write(el(0x114D9B74, seek(0x114D9B74, secondAt)))
        out.write(el(0x1549A966, ByteArray(8)))
        out.write(el(0x1F43B675, ByteArray(64)))
        val second = el(0x114D9B74, el(0xBF, ByteArray(4)) + seek(0x1C53BB6B, cuesAt) + seek(0x1654AE6B, 300))
        return out.toByteArray() to second
    }

    @Test
    fun `a pointer to a second table becomes a pointer to the Cues`() {
        val (header, second) = nested(secondAt = 22_574_538_073, cuesAt = 22_573_146_114)
        var askedAt = -1L
        val patches = MkvSeekFix.patch(header) { at, _ -> askedAt = at; second }
        assertNotNull(patches)
        // The second table sits at the Segment's data start + its position.
        val segmentStart = el(0x1A45DFA3, ByteArray(0)).size + 4 + 8
        assertEquals(segmentStart + 22_574_538_073, askedAt)

        val patched = header.copyOf()
        patches!!.forEach { p -> p.bytes.copyInto(patched, p.offset.toInt()) }
        assertEquals(header.size, patched.size)
        // Read again: the first table now lists the Cues, so nothing more is needed.
        assertNull(MkvSeekFix.patch(patched) { _, _ -> error("no second table needed") })
        // And the position written is the Cues'.
        val pos = patches.last()
        assertArrayEquals(uint(22_573_146_114, 5), pos.bytes)
    }

    @Test
    fun `files that list their Cues, and files that aren't MKVs, are left alone`() {
        val ok = el(0x1A45DFA3, ByteArray(0)) + id(0x18538067) + unknownSize +
            el(0x114D9B74, seek(0x1C53BB6B, 1000)) + el(0x1F43B675, ByteArray(8))
        assertNull(MkvSeekFix.patch(ok) { _, _ -> error("not needed") })
        assertNull(MkvSeekFix.patch(ByteArray(100) { 0x47 }) { _, _ -> error("not needed") })
        assertNull(MkvSeekFix.patch(ByteArray(3)) { _, _ -> error("not needed") })
    }

    @Test
    fun `no Cues in the second table either means no patch`() {
        val (header, _) = nested(secondAt = 5000, cuesAt = 0)
        val noCues = el(0x114D9B74, seek(0x1654AE6B, 300))
        assertNull(MkvSeekFix.patch(header) { _, _ -> noCues })
    }
}
