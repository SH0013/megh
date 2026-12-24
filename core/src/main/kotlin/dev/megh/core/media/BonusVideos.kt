package dev.megh.core.media

import dev.megh.core.drive.LibrarySnapshot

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
