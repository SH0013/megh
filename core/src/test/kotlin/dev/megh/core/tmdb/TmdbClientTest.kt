package dev.megh.core.tmdb

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbClientTest {
    private val server = MockWebServer().apply { start() }
    private val client = TmdbClient(OkHttpClient(), "tok", server.url("/3").toString().trimEnd('/'))

    @After fun stop() = server.shutdown()

    private fun details(originalLanguage: String, translations: String, logos: String = "", backdrops: String = "") = """
        {"id":80922,"title":"Ranam","original_title":"రణం","original_language":"$originalLanguage",
         "release_date":"2006-02-10","overview":"English overview.","poster_path":"/p.jpg","backdrop_path":"/b.jpg",
         "vote_average":6.2,"runtime":150,"genres":[{"name":"Action"}],
         "credits":{"cast":[{"name":"Gopichand","profile_path":"/gopi.jpg"},{"name":"Trisha"}]},
         "translations":{"translations":[$translations]},
         "images":{"logos":[$logos],"backdrops":[$backdrops]}}
    """.trimIndent()

    @Test
    fun `the card backdrop is another wordless picture than the hero's`() {
        val main = """{"file_path":"/b.jpg","iso_639_1":null,"vote_average":9.0}"""
        val titled = """{"file_path":"/titled.jpg","iso_639_1":"te","vote_average":8.0}"""
        val wordless = """{"file_path":"/plain.jpg","iso_639_1":null,"vote_average":3.0}"""
        server.enqueue(MockResponse().setBody(details("te", "", backdrops = "$main,$titled,$wordless")))
        assertEquals("/plain.jpg", client.details(TitleKind.MOVIE, 1).cardBackdropPath)
        // Only one with the title painted in: the card would show the name twice.
        server.enqueue(MockResponse().setBody(details("te", "", backdrops = "$main,$titled")))
        assertNull(client.details(TitleKind.MOVIE, 1).cardBackdropPath)
        // Only the hero's own picture: no second one to use.
        server.enqueue(MockResponse().setBody(details("te", "", backdrops = main)))
        val only = client.details(TitleKind.MOVIE, 1)
        assertNull(only.cardBackdropPath)
        assertEquals(false, only.backdropTitled)
        // The hero's picture has the title painted in: noted, so a card using it adds no name.
        val mainTitled = """{"file_path":"/b.jpg","iso_639_1":"te","vote_average":9.0}"""
        server.enqueue(MockResponse().setBody(details("te", "", backdrops = mainTitled)))
        assertTrue(client.details(TitleKind.MOVIE, 1).backdropTitled)
    }

    @Test
    fun `each cast member keeps their portrait, in order`() {
        server.enqueue(MockResponse().setBody(details("te", "")))
        val info = client.details(TitleKind.MOVIE, 1)
        assertEquals(listOf("Gopichand", "Trisha"), info.cast)
        assertEquals("/gopi.jpg", info.castPhoto(0))
        assertNull(info.castPhoto(1))
        assertNull(info.castPhoto(5))
        assertEquals("https://image.tmdb.org/t/p/w185/gopi.jpg", TmdbImages.profile(info.castPhoto(0)))
    }

    @Test
    fun `the English logo wins, then a wordless one, then the film's own language`() {
        val telugu = """{"file_path":"/te.png","iso_639_1":"te","vote_average":9.0}"""
        val wordless = """{"file_path":"/none.png","iso_639_1":null,"vote_average":5.0}"""
        val english = """{"file_path":"/en.png","iso_639_1":"en","vote_average":1.0}"""
        server.enqueue(MockResponse().setBody(details("te", "", "$telugu,$wordless,$english")))
        assertEquals("/en.png", client.details(TitleKind.MOVIE, 1).logoPath)
        server.enqueue(MockResponse().setBody(details("te", "", "$telugu,$wordless")))
        assertEquals("/none.png", client.details(TitleKind.MOVIE, 1).logoPath)
        server.enqueue(MockResponse().setBody(details("te", "", telugu)))
        assertEquals("/te.png", client.details(TitleKind.MOVIE, 1).logoPath)
        server.enqueue(MockResponse().setBody(details("te", "")))
        assertNull(client.details(TitleKind.MOVIE, 1).logoPath)
    }

    @Test
    fun `a Telugu film is titled in Telugu, with English kept`() {
        server.enqueue(MockResponse().setBody(details("te", "")))
        val info = client.details(TitleKind.MOVIE, 80922)
        assertEquals("Ranam", info.displayTitle)
        assertEquals("te", info.originalLanguage)
        assertEquals(false, info.stale)
        assertEquals("English overview.", info.overview)
        assertEquals(listOf("Action"), info.genres)
        assertEquals(150, info.runtimeMinutes)
        val request = server.takeRequest()
        assertEquals("Bearer tok", request.getHeader("Authorization"))
        assertTrue(request.path!!.contains("append_to_response=credits%2Ctranslations"))
    }

    @Test
    fun `titles and overviews stay English even with a Telugu translation`() {
        server.enqueue(MockResponse().setBody(details("ta", """{"iso_639_1":"te","data":{"title":"మహానది","overview":"తెలుగు కథ"}}""")))
        val info = client.details(TitleKind.MOVIE, 1)
        assertEquals("Ranam", info.displayTitle)
        assertEquals("English overview.", info.overview)
    }

    @Test
    fun `English spellings of Telugu titles sound alike`() {
        assertEquals("galipatam", TmdbMatching.phonetic("Gaalipatam"))
        assertEquals(TmdbMatching.phonetic("Srirastu Subhamastu"), TmdbMatching.phonetic("Srirasthu Subamasthu"))
        assertEquals(1.0, TmdbMatching.similarity("srirasthu subamasthu", "Srirastu Subhamastu"), 0.0)
        // One letter apart in a long title still matches; short different words don't.
        assertTrue(TmdbMatching.similarity("ala vaikunthapurramloo", "Ala Vaikunthapurramuloo") >= 0.75)
        assertTrue(TmdbMatching.similarity("ranam", "ravanam") < 0.75)
    }

    @Test
    fun `a title TMDb spells differently is found by how it sounds`() {
        val empty = """{"results":[]}"""
        // Exact, with and without the year: nothing. Simplified with the year: found.
        server.enqueue(MockResponse().setBody(empty))
        server.enqueue(MockResponse().setBody(empty))
        server.enqueue(MockResponse().setBody("""{"results":[{"id":285930,"title":"Galipatam","original_title":"గాలిపటం","release_date":"2014-08-08"}]}"""))
        val hit = client.match(dev.megh.core.media.TitleGuess.Movie("Gaalipatam", 2014))
        assertEquals(285930, hit?.id)
        repeat(2) { server.takeRequest() }
        assertTrue(server.takeRequest().path!!.contains("query=galipatam"))
    }

    @Test
    fun `no Telugu anywhere stays English`() {
        server.enqueue(MockResponse().setBody(details("ta", "")))
        val info = client.details(TitleKind.MOVIE, 1)
        assertNull(info.localTitle)
        assertEquals("Ranam", info.displayTitle)
    }
}
