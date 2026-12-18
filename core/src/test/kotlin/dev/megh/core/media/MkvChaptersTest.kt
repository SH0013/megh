package dev.megh.core.media

import org.junit.Assert.assertEquals
import org.junit.Test

class MkvChaptersTest {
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
    private fun el(eid: Long, vararg payload: ByteArray): ByteArray {
        val body = payload.fold(ByteArray(0)) { a, b -> a + b }
        val size = ByteArray(8).also { it[0] = 0x01 }
        for (i in 1..7) size[i] = (body.size.toLong() shr (8 * (7 - i))).toByte()
        return id(eid) + size + body
    }

    private fun uint(v: Long, length: Int = 8) = ByteArray(length) { i -> (v shr (8 * (length - 1 - i))).toByte() }

    private fun seek(target: Long, position: Long) = el(0x4DBB, el(0x53AB, uint(target, 4)), el(0x53AC, uint(position, 5)))

    private val unknownSize = byteArrayOf(0x01, -1, -1, -1, -1, -1, -1, -1)
    private val top = el(0x1A45DFA3) + id(0x18538067) + unknownSize
    private val segmentStart = top.size.toLong()

    private fun atom(ms: Long, name: String?, lang: String = "eng", hidden: Boolean = false, vararg more: ByteArray) = el(
        0xB6,
        el(0x73C4, uint(ms + 1)),
        el(0x91, uint(ms * 1_000_000)),
        if (hidden) el(0x98, uint(1, 1)) else ByteArray(0),
        if (name != null) el(0x80, el(0x85, name.toByteArray()), el(0x437C, lang.toByteArray())) else ByteArray(0),
        *more,
    )

    private fun edition(vararg atoms: ByteArray, default: Boolean = false, ordered: Boolean = false) = el(
        0x45B9,
        if (default) el(0x45DB, uint(1, 1)) else ByteArray(0),
        if (ordered) el(0x45DD, uint(1, 1)) else ByteArray(0),
        *atoms,
    )

    private fun chapters(vararg editions: ByteArray) = el(0x1043A770, *editions)

    private val three = chapters(edition(atom(0, "Opening"), atom(754_000, "The Heist"), atom(3_735_500, "Chapter 03")))
    private val expected = listOf(Chapter(0, "Opening"), Chapter(754_000, "The Heist"), Chapter(3_735_500, "Chapter 3"))

    @Test
    fun `chapters at the top of the file are read there`() {
        val header = top + el(0x1549A966, ByteArray(8)) + three + el(0x1F43B675, ByteArray(64))
        assertEquals(expected, MkvChapters.read(header) { _, _ -> error("all in the header") })
    }

    @Test
    fun `chapters at the end are found through the first table`() {
        val chaptersAt = 9_000_000_000L
        val header = top + el(0x114D9B74, seek(0x1043A770, chaptersAt), seek(0x1C53BB6B, 5)) + el(0x1F43B675, ByteArray(64))
        val asked = mutableListOf<Long>()
        val chapters = MkvChapters.read(header) { at, _ -> asked += at; three }
        assertEquals(expected, chapters)
        assertEquals(listOf(segmentStart + chaptersAt), asked.distinct())
    }

    @Test
    fun `and through the second table the first one points to`() {
        val secondAt = 8_000_000_000L
        val chaptersAt = 9_000_000_000L
        val header = top + el(0x114D9B74, seek(0x114D9B74, secondAt)) + el(0x1F43B675, ByteArray(64))
        val second = el(0x114D9B74, seek(0x1C53BB6B, 5), seek(0x1043A770, chaptersAt))
        val chapters = MkvChapters.read(header) { at, _ ->
            when (at) {
                segmentStart + secondAt -> second
                segmentStart + chaptersAt -> three
                else -> error("asked for $at")
            }
        }
        assertEquals(expected, chapters)
    }

    @Test
    fun `hidden chapters are left out, English names win, nested chapters stay hidden`() {
        val nested = atom(100_000, "A part of chapter 2")
        val c = chapters(
            edition(
                atom(0, "Start"),
                el(
                    0xB6, el(0x91, uint(60_000_000_000)),
                    el(0x80, el(0x85, "Le début".toByteArray()), el(0x437C, "fre".toByteArray())),
                    el(0x80, el(0x85, "The Beginning".toByteArray()), el(0x437C, "eng".toByteArray())),
                    nested,
                ),
                atom(90_000, "Secret", hidden = true),
                atom(120_000, "00:02:00.000"),
            ),
        )
        val header = top + c + el(0x1F43B675, ByteArray(8))
        assertEquals(
            listOf(Chapter(0, "Start"), Chapter(60_000, "The Beginning"), Chapter(120_000, "Chapter 3")),
            MkvChapters.read(header) { _, _ -> error("none") },
        )
    }

    @Test
    fun `the default edition is used, and an ordered one means no chapters`() {
        val other = edition(atom(0, "X"), atom(5_000, "Y"))
        val main = edition(atom(0, "One"), atom(10_000, "Two"), default = true)
        val header = top + chapters(other, main) + el(0x1F43B675, ByteArray(8))
        assertEquals(listOf("One", "Two"), MkvChapters.read(header) { _, _ -> error("none") }.map { it.name })

        val ordered = top + chapters(edition(atom(0, "A"), atom(10_000, "B"), ordered = true)) + el(0x1F43B675, ByteArray(8))
        assertEquals(emptyList<Chapter>(), MkvChapters.read(ordered) { _, _ -> error("none") })
    }

    @Test
    fun `one chapter, no chapters, or no MKV is an empty list`() {
        val one = top + chapters(edition(atom(0, "Only"))) + el(0x1F43B675, ByteArray(8))
        assertEquals(emptyList<Chapter>(), MkvChapters.read(one) { _, _ -> error("none") })
        val none = top + el(0x114D9B74, seek(0x1C53BB6B, 5)) + el(0x1F43B675, ByteArray(64))
        assertEquals(emptyList<Chapter>(), MkvChapters.read(none) { _, _ -> error("none") })
        assertEquals(emptyList<Chapter>(), MkvChapters.read(ByteArray(100) { 0x47 }) { _, _ -> error("none") })
        assertEquals(emptyList<Chapter>(), MkvChapters.read(ByteArray(3)) { _, _ -> error("none") })
    }

    @Test
    fun `next and previous chapter, previous restarting the current one first`() {
        val c = listOf(Chapter(0, "a"), Chapter(60_000, "b"), Chapter(120_000, "c"))
        assertEquals(1, MkvChapters.indexAt(c, 61_000))
        assertEquals(120_000L, MkvChapters.next(c, 61_000))
        assertEquals(null, MkvChapters.next(c, 125_000))
        assertEquals(60_000L, MkvChapters.previous(c, 70_000)) // into chapter b: its start
        assertEquals(0L, MkvChapters.previous(c, 61_000)) // at b's start: back to a
        assertEquals(0L, MkvChapters.previous(c, 1_000))
    }
}
