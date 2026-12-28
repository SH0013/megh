package dev.megh.core.drive

import dev.megh.core.media.TitleParser

/**
 * What a video file is, in a few words, before it's played: its picture
 * ("4K", "HDR"), its sound ("Atmos", "5.1"), its languages and whether it
 * has subtitles. From Drive's own numbers where it has them, else the file
 * name, which release names pack with all of this. Pure, so it's unit-tested.
 */
object VideoBadges {
    private val videoCodec = Regex("""(?i)(?<![a-z0-9])(hevc|[hx][ ._-]?265|avc|[hx][ ._-]?264|av0?1)(?![a-z0-9])""")

    fun codec(file: DriveFile): String? {
        val tag = videoCodec.find(file.name)?.value?.lowercase() ?: return null
        return when {
            tag == "av1" || tag == "av01" -> "AV1"
            tag == "hevc" || tag.endsWith("265") -> "HEVC"
            else -> "AVC"
        }
    }

    fun of(file: DriveFile, includeAudio: Boolean = true): List<String> {
        val name = MediaLabels.baseName(file)
        // Words split on dots and underscores too ("Movie.2016.Telugu.1080p"), for \b.
        val words = name.replace('.', ' ').replace('_', ' ')
        val meta = file.videoMediaMetadata
        return listOfNotNull(
            MediaLabels.resolution(meta?.width, meta?.height) ?: resolutionIn(words),
            when {
                DOLBY_VISION.containsMatchIn(words) -> "Dolby Vision"
                HDR.containsMatchIn(words) -> "HDR"
                else -> null
            },
            if (includeAudio) sound(name, words) else null,
            if (includeAudio) languages(name, words) else null,
            if (SUBTITLES.containsMatchIn(words)) "Subtitles" else null,
        )
    }

    private fun resolutionIn(words: String): String? = when {
        UHD.containsMatchIn(words) -> "4K"
        Regex("""\b1080[pi]\b""", RegexOption.IGNORE_CASE).containsMatchIn(words) -> "1080p"
        Regex("""\b720p\b""", RegexOption.IGNORE_CASE).containsMatchIn(words) -> "720p"
        else -> null
    }

    /**
     * Format and channels, as "DD+ 5.1", "DTS-HD MA 7.1", "TrueHD Atmos 7.1" or "AAC 2.0".
     * Only these: never the bitrate, size or release group around them.
     */
    private fun sound(name: String, words: String): String? {
        // On the name as written: "5.1" is split by the dots in [words]. Not
        // inside a number, so "2015.1080p" isn't 5.1.
        val channels = CHANNELS.find(name)?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }
        val codec = when {
            TRUEHD.containsMatchIn(words) -> "TrueHD"
            DTS_HD_MA.containsMatchIn(name) -> "DTS-HD MA"
            DTS_HD.containsMatchIn(name) -> "DTS-HD"
            DTS_X.containsMatchIn(name) -> "DTS:X"
            DTS.containsMatchIn(words) -> "DTS"
            DD_PLUS.containsMatchIn(name) -> "DD+"
            DD.containsMatchIn(name) -> "DD"
            AAC.containsMatchIn(name) -> "AAC"
            FLAC.containsMatchIn(words) -> "FLAC"
            else -> null
        }
        val atmos = ATMOS.containsMatchIn(words)
        val format = listOfNotNull(codec, if (atmos) "Atmos" else null).joinToString(" ").ifEmpty { null }
        // Plain stereo says nothing on its own; a format makes it worth showing.
        val shownChannels = channels?.takeIf { format != null || it != "2.0" && it != "1.0" }
        return listOfNotNull(format, shownChannels).joinToString(" ").ifEmpty { null }
    }

    /** "Telugu", "Telugu, Hindi", or "Dual audio" when that's all it says. */
    private fun languages(name: String, words: String): String? {
        val codes = (TitleParser.languagesIn(words) + bracketed(name)).distinct()
        val named = codes.mapNotNull(TitleParser::languageWord)
        return when {
            named.isNotEmpty() -> named.joinToString(", ")
            MULTI.containsMatchIn(words) -> "Multi audio"
            DUAL.containsMatchIn(words) -> "Dual audio"
            else -> null
        }
    }

    /** Short names, only inside brackets where they can't be a word of the title: "[Tam + Tel + Hin]". */
    private fun bracketed(name: String): List<String> =
        BRACKETS.findAll(name).flatMap { group -> SHORT.findAll(group.value).mapNotNull { SHORT_CODES[it.value.lowercase()] } }.toList()

    private val UHD = Regex("""\b(2160p|4K|UHD)\b""", RegexOption.IGNORE_CASE)
    private val DOLBY_VISION = Regex("""\b(DV|DoVi|Dolby ?Vision)\b""", RegexOption.IGNORE_CASE)
    private val HDR = Regex("""\bHDR(10)?(\+|Plus)?""", RegexOption.IGNORE_CASE)
    private val ATMOS = Regex("""\bAtmos\b""", RegexOption.IGNORE_CASE)
    // "5.1", "DD+5.1", "AAC.2.0", "Atmos.7.1", but not inside a number ("2015.1080p", "H.264", "2018.07.12").
    // "AC3.5.1" and "H.264.2.0" still count: a single digit before the dot is a codec's, not a number's.
    private val CHANNELS = Regex("""(?<!\d)(?<!\d\d\.)([1-7])\.([01])(?![\d]|\.\d)""")
    private val TRUEHD = Regex("""\bTrue ?HD\b""", RegexOption.IGNORE_CASE)
    private val DTS_HD_MA = Regex("""\bDTS[ ._-]?HD[ ._-]?MA\b""", RegexOption.IGNORE_CASE)
    private val DTS_HD = Regex("""\bDTS[ ._-]?HD""", RegexOption.IGNORE_CASE)
    private val DTS_X = Regex("""\bDTS[ ._:-]?X\b""", RegexOption.IGNORE_CASE)
    private val DTS = Regex("""\bDTS""", RegexOption.IGNORE_CASE)
    private val DD_PLUS = Regex("""\b(DD\+|DDP|E-?AC-?3|Dolby ?Digital ?Plus)""", RegexOption.IGNORE_CASE)
    // Plain "DD" only right before its channels ("DD5.1", "DD 2.0"): alone it could be a word of a title.
    private val DD = Regex("""\b(DD[ ._-]?[1-7]\.[01]|AC-?3|Dolby ?Digital)""", RegexOption.IGNORE_CASE)
    private val AAC = Regex("""\bAAC""", RegexOption.IGNORE_CASE)
    private val FLAC = Regex("""\bFLAC\b""", RegexOption.IGNORE_CASE)
    private val SUBTITLES = Regex("""\b(E-?Subs?|M-?Subs?|Subs|Subbed)\b""", RegexOption.IGNORE_CASE)
    private val MULTI = Regex("""\bMulti[ -]?Audio\b""", RegexOption.IGNORE_CASE)
    private val DUAL = Regex("""\bDual[ -]?Audio\b""", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("""[\[(][^\])]*[\])]""")
    private val SHORT = Regex("""\b(Tel|Tam|Hin|Mal|Kan|Eng)\b""", RegexOption.IGNORE_CASE)
    private val SHORT_CODES = mapOf("tel" to "te", "tam" to "ta", "hin" to "hi", "mal" to "ml", "kan" to "kn", "eng" to "en")
}
