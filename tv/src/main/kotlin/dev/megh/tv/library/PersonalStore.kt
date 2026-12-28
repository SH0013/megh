package dev.megh.tv.library

import android.content.Context
import dev.megh.core.drive.DriveClient
import dev.megh.core.media.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One Drive document per TV avoids overwriting concurrent edits on another TV.
 * Only the selected primary receives these documents. Per-account histories stay separate. */
class PersonalStore(
    private val context: Context,
    private val scope: CoroutineScope,
    private val client: (String) -> DriveClient,
    private val accounts: () -> List<String>,
    private val refresh: () -> Unit,
) {
    private val prefs = context.getSharedPreferences("megh_personal", Context.MODE_PRIVATE)
    val primary = MutableStateFlow(prefs.getString("owner", null))
    val data = MutableStateFlow(read(primary.value))
    val status = MutableStateFlow(if (primary.value == null) "Choose a primary Drive" else "Waiting to sync")
    private val mutex = Mutex()
    private var pending: Job? = null
    private val fileName = "megh-library-v1.json"
    private fun read(owner: String?) = prefs.getString("profile:$owner", null)?.let {
        runCatching { Json.decodeFromString<Personal>(it) }.getOrNull()
    } ?: Personal()

    fun choose(email: String) {
        if (email !in accounts()) return
        val local = if (primary.value == null) data.value else Personal()
        primary.value = email
        prefs.edit().putString("owner", email).remove("profile:null").apply()
        save(read(email).merge(local))
        sync()
    }

    private fun save(value: Personal) {
        data.value = value
        prefs.edit().putString("profile:${primary.value}", Json.encodeToString(value)).apply()
    }

    fun edit(change: (Personal) -> Personal) {
        val next = change(data.value)
        if (next != data.value) {
            save(next)
            sync()
        }
    }

    fun remove(email: String, exclusive: Set<String>, folderIds: Set<String>) {
        prefs.edit().remove("profile:$email").apply()
        if (primary.value == email) {
            pending?.cancel()
            prefs.edit().remove("owner").remove("profile:$email").apply()
            primary.value = null
            data.value = Personal()
            status.value = "Choose a primary Drive"
            return
        }
        edit { current ->
            val keys = current.keys("list/").filter { it.substringAfterLast("/") in exclusive } +
                folderIds.flatMap { listOf("pin/$it", "sort/$it") }
            val marker = "removed/$email"
            val now = System.currentTimeMillis()
            val updates = current.changes.toMutableMap()
            fun record(key: String, value: String?) {
                updates[key] = Change(maxOf(now, (updates[key]?.time ?: 0L) + 1), value)
            }
            record(marker, "yes")
            keys.forEach { record(it, null) }
            Personal(updates)
        }
    }

    fun sync() {
        val owner = primary.value ?: return
        pending?.cancel()
        status.value = "Waiting to sync"
        pending = scope.launch {
            delay(750)
            // Let an in-flight upload finish before starting another one.
            scope.launch {
                mutex.withLock {
                    if (primary.value != owner || owner !in accounts()) return@withLock
                    val linked = accounts()
                    val local = data.value
                    status.value = "Syncing library…"
                    try {
                        val result = withContext(Dispatchers.IO) {
                            val drive = client(owner)
                            val docs = drive.appDataIds(fileName).associateWith { drive.readVersioned(it) }
                            val snapshots = docs.mapValues { Json.decodeFromString<Personal>(it.value.first) }
                            val merged = snapshots.values.fold(local) { a, b -> a.merge(b) }
                            val entries = merged.changes.toMutableMap()
                            val ownId = prefs.getString("document:$owner", null)
                            fun clean(changes: Map<String, Change>) = changes.filterNot { (key, value) ->
                                key.startsWith("watch/") && value.time <=
                                    (merged.changes["removed/" + key.split('/')[1]]?.time ?: 0)
                            }
                            for (email in linked) {
                                if (email !in accounts() || primary.value != owner) continue
                                val history = WatchHistory(context, email)
                                val prefix = "watch/$email/"
                                val cutoff = merged.changes["removed/$email"]?.time ?: 0
                                val restored = entries.filter { it.key.startsWith(prefix) && it.value.time > cutoff }
                                    .mapKeys { it.key.removePrefix(prefix) }.mapValues { (_, item) ->
                                        item.value?.let { Json.decodeFromString<WatchEntry>(it) } ?: WatchSync.tombstone(item.time)
                                    }
                                history.update { old ->
                                    val combined = WatchSync.merge(old, restored, System.currentTimeMillis())
                                    combined.forEach { (id, item) ->
                                        val key = prefix + id
                                        if (item.updatedAt > cutoff && item.updatedAt > (entries[key]?.time ?: 0)) {
                                            entries[key] = Change(item.updatedAt, if (item.positionMs < 0) null else Json.encodeToString(item))
                                        }
                                    }
                                    combined to Unit
                                }
                            }
                            val full = Personal(clean(entries))
                            if (primary.value == owner) {
                                for ((id, snapshot) in snapshots) {
                                    if (id == ownId) continue
                                    val scrubbed = Personal(clean(snapshot.changes).mapValues { (key, old) ->
                                        full.changes[key]?.takeIf { it.value == null && it.time >= old.time } ?: old
                                    })
                                    if (scrubbed != snapshot) {
                                        val version = docs.getValue(id).second
                                        if (version == null) {
                                            // Never overwrite unrelated edits from a different TV.
                                            check(drive.readAppData(id) == docs.getValue(id).first)
                                        }
                                        drive.updateAppData(id, Json.encodeToString(scrubbed), version)
                                    }
                                }
                                if (ownId == null || ownId !in snapshots) {
                                    val created = drive.createAppData(fileName, Json.encodeToString(full))
                                    prefs.edit().putString("document:$owner", created).apply()
                                } else if (snapshots[ownId] != full) drive.updateAppData(ownId, Json.encodeToString(full), docs.getValue(ownId).second)
                            }
                            Personal(full.changes.filterKeys { !it.startsWith("watch/") })
                        }
                        if (primary.value == owner) {
                            save(data.value.merge(result))
                            status.value = "Synced · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date())
                            refresh()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        status.value = "Sync pending · Select to retry"
                    }
                }
            }
        }
    }
}
