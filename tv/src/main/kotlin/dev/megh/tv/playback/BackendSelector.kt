package dev.megh.tv.playback

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.VideoBadges

/** One elementary stream as Media3 saw it while opening the file. */
data class StreamInfo(
    /** Sample MIME type, e.g. "video/hevc", "audio/vnd.dts.hd", "text/x-ssa". */
    val mimeType: String,
    /** Media3 puts the original subtitle MIME here when it pre-parses cues. */
    val codecs: String? = null,
    val supported: Boolean,
)

data class ProbeReport(
    val video: List<StreamInfo>,
    val audio: List<StreamInfo>,
    val text: List<StreamInfo>,
)

enum class ErrorCategory {
    NETWORK, FORMAT, DECODER, OTHER,

    /** Professional camera video (10-bit or 4:2:2 H.264): no TV chip decodes it. */
    CAMERA_FORMAT,
}

sealed interface Decision {
    data object Keep : Decision
    data class SwitchToMpv(val reason: String) : Decision
}

/**
 * Picks the backend for a file. Media3 is the default: it uses the device's
 * hardware decoders, HDR/Dolby Vision as licensed by the device, and audio
 * passthrough. mpv takes over for containers and codecs Media3 can't play,
 * and for styled ASS/SSA subtitles, which Media3 renders without styling.
 *
 * Media3 itself is the probe: it opens the file paused, reports its tracks,
 * and [afterProbe] decides before the first frame is shown.
 */
object BackendSelector {

    /** Containers Media3 has no extractor for: skip the probe entirely. */
    private val mpvOnlyMimeTypes = setOf(
        "video/x-ms-wmv",
        "video/x-ms-asf",
        "video/x-ms-wm",
        "video/x-flv",
        "video/vnd.rn-realvideo",
        "application/vnd.rn-realmedia",
        "application/vnd.rn-realmedia-vbr",
    )
    private val mpvOnlyExtensions = setOf("wmv", "asf", "flv", "rm", "rmvb", "ogm")

    private const val SSA_MIME = "text/x-ssa"

    fun initial(mimeType: String, fileName: String): Backend {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return if (mimeType.lowercase() in mpvOnlyMimeTypes || extension in mpvOnlyExtensions) {
            Backend.MPV
        } else {
            Backend.MEDIA3
        }
    }

    /** Prefer the viewer's last working copy, then a same-account copy, then catalog order. */
    fun hevcAlternative(
        current: DriveFile, copies: List<DriveFile>, preferredId: String?, probe: ProbeReport?,
    ): DriveFile? {
        val video = probe?.video.orEmpty()
        if (video.any { it.supported }) return null
        val av1 = if (video.isEmpty()) VideoBadges.codec(current) == "AV1"
        else video.any { it.mimeType == "video/av01" || it.mimeType == "video/av1" || it.codecs?.startsWith("av01") == true }
        if (!av1) return null
        val candidates = copies.filter { it.id != current.id && VideoBadges.codec(it) in setOf("HEVC", "AVC") }
            .sortedBy { VideoBadges.codec(it) != "HEVC" }
        return candidates.firstOrNull { it.id == preferredId }
            ?: candidates.firstOrNull { it.account == current.account }
            ?: candidates.firstOrNull()
    }

    fun missingPicture(report: ProbeReport, film: Boolean): Boolean =
        (report.video.isNotEmpty() && report.video.none { it.supported }) ||
            (film && report.video.isEmpty() && report.audio.isNotEmpty())

    fun afterProbe(report: ProbeReport): Decision {
        if (report.video.isNotEmpty() && report.video.none { it.supported }) {
            return Decision.SwitchToMpv("video codec ${report.video.first().mimeType} isn't supported by this device")
        }
        if (report.audio.isNotEmpty() && report.audio.none { it.supported }) {
            return Decision.SwitchToMpv("audio codec ${report.audio.first().mimeType} isn't supported")
        }
        if (report.text.any { it.mimeType == SSA_MIME || it.codecs == SSA_MIME }) {
            return Decision.SwitchToMpv("styled ASS/SSA subtitles")
        }
        return Decision.Keep
    }

    /**
     * Whether a Media3 error is worth retrying in mpv. Container and decoder
     * failures are; network and auth failures would fail the same way in mpv.
     */
    fun fallbackOnError(category: ErrorCategory): Boolean =
        category == ErrorCategory.FORMAT || category == ErrorCategory.DECODER
}
