package dev.megh.core.media

import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.drive.DriveFile

internal fun LibrarySnapshot.extrasByTitle(titles: List<Title>, ids: Set<String>): Map<String, List<DriveFile>> {
    if (ids.isEmpty()) return emptyMap()
    val owners = titles.flatMap { title -> title.files.mapNotNull { file ->
        file.parents?.firstOrNull()?.let { it to title.info.key }
    } }.distinct().groupBy({ it.first }, { it.second })
    return files.filter { it.id in ids }.mapNotNull { file ->
        var parent = file.parents?.singleOrNull() ?: return@mapNotNull null
        val seen = mutableSetOf<String>()
        while (seen.add(parent)) {
            if (bonusFolder.matches(folderNames[parent]?.trim().orEmpty())) {
                val folder = folderParents[parent] ?: break
                if (isMyDriveRoot(folder) || folder in sharedDrives) break
                val key = owners[folder]?.singleOrNull() ?: break
                if (key.startsWith("movie:")) return@mapNotNull key to file
                break
            }
            parent = folderParents[parent] ?: break
        }
        null
    }.groupBy({ it.first }, { it.second })
}

/** Only explicit bonus folders qualify. Ordinary seasons and similarly named movies stay eligible. */
private val bonusFolder = Regex("""(?i)(?:featurettes?|special[._ -]+features|bonus[._ -]+(?:features|material|content)|extras)""")

fun LibrarySnapshot.bonusVideoIds(): Set<String> {
    val roots = folderNames.filterValues {
        bonusFolder.matches(it.trim())
    }.keys
    if (roots.isEmpty()) return emptySet()
    val children = folderParents.entries.groupBy({ it.value }, { it.key })
    val folders = mutableSetOf<String>()
    val queue = ArrayDeque(roots)
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        if (folders.add(id)) queue.addAll(children[id].orEmpty())
    }
    return files.asSequence().filter { it.isVideo && it.parents.orEmpty().any(folders::contains) }
        .map { it.id }.toSet()
}
