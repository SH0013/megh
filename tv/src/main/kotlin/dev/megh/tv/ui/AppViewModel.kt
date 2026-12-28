package dev.megh.tv.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import dev.megh.core.AccessError
import dev.megh.core.drive.DriveClient
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.media.Catalog
import dev.megh.core.media.FolderTree
import dev.megh.core.media.Metadata
import dev.megh.core.media.WatchEntry
import dev.megh.core.tmdb.SearchResult
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbClient
import dev.megh.tv.BuildConfig
import dev.megh.tv.auth.OAuthClients
import dev.megh.tv.auth.SecureTokenStore
import dev.megh.tv.auth.TvTokenProvider
import dev.megh.tv.library.LibraryRepository
import dev.megh.tv.library.LibraryState
import dev.megh.tv.library.MetadataStore
import dev.megh.tv.library.TitleMatcher
import dev.megh.tv.library.WatchHistory
import dev.megh.tv.library.WatchSyncer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Linked accounts and the library on show: one account's, or every account's
 * combined (the default with two or more). Each account's library, TMDb
 * matches and watch progress are still stored separately and merged here, so
 * adding or removing one never touches the others.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureTokenStore(app)
    private val repository = LibraryRepository(app)
    private val http = OkHttpClient()
    fun drive(email: String) = DriveClient(http, TvTokenProvider(store, OAuthClients.refresher(http), email))
    val personal by lazy {
        dev.megh.tv.library.PersonalStore(getApplication(), viewModelScope, ::drive, { accounts.value.orEmpty() }, ::refreshWatching)
    }
    fun lastLibrarySync(email: String) = prefs.getLong("library:$email", 0)
    val feedback = MutableStateFlow("")
    fun refreshTitle(title: dev.megh.core.media.Title) {
        viewModelScope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { tmdb.details(title.info.kind, title.info.id) }
                metadataWrites.withLock {
                    for ((email, meta) in metadata.toMap()) {
                        if (fresh.key !in meta.titles) continue
                        val next = meta.copy(titles = meta.titles + (fresh.key to fresh))
                        withContext(Dispatchers.IO) { MetadataStore(getApplication(), email).save(next) }
                        metadata[email] = next
                    }
                }
                recompute()
                feedback.value = "Updated " + fresh.title
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                feedback.value = "Could not refresh this title"
            }
        }
    }

    /** One TMDb client for matching, "Wrong match?" search and details (callers check TMDB_TOKEN first). */
    private val tmdb by lazy { TmdbClient(http, BuildConfig.TMDB_TOKEN) }
    private val prefs = app.getSharedPreferences("megh_ui", Context.MODE_PRIVATE)

    private val _accounts = MutableStateFlow<List<String>?>(null)
    /** Null until read; empty means nothing is linked yet. */
    val accounts: StateFlow<List<String>?> = _accounts.asStateFlow()

    private val _view = MutableStateFlow<String?>(null)
    /** What's shown: an account's email, or [ALL]. Null with no accounts. */
    val view: StateFlow<String?> = _view.asStateFlow()

    private val _email = MutableStateFlow<String?>(null)
    /** The account in view, or the first one when all are combined: for anything that needs just one. */
    val email: StateFlow<String?> = _email.asStateFlow()

    private val _library = MutableStateFlow(LibraryState())
    val library: StateFlow<LibraryState> = _library.asStateFlow()

    private val _images = MutableStateFlow<ImageLoader?>(null)
    val images: StateFlow<ImageLoader?> = _images.asStateFlow()

    private val _watch = MutableStateFlow<Map<String, WatchEntry>>(emptyMap())
    /** Where each video was left, across the accounts in view. */
    val watch: StateFlow<Map<String, WatchEntry>> = _watch.asStateFlow()

    private val _catalog = MutableStateFlow(Catalog())
    /** Films, shows and everything else: Drive's files with TMDb's details. */
    val catalog: StateFlow<Catalog> = _catalog.asStateFlow()

    private val _tree = MutableStateFlow<FolderTree?>(null)
    /** Drive's own folders, for the Folders tab. */
    val tree: StateFlow<FolderTree?> = _tree.asStateFlow()

    private val _files = MutableStateFlow<List<DriveFile>>(emptyList())
    /** Every file Megh can show, for Search. */
    val files: StateFlow<List<DriveFile>> = _files.asStateFlow()

    // Per account, merged by [recompute]. Touched only on the main thread.
    private val snapshots = LinkedHashMap<String, LibrarySnapshot>()
    private val metadata = LinkedHashMap<String, Metadata>()
    private val loading = HashSet<String>()
    private val errors = LinkedHashMap<String, AccessError>()
    private var combined: LibrarySnapshot? = null
    private var combinedParts = emptyMap<String, LibrarySnapshot>()

    private var loadJob: Job? = null

    init {
        // New uploads appear without restarting Megh: Drive is read again
        // every 30 minutes, quietly, and anything new is matched on TMDb.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(REFRESH_EVERY_MS)
                if (loadJob?.isActive == true) continue
                val emails = inView()
                loadJob = launch {
                    emails.forEach { email ->
                        launch { load(email, TvTokenProvider(store, OAuthClients.refresher(http), email), quietly = true) }
                    }
                }
            }
        }
    }

    /** The accounts the current view covers. */
    private fun inView(): List<String> {
        val all = _accounts.value.orEmpty()
        return when (val v = _view.value) {
            null -> emptyList()
            ALL -> all
            else -> listOf(v).filter { it in all }
        }
    }

    /** Re-reads watch progress: the player saves it while Home is hidden. */
    fun refreshWatching() {
        val emails = inView()
        viewModelScope.launch {
            _watch.value = withContext(Dispatchers.IO) {
                // The newest wins when two accounts both have a video.
                emails.fold(emptyMap<String, WatchEntry>()) { acc, email ->
                    acc + WatchHistory(getApplication(), email).all().filter { (id, e) -> (acc[id]?.updatedAt ?: Long.MIN_VALUE) < e.updatedAt }
                }
            }
        }
    }

    private var lastSignIn = prefs.getLong(KEY_SIGNED_IN_AT, 0)

    /**
     * Picks up accounts added or removed elsewhere. A sign-in (even again
     * with the same account, to reconnect it) shows that account, or all of
     * them when that's what was on show.
     */
    fun refreshAccounts() {
        val emails = store.listEmails()
        val signedIn = prefs.getLong(KEY_SIGNED_IN_AT, 0)
        if (emails == _accounts.value && signedIn == lastSignIn) return
        lastSignIn = signedIn
        _accounts.value = emails
        val remembered = prefs.getString(KEY_SELECTED, null)
        open(
            when {
                emails.isEmpty() -> null
                remembered == ALL && emails.size > 1 -> ALL
                remembered in emails -> remembered
                emails.size > 1 && remembered == null -> ALL
                else -> emails.first()
            },
        )
    }

    /** Shows one account, or [ALL]. */
    fun select(view: String) {
        if (view == _view.value && snapshots.isNotEmpty()) return
        prefs.edit().putString(KEY_SELECTED, view).apply()
        open(view)
    }

    fun retry() {
        val emails = inView()
        if (emails.isEmpty() || emails.any { it !in snapshots }) return open(_view.value)
        if (loadJob?.isActive == true) {
            feedback.value = "Library update in progress"
            return
        }
        errors.clear()
        loading += emails
        _library.value = _library.value.copy(loading = true, error = null)
        loadJob = viewModelScope.launch {
            emails.forEach { email ->
                launch { load(email, TvTokenProvider(store, OAuthClients.refresher(http), email), quietly = true) }
            }
        }
    }

    fun refreshSource(email: String) {
        if (email in inView()) retry() else {
            syncWatchHistory(email)
            feedback.value = "Select this Drive to refresh its library"
        }
    }

    fun remove(email: String) {
        viewModelScope.launch {
            loadJob?.cancel()
            val (exclusive, folders) = withContext(Dispatchers.IO) {
                val own = MetadataStore(getApplication(), email).load().files.values.mapNotNull { it?.titleKey }.toSet()
                val shared = _accounts.value.orEmpty().filterNot { it == email }.flatMap { other ->
                    MetadataStore(getApplication(), other).load().files.values.mapNotNull { it?.titleKey }
                }.toSet()
                val remainingFolders = _accounts.value.orEmpty().filterNot { it == email }
                    .flatMap { repository.load(it)?.folderNames.orEmpty().keys }.toSet()
                (own - shared) to (repository.load(email)?.folderNames.orEmpty().keys - remainingFolders)
            }
            personal.remove(email, exclusive, folders)
            withContext(Dispatchers.IO) {
                repository.delete(email)
                WatchHistory(getApplication(), email).delete()
                MetadataStore(getApplication(), email).delete()
                // Local record goes first; revocation at Google is best-effort.
                store.remove(email, http)
            }
            val emails = store.listEmails()
            _accounts.value = emails
            val view = _view.value
            open(if (view == email || (view == ALL && emails.size < 2)) emails.firstOrNull() else view)
        }
    }

    private fun open(view: String?) {
        loadJob?.cancel()
        _view.value = view
        snapshots.clear()
        metadata.clear()
        loading.clear()
        errors.clear()
        combined = null
        combinedParts = emptyMap()
        _catalog.value = Catalog()
        _tree.value = null
        _files.value = emptyList()
        _watch.value = emptyMap()
        val emails = inView()
        _email.value = emails.firstOrNull()
        refreshWatching()
        if (emails.isEmpty()) {
            _images.value = null
            _library.value = LibraryState()
            return
        }
        val tokens = emails.associateWith { TvTokenProvider(store, OAuthClients.refresher(http), it) }
        _images.value = DriveImages.loader(getApplication(), tokens)
        _library.value = LibraryState(loading = true)
        loading += emails
        loadJob = viewModelScope.launch {
            emails.forEach { email -> launch { load(email, tokens.getValue(email)) } }
        }
    }

    /**
     * One account: its saved library at once, then Drive's current one, then
     * TMDb for anything new. [quietly]: a background refresh of what's on
     * screen, so the saved copies aren't shown again first.
     */
    /**
     * Brings this account's watch history in line with its other TVs (see
     * [WatchSyncer]), then shows the result. In the background; quietly does
     * nothing when offline or when the account was signed in before sync.
     */
    fun syncWatchHistory(email: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                WatchSyncer.sync(getApplication(), email, DriveClient(http, TvTokenProvider(store, OAuthClients.refresher(http), email)))
            }
            if (result == WatchSyncer.Result.SYNCED) refreshWatching()
            personal.sync()
        }
    }

    private suspend fun load(email: String, tokens: TvTokenProvider, quietly: Boolean = false) {
        // Watch history from the account's other TVs, alongside the library.
        syncWatchHistory(email)
        val metadataStore = MetadataStore(getApplication(), email)
        if (!quietly) {
            metadata[email] = withContext(Dispatchers.IO) { metadataStore.load() }
            withContext(Dispatchers.IO) { repository.load(email) }?.let {
                snapshots[email] = it
                recompute()
            }
        }
        try {
            val saved = snapshots[email]
            val (fresh, unchanged) = withContext(Dispatchers.IO) {
                val fresh = repository.fetch(DriveClient(http, tokens))
                val unchanged = fresh.sameApartFromThumbnails(saved)
                // Not rewritten when unchanged: 17,000 files of JSON is more churn.
                // Its old links only matter for thumbnails never shown before,
                // and those get today's links from updateLinks below.
                if (!unchanged) repository.save(email, fresh)
                fresh to unchanged
            }
            prefs.edit().putLong("library:$email", System.currentTimeMillis()).apply()
            if (unchanged) {
                // Drive hasn't changed since last time (the usual case): only
                // the thumbnail links are new, and they go straight to the
                // cards. No rebuild: with 26,000 files each one allocated tens
                // of MB, and on Fire OS 6 every 2 MB means a garbage
                // collection that stutters Home.
                DriveImages.updateLinks(fresh.files)
                _library.value = _library.value.copy(loading = loading.isNotEmpty())
            } else {
                snapshots[email] = fresh
                recompute()
            }
            match(email, fresh, metadataStore)
            loading -= email
            _library.value = _library.value.copy(loading = loading.isNotEmpty())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            android.util.Log.w("Megh", "library load failed for one account", e)
            loading -= email
            // A failed background refresh keeps the library on screen without a warning.
            val reason = AccessError.from(e)
            if (reason == AccessError.RECONNECT) snapshots.remove(email)
            if (!quietly || reason == AccessError.RECONNECT) errors[email] = reason
            recompute()
        }
    }

    private val metadataWrites = Mutex()
    private val catalogBuild = Mutex()
    private var rebuildNeeded = false

    /**
     * Merges the accounts in view into what the screens show. Calls that
     * arrive while one is running (five accounts loading at once) fold into
     * a single rerun after it, not one rebuild each. Main thread only.
     */
    private suspend fun recompute() {
        // Coalesce requests, but don't return to a picker until its catalog is visible.
        rebuildNeeded = true
        catalogBuild.withLock {
            if (rebuildNeeded) {
                rebuildNeeded = false
                recomputeNow()
            }
        }
    }

    private suspend fun recomputeNow() {
        val parts = inView().mapNotNull { email -> snapshots[email]?.let { email to it } }.toMap()
        val error = errors.values.firstOrNull()
        if (parts.isEmpty()) {
            combined = null
            combinedParts = emptyMap()
            _catalog.value = Catalog()
            _tree.value = null
            _files.value = emptyList()
            _library.value = LibraryState(loading = loading.isNotEmpty(), error = error)
            return
        }
        // Title updates don't change Drive files. Reuse the merged snapshot, folders and rows.
        val cached = combined?.takeIf { parts.size == combinedParts.size &&
            parts.all { (email, snapshot) -> combinedParts[email] === snapshot } }
        val currentMetadata = parts.keys.mapNotNull { metadata[it] }
        val merged = cached ?: withContext(Dispatchers.Default) { LibrarySnapshot.combine(parts) }
        val catalog = withContext(Dispatchers.Default) {
            val meta = currentMetadata.reduceOrNull { a, b -> a + b } ?: Metadata(version = Metadata.VERSION)
            Catalog.build(merged, meta)
        }
        val rows = if (cached != null) _library.value else withContext(Dispatchers.Default) {
            LibraryRepository.stateFrom(merged, loading = false, error = error)
        }
        _catalog.value = catalog
        _library.value = rows.copy(loading = loading.isNotEmpty(), error = error)
        if (cached == null) {
            _files.value = merged.files
            _tree.value = withContext(Dispatchers.Default) { FolderTree(merged) }
            combined = merged
            combinedParts = parts
        }
    }

    /** Looks up an account's new videos on TMDb in the background; posters appear as they're found. */
    private suspend fun match(email: String, library: LibrarySnapshot, metadataStore: MetadataStore) {
        if (BuildConfig.TMDB_TOKEN.isBlank()) return
        val matcher = TitleMatcher(tmdb)
        val before = metadata[email] ?: Metadata(version = Metadata.VERSION)
        val report: suspend (Metadata) -> Unit = { partial ->
            withContext(Dispatchers.Main) {
                metadataWrites.withLock {
                    val current = metadata[email] ?: return@withContext
                    val merged = withContext(Dispatchers.IO) {
                        partial.preservingSelections(before, current).also { metadataStore.save(it) }
                    }
                    metadata[email] = merged
                }
                recompute()
            }
        }
        android.util.Log.i("Megh", "matching: ${library.files.count { it.isVideo && it.id !in before.files }} new videos")
        val done = try {
            matcher.refreshStale(matcher.matchNew(library, before, report), report)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            android.util.Log.w("Megh", "matching failed", e)
            return
        }
        android.util.Log.i("Megh", "matching done: ${done.files.values.count { it != null }} matched, ${done.files.values.count { it == null }} not")
        // Nothing new and nothing stale: what's saved and on screen is already this.
        if (done === before) return
        report(done)
    }

    /**
     * Marks [files] as watched (they leave Continue watching and get a ✓) or
     * unwatched (forgotten: no progress, no ✓). Saved with each file's account.
     */
    /** The last change that can be taken back ("Marked as watched · Undo"); null when none. */
    data class Undo(val label: String, val revert: () -> Unit)

    private val _undo = MutableStateFlow<Undo?>(null)
    val undo: StateFlow<Undo?> = _undo.asStateFlow()

    fun dismissUndo() {
        _undo.value = null
    }

    /**
     * Marks [files] watched or not, and offers to undo it: what each file had
     * before (a resume point, or nothing) is put back exactly.
     */
    fun setWatched(files: List<DriveFile>, watched: Boolean, label: String = if (watched) "Marked as watched" else "Marked as not watched") {
        val before = files.associate { it to _watch.value[it.id] }
        applyWatched(files, watched)
        _undo.value = Undo(label) { restore(before) }
    }

    private fun restore(before: Map<DriveFile, WatchEntry?>) {
        _undo.value = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                before.entries.groupBy { it.key.account ?: _email.value }.forEach { (email, entries) ->
                    val history = WatchHistory(getApplication(), email ?: return@forEach)
                    // Exactly as it was, time included: an Undo isn't watching, so the
                    // film keeps its place in Continue watching instead of jumping to the front.
                    entries.forEach { (file, entry) -> if (entry != null) history.save(file.id, entry) }
                    history.forget(entries.filter { it.value == null }.map { it.key.id })
                }
            }
            refreshWatching()
            before.keys.mapNotNull { it.account ?: _email.value }.distinct().forEach(::syncWatchHistory)
        }
    }

    private fun applyWatched(files: List<DriveFile>, watched: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                files.groupBy { it.account ?: _email.value }.forEach { (email, theirs) ->
                    val history = WatchHistory(getApplication(), email ?: return@forEach)
                    if (watched) {
                        val now = System.currentTimeMillis()
                        theirs.forEach { f ->
                            // Without a known length, any length works: position = length means finished.
                            val length = f.videoMediaMetadata?.durationMillis?.toLongOrNull()?.takeIf { it > 0 } ?: 1L
                            history.save(f.id, WatchEntry(length, length, now))
                        }
                    } else {
                        history.forget(theirs.map { it.id })
                    }
                }
            }
            refreshWatching()
            // Straight to the account's other TVs.
            files.mapNotNull { it.account ?: _email.value }.distinct().forEach(::syncWatchHistory)
        }
    }

    /** "Wrong match?": TMDb's other candidates for a title. */
    suspend fun candidates(kind: TitleKind, query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        if (BuildConfig.TMDB_TOKEN.isBlank()) return@withContext emptyList()
        runCatching { tmdb.search(kind, query) }.getOrDefault(emptyList())
    }

    /**
     * Puts [files] under the chosen TMDb title (or, with null, among the
     * unrecognised), and remembers that it was chosen by hand. Saved with
     * the account each file belongs to.
     */
    suspend fun rematch(files: List<DriveFile>, kind: TitleKind, choice: SearchResult?): Boolean =
        viewModelScope.async {
            if (files.isEmpty()) return@async false
            val previous = files.mapNotNull { _catalog.value.titleOf(it)?.info?.key }.distinct()
            val accounts = files.groupBy { it.account ?: _email.value }
            val info = choice?.let { hit ->
                val existing = _catalog.value.title(TitleInfo.keyOf(kind, hit.id))?.info
                existing ?: withContext(Dispatchers.IO) {
                    // A search hit already identifies the title. Missing artwork and credits
                    // can be filled by refreshStale when the details endpoint recovers.
                    runCatching { tmdb.details(kind, hit.id) }.getOrNull()
                        ?: TitleInfo(kind, hit.id, hit.title, year = hit.year, posterPath = hit.posterPath,
                            originalLanguage = hit.originalLanguage, releaseDate = hit.releaseDate ?: hit.firstAirDate)
                }
            }
            metadataWrites.withLock {
                for ((email, theirs) in accounts) {
                    if (email == null) return@async false
                    val meta = metadata[email] ?: return@async false
                    val updated = meta.withSelection(theirs.map { it.id }, info)
                    withContext(Dispatchers.IO) { MetadataStore(getApplication(), email).save(updated) }
                    if (metadata[email] !== meta) return@async false
                    metadata[email] = updated
                }
            }
            recompute()
            if (info != null) for (key in previous) {
                personal.edit { it.transfer(key, info.key, _catalog.value.title(key) != null) }
            }
            info == null || files.all { _catalog.value.titleOf(it)?.info?.key == info.key }
        }.await()

    companion object {
        /** The [view] that combines every account. */
        const val ALL = "*"

        private const val REFRESH_EVERY_MS = 30 * 60_000L

        private const val KEY_SELECTED = "selected_account"
        private const val KEY_SIGNED_IN_AT = "signed_in_at"

        /**
         * Called after a sign-in: Home switches to [email] when it next shows,
         * or stays on all accounts (now including it) if that was on show.
         */
        fun showAfterSignIn(context: Context, email: String) {
            val prefs = context.getSharedPreferences("megh_ui", Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_SELECTED, if (prefs.getString(KEY_SELECTED, null) == ALL) ALL else email)
                .putLong(KEY_SIGNED_IN_AT, System.currentTimeMillis())
                .apply()
        }
    }
}
