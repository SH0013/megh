package dev.megh.tv.library

import android.content.Context
import dev.megh.core.media.WatchEntry
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Where each video was left, per account, in app-private storage. Small (one
 * entry per video ever played), so it's read whole and rewritten on each save.
 * Call off the main thread.
 */
class WatchHistory(context: Context, email: String) {
    private val file = File(File(context.filesDir, "watch"), name(email))
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), WatchEntry.serializer())

    fun all(): Map<String, WatchEntry> = try {
        file.takeIf { it.isFile }?.let { json.decodeFromString(serializer, it.readText()) } ?: emptyMap()
    } catch (_: Exception) {
        emptyMap() // Corrupt: start over rather than crash playback.
    }

    fun get(fileId: String): WatchEntry? = all()[fileId]

    @Synchronized
    fun save(fileId: String, entry: WatchEntry) {
        val updated = all() + (fileId to entry)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.encodeToString(serializer, updated))
        temp.renameTo(file)
    }

    /** Forgets where these were left: unwatched, and off Continue watching. */
    @Synchronized
    fun forget(fileIds: Collection<String>) {
        val updated = all() - fileIds.toSet()
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.encodeToString(serializer, updated))
        temp.renameTo(file)
    }

    fun delete() {
        file.delete()
    }

    private companion object {
        fun name(email: String): String =
            MessageDigest.getInstance("SHA-256").digest(email.toByteArray())
                .take(8).joinToString("") { "%02x".format(it) } + ".json"
    }
}
