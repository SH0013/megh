package dev.megh.tv.ui

import android.content.Context
import coil.ImageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.drive.TokenProvider
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Coil image loader for Drive thumbnails (and TMDb's pictures, which need no
 * sign-in). Thumbnail links of private files need the token of the account
 * they came from: [request] names it in a header, read and removed here. The
 * token is added only for Google's image hosts, and a 401 refreshes it once.
 * Drive's links carry short cache headers, so they are ignored: a thumbnail
 * for a given URL never changes.
 */
object DriveImages {
    private const val ACCOUNT_HEADER = "X-Megh-Account"

    /** [tokens]: one per account in view; the first serves files without an account. */
    fun loader(context: Context, tokens: Map<String, TokenProvider>): ImageLoader =
        ImageLoader.Builder(context)
            .okHttpClient { OkHttpClient.Builder().addInterceptor(AuthInterceptor(tokens)).build() }
            .respectCacheHeaders(false)
            // Pictures share the app's heap on Fire OS 6: half the bytes per
            // pixel (unnoticeable on posters), and a smaller in-memory cache.
            .allowRgb565(true)
            .memoryCache { MemoryCache.Builder(context).maxSizePercent(0.15).build() }
            .build()

    /**
     * A thumbnail request that carries the file's account, for combined
     * libraries. Cached by file and size, not by link: Drive signs a new link
     * on every listing, so by link nothing was ever found again.
     */
    fun request(context: Context, url: String, file: DriveFile, sizePx: Int): Any {
        val key = "drive-thumb:${file.id}:$sizePx:${file.modifiedTime.orEmpty()}"
        return ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(key)
            .diskCacheKey(key)
            .apply { file.account?.let { setHeader(ACCOUNT_HEADER, it) } }
            .build()
    }

    /** The newest signed thumbnail links Drive gave, by file id; replaced whole after each listing. */
    private val latestLinks = androidx.compose.runtime.mutableStateOf<Map<String, String>>(emptyMap())

    /** [file]'s newest thumbnail link: a later listing's, or its own. */
    fun thumbnailLink(file: DriveFile): String? = latestLinks.value[file.id] ?: file.thumbnailLink

    /** After a listing in which only the links changed: show them without rebuilding the library. */
    fun updateLinks(files: List<DriveFile>) {
        val next = HashMap(latestLinks.value)
        files.forEach { f -> f.thumbnailLink?.let { next[f.id] = it } }
        latestLinks.value = next
    }

    private class AuthInterceptor(private val tokens: Map<String, TokenProvider>) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val account = original.header(ACCOUNT_HEADER)
            val request = original.newBuilder().removeHeader(ACCOUNT_HEADER).build()
            val provider = account?.let(tokens::get) ?: tokens.values.firstOrNull()
            if (provider == null || !request.url.isHttps || !MediaLabels.isGoogleImageHost(request.url.host)) {
                return chain.proceed(request)
            }
            val used = provider.accessToken()
            val first = chain.proceed(request.newBuilder().header("Authorization", "Bearer $used").build())
            if (first.code != 401) return first
            first.close()
            val fresh = provider.refresh(rejected = used)
            return chain.proceed(request.newBuilder().header("Authorization", "Bearer $fresh").build())
        }
    }
}
