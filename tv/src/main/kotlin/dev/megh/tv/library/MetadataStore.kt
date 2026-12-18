package dev.megh.tv.library

import android.content.Context
import dev.megh.core.media.Metadata
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbMatching
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** TMDb matches per account, in app-private storage, next to the library cache. Call off the main thread. */
class MetadataStore(context: Context, email: String) {
    private val file = File(File(context.filesDir, "metadata"), name(email))
    // encodeDefaults: the version must always be written, or an old file reads as current.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** After matching improves, files that matched nothing get another try; matches are kept. */
    fun load(): Metadata {
        val saved = try {
            file.takeIf { it.isFile }?.let { json.decodeFromString(Metadata.serializer(), it.readText()) }
        } catch (_: Exception) {
            null
        } ?: return Metadata(version = Metadata.VERSION)
        if (saved.version == Metadata.VERSION) return saved
        // Unmatched files get another try; so do automatically matched shows
        // from before matching knew the file's language. Hand-picked ones stay.
        // And automatic matches to titles in other languages than Indian ones
        // and English, which the language check may now turn down.
        val keep = saved.files.filterValues { m ->
            if (m == null) return@filterValues false
            if (m.manual) return@filterValues true
            val language = saved.titles[m.titleKey]?.originalLanguage
            (m.kind != TitleKind.TV || saved.version >= Metadata.LANGUAGE_AWARE) &&
                (saved.version >= Metadata.LANGUAGE_CHECKED || language == null || language in TmdbMatching.DUB_LANGUAGES)
        }
        return saved.copy(version = Metadata.VERSION, files = keep)
    }

    @Synchronized
    fun save(meta: Metadata) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.encodeToString(Metadata.serializer(), meta.copy(version = Metadata.VERSION)))
        if (!temp.renameTo(file)) throw java.io.IOException("Could not save title metadata")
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
