package dev.megh.tv.library

import android.content.Context
import dev.megh.core.AccessError
import dev.megh.core.drive.DriveClient
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.FolderRow
import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.drive.MediaLibrary
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** The library as the screens see it. */
data class LibraryState(
    val videoFolders: List<FolderRow> = emptyList(),
    val photoFolders: List<FolderRow> = emptyList(),
    val recentVideos: List<DriveFile> = emptyList(),
    val recentPhotos: List<DriveFile> = emptyList(),
    /** Every video, for looking up Continue watching. */
    val videos: List<DriveFile> = emptyList(),
    /** A refresh is running. With content on screen it's a background refresh. */
    val hasDocuments: Boolean = false,
    val loading: Boolean = false,
    val error: AccessError? = null,
) {
    val isEmpty: Boolean get() = !hasDocuments && videoFolders.isEmpty() && photoFolders.isEmpty()
}

/**
 * Fetches a whole Drive and caches it per account, so launches show the last
 * library immediately while a refresh runs behind it. The cache is in
 * app-private storage (no backup); expired thumbnail links in it just show
 * icons until the refresh replaces them. Blocking — call off the main thread.
 */
class LibraryRepository(context: Context) {
    private val dir = File(context.filesDir, "library")
    private val json = Json { ignoreUnknownKeys = true }

    fun fetch(client: DriveClient): LibrarySnapshot {
        val media = mutableListOf<DriveFile>()
        var pageToken: String? = null
        do {
            val page = client.listMedia(pageToken)
            media += page.files.filter { it.isVideo || it.isImage || it.isPdf }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        val folders = mutableMapOf<String, String>()
        val parents = mutableMapOf<String, String>()
        pageToken = null
        do {
            val page = client.listFolders(pageToken)
            page.files.forEach { folder ->
                folders[folder.id] = folder.name
                folder.parents?.firstOrNull()?.let { parents[folder.id] = it }
            }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        val shared = mutableMapOf<String, String>()
        pageToken = null
        // Accounts without Google Workspace have none; a refusal just means none.
        runCatching {
            do {
                val page = client.listSharedDrives(pageToken)
                page.drives.forEach { shared[it.id] = it.name }
                pageToken = page.nextPageToken
            } while (pageToken != null)
        }
        return LibrarySnapshot(media, folders, client.rootFolderId(), parents, shared)
    }

    fun load(email: String): LibrarySnapshot? = try {
        file(email).takeIf { it.isFile }?.let { json.decodeFromString(LibrarySnapshot.serializer(), it.readText()) }
    } catch (_: Exception) {
        null // Corrupt or from an older version: a refresh replaces it.
    }

    fun save(email: String, snapshot: LibrarySnapshot) {
        dir.mkdirs()
        val temp = File(dir, "${file(email).name}.tmp")
        temp.writeText(json.encodeToString(LibrarySnapshot.serializer(), snapshot))
        temp.renameTo(file(email))
    }

    fun delete(email: String) {
        file(email).delete()
    }

    private fun file(email: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(email.toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }

    companion object {
        fun stateFrom(snapshot: LibrarySnapshot, loading: Boolean, error: AccessError? = null): LibraryState {
            val rows = MediaLibrary.group(snapshot.files, snapshot.folderNames, snapshot.rootFolderId)
            return LibraryState(
                videoFolders = rows.filter { it.videos.isNotEmpty() },
                photoFolders = rows.filter { it.photos.isNotEmpty() },
                recentVideos = MediaLibrary.recent(snapshot.files.filter { it.isVideo }),
                recentPhotos = MediaLibrary.recent(snapshot.files.filter { !it.isVideo && it.isImage }),
                videos = snapshot.files.filter { it.isVideo },
                hasDocuments = snapshot.files.any { it.isPdf },
                loading = loading,
                error = error,
            )
        }
    }
}
