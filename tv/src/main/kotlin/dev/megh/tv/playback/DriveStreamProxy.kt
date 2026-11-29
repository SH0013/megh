package dev.megh.tv.playback

import dev.megh.core.drive.DriveClient
import dev.megh.tv.auth.TvTokenProvider
import fi.iki.elonen.NanoHTTPD
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Loopback HTTP proxy that lets libmpv stream Drive files. mpv fetches over
 * FFmpeg's own HTTP stack, which can't refresh an OAuth token; this proxy
 * adds `Authorization: Bearer`, refreshes on 401 and forwards Range requests,
 * so mpv only ever sees a plain local URL that keeps working past the hourly
 * token expiry.
 *
 * Bound to 127.0.0.1 only, and every URL carries a random per-session secret:
 * any app on the device can reach loopback, and without the secret this would
 * hand out the user's Drive.
 */
class DriveStreamProxy(
    private val tokens: TvTokenProvider,
) : NanoHTTPD("127.0.0.1", 0) {

    private val http = OkHttpClient.Builder()
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val secret: String = ByteArray(16)
        .also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    /** Blocking only for the socket bind; call before handing URLs to mpv. */
    fun startProxy() = start(SOCKET_READ_TIMEOUT, true)

    fun urlFor(fileId: String): String = "http://127.0.0.1:$listeningPort/$secret/$fileId"

    override fun serve(session: IHTTPSession): Response {
        val parts = session.uri.trim('/').split('/')
        if (parts.size != 2 || !secretMatches(parts[0]) || !FILE_ID.matches(parts[1])) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "not found")
        }
        val head = when (session.method) {
            Method.GET -> false
            Method.HEAD -> true
            else -> return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
        }
        val range = session.headers["range"]
        val upstream = try {
            fetch(parts[1], range, head)
        } catch (e: Exception) {
            return newFixedLengthResponse(HttpStatus(502, "Bad Gateway"), MIME_PLAINTEXT, "upstream: ${e.message}")
        }
        val status = HttpStatus(upstream.code, upstream.message)
        val body = upstream.body
        if (upstream.code !in 200..299 || body == null) {
            val detail = body?.string().orEmpty()
            upstream.close()
            return newFixedLengthResponse(status, MIME_PLAINTEXT, detail)
        }
        val type = upstream.header("Content-Type") ?: "application/octet-stream"
        val length = upstream.header("Content-Length")?.toLongOrNull() ?: -1L
        val response = if (length >= 0) {
            newFixedLengthResponse(status, type, body.byteStream(), length)
        } else {
            newChunkedResponse(status, type, body.byteStream())
        }
        upstream.header("Content-Range")?.let { response.addHeader("Content-Range", it) }
        response.addHeader("Accept-Ranges", "bytes")
        return response
    }

    private fun fetch(fileId: String, range: String?, head: Boolean): okhttp3.Response {
        val used = tokens.currentAccessToken()
        val first = http.newCall(request(fileId, range, head, used)).execute()
        if (first.code != 401) return first
        first.close()
        val fresh = tokens.refreshBlocking(rejected = used)
        return http.newCall(request(fileId, range, head, fresh)).execute()
    }

    private fun request(fileId: String, range: String?, head: Boolean, token: String): Request =
        Request.Builder()
            .url(DriveClient.mediaUrl(fileId))
            .header("Authorization", "Bearer $token")
            .header("User-Agent", Media3Engine.USER_AGENT)
            .apply { if (range != null) header("Range", range) }
            .apply { if (head) head() }
            .build()

    private fun secretMatches(candidate: String): Boolean =
        MessageDigest.isEqual(candidate.toByteArray(), secret.toByteArray())

    private class HttpStatus(private val code: Int, private val message: String) : Response.IStatus {
        override fun getDescription(): String = "$code ${message.ifEmpty { "Status" }}"
        override fun getRequestStatus(): Int = code
    }

    companion object {
        private val FILE_ID = Regex("[A-Za-z0-9_-]+")
    }
}
