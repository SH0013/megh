package dev.megh.tv.library

import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.media.bonusVideoIds
import dev.megh.core.media.FileMatch
import dev.megh.core.media.Metadata
import dev.megh.core.media.TitleGuess
import dev.megh.core.media.TitleParser
import dev.megh.core.tmdb.SearchResult
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

// Drive order can put thousands of episodes before the first film.
internal fun matchingOrder(titles: List<TitleGuess>): List<TitleGuess> {
    val (movies, episodes) = titles.partition { it is TitleGuess.Movie }
    return buildList {
        repeat(maxOf(movies.size, episodes.size)) { i ->
            movies.getOrNull(i)?.let { add(it) }
            episodes.getOrNull(i)?.let { add(it) }
        }
    }
}

/**
 * Looks up every not-yet-matched video on TMDb, one search per title (copies
 * and episodes share it), a few at a time. Results arrive through [onProgress]
 * as they come, so posters fill in while it runs. A failed lookup (offline,
 * TMDb busy) is left for the next refresh rather than marked personal.
 */
class TitleMatcher(private val tmdb: TmdbClient) {
    private class Found(val result: SearchResult?)

    private val searches = ConcurrentHashMap<String, Found>()
    private val seasonsFetched: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun matchNew(
        snapshot: LibrarySnapshot,
        start: Metadata,
        onProgress: suspend (Metadata) -> Unit,
    ): Metadata = withContext(Dispatchers.IO) {
        val bonus = snapshot.bonusVideoIds()
        val pending = snapshot.files.filter { file ->
            if (!file.isVideo || file.id in bonus) return@filter false
            if (file.id !in start.files) return@filter true
            // Recheck older automatic matches that dropped a named host. Never replace user choices.
            val previous = start.files[file.id] ?: return@filter false
            if (previous.manual || previous.kind != TitleKind.TV || !file.name.contains("with", true)) return@filter false
            val guess = TitleParser.guess(file, snapshot.folderNames) as? TitleGuess.Episode ?: return@filter false
            val title = start.titles[previous.titleKey] ?: return@filter false
            TitleParser.hostMissing(guess.title, title.displayTitle)
        }
        // Drop only obsolete automatic assignments, retaining explicit picks and unmatched decisions.
        val obsolete = bonus.filter { start.files[it]?.manual == false }
        var meta = if (obsolete.isEmpty()) start else start.copy(files = start.files - obsolete.toSet())
        if (pending.isEmpty()) return@withContext meta

        val lock = Mutex()
        val guesses = pending.groupBy { TitleParser.guess(it, snapshot.folderNames) }

        // Nobody's film: personal videos straight away.
        guesses[null]?.let { files -> meta = meta.copy(files = meta.files + files.associate { it.id to null }) }
        var sinceReport = 0
        var batch = 4
        var lastReport = System.nanoTime()

        val queue = matchingOrder(guesses.keys.filterNotNull()).iterator()
        coroutineScope {
            List(PARALLEL) {
                async {
                    while (true) {
                        val guess = lock.withLock { if (queue.hasNext()) queue.next() else null } ?: break
                        val files = guesses.getValue(guess)
                        val found = try {
                            resolve(guess, files.map { it.id }) { key -> lock.withLock { meta.titles[key] } }
                        } catch (_: IOException) {
                            continue
                        }
                        lock.withLock {
                            meta = found(meta)
                            if (++sinceReport >= batch || System.nanoTime() - lastReport >= 8_000_000_000L) {
                                sinceReport = 0
                                onProgress(meta)
                                batch = (batch * 2).coerceAtMost(96)
                                lastReport = System.nanoTime()
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        meta
    }

    /**
     * Re-fetches titles saved before Megh kept something it now needs (their
     * original language, for the Language filter). Once per title.
     */
    suspend fun refreshStale(start: Metadata, onProgress: suspend (Metadata) -> Unit): Metadata = withContext(Dispatchers.IO) {
        val candidates = start.titles.values.filter { it.stale }
        if (candidates.isEmpty()) return@withContext start
        val referenced = start.files.values.mapNotNullTo(hashSetOf()) { it?.titleKey }
        val stale = candidates.filter { it.key in referenced }
        if (stale.isEmpty()) return@withContext start
        val lock = Mutex()
        var meta = start
        var sinceReport = 0
        val parallel = Semaphore(PARALLEL)
        coroutineScope {
            stale.map { old ->
                async {
                    parallel.withPermit {
                        val fresh = try { tmdb.details(old.kind, old.id) } catch (_: IOException) { return@withPermit }
                        lock.withLock {
                            meta = meta.copy(titles = meta.titles + (fresh.key to fresh))
                            if (++sinceReport >= REPORT_EVERY * 4) {
                                sinceReport = 0
                                onProgress(meta)
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        meta
    }

    /** How one guess changes the metadata: its files matched (or personal), and the title fetched. */
    private suspend fun resolve(
        guess: TitleGuess,
        fileIds: List<String>,
        cached: suspend (String) -> TitleInfo?,
    ): (Metadata) -> Metadata {
        // Every episode of a show shares one search, and each season one lookup.
        val hit = searches.getOrPut(guess.key) { Found(tmdb.match(guess)) }.result
            ?: return { m ->
                // An inconclusive lookup must not discard an existing match.
                m.copy(files = m.files + fileIds.filterNot { it in m.files }.associateWith { null })
            }
        val kind = if (guess is TitleGuess.Episode) TitleKind.TV else TitleKind.MOVIE
        val key = TitleInfo.keyOf(kind, hit.id)
        val info = cached(key) ?: tmdb.details(kind, hit.id)
        val episodes = if (guess is TitleGuess.Episode && seasonsFetched.add("${hit.id}:${guess.season}")) {
            runCatching { tmdb.season(hit.id, guess.season) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val match = when (guess) {
            is TitleGuess.Episode -> FileMatch(kind, hit.id, guess.season, guess.episode)
            is TitleGuess.Movie -> FileMatch(kind, hit.id)
        }
        return { m ->
            m.copy(
                files = m.files + fileIds.associateWith { match },
                titles = m.titles + (key to info),
                episodes = m.episodes + episodes.associateBy { Metadata.episodeKey(hit.id, it.season, it.episode) },
            )
        }
    }

    private companion object {
        const val PARALLEL = 4
        const val REPORT_EVERY = 8
    }
}
