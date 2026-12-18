package dev.megh.core.media

import dev.megh.core.media.MkvIds.CLUSTER
import dev.megh.core.media.MkvIds.CUES
import dev.megh.core.media.MkvIds.EBML
import dev.megh.core.media.MkvIds.SEEK_HEAD
import dev.megh.core.media.MkvIds.SEGMENT

/** Bytes to put over a file's own at an absolute offset, as they're read. */
class BytePatch(val offset: Long, val bytes: ByteArray)

/**
 * Makes some MKVs skippable without changing the file in Drive.
 *
 * To skip, a player needs the file's index of jump points (Cues). It finds
 * it through the table at the start of the file (SeekHead). Some muxers put
 * there only a pointer to a second table at the end, which then lists the
 * Cues; Media3 doesn't follow that pointer, so those films play but can't be
 * skipped in. This finds the Cues through the second table and rewrites the
 * pointer, as it's read, to point at them directly: the same 8–12 bytes,
 * the same length, nothing else moves.
 */
object MkvSeekFix {
    /** How much of the file's start [patch] wants: the first SeekHead is always near the top. */
    const val HEADER_BYTES = 64 * 1024

    /**
     * The patch for a file whose first [header] bytes are given, or null when
     * none is needed or possible (not an MKV, Cues already listed, no Cues).
     * [fetch] reads `length` bytes at an absolute offset, for the second table.
     */
    fun patch(header: ByteArray, fetch: (offset: Long, length: Int) -> ByteArray): List<BytePatch>? = try {
        find(header, fetch)
    } catch (_: IndexOutOfBoundsException) {
        null // Too short or not an MKV.
    }

    private fun find(header: ByteArray, fetch: (Long, Int) -> ByteArray): List<BytePatch>? {
        val r = EbmlReader(header, 0)
        if (r.id() != EBML) return null
        r.skip(r.size())
        if (r.id() != SEGMENT) return null
        r.size()
        val segmentStart = r.pos.toLong()
        while (r.pos < header.size - 16) {
            val id = r.id()
            val size = r.size()
            if (id == CLUSTER) return null
            if (id != SEEK_HEAD) {
                r.skip(size)
                continue
            }
            val entries = seekEntries(header, r.pos, size)
            if (entries.any { it.id == CUES }) return null // Media3 finds them already.
            val pointer = entries.firstOrNull { it.id == SEEK_HEAD } ?: return null
            val cues = secondTableCues(segmentStart + pointer.position, fetch) ?: return null
            if (pointer.idLength != 4 || cues >= 1L shl (8 * minOf(pointer.positionLength, 7))) return null
            return listOf(
                BytePatch(pointer.idOffset.toLong(), byteArrayOf(0x1C, 0x53, 0xBB.toByte(), 0x6B)),
                BytePatch(pointer.positionOffset.toLong(), bigEndian(cues, pointer.positionLength)),
            )
        }
        return null
    }

    private fun secondTableCues(at: Long, fetch: (Long, Int) -> ByteArray): Long? {
        var bytes = fetch(at, 4096)
        val r = EbmlReader(bytes, 0)
        if (r.id() != SEEK_HEAD) return null
        val size = r.size()
        if (r.pos + size > bytes.size) bytes = fetch(at, (r.pos + size).toInt())
        return seekEntries(bytes, r.pos, size).firstOrNull { it.id == CUES }?.position
    }

    private fun bigEndian(value: Long, length: Int) = ByteArray(length) { i -> (value shr (8 * (length - 1 - i))).toByte() }
}
