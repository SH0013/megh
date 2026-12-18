package dev.megh.core.drive

import kotlinx.serialization.Serializable

/**
 * Everything needed to rebuild the library without Drive: saved after each
 * refresh so the next launch can show it immediately.
 */
@Serializable
data class LibrarySnapshot(
    val files: List<DriveFile>,
    val folderNames: Map<String, String>,
    val rootFolderId: String?,
    /** Folder id → its parent folder id, for the folder browser. Empty in caches from before it. */
    val folderParents: Map<String, String> = emptyMap(),
    /** Shared drive id (= its root folder id) → name. */
    val sharedDrives: Map<String, String> = emptyMap(),
    /** When combined from several accounts: each account's My Drive root id → its email. */
    val accountRoots: Map<String, String> = emptyMap(),
) {
    /** The root this snapshot treats as My Drive, or any account's when combined. */
    fun isMyDriveRoot(folderId: String?): Boolean =
        folderId != null && (folderId == rootFolderId || folderId in accountRoots)

    /**
     * Folder parents, or for a library saved before Megh kept them, every
     * folder directly in My Drive: flat, but in the right account.
     */
    val parentsOrFlat: Map<String, String>
        get() = if (folderParents.isNotEmpty() || rootFolderId == null) folderParents
        else folderNames.keys.associateWith { rootFolderId }

    /**
     * The same library, apart from thumbnail links: Drive signs new ones on
     * every listing, so two listings of an unchanged Drive never compare equal.
     */
    fun sameApartFromThumbnails(other: LibrarySnapshot?): Boolean {
        if (other == null || files.size != other.files.size) return false
        if (folderNames != other.folderNames || rootFolderId != other.rootFolderId || folderParents != other.folderParents ||
            sharedDrives != other.sharedDrives || accountRoots != other.accountRoots
        ) return false
        return files.indices.all { i ->
            val a = files[i]
            val b = other.files[i]
            a == b || (a.thumbnailLink != b.thumbnailLink && a.copy(thumbnailLink = b.thumbnailLink) == b)
        }
    }

    companion object {
        /**
         * Several accounts' libraries as one. Files keep the account they came
         * from; Drive ids are unique across accounts, so folders simply merge.
         * A file appears once even if Drive listed it twice (paging while it
         * changed) or it's shared with two of the accounts: the first account
         * keeps it. Lists keyed by file id crash on a repeat.
         */
        fun combine(byAccount: Map<String, LibrarySnapshot>): LibrarySnapshot {
            if (byAccount.size == 1) {
                val (email, only) = byAccount.entries.single()
                return only.copy(files = only.files.distinctBy { it.id }.map { it.copy(account = email) })
            }
            return LibrarySnapshot(
                files = byAccount.flatMap { (email, s) -> s.files.map { it.copy(account = email) } }.distinctBy { it.id },
                folderNames = byAccount.values.fold(emptyMap()) { acc, s -> acc + s.folderNames },
                rootFolderId = null,
                folderParents = byAccount.values.fold(emptyMap()) { acc, s -> acc + s.parentsOrFlat },
                sharedDrives = byAccount.values.fold(emptyMap()) { acc, s -> acc + s.sharedDrives },
                accountRoots = byAccount.mapNotNull { (email, s) -> s.rootFolderId?.let { it to email } }.toMap(),
            )
        }
    }
}

/** One folder's media: its videos and its photos. */
data class FolderRow(
    val title: String,
    val videos: List<DriveFile>,
    val photos: List<DriveFile>,
) {
    val items: List<DriveFile> get() = videos + photos
}

/**
 * Groups a whole Drive's media into one row per containing folder:
 * My Drive's top level first, then folders A–Z, then "Shared with me" for
 * files whose folder the user can't see. Files that are neither a video nor
 * a decodable photo (the generic binaries the media query lets through) are
 * dropped here.
 */
object MediaLibrary {
    const val MY_DRIVE = "My Drive"
    const val SHARED_WITH_ME = "Shared with me"

    fun group(
        files: List<DriveFile>,
        folderNames: Map<String, String>,
        rootFolderId: String?,
        /** Other accounts' My Drive roots, when libraries are combined. */
        extraRoots: Set<String> = emptySet(),
    ): List<FolderRow> {
        val byFolder = files
            .filter { it.isVideo || it.isImage }
            .groupBy { file ->
                val parent = file.parents?.firstOrNull()
                when {
                    parent == null -> SHARED_KEY
                    parent == rootFolderId || parent in extraRoots -> ROOT_KEY
                    parent in folderNames -> parent
                    else -> SHARED_KEY
                }
            }

        fun row(key: String, title: String): FolderRow? {
            val inFolder = byFolder[key] ?: return null
            val byName = compareBy<DriveFile, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
            return FolderRow(
                title = title,
                videos = inFolder.filter { it.isVideo }.sortedWith(byName),
                photos = inFolder.filter { !it.isVideo }.sortedWith(byName),
            )
        }

        val folders = byFolder.keys
            .filter { it != ROOT_KEY && it != SHARED_KEY }
            .sortedWith(compareBy<String, String>(String.CASE_INSENSITIVE_ORDER) { folderNames.getValue(it) }.thenBy { it })
            .mapNotNull { row(it, folderNames.getValue(it)) }

        return listOfNotNull(row(ROOT_KEY, MY_DRIVE)) + folders + listOfNotNull(row(SHARED_KEY, SHARED_WITH_ME))
    }

    /**
     * The newest [limit] files across all folders, by upload time (Drive's
     * createdTime; modifiedTime when missing). ISO-8601 strings sort as text.
     */
    fun recent(files: List<DriveFile>, limit: Int = 30): List<DriveFile> =
        files.sortedByDescending { it.createdTime ?: it.modifiedTime ?: "" }.take(limit)

    private const val ROOT_KEY = "\u0000root"
    private const val SHARED_KEY = "\u0000shared"
}
