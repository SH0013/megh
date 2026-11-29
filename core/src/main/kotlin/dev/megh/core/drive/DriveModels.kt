package dev.megh.core.drive

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Capabilities(
    @SerialName("canDownload") val canDownload: Boolean? = null,
)

/** Filled in by Drive once it has processed a video; Drive returns numbers as strings or ints. */
@Serializable
data class VideoMediaMetadata(
    val width: Int? = null,
    val height: Int? = null,
    val durationMillis: String? = null,
)

@Serializable
data class ImageMediaMetadata(
    val width: Int? = null,
    val height: Int? = null,
    /** EXIF capture time, "2020:07:19 11:51:44". */
    val time: String? = null,
)

@Serializable
data class DriveFile(
    val id: String,
    val name: String,
    val mimeType: String = "",
    /** Drive returns size as a JSON string; null for folders/shortcuts. */
    val size: String? = null,
    val modifiedTime: String? = null,
    val createdTime: String? = null,
    /** Short-lived, auth-dependent: resolve at bind time, never cache (M0). */
    val thumbnailLink: String? = null,
    val capabilities: Capabilities? = null,
    /** Containing folder ids; missing when the parent isn't visible to the user (e.g. shared files). */
    val parents: List<String>? = null,
    val videoMediaMetadata: VideoMediaMetadata? = null,
    val imageMediaMetadata: ImageMediaMetadata? = null,
    /** Which signed-in account it came from; set by Megh when libraries are combined, never by Drive. */
    val account: String? = null,
) {
    val sizeBytes: Long? get() = size?.toLongOrNull()

    private val extension: String get() = name.substringAfterLast('.', "").lowercase()

    /**
     * M0: honor per-file download restrictions. canDownload == false means the
     * file cannot be fetched even with valid OAuth — surface "unavailable",
     * never retry blindly.
     */
    val isDownloadable: Boolean get() = capabilities?.canDownload != false

    /**
     * Drive's type, or the file extension when Drive didn't recognise the
     * upload (some .mkv files arrive as application/octet-stream).
     */
    val isVideo: Boolean get() = mimeType.startsWith("video/") || extension in VIDEO_EXTENSIONS

    /** Images Android can decode; SVG and other vector/RAW formats are left out. */
    val isImage: Boolean get() = mimeType in IMAGE_MIME_TYPES

    val isPdf: Boolean get() = mimeType == "application/pdf"

    companion object {
        val VIDEO_EXTENSIONS = setOf(
            "mkv", "mp4", "m4v", "mov", "avi", "wmv", "asf", "flv", "webm",
            "ts", "m2ts", "mts", "mpg", "mpeg", "vob", "3gp", "ogv", "rm", "rmvb",
        )
        val IMAGE_MIME_TYPES = setOf(
            "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp",
            // Decodes on Android 9+ only; older TVs show an error for these.
            "image/heic", "image/heif",
        )
    }
}

@Serializable
data class DriveFolder(val id: String, val name: String, val parents: List<String>? = null)

@Serializable
data class SharedDrive(val id: String, val name: String)

@Serializable
data class SharedDriveListResponse(
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    val drives: List<SharedDrive> = emptyList(),
)

@Serializable
data class FolderListResponse(
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    val files: List<DriveFolder> = emptyList(),
)

@Serializable
data class FileIdResponse(val id: String)

@Serializable
data class FileListResponse(
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    val files: List<DriveFile> = emptyList(),
)

@Serializable
data class StartPageTokenResponse(
    @SerialName("startPageToken") val startPageToken: String,
)
