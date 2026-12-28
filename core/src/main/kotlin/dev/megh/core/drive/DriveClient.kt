package dev.megh.core.drive

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

@Serializable
internal data class AppDataFile(val id: String)

@Serializable
internal data class AppDataList(val files: List<AppDataFile> = emptyList(), val nextPageToken: String? = null)

class DriveApiException(message: String, val code: Int = 0) : IOException(message)

interface TokenProvider {
    fun accessToken(): String

    /**
     * Called after [rejected] got a 401; returns a fresh token. Implementations
     * should skip the refresh if another caller already replaced [rejected].
     */
    fun refresh(rejected: String): String
}

/**
 * Drive API v3 over raw REST (OkHttp). No Google API client library, so no
 * GMS-adjacent dependencies. All calls are blocking — call off the UI thread.
 *
 * A 401 refreshes the token once and retries. The stored expiry alone can't
 * be trusted: TV sticks often boot with a wrong clock, and the expiry was
 * computed on the phone's clock.
 */
class DriveClient(
    private val http: OkHttpClient,
    private val tokens: TokenProvider,
    private val baseUrl: String = BASE,
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val BASE = "https://www.googleapis.com/drive/v3"

        // M0 quota math: pageSize=1000 -> ~5,000 files ≈ 5 calls ≈ 500 quota units.
        const val LIST_FIELDS =
            "nextPageToken,files(id,name,mimeType,size,modifiedTime,createdTime,thumbnailLink,capabilities/canDownload," +
                "parents,videoMediaMetadata(width,height,durationMillis),imageMediaMetadata(width,height,time))"

        private const val FOLDER_FIELDS = "nextPageToken,files(id,name,parents)"

        /**
         * Videos, photos and PDFs anywhere in My Drive, Shared with me and
         * shared drives. Generic binaries are included so videos Drive didn't
         * recognise can be kept by file extension ([DriveFile.isVideo]);
         * callers filter the rest.
         */
        const val MEDIA_QUERY =
            "(mimeType contains 'video/' or mimeType contains 'image/' or " +
                "mimeType = 'application/pdf' or mimeType = 'application/octet-stream') and trashed = false"

        private const val FOLDER_QUERY =
            "mimeType = 'application/vnd.google-apps.folder' and trashed = false"

        /** Streaming URL. The caller issues it with Range + Authorization headers. */
        fun mediaUrl(fileId: String): String = "$BASE/files/$fileId?alt=media&supportsAllDrives=true"
    }

    /** GET with one refresh-and-retry on 401. The caller closes the response. */
    private fun fetch(url: HttpUrl): Response {
        val used = tokens.accessToken()
        val first = http.newCall(request(url, used)).execute()
        if (first.code != 401) return first
        first.close()
        return http.newCall(request(url, tokens.refresh(rejected = used))).execute()
    }

    private fun get(url: HttpUrl): String =
        fetch(url).use {
            val payload = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                throw DriveApiException("Drive API HTTP ${it.code}: $payload", it.code)
            }
            payload
        }

    /** Any request, with one refresh-and-retry on 401; throws on failure, returns the body. */
    private fun send(build: (token: String) -> Request): String {
        val used = tokens.accessToken()
        var response = http.newCall(build(used)).execute()
        if (response.code == 401) {
            response.close()
            response = http.newCall(build(tokens.refresh(rejected = used))).execute()
        }
        return response.use {
            val payload = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw DriveApiException("Drive API HTTP ${it.code}: $payload", it.code)
            payload
        }
    }

    // --- The app-data folder: a hidden area only Megh sees (scope drive.appdata) ---

    /** The id of the app-data file called [name], or null when there's none yet. */
    fun findAppData(name: String): String? = appDataIds(name).firstOrNull()

    fun appDataIds(name: String): List<String> = buildList {
        var page: String? = null
        do {
        val url = "$baseUrl/files".toHttpUrl().newBuilder()
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "name = '${name.replace("'", "\\'")}' and trashed = false")
            .addQueryParameter("fields", "nextPageToken,files(id)")
            .apply { page?.let { addQueryParameter("pageToken", it) } }
            .build()
        val body = send { token -> request(url, token) }
        val result = json.decodeFromString(AppDataList.serializer(), body)
        addAll(result.files.map { it.id })
        page = result.nextPageToken
        } while (page != null)
    }

    fun readVersioned(id: String): Pair<String, String?> {
        val url = "$baseUrl/files/$id".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        return fetch(url).use { response ->
            if (!response.isSuccessful) throw DriveApiException("Could not read app data", response.code)
            response.body?.string().orEmpty() to response.header("ETag")
        }
    }

    fun readAppData(id: String): String {
        val url = "$baseUrl/files/$id".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        return send { token -> request(url, token) }
    }

    /** Creates the app-data file [name] with [content] (JSON); returns its id. */
    fun createAppData(name: String, content: String): String {
        val boundary = "megh-" + System.nanoTime()
        val metadata = """{"name":"${name.replace("\"", "")}","parents":["appDataFolder"]}"""
        val body = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$boundary\r\nContent-Type: application/json\r\n\r\n$content\r\n--$boundary--"
        val url = "${uploadBase()}/files?uploadType=multipart&fields=id".toHttpUrl()
        val media = "multipart/related; boundary=$boundary".toMediaType()
        val result = send { token ->
            Request.Builder().url(url).header("Authorization", "Bearer $token").post(body.toRequestBody(media)).build()
        }
        return json.decodeFromString(AppDataFile.serializer(), result).id
    }

    fun updateAppData(id: String, content: String, version: String? = null) {
        val url = "${uploadBase()}/files/$id?uploadType=media".toHttpUrl()
        send { token ->
            Request.Builder().url(url).header("Authorization", "Bearer $token")
                .apply { if (version != null) header("If-Match", version) }
                .patch(content.toRequestBody("application/json".toMediaType())).build()
        }
    }

    /** The upload host for this API base ("…/drive/v3" → "…/upload/drive/v3"). */
    private fun uploadBase(): String = baseUrl.replace("/drive/v3", "/upload/drive/v3")

    private fun request(url: HttpUrl, token: String): Request =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()

    /** Raw files.list with an arbitrary query string. */
    fun listFiles(
        query: String,
        pageToken: String? = null,
        pageSize: Int = 1000,
        orderBy: String = "folder,name",
    ): FileListResponse {
        val url = listUrl(query, LIST_FIELDS, pageToken, pageSize, orderBy)
        return json.decodeFromString(FileListResponse.serializer(), get(url))
    }

    /** One page of [MEDIA_QUERY] results, by name. */
    fun listMedia(pageToken: String? = null): FileListResponse =
        listFiles(MEDIA_QUERY, pageToken, orderBy = "name")

    /** One page of the folders the user can see, with their parents (for the folder tree). */
    fun listFolders(pageToken: String? = null): FolderListResponse {
        val url = listUrl(FOLDER_QUERY, FOLDER_FIELDS, pageToken, 1000, orderBy = null)
        return json.decodeFromString(FolderListResponse.serializer(), get(url))
    }

    /** One page of the shared drives (team drives) the user belongs to. Their id is their root folder's. */
    fun listSharedDrives(pageToken: String? = null): SharedDriveListResponse {
        val url = "$baseUrl/drives".toHttpUrl().newBuilder()
            .addQueryParameter("pageSize", "100")
            .addQueryParameter("fields", "nextPageToken,drives(id,name)")
            .apply { if (pageToken != null) addQueryParameter("pageToken", pageToken) }
            .build()
        return json.decodeFromString(SharedDriveListResponse.serializer(), get(url))
    }

    /**
     * The real id of My Drive's root folder (files list it as a parent, never
     * as "root"). Null with per-file access, which can't see the root.
     */
    fun rootFolderId(): String? {
        val url = "$baseUrl/files/root".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id")
            .build()
        return try {
            json.decodeFromString(FileIdResponse.serializer(), get(url)).id
        } catch (e: DriveApiException) {
            if (e.code == 403 || e.code == 404) null else throw e
        }
    }

    /**
     * Bytes of a Drive-rendered image ([MediaLabels.sizedThumbnail]): Google
     * converts HEIC/HEIF and other formats to JPEG server-side, upright, at
     * the requested size — so photos display on TVs that can't decode them.
     * Only Google image hosts get the access token.
     */
    fun downloadRendered(url: String): ByteArray {
        val parsed = url.toHttpUrl()
        require(parsed.isHttps && MediaLabels.isGoogleImageHost(parsed.host)) { "not a Drive image URL: ${parsed.host}" }
        return fetch(parsed).use {
            if (!it.isSuccessful) throw DriveApiException("Drive image HTTP ${it.code}", it.code)
            it.body?.bytes() ?: ByteArray(0)
        }
    }

    /** Whole file contents (photos). Videos stream instead — see [mediaUrl]. */
    fun download(fileId: String): ByteArray = withDownload(fileId) { it.readBytes() }

    fun downloadTo(fileId: String, output: java.io.OutputStream) {
        withDownload(fileId) { it.copyTo(output) }
    }

    private fun <T> withDownload(fileId: String, consume: (java.io.InputStream) -> T): T {
        val url = "$baseUrl/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .addQueryParameter("supportsAllDrives", "true")
            .build()
        return fetch(url).use {
            if (!it.isSuccessful) {
                throw DriveApiException("Drive API HTTP ${it.code}: ${it.body?.string().orEmpty()}", it.code)
            }
            val stream = it.body?.byteStream() ?: throw java.io.IOException("Empty Drive response")
            consume(stream)
        }
    }

    /**
     * Returns the changes start-page token. M1 persists it per account;
     * M2 consumes the deltas via changes.list.
     */
    fun changesStartPageToken(): String {
        val url = "$baseUrl/changes/startPageToken".toHttpUrl()
        return json.decodeFromString(StartPageTokenResponse.serializer(), get(url)).startPageToken
    }

    private fun listUrl(query: String, fields: String, pageToken: String?, pageSize: Int, orderBy: String?): HttpUrl =
        "$baseUrl/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("fields", fields)
            .addQueryParameter("pageSize", pageSize.toString())
            // Shared drives too, not only My Drive and Shared with me.
            .addQueryParameter("corpora", "allDrives")
            .addQueryParameter("includeItemsFromAllDrives", "true")
            .addQueryParameter("supportsAllDrives", "true")
            .apply { if (orderBy != null) addQueryParameter("orderBy", orderBy) }
            .apply { if (pageToken != null) addQueryParameter("pageToken", pageToken) }
            .build()
}
