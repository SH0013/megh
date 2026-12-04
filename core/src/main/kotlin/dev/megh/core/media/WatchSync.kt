package dev.megh.core.media

/**
 * Merging watch history between TVs. Each TV keeps its own copy; the shared
 * copy lives in the account's Drive app-data folder. Per video the newer
 * change wins. A forgotten video ("Remove from Continue watching", "Mark as
 * not watched") is kept as a tombstone, so the other TVs forget it too
 * instead of bringing it back. Pure, so it's unit-tested.
 */
object WatchSync {
    /** Tombstones older than this are dropped: every TV has caught up by then. */
    const val TOMBSTONE_DAYS = 60L

    /** The file in each account's app-data folder. */
    const val FILE_NAME = "megh-watch-history.json"

    fun tombstone(now: Long) = WatchEntry(positionMs = -1, durationMs = 0, updatedAt = now)

    val WatchEntry.isTombstone: Boolean get() = positionMs < 0

    /** Every video's newest entry from either side; old tombstones dropped. */
    fun merge(local: Map<String, WatchEntry>, remote: Map<String, WatchEntry>, now: Long): Map<String, WatchEntry> {
        val cutoff = now - TOMBSTONE_DAYS * 24 * 60 * 60 * 1000
        return (local.keys + remote.keys).mapNotNull { id ->
            val a = local[id]
            val b = remote[id]
            val newest = when {
                a == null -> b
                b == null -> a
                b.updatedAt > a.updatedAt -> b
                else -> a
            } ?: return@mapNotNull null
            if (newest.isTombstone && newest.updatedAt < cutoff) null else id to newest
        }.toMap()
    }

    /** What the app shows: tombstones are bookkeeping only. */
    fun visible(entries: Map<String, WatchEntry>): Map<String, WatchEntry> = entries.filterValues { !it.isTombstone }
}
