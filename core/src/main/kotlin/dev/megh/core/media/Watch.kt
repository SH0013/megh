package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import kotlinx.serialization.Serializable

/** Where one video was left, and which audio and subtitles were chosen. */
@Serializable
data class WatchEntry(
    val positionMs: Long,
    val durationMs: Long,
    /** Wall-clock millis of the last save: newest first in Continue watching. */
    val updatedAt: Long,
    /** Track labels as the player lists them; null until one is chosen. */
    val audio: String? = null,
    val subtitle: String? = null,
) {
    val finished: Boolean get() = Watch.isFinished(positionMs, durationMs)

    /** Worth offering "Resume": started, not finished. */
    val resumable: Boolean get() = !finished && positionMs >= Watch.MIN_RESUME_MS

    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

object Watch {
    /** A source change keeps the latest timeline, even across accounts. */
    fun movieResume(files: List<DriveFile>, entries: Map<String, WatchEntry>): WatchEntry? =
        files.mapNotNull { entries[it.id] }.maxByOrNull { it.updatedAt }?.takeIf { it.resumable }

    /** Less than this in, and starting over loses nothing. */
    const val MIN_RESUME_MS = 30_000L

    private const val CREDITS_MS = 5 * 60_000L
    private const val CREDITS_FRACTION = 0.08

    /**
     * Into the credits: the last 5 minutes, or the last 8 % when that's
     * shorter, so a 22-minute episode isn't done at minute 17.
     */
    fun isFinished(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0) return false
        val left = durationMs - positionMs
        return left <= minOf(CREDITS_MS.toDouble(), durationMs * CREDITS_FRACTION)
    }

    /** Videos to resume, most recently watched first; files no longer in Drive drop out. */
    fun continueWatching(entries: Map<String, WatchEntry>, files: List<DriveFile>, limit: Int = 20): List<DriveFile> {
        val byId = files.associateBy { it.id }
        return entries.entries
            .filter { it.value.resumable }
            .sortedByDescending { it.value.updatedAt }
            .mapNotNull { byId[it.key] }
            .take(limit)
    }

    /** What a show's Resume / Play button plays: which episode, which file, and from where. */
    data class UpNext(val episode: Episode, val file: DriveFile, val positionMs: Long)

    /**
     * Where a show picks up: the episode watched last, part-way through, or
     * the one after it once finished. Episodes skipped earlier don't count, as
     * on Netflix. Never watched, or the last one done: the first episode.
     */
    fun upNext(show: Show, entries: Map<String, WatchEntry>): UpNext {
        val all = show.episodes
        val episodes = all.filterNot { it.isSpecial }.ifEmpty { all }
        val first = episodes.first()
        val last = all
            .flatMap { e -> e.files.mapNotNull { f -> entries[f.id]?.let { Triple(e, f, it) } } }
            .maxByOrNull { it.third.updatedAt }
            ?: return UpNext(first, first.best, 0)
        val (episode, file, entry) = last
        if (!entry.finished) return UpNext(episode, file, if (entry.resumable) entry.positionMs else 0)
        // A special can be resumed, but never queue it after a regular season.
        val next = episodes.getOrNull(episodes.indexOf(episode) + 1) ?: return UpNext(first, first.best, 0)
        return UpNext(next, next.best, entries[next.best.id]?.takeIf { it.resumable }?.positionMs ?: 0)
    }
}
