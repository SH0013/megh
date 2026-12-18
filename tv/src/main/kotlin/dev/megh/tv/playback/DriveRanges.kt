package dev.megh.tv.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import dev.megh.core.drive.DriveClient
import dev.megh.tv.auth.TvTokenProvider
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * A few bytes of a Drive file at a time, signed in like the player: for
 * reading what Media3 doesn't (an MKV's chapters, its second index table).
 * Blocking: call off the main thread.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DriveRanges(private val source: RefreshingHttpDataSourceFactory) {
    constructor(tokens: TvTokenProvider) : this(
        RefreshingHttpDataSourceFactory(DefaultHttpDataSource.Factory().setUserAgent(Media3Engine.USER_AGENT), tokens),
    )

    fun read(fileId: String, position: Long, length: Int): ByteArray = read(Uri.parse(DriveClient.mediaUrl(fileId)), position, length)

    /** Up to [length] bytes at [position]: fewer at the end of the file. */
    @Throws(IOException::class)
    fun read(uri: Uri, position: Long, length: Int): ByteArray {
        val data = source.createDataSource()
        try {
            data.open(DataSpec.Builder().setUri(uri).setPosition(position).setLength(length.toLong()).build())
            val out = ByteArrayOutputStream(length)
            val buffer = ByteArray(16 * 1024)
            while (out.size() < length) {
                val n = data.read(buffer, 0, minOf(buffer.size, length - out.size()))
                if (n == C.RESULT_END_OF_INPUT) break
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        } finally {
            data.close()
        }
    }
}
