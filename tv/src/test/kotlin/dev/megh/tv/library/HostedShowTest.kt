package dev.megh.tv.library

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.LibrarySnapshot
import dev.megh.core.media.FileMatch
import dev.megh.core.media.Metadata
import dev.megh.core.tmdb.TitleInfo
import dev.megh.core.tmdb.TitleKind
import dev.megh.core.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class HostedShowTest {
    @Test fun correctsCachedShowButKeepsManualChoice() = runBlocking {
        val file = DriveFile("a", "Unstoppable with NBK (2021) - s01e01.mkv", "video/x-matroska")
        val snapshot = LibrarySnapshot(listOf(file, file.copy(id = "b")), emptyMap(), null)
        val old = TitleInfo(TitleKind.TV, 1, "The Unstoppables")
        val show = TitleInfo(TitleKind.TV, 154823, "Unstoppable with NBK")
        val match = FileMatch(TitleKind.TV, old.id, 1, 1)
        val before = Metadata(files = mapOf("a" to match, "b" to match.copy(manual = true)),
            titles = mapOf(old.key to old, show.key to show))
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val body = if (chain.request().url.encodedPath.endsWith("search/tv")) {
                """{"results":[{"id":154823,"name":"Unstoppable with NBK"}]}"""
            } else """{"episodes":[]}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val result = TitleMatcher(TmdbClient(http, "test")).matchNew(snapshot, before) {}
        assertEquals(match.copy(id = show.id), result.files["a"])
        assertEquals(before.files["b"], result.files["b"])
    }
}
