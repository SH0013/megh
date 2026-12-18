package dev.megh.core.media

/** Matroska's element IDs that Megh reads (IDs keep their length marker). */
internal object MkvIds {
    const val EBML = 0x1A45DFA3L
    const val SEGMENT = 0x18538067L
    const val SEEK_HEAD = 0x114D9B74L
    const val SEEK = 0x4DBBL
    const val SEEK_ID = 0x53ABL
    const val SEEK_POSITION = 0x53ACL
    const val CUES = 0x1C53BB6BL
    const val CLUSTER = 0x1F43B675L
    const val CHAPTERS = 0x1043A770L
}

/** One entry of a SeekHead: where an element is, and where its own bytes sit in the table. */
internal class SeekEntry(
    val id: Long, val idOffset: Int, val idLength: Int,
    val position: Long, val positionOffset: Int, val positionLength: Int,
)

/** The entries of the SeekHead whose payload is [size] bytes at [start]. */
internal fun seekEntries(bytes: ByteArray, start: Int, size: Long): List<SeekEntry> {
    val out = mutableListOf<SeekEntry>()
    val r = EbmlReader(bytes, start)
    val end = start + size
    while (r.pos < end) {
        val id = r.id()
        val childSize = r.size()
        if (id != MkvIds.SEEK) { // CRC-32, Void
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
                MkvIds.SEEK_ID -> { sidAt = r.pos; sidLen = len; sid = r.uint(len) }
                MkvIds.SEEK_POSITION -> { sposAt = r.pos; sposLen = len; spos = r.uint(len) }
                else -> r.skip(len.toLong())
            }
        }
        if (spos >= 0) out += SeekEntry(sid, sidAt, sidLen, spos, sposAt, sposLen)
    }
    return out
}

/** EBML: variable-length IDs (marker kept) and sizes (marker dropped). */
internal class EbmlReader(val bytes: ByteArray, var pos: Int) {
    fun id(): Long = vint(keepMarker = true)
    fun size(): Long = vint(keepMarker = false)
    fun skip(n: Long) { pos += n.toInt() }
    fun uint(length: Int): Long {
        var v = 0L
        repeat(length) { v = (v shl 8) or (bytes[pos++].toLong() and 0xFF) }
        return v
    }

    fun string(length: Int): String {
        val s = String(bytes, pos, length, Charsets.UTF_8).trimEnd('\u0000')
        pos += length
        return s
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
