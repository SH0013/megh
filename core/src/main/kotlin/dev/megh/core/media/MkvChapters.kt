package dev.megh.core.media

import dev.megh.core.media.MkvIds.CHAPTERS
import dev.megh.core.media.MkvIds.CLUSTER
import dev.megh.core.media.MkvIds.EBML
import dev.megh.core.media.MkvIds.SEEK_HEAD
import dev.megh.core.media.MkvIds.SEGMENT

/** A point in a video to jump to, as its file names it. */
data class Chapter(val startMs: Long, val name: String)

/**
 * An MKV's chapters, read from Drive a few KB at a time: Media3 plays MKVs
 * but doesn't read their chapters. Found like [MkvSeekFix] finds the Cues:
 * in the file's first bytes, or through the table at the top (SeekHead),
 * or through the second table that one points to.
 */
object MkvChapters {
    /** How much of the file's start [read] wants. */
    const val HEADER_BYTES = MkvSeekFix.HEADER_BYTES

    /** A chapters list longer than this is not one (a broken file): leave it. */
    private const val MAX_BYTES = 1 shl 20

    private const val EDITION_ENTRY = 0x45B9L
    private const val EDITION_FLAG_DEFAULT = 0x45DBL
    private const val EDITION_FLAG_ORDERED = 0x45DDL
    private const val CHAPTER_ATOM = 0xB6L
    private const val CHAPTER_TIME_START = 0x91L
    private const val CHAPTER_FLAG_HIDDEN = 0x98L
    private const val CHAPTER_FLAG_ENABLED = 0x4598L
    private const val CHAPTER_DISPLAY = 0x80L
    private const val CHAP_STRING = 0x85L
    private const val CHAP_LANGUAGE = 0x437CL
    private const val CHAP_LANGUAGE_BCP47 = 0x437DL

    /** "Chapter 01", "Chap 3", "00:12:34.000", "": names that say nothing. */
    private val GENERIC = Regex("""^\s*((chapter|chap|ch|cap[ií]tulo|kapitel)\s*\.?\s*)?\d+\s*$|^\s*\d{1,2}:\d{2}(:\d{2})?([.,]\d+)?\s*$|^\s*$""", RegexOption.IGNORE_CASE)

    /**
     * The chapters of a file whose first [header] bytes are given, in order;
     * empty when it isn't an MKV or has fewer than two. [fetch] reads
     * `length` bytes at an absolute offset; its IOExceptions pass through.
     */
    fun read(header: ByteArray, fetch: (offset: Long, length: Int) -> ByteArray): List<Chapter> = try {
        clean(find(header, fetch))
    } catch (_: IndexOutOfBoundsException) {
        emptyList() // Too short, or not an MKV.
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    private class Atom(val startMs: Long, val name: String)

    private fun find(header: ByteArray, fetch: (Long, Int) -> ByteArray): List<Atom> {
        val r = EbmlReader(header, 0)
        if (r.id() != EBML) return emptyList()
        r.skip(r.size())
        if (r.id() != SEGMENT) return emptyList()
        r.size()
        val segmentStart = r.pos.toLong()
        var listed: Long? = null
        var secondTable: Long? = null
        while (r.pos < header.size - 16) {
            val id = r.id()
            val size = r.size()
            when (id) {
                CLUSTER -> break
                CHAPTERS -> return if (r.pos + size <= header.size) parse(header, r.pos, size) else element(r.pos.toLong(), size, fetch)
                SEEK_HEAD -> if (r.pos + size <= header.size) {
                    val entries = seekEntries(header, r.pos, size)
                    entries.firstOrNull { it.id == CHAPTERS }?.let { listed = it.position }
                    entries.firstOrNull { it.id == SEEK_HEAD }?.let { secondTable = it.position }
                }
            }
            r.skip(size)
        }
        listed?.let { return at(segmentStart + it, fetch) }
        val second = secondTable ?: return emptyList()
        val chapters = secondTableEntry(segmentStart + second, fetch) ?: return emptyList()
        return at(segmentStart + chapters, fetch)
    }

    private fun secondTableEntry(at: Long, fetch: (Long, Int) -> ByteArray): Long? {
        var bytes = fetch(at, 4096)
        val r = EbmlReader(bytes, 0)
        if (r.id() != SEEK_HEAD) return null
        val size = r.size()
        if (size > MAX_BYTES) return null
        if (r.pos + size > bytes.size) bytes = fetch(at, (r.pos + size).toInt())
        return seekEntries(bytes, r.pos, size).firstOrNull { it.id == CHAPTERS }?.position
    }

    /** The Chapters element at an absolute offset. */
    private fun at(offset: Long, fetch: (Long, Int) -> ByteArray): List<Atom> {
        var bytes = fetch(offset, 4096)
        val r = EbmlReader(bytes, 0)
        if (r.id() != CHAPTERS) return emptyList()
        val size = r.size()
        if (size > MAX_BYTES) return emptyList()
        if (r.pos + size > bytes.size) bytes = fetch(offset, (r.pos + size).toInt())
        return parse(bytes, r.pos, size)
    }

    /** A Chapters payload of [size] bytes at absolute [payloadAt], read on its own. */
    private fun element(payloadAt: Long, size: Long, fetch: (Long, Int) -> ByteArray): List<Atom> {
        if (size > MAX_BYTES) return emptyList()
        return parse(fetch(payloadAt, size.toInt()), 0, size)
    }

    private class Edition(val default: Boolean, val ordered: Boolean, val atoms: List<Atom>)

    private fun parse(bytes: ByteArray, start: Int, size: Long): List<Atom> {
        val editions = mutableListOf<Edition>()
        val r = EbmlReader(bytes, start)
        val end = start + size
        while (r.pos < end) {
            val id = r.id()
            val len = r.size()
            if (id == EDITION_ENTRY) editions += edition(bytes, r.pos, len)
            r.skip(len)
        }
        val chosen = editions.firstOrNull { it.default } ?: editions.firstOrNull() ?: return emptyList()
        // Ordered chapters play pieces in their own order, even from other
        // files: their times aren't places in this file.
        return if (chosen.ordered) emptyList() else chosen.atoms
    }

    private fun edition(bytes: ByteArray, start: Int, size: Long): Edition {
        var default = false
        var ordered = false
        val atoms = mutableListOf<Atom>()
        val r = EbmlReader(bytes, start)
        val end = start + size
        while (r.pos < end) {
            val id = r.id()
            val len = r.size()
            when (id) {
                EDITION_FLAG_DEFAULT -> default = r.uint(len.toInt()) != 0L
                EDITION_FLAG_ORDERED -> ordered = r.uint(len.toInt()) != 0L
                CHAPTER_ATOM -> { atom(bytes, r.pos, len)?.let { atoms += it }; r.skip(len) }
                else -> r.skip(len)
            }
        }
        return Edition(default, ordered, atoms)
    }

    /** A top-level chapter, or null when it's hidden or switched off. Nested ones are left out. */
    private fun atom(bytes: ByteArray, start: Int, size: Long): Atom? {
        var startNs = -1L
        var hidden = false
        var enabled = true
        val names = mutableListOf<Pair<String, String?>>()
        val r = EbmlReader(bytes, start)
        val end = start + size
        while (r.pos < end) {
            val id = r.id()
            val len = r.size()
            when (id) {
                CHAPTER_TIME_START -> startNs = r.uint(len.toInt())
                CHAPTER_FLAG_HIDDEN -> hidden = r.uint(len.toInt()) != 0L
                CHAPTER_FLAG_ENABLED -> enabled = r.uint(len.toInt()) != 0L
                CHAPTER_DISPLAY -> { display(bytes, r.pos, len)?.let { names += it }; r.skip(len) }
                else -> r.skip(len)
            }
        }
        if (startNs < 0 || hidden || !enabled) return null
        val english = names.firstOrNull { (_, lang) -> lang != null && (lang == "eng" || lang == "en" || lang.startsWith("en-")) }
        return Atom(startNs / 1_000_000, (english ?: names.firstOrNull())?.first.orEmpty())
    }

    private fun display(bytes: ByteArray, start: Int, size: Long): Pair<String, String?>? {
        var text: String? = null
        var language: String? = null
        val r = EbmlReader(bytes, start)
        val end = start + size
        while (r.pos < end) {
            val id = r.id()
            val len = r.size().toInt()
            when (id) {
                CHAP_STRING -> text = r.string(len)
                CHAP_LANGUAGE_BCP47 -> language = r.string(len).lowercase()
                CHAP_LANGUAGE -> { val l = r.string(len).lowercase(); if (language == null) language = l }
                else -> r.skip(len.toLong())
            }
        }
        return text?.let { it to language }
    }

    private fun clean(atoms: List<Atom>): List<Chapter> {
        val ordered = atoms.sortedBy { it.startMs }.distinctBy { it.startMs }
        if (ordered.size < 2) return emptyList()
        return ordered.mapIndexed { i, a ->
            Chapter(a.startMs, if (GENERIC.matches(a.name)) "Chapter ${i + 1}" else a.name.trim())
        }
    }

    /** The chapter playing at [positionMs]: the last one started; 0 before the first. */
    fun indexAt(chapters: List<Chapter>, positionMs: Long): Int =
        chapters.indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0)

    /** Where the next chapter starts, or null in the last one. */
    fun next(chapters: List<Chapter>, positionMs: Long): Long? =
        chapters.firstOrNull { it.startMs > positionMs + 500 }?.startMs

    /**
     * Back a chapter, as on a CD player: a few seconds into one, to its own
     * start; right at its start, to the one before.
     */
    fun previous(chapters: List<Chapter>, positionMs: Long): Long? {
        if (chapters.isEmpty()) return null
        val i = indexAt(chapters, positionMs)
        val here = chapters[i].startMs
        return if (positionMs - here > RESTART_MS || i == 0) here else chapters[i - 1].startMs
    }

    private const val RESTART_MS = 3_000L
}
