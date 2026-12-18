package dev.megh.tv.library

import android.content.Context
import android.util.Log
import dev.megh.core.drive.DriveApiException
import dev.megh.core.drive.DriveClient
import dev.megh.core.media.WatchEntry
import dev.megh.core.media.WatchSync
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * Keeps an account's watch history the same on every TV: merges this TV's
 * copy with the one in the account's Drive app-data folder ([WatchSync]) and
 * writes back whichever side is behind. Blocking: call off the main thread.
 */
object WatchSyncer {
    private const val TAG = "MeghSync"
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), WatchEntry.serializer())

    enum class Result {
        SYNCED,

        /** Signed in before Megh asked for its app-data folder: sign in again to sync. */
        NEEDS_SIGN_IN,

        /** Offline or Drive unwell: tried again next time. */
        FAILED,
    }

    private val updates = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val revision: kotlinx.coroutines.flow.StateFlow<Long> = updates

    @Synchronized
    fun sync(context: Context, email: String, drive: DriveClient): Result {
        val history = WatchHistory(context, email)
        return try {
            val id = drive.findAppData(WatchSync.FILE_NAME)
            val remote = id?.let { decode(drive.readAppData(it)) }.orEmpty()
            // Merge under the history's lock, so a save from the player in between isn't lost.
            val merged = history.update { local ->
                val merged = WatchSync.merge(local, remote, System.currentTimeMillis())
                merged to merged
            }
            if (merged != remote) {
                val body = json.encodeToString(serializer, merged)
                if (id == null) drive.createAppData(WatchSync.FILE_NAME, body) else drive.updateAppData(id, body)
            }
            remember(context, email, Result.SYNCED)
        } catch (e: DriveApiException) {
            Log.i(TAG, "sync for an account: HTTP ${e.code}")
            remember(context, email, if (e.code == 403) Result.NEEDS_SIGN_IN else Result.FAILED)
        } catch (e: kotlinx.serialization.SerializationException) {
            // Never replace an unreadable remote history with just this device's entries.
            remember(context, email, Result.FAILED)
        } catch (e: IOException) {
            remember(context, email, Result.FAILED)
        }
    }

    /** The last outcome per account, for Settings. */
    fun lastResult(context: Context, email: String): Result? =
        prefs(context).getString(email, null)?.let { name -> Result.entries.firstOrNull { it.name == name } }

    private fun remember(context: Context, email: String, result: Result): Result {
        val edit = prefs(context).edit().putString(email, result.name)
        if (result == Result.SYNCED) edit.putLong("success:$email", System.currentTimeMillis())
        edit.apply()
        updates.value++

        return result
    }

    private fun prefs(context: Context) = context.getSharedPreferences("megh_sync", Context.MODE_PRIVATE)

    fun lastSuccess(context: Context, email: String): Long =
        prefs(context).getLong("success:$email", 0L)

    private fun decode(text: String): Map<String, WatchEntry> =
        json.decodeFromString(serializer, text)
}
