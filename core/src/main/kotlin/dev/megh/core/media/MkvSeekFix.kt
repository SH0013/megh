package dev.megh.core.media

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
    private const val EBML = 0x1A45DFA3L
    private const val SEGMENT = 0x18538067L
    private const val SEEK_HEAD = 0x114D9B74L
    private const val SEEK = 0x4DBBL
    private const val SEEK_ID = 0x53ABL
    private const val SEEK_POSITION = 0x53ACL
    private const val CUES = 0x1C53BB6BL
    private const val CLUSTER = 0x1F43B675L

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
        val r = Reader(header, 0)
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
        val r = Reader(bytes, 0)
        if (r.id() != SEEK_HEAD) return null
        val size = r.size()
        if (r.pos + size > bytes.size) bytes = fetch(at, (r.pos + size).toInt())
        return seekEntries(bytes, r.pos, size).firstOrNull { it.id == CUES }?.position
    }

    private class SeekEntry(
        val id: Long, val idOffset: Int, val idLength: Int,
        val position: Long, val positionOffset: Int, val positionLength: Int,
    )

    private fun seekEntries(bytes: ByteArray, start: Int, size: Long): List<SeekEntry> {
        val out = mutableListOf<SeekEntry>()
        val r = Reader(bytes, start)
        val end = start + size
        while (r.pos < end) {
            val id = r.id()
            val childSize = r.size()
            if (id != SEEK) { // CRC-32, Void
                r.skip(childSize)
                continue
            }
            val seekEnd = r.pos + childSize
            var sid = 0L; var sidAt = 0; var sidLen = 0
            var spos = -1L; var sposAt = 0; var sposLen = 0
            while (r.pos < seekEnd) {
                val cid = r.id()
                val len = r.size().toInt()
                when (cid) {
                    SEEK_ID -> { sidAt = r.pos; sidLen = len; sid = r.uint(len) }
                    SEEK_POSITION -> { sposAt = r.pos; sposLen = len; spos = r.uint(len) }
                    else -> r.skip(len.toLong())
                }
            }
            if (spos >= 0) out += SeekEntry(sid, sidAt, sidLen, spos, sposAt, sposLen)
        }
        return out
    }

    private fun bigEndian(value: Long, length: Int) = ByteArray(length) { i -> (value shr (8 * (length - 1 - i))).toByte() }

    /** EBML: variable-length IDs (marker kept) and sizes (marker dropped). */
    private class Reader(val bytes: ByteArray, var pos: Int) {
        fun id(): Long = vint(keepMarker = true)
        fun size(): Long = vint(keepMarker = false)
        fun skip(n: Long) { pos += n.toInt() }
        fun uint(length: Int): Long {
            var v = 0L
            repeat(length) { v = (v shl 8) or (bytes[pos++].toLong() and 0xFF) }
            return v
        }

        private fun vint(keepMarker: Boolean): Long {
            val first = bytes[pos++].toInt() and 0xFF
            var length = 1
            var mask = 0x80
            while (length <= 8 && first and mask == 0) {
                mask = mask shr 1
                length++
            }
            var v = (if (keepMarker) first else first and (mask - 1)).toLong()
            repeat(length - 1) { v = (v shl 8) or (bytes[pos++].toLong() and 0xFF) }
            return v
        }
    }
}
