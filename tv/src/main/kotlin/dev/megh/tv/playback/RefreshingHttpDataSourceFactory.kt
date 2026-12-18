package dev.megh.tv.playback

import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import dev.megh.tv.auth.TvTokenProvider

/**
 * Wraps DefaultHttpDataSource: injects `Authorization: Bearer` on every
 * open (initial load, seeks, reconnects; redirects reuse it) and, on HTTP 401,
 * refreshes the access token and retries that open once.
 *
 * The retry budget is per open, not per data source: ExoPlayer reuses one
 * data source for a whole file, and access tokens expire hourly, so a long
 * movie hits 401 more than once.
 *
 * The blocking refresh runs on ExoPlayer's internal I/O thread, never the
 * UI thread.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RefreshingHttpDataSourceFactory(
    private val base: DefaultHttpDataSource.Factory,
    private val tokens: TvTokenProvider,
) : DataSource.Factory {

    init {
        base.setAllowCrossProtocolRedirects(true)
    }

    override fun createDataSource(): DataSource =
        RefreshingDataSource(base.createDataSource())

    private inner class RefreshingDataSource(
        private val inner: HttpDataSource,
    ) : DataSource by inner {

        override fun open(dataSpec: DataSpec): Long {
            val used = tokens.currentAccessToken()
            inner.setRequestProperty("Authorization", "Bearer $used")
            try {
                return inner.open(dataSpec)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode != 401) throw e
                val fresh = tokens.refreshBlocking(rejected = used)
                inner.setRequestProperty("Authorization", "Bearer $fresh")
                return inner.open(dataSpec)
            }
        }
    }
}
