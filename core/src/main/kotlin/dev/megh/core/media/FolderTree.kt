package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.LibrarySnapshot

/** One folder in the browser: [count] is how many videos, photos and PDFs are inside, at any depth. */
data class FolderNode(val id: String, val name: String, val count: Int)

/**
 * Drive's real folder structure, for the folder browser: My Drive, each
 * shared drive, and "Shared with me" for things whose folder isn't the
 * user's. Folders with nothing Megh can show anywhere inside are left out.
 */
class FolderTree(snapshot: LibrarySnapshot) {
    private val names = snapshot.folderNames
    private val root = snapshot.rootFolderId
    private val drives = snapshot.sharedDrives

    /** Combined libraries: each account's My Drive root → its email. */
    private val accountRoots = snapshot.accountRoots

    /** The containing folder as the browser shows it: a real folder, or a root. */
    private fun place(parent: String?): String = when {
        parent == null -> SHARED_WITH_ME
        parent == root -> MY_DRIVE
        parent in accountRoots -> MY_DRIVE + accountRoots.getValue(parent)
        parent in drives -> parent
        parent in names -> parent
        else -> SHARED_WITH_ME
    }

    private val filesIn: Map<String, List<DriveFile>> = snapshot.files
        .filter { it.isVideo || it.isImage || it.isPdf }
        .groupBy { place(it.parents?.firstOrNull()) }

    private val parentOf: Map<String, String> =
        names.keys.associateWith { place(snapshot.parentsOrFlat[it]) }

    /** Media at any depth below each folder or root. */
    private val counts: Map<String, Int> = HashMap<String, Int>().also { counts ->
        filesIn.forEach { (folder, files) ->
            var at: String? = folder
            val seen = HashSet<String>()
            while (at != null && seen.add(at)) {
                counts[at] = (counts[at] ?: 0) + files.size
                at = parentOf[at]
            }
        }
    }

    private val childrenOf: Map<String, List<String>> = names.keys
        .filter { (counts[it] ?: 0) > 0 }
        .groupBy { parentOf.getValue(it) }

    /** Top level: My Drive, shared drives A–Z, then Shared with me; only those with something in them. */
    val roots: List<FolderNode> = buildList {
        counts[MY_DRIVE]?.let { add(FolderNode(MY_DRIVE, "My Drive", it)) }
        accountRoots.values.sorted().forEach { email -> counts[MY_DRIVE + email]?.let { add(FolderNode(MY_DRIVE + email, name(MY_DRIVE + email), it)) } }
        drives.entries.sortedBy { it.value.lowercase() }.forEach { (id, name) -> counts[id]?.let { add(FolderNode(id, name, it)) } }
        counts[SHARED_WITH_ME]?.let { add(FolderNode(SHARED_WITH_ME, "Shared with me", it)) }
    }

    /** Subfolders, A–Z. */
    fun folders(id: String): List<FolderNode> =
        childrenOf[id].orEmpty()
            .map { FolderNode(it, names.getValue(it), counts[it] ?: 0) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** Files directly in the folder, A–Z. */
    fun files(id: String): List<DriveFile> =
        filesIn[id].orEmpty().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** Up to [limit] files from anywhere under the folder, nearest first (for its cover picture). */
    fun filesBelow(id: String, limit: Int = 40): List<DriveFile> {
        val out = ArrayList<DriveFile>()
        val queue = ArrayDeque(listOf(id))
        while (queue.isNotEmpty() && out.size < limit) {
            val at = queue.removeFirst()
            out += files(at).take(limit - out.size)
            childrenOf[at]?.let(queue::addAll)
        }
        return out
    }

    fun name(id: String): String = when {
        id == MY_DRIVE -> "My Drive"
        id == SHARED_WITH_ME -> "Shared with me"
        // "My Drive · toshibadrive013" when several accounts are combined.
        id.startsWith(MY_DRIVE) -> "My Drive · " + id.removePrefix(MY_DRIVE).substringBefore('@')
        else -> drives[id] ?: names[id] ?: ""
    }

    /** From the root down to [id], for the breadcrumb. */
    fun path(id: String): List<FolderNode> {
        val chain = ArrayList<String>()
        var at: String? = id
        while (at != null && at !in chain) {
            chain += at
            at = parentOf[at]
        }
        return chain.reversed().map { FolderNode(it, name(it), counts[it] ?: 0) }
    }

    /** The folder a file is in, as the browser shows it. */
    fun folderOf(file: DriveFile): String = place(file.parents?.firstOrNull())

    companion object {
        const val MY_DRIVE = "\u0000my-drive"
        const val SHARED_WITH_ME = "\u0000shared"
    }
}
