package dev.megh.core.drive

import java.util.Locale

/** Text and image URLs for the TV's media cards. Pure, so it's unit-tested. */
object MediaLabels {

    /** File name without its extension. */
    fun baseName(file: DriveFile): String {
        val dot = file.name.lastIndexOf('.')
        val ext = if (dot > 0) file.name.substring(dot + 1).lowercase() else ""
        val known = ext in DriveFile.VIDEO_EXTENSIONS || ext in PHOTO_EXTENSIONS
        return if (known) file.name.substring(0, dot) else file.name
    }

    /**
     * What to call a file on screen. Videos lose release clutter:
     * "Tholi Prema (2018) Telugu WEB-DL - 1080p - [DD+5.1].mkv" → "Tholi Prema (2018)",
     * "Some.Movie.2016.1080p.BluRay.x264" → "Some Movie (2016)". Photos keep their name.
     */
    fun title(file: DriveFile): String {
        val base = baseName(file)
        return if (file.isVideo) cleanVideoTitle(base) else base
    }

    private fun cleanVideoTitle(raw: String): String {
        var name = raw.trim()
        if (!name.contains(' ')) name = name.replace('.', ' ').replace('_', ' ').trim()
        name = name.removePrefix("Copy of ").replace(RELEASE_GROUP_TAIL, "")
        val cleaned = YEAR_IN_BRACKETS.find(name)?.let { "${it.groupValues[1].trim()} (${it.groupValues[2]})" }
            ?: BARE_YEAR.find(name)?.let { "${it.groupValues[1].trim()} (${it.groupValues[2]})" }
            ?: name.substring(0, CLUTTER.find(name)?.range?.first ?: name.length)
        val tidy = cleaned.trim().trimEnd('-', '[', '(', '.', ' ', '_')
        return tidy.ifEmpty { raw }
    }

    /** "1080p · 2h 49m · 6.7 GB" — whatever Drive knows about the video. */
    fun videoDetails(file: DriveFile): String {
        val meta = file.videoMediaMetadata
        return listOfNotNull(
            resolution(meta?.width, meta?.height),
            meta?.durationMillis?.toLongOrNull()?.let(::duration),
            file.sizeBytes?.let(::bytes),
        ).joinToString(" · ")
    }

    /** "19 Jul 2020 · 4032×3024" (capture date from EXIF, else nothing). */
    fun photoDetails(file: DriveFile): String {
        val meta = file.imageMediaMetadata
        val date = meta?.time?.let(::exifDate)
        val size = if (meta?.width != null && meta.height != null) "${meta.width}×${meta.height}" else null
        return listOfNotNull(date, size).joinToString(" · ")
    }

    /**
     * Drive's thumbnailLink at another size: links end in "=s220"; Google's
     * image servers render any size asked for, as JPEG, EXIF-rotated.
     * Null when Drive has no thumbnail (e.g. unprocessed MKVs).
     */
    fun sizedThumbnail(file: DriveFile, longestSidePx: Int): String? = sizedThumbnail(file.thumbnailLink, longestSidePx)

    /** [sizedThumbnail] for a link on its own (a newer one than the file's). */
    fun sizedThumbnail(thumbnailLink: String?, longestSidePx: Int): String? {
        val link = thumbnailLink ?: return null
        return if (SIZE_SUFFIX.containsMatchIn(link)) {
            link.replace(SIZE_SUFFIX, "=s$longestSidePx")
        } else {
            "$link=s$longestSidePx"
        }
    }

    /** Hosts that serve Drive thumbnails; the only ones the access token is sent to. */
    fun isGoogleImageHost(host: String): Boolean =
        host.endsWith(".googleusercontent.com") || host == "www.googleapis.com"

    fun resolution(width: Int?, height: Int?): String? {
        if (width == null || height == null) return null
        val short = minOf(width, height)
        val long = maxOf(width, height)
        return when {
            long >= 3800 || short >= 2100 -> "4K"
            long >= 2500 || short >= 1400 -> "1440p"
            long >= 1900 || short >= 1000 -> "1080p"
            long >= 1200 || short >= 700 -> "720p"
            else -> "${short}p"
        }
    }

    fun duration(millis: Long): String {
        val totalMinutes = (millis + 30_000) / 60_000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            totalMinutes > 0 -> "${minutes}m"
            else -> "${millis / 1000}s"
        }
    }

    /** A playback position: "4:05", "1:03:12". */
    fun clock(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun bytes(n: Long): String = when {
        n >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", n / (1L shl 30).toDouble())
        n >= 1L shl 20 -> String.format(Locale.US, "%.0f MB", n / (1L shl 20).toDouble())
        else -> String.format(Locale.US, "%.0f KB", n / 1024.0)
    }

    private fun exifDate(time: String): String? {
        val m = EXIF_DATE.find(time) ?: return null
        val (year, month, day) = m.destructured
        val name = MONTHS.getOrNull(month.toInt() - 1) ?: return null
        return "${day.toInt()} $name $year"
    }

    /** "Athadu Remastered.TheMbYogi": an uploader's tag glued on with a dot. */
    private val RELEASE_GROUP_TAIL = Regex("""(?<=\w)\.[A-Za-z][A-Za-z0-9]{3,}$""")
    private val YEAR_IN_BRACKETS = Regex("""^(.+?)\s*[(\[]((?:19|20)\d{2})[)\]]""")

    /** A year followed by release details, so "2012: The Movie" and "Room 2015" stay whole. */
    private val BARE_YEAR = Regex("""^(.+?)\s+((?:19|20)\d{2})\s+(?=.*\b(?:\d{3,4}p|4K|WEB|Blu|HD|DVD|x26|HEVC|AVC|H\.?26))""", RegexOption.IGNORE_CASE)
    private val CLUTTER = Regex("""[\s\[(-]+(?:\d{3,4}p|4K|WEB-?DL|WEB-?Rip|Blu-?Ray|BRRip|HDRip|HD-?DVD|DVDRip|x26[45]|H\.?26[45]|HEVC|AVC|DD\+?\d|\d+(?:\.\d+)?\s?GB)\b""", RegexOption.IGNORE_CASE)
    private val SIZE_SUFFIX = Regex("=s\\d+$")
    private val EXIF_DATE = Regex("^(\\d{4}):(\\d{2}):(\\d{2})")
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
}
