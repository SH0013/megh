package dev.megh.tv.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import dev.megh.core.media.BytePatch

/**
 * Lays [BytePatch]es over a file's bytes as they're read, wherever the read
 * starts. Used for [dev.megh.core.media.MkvSeekFix]: the file in Drive is
 * never changed.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PatchingDataSourceFactory(
    private val upstream: DataSource.Factory,
    private val patchesFor: (Uri) -> List<BytePatch>?,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = PatchingDataSource(upstream.createDataSource(), patchesFor)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class PatchingDataSource(
    private val inner: DataSource,
    private val patchesFor: (Uri) -> List<BytePatch>?,
) : DataSource {
    private var patches: List<BytePatch>? = null
    private var position = 0L

    override fun addTransferListener(transferListener: TransferListener) = inner.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        patches = patchesFor(dataSpec.uri)
        position = dataSpec.position
        return inner.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = inner.read(buffer, offset, length)
        if (n == C.RESULT_END_OF_INPUT || n <= 0) return n
        patches?.forEach { p ->
            val from = maxOf(p.offset, position)
            val to = minOf(p.offset + p.bytes.size, position + n)
            for (abs in from until to) buffer[offset + (abs - position).toInt()] = p.bytes[(abs - p.offset).toInt()]
        }
        position += n
        return n
    }

    override fun getUri(): Uri? = inner.uri

    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders

    override fun close() = inner.close()
}
