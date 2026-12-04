package dev.megh.core

import dev.megh.core.auth.LinkSignIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Properties

/**
 * Rules that used to live as prose in the docs ("keep these in step",
 * "never commit secrets", "zero Play Services"), checked instead. Reads the
 * repository's own files; Gradle runs this with `core/` as the working dir.
 */
class RepoConsistencyTest {
    private val root = File("..").canonicalFile
    private fun text(path: String) = File(root, path).readText()

    private val linkPage by lazy { text("site/link.html") }
    private val privacy by lazy { text("site/privacy.html") }
    private val tvBuild by lazy { text("tv/build.gradle.kts") }

    /** The value of `const NAME = "…";` in the sign-in page's script. */
    private fun pageConst(name: String): String =
        Regex("""const $name = "([^"]+)";""").find(linkPage)?.groupValues?.get(1)
            ?: error("site/link.html has no const $name")

    private val scopes by lazy { pageConst("SCOPES").split(' ').toSet() }

    private val localProperties: Properties? by lazy {
        File(root, "local.properties").takeIf { it.isFile }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    }

    @Test
    fun `the sign-in page asks Google for what the TV expects`() {
        assertTrue("whole-Drive read access, which the TV requires", LinkSignIn.DRIVE_READONLY in scopes)
        assertTrue("Megh's hidden folder, for watch history on every TV", LinkSignIn.DRIVE_APPDATA in scopes)
        assertTrue("the account's email, to tell accounts apart", "email" in scopes && "openid" in scopes)
    }

    @Test
    fun `every Google permission the sign-in page asks for is explained in the privacy policy`() {
        val googleScopes = scopes.filter { it.startsWith("https://www.googleapis.com/auth/") }.map { it.substringAfterLast('/') }
        val unexplained = googleScopes.filter { "<code>$it</code>" !in privacy }
        assertTrue("privacy.html must explain: $unexplained", unexplained.isEmpty())
    }

    @Test
    fun `the sign-in page, the TV build and the relay agree`() {
        val linkUrl = Regex("""meghLinkUrl"\) \?: "([^"]+)"""").find(tvBuild)?.groupValues?.get(1) ?: error("no default meghLinkUrl")
        val relay = Regex("""meghRelayUrl"\) \?: "([^"]+)"""").find(tvBuild)?.groupValues?.get(1) ?: error("no default meghRelayUrl")
        // Google sends the code back to the page's own address; the TV asks Google for that same redirect.
        assertEquals("$linkUrl.html", pageConst("REDIRECT"))
        assertTrue("the TV builds its redirect as the link URL + .html", Regex("""LINK_REDIRECT", "\\"\${'$'}linkUrl\.html""").containsMatchIn(tvBuild))
        assertEquals(relay, pageConst("RELAY"))
        val clientId = localProperties?.getProperty("megh.webClientId")
        assumeTrue("no local.properties: nothing to compare the page's client ID with", clientId != null)
        assertEquals("the page and the TV must use the same OAuth web client", clientId, pageConst("CLIENT_ID"))
    }

    @Test
    fun `no secret from local properties is in any file that goes to GitHub`() {
        assertTrue(".gitignore must keep local.properties out", text(".gitignore").lines().any { it.trim() == "local.properties" })
        val props = localProperties
        assumeTrue("no local.properties here: nothing secret to leak", props != null)
        // The web client ID is public by design (every sign-in sends it to Google, and the page has it).
        val secrets = props!!.stringPropertyNames()
            .filter { it.startsWith("megh.") && it != "megh.webClientId" }
            .mapNotNull { props.getProperty(it)?.takeIf { v -> v.length >= 12 } }
        val leaks = publishedFiles().filter { file ->
            val content = file.readText(Charsets.ISO_8859_1)
            secrets.any { it in content }
        }.map { it.relativeTo(root).path }.toList()
        assertTrue("secrets from local.properties found in: $leaks", leaks.isEmpty())
    }

    @Test
    fun `no Google Play Services anywhere`() {
        val builds = listOf("gradle/libs.versions.toml", "build.gradle.kts", "core/build.gradle.kts", "tv/build.gradle.kts", "companion/build.gradle.kts")
            .filter { File(root, it).isFile }
        val banned = listOf("com.google.android.gms", "play-services", "com.google.firebase", "firebase-")
        val hits = builds.flatMap { path -> banned.filter { it in text(path) }.map { "$path: $it" } }
        assertTrue("Megh must run on Fire TV, which has no Play Services: $hits", hits.isEmpty())
    }

    @Test
    fun `every library Megh ships is in the licence notices`() {
        val notices = text("THIRD_PARTY_NOTICES.md")
        val testOnly = setOf("junit:junit", "com.squareup.okhttp3:mockwebserver")
        val modules = Regex("""module = "([^"]+)"""").findAll(text("gradle/libs.versions.toml")).map { it.groupValues[1] }.toList()
        assertTrue(modules.isNotEmpty())
        val missing = modules.filter { it !in testOnly }.map { it.substringBefore(':') }.distinct().filter { it !in notices }
        assertTrue("THIRD_PARTY_NOTICES.md must list (by Maven group): $missing", missing.isEmpty())
    }

    /** Files that end up on GitHub: everything but build output, IDE state and ignored local config. */
    private fun publishedFiles(): Sequence<File> {
        val skipDirs = setOf(".git", ".gradle", ".kotlin", ".idea", "build")
        val binary = setOf("png", "jpg", "jpeg", "webp", "ttf", "otf", "jar", "apk", "aab", "jks", "keystore", "so", "zip")
        return root.walkTopDown()
            .onEnter { it.name !in skipDirs }
            .filter { it.isFile && it.name != "local.properties" && it.extension.lowercase() !in binary }
    }
}
