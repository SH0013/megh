package dev.megh.tv.library

import android.content.Context
import android.util.AtomicFile
import dev.megh.core.media.WatchEntry
import dev.megh.core.media.WatchSync
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Where each video was left, per account, in app-private storage. Small (one
 * entry per video ever played), so it's read whole and rewritten on each save.
 * Forgotten videos are kept as tombstones ([WatchSync]) so the forgetting
 * reaches the account's other TVs. Call off the main thread.
 */
class WatchHistory(context: Context, email: String) {
    private val file = File(File(context.filesDir, "watch"), name(email))
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), WatchEntry.serializer())

    /** One lock per account's file, shared by every WatchHistory made for it (player, library, sync). */
    private val lock: Any = locks.getOrPut(file.path) { Any() }

    /** What the app shows: where each video was left. */
    fun all(): Map<String, WatchEntry> = WatchSync.visible(raw())

    /** Everything stored, tombstones included: for syncing. */
    fun raw(): Map<String, WatchEntry> = synchronized(lock) {
        try {
            val text = AtomicFile(file).openRead().bufferedReader().use { it.readText() }
            json.decodeFromString(serializer, text)
        } catch (_: Exception) {
            emptyMap() // Missing or corrupt: keep playback available.
        }
    }

    fun get(fileId: String): WatchEntry? = all()[fileId]

    fun save(fileId: String, entry: WatchEntry) = synchronized(lock) {
        write(raw() + (fileId to entry))
    }

    /** Forgets where these were left: unwatched, and off Continue watching, on every TV. */
    fun forget(fileIds: Collection<String>) = synchronized(lock) {
        if (fileIds.isEmpty()) return@synchronized
        val gone = WatchSync.tombstone(System.currentTimeMillis())
        write(raw() + fileIds.associateWith { gone })
    }

    /** Replaces everything (with a merge from [WatchSyncer]). */
    fun replaceAll(entries: Map<String, WatchEntry>) = synchronized(lock) { write(entries) }

    /** Reads, changes and writes under the lock, so a save in between isn't lost. */
    fun <T> update(change: (Map<String, WatchEntry>) -> Pair<Map<String, WatchEntry>, T>): T = synchronized(lock) {
        val (updated, result) = change(raw())
        write(updated)
        result
    }

    private fun write(entries: Map<String, WatchEntry>) {
        file.parentFile?.mkdirs()
        val bytes = json.encodeToString(serializer, entries).toByteArray()
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (failure: Throwable) {
            atomic.failWrite(stream)
            throw failure
        }
    }

    fun delete() = synchronized(lock) {
        AtomicFile(file).delete()
    }

    private companion object {
        val locks = ConcurrentHashMap<String, Any>()

        fun name(email: String): String =
            MessageDigest.getInstance("SHA-256").digest(email.toByteArray())
                .take(8).joinToString("") { "%02x".format(it) } + ".json"
    }
}
