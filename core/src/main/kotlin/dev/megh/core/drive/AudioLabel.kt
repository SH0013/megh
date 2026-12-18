package dev.megh.core.drive

import java.util.Locale

/**
 * An audio track as the viewer cares about it: language, format and
 * channels ("Telugu · DD+ 5.1"). Built from the stream's own format only,
 * never from the track's title, which release groups fill with their names
 * and tags. Pure, so it's unit-tested.
 */
object AudioLabel {
    /**
     * [language]: an ISO code ("te", "tel"), or null/"und" when unknown.
     * [codec]: a MIME type ("audio/eac3") or a decoder name ("eac3", "truehd").
     * [channels]: the channel count, or null/0 when unknown.
     */
    fun of(language: String?, codec: String?, channels: Int?): String {
        val sound = listOfNotNull(codecName(codec), channelName(channels)).joinToString(" ").ifEmpty { null }
        return listOfNotNull(languageName(language), sound).joinToString(" · ").ifEmpty { "Audio" }
    }

    /** Several tracks reading the same get " (2)", " (3)" after the first, so each can be picked. */
    fun distinct(labels: List<String>): List<String> {
        val seen = mutableMapOf<String, Int>()
        return labels.map { label ->
            val n = (seen[label] ?: 0) + 1
            seen[label] = n
            if (n == 1) label else "$label ($n)"
        }
    }

    /** "DD+", "DTS-HD", "AAC"…, or null for anything unrecognised. */
    fun codecName(codec: String?): String? {
        val c = codec?.lowercase()?.removePrefix("audio/")?.trim().orEmpty()
        return when {
            c.isEmpty() -> null
            "eac3-joc" in c -> "DD+ Atmos"
            "eac3" in c || "ec-3" in c || "e-ac-3" in c -> "DD+"
            "ac3" in c || "ac-3" in c -> "DD"
            "dts.hd" in c || "dts-hd" in c || "dtshd" in c || "dts_hd" in c -> "DTS-HD"
            "dts" in c -> "DTS"
            "true-hd" in c || "truehd" in c || c == "mlp" -> "TrueHD"
            "mp4a" in c || "aac" in c -> "AAC"
            "flac" in c -> "FLAC"
            "opus" in c -> "Opus"
            "vorbis" in c -> "Vorbis"
            c == "mpeg" || "mp3" in c || c == "mp2" -> "MP3"
            "pcm" in c || c == "raw" || "wav" in c -> "PCM"
            else -> null
        }
    }

    fun channelName(channels: Int?): String? = when (channels) {
        null, 0 -> null
        1 -> "Mono"
        2 -> "2.0"
        3 -> "2.1"
        6 -> "5.1"
        8 -> "7.1"
        else -> "$channels ch"
    }

    private fun languageName(code: String?): String? {
        val c = code?.trim()?.lowercase()
        if (c.isNullOrEmpty() || c == "und" || c == "unknown" || c == "mis" || c == "zxx") return null
        val name = Locale(c).getDisplayLanguage(Locale.ENGLISH)
        return name.takeIf { it.isNotEmpty() && !it.equals(c, ignoreCase = true) }
            ?: c.uppercase()
    }
}
