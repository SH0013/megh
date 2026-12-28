package dev.megh.tv.library

import dev.megh.core.drive.*
import dev.megh.core.media.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [25])
class PersonalStoreTest {
    @Test fun twoTvsMergeIndependentListsAndBothAccountsProgress() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        fun device(id: String) = object : android.content.ContextWrapper(app) {
            override fun getFilesDir() = java.io.File(app.filesDir, id).apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) =
                app.getSharedPreferences("$id-$name", mode)
        }
        val a = device("living")
        val b = device("bedroom")
        val accounts = listOf("primary@example.invalid", "second@example.invalid")
        val documents = mutableMapOf<String, String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val id = req.url.pathSegments.last()
            fun body() = okio.Buffer().also { req.body!!.writeTo(it) }.readUtf8()
            val result = when {
                req.method == "POST" -> {
                    val newId = "tv" + documents.size
                    documents[newId] = body().substringAfterLast("application/json\r\n\r\n").substringBefore("\r\n--")
                    """{"id":"$newId"}"""
                }
                req.method == "PATCH" -> {
                    check(id in documents)
                    documents[id] = body()
                    "{}"
                }
                req.url.queryParameter("alt") != null -> documents.getValue(id)
                else -> documents.keys.joinToString(",", """{"files":[""", "]}") { """{"id":"$it"}""" }
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).message("OK").code(200)
                .body(result.toResponseBody()).build()
        }.build()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val provider = object : TokenProvider {
            override fun accessToken() = "fake"
            override fun refresh(rejected: String) = "fake"
        }
        fun store(context: android.content.Context) = PersonalStore(context, scope, { email ->
            check(email == accounts.first())
            DriveClient(http, provider, "https://drive.invalid/drive/v3")
        }, { accounts }, {})
        suspend fun PersonalStore.done() {
            withTimeout(10000) { status.first { it.startsWith("Synced") } }
        }
        val living = store(a)
        val bedroom = store(b)
        val first = WatchEntry(180000, 2400000, System.currentTimeMillis() - 6000)
        val second = first.copy(positionMs = 900000)
        val favorite = "list/Favorites/movie:1"
        val watchlist = "list/Watchlist/movie:2"
        try {
            WatchHistory(a, accounts.first()).save("file1", first)
            WatchHistory(b, accounts.last()).save("file2", second)
            living.edit { it.set(favorite, "yes") }
            bedroom.edit { it.set(watchlist, "yes") }
            living.choose(accounts.first())
            living.done()
            bedroom.choose(accounts.first())
            bedroom.done()
            assertEquals(2, documents.size)
            assertEquals("yes", bedroom.data.value[favorite])
            assertEquals(first, WatchHistory(b, accounts.first()).get("file1"))
            assertTrue(documents.getValue("tv1").contains("file2"))
            living.sync()
            living.done()
            assertEquals("yes", living.data.value[watchlist])
            assertEquals(second, WatchHistory(a, accounts.last()).get("file2"))
            bedroom.edit { it.set(favorite, null) }
            bedroom.done()
            living.sync()
            living.done()
            assertNull(living.data.value[favorite])
            assertEquals("yes", living.data.value[watchlist])
        } finally {
            scope.cancel()
        }
    }

    @Test fun offlineRetryRestoreAndSecondaryRemoval() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val owner = "main@example.invalid"
        val second = "extra@example.invalid"
        var linked = listOf(owner, second)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        var document: String? = null
        var offline = false
        val requests = OkHttpClient.Builder().addInterceptor { chain ->
            if (offline) throw java.io.IOException("offline")
            val request = chain.request()
            fun content() = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val response = when {
                request.method == "POST" -> {
                    document = content().substringAfterLast("application/json\r\n\r\n").substringBefore("\r\n--")
                    """{"id":"doc"}"""
                }
                request.method == "PATCH" -> {
                    document = content()
                    "{}"
                }
                request.url.queryParameter("alt") != null -> document!!
                document == null -> """{"files":[]}"""
                else -> """{"files":[{"id":"doc"}]}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("OK").code(200)
                .body(response.toResponseBody()).build()
        }.build()
        val provider = object : TokenProvider {
            override fun accessToken() = "fake"
            override fun refresh(rejected: String) = "fake"
        }
        val store = PersonalStore(context, scope, {
            check(it == owner)
            DriveClient(requests, provider, "https://drive.invalid/drive/v3")
        }, { linked }, {})
        val history = WatchHistory(context, second)
        val entry = WatchEntry(200000, 2000000, System.currentTimeMillis() - 5000)
        history.save("movie", entry)
        suspend fun awaitResult(success: Boolean) {
            withTimeout(10000) {
                store.status.first { it.startsWith(if (success) "Synced" else "Sync pending") }
            }
        }
        try {
            store.choose(owner)
            awaitResult(true)
            assertTrue(document!!.contains("watch/$second/movie"))
            history.delete()
            offline = true
            store.edit { it.set("list/Favorites/movie:1", "yes").set("list/Favorites/movie:2", "yes") }
            awaitResult(false)
            assertNotNull(store.data.value["list/Favorites/movie:1"])
            offline = false
            store.sync()
            awaitResult(true)
            assertEquals(entry, history.get("movie"))
            linked = listOf(owner)
            store.remove(second, setOf("movie:1"), emptySet())
            awaitResult(true)
            val marker = "removed/$second"
            val firstRemoval = store.data.value.changes.getValue(marker).time
            store.remove(second, emptySet(), emptySet())
            awaitResult(true)
            assertTrue(store.data.value.changes.getValue(marker).time > firstRemoval)
            val cloud = Json.decodeFromString<Personal>(document!!)
            assertNull(cloud["watch/$second/movie"])
            assertNull(cloud["list/Favorites/movie:1"])
            assertEquals("yes", cloud["list/Favorites/movie:2"])
        } finally {
            scope.cancel()
        }
    }
}
