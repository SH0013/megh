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
    fun `the site's links go to real pages, not to forwarding stubs`() {
        val pages = File(root, "site").listFiles { f -> f.extension == "html" }!!.associateBy({ it.name }, { it.readText() })
        val forwards = pages.filterValues { "location.replace(" in it || "http-equiv=\"refresh\"" in it }.keys
        val bad = pages.flatMap { (name, html) ->
            Regex("""href="([\w-]+\.html)""").findAll(html).map { it.groupValues[1] }
                .filter { it !in pages || it in forwards }.map { "$name → $it" }.toList()
        }
        assertTrue("links to a missing page or to a page that only forwards: $bad", bad.isEmpty())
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

    @Test
    fun `the TV app still installs on Fire OS 6 sticks`() {
        // Fire TV Stick 4K (2018) runs Android 7.1, API 25. Compose 1.9 is the
        // last line that supports it on AGP 8.
        assertTrue("tv minSdk must stay 25", Regex("""minSdk = 25\b""").containsMatchIn(tvBuild))
        val bom = Regex("""compose-bom = "(\d{4})\.(\d{2})""").find(text("gradle/libs.versions.toml"))?.groupValues ?: error("no compose-bom version")
        assertTrue("Compose BOM ${bom[1]}.${bom[2]} is past the 1.9 line (2025.x), which needs API 26+", bom[1] == "2025")
    }

    @Test
    fun `every copy of the mark and the brand colours match the masters`() {
        // The palette is the table in branding/README.md: | Name | `#hex` | Use |
        val palette = Regex("""\|\s*(\w+)\s*\|\s*`(#[0-9A-Fa-f]{6})`""").findAll(text("branding/README.md"))
            .associate { it.groupValues[1].lowercase() to it.groupValues[2].uppercase() }
        assertTrue("branding/README.md palette table", palette.keys.containsAll(listOf("night", "indigo", "lilac")))
        fun fills(path: String) = Regex("""(?:fill|fillColor)="(#[0-9A-Fa-f]{6})"""").findAll(text(path)).map { it.groupValues[1].uppercase() }.toList()
        val mark = fills("branding/megh-mark.svg")
        assertTrue("the mark uses the palette", mark.all { it in palette.values || it == "#FFFFFF" })
        listOf("companion/src/main/res/drawable/ic_megh_mark.xml", "companion/src/main/res/drawable/ic_launcher_foreground.xml")
            .filter { File(root, it).isFile }
            .forEach { copy -> assertEquals("$copy must have the mark's colours, puff for puff", mark.filter { it != "#FFFFFF" }, fills(copy).filter { it != "#FFFFFF" }) }
        val css = text("site/style.css").uppercase()
        palette.forEach { (name, hex) -> if (name != "white") assertTrue("site/style.css --$name", "--${name.uppercase()}: $hex" in css) }
    }

    @Test fun tvUsesWideMonochromeTilesAndBlackStartup() {
        val res = "tv/src/main/res"
        val mark = text("$res/drawable/ic_megh_mark.xml")
        assertTrue("white TV mark", "strokeColor=\"#FFFFFF\"" in mark)
        assertTrue("black window", "name=\"megh_night\">#000000<" in text("$res/values/colors.xml"))
        assertTrue("window background", "android:windowBackground\">@color/megh_night" in text("$res/values/themes.xml"))
        val tiles = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi").map { "mipmap-$it/ic_launcher.png" } +
            listOf("drawable-xhdpi/banner.png", "drawable-xxxhdpi/banner.png")
        for (path in tiles) {
            val tile = javax.imageio.ImageIO.read(File(root, "$res/$path"))
            val launcher = path.startsWith("mipmap")
            if (launcher) assertEquals(path, tile.width, tile.height)
            else assertEquals(path, tile.width * 9, tile.height * 16)
            assertEquals(path, if (launcher) 0 else 255, tile.getRGB(0, 0) ushr 24)
            var white = false
            var left = tile.width
            var right = 0
            var top = tile.height
            var bottom = 0
            for (y in 0 until tile.height) for (x in 0 until tile.width) {
                val pixel = tile.getRGB(x, y)
                val alpha = pixel ushr 24
                if (!launcher) assertEquals(path, 255, alpha)
                if (alpha == 0) continue
                val grey = pixel and 255
                if (launcher && alpha == 255) assertEquals(path, 255, grey)
                assertEquals(path, grey * 0x010101, pixel and 0xffffff)
                if (grey == 255 && alpha == 255) {
                    white = true
                    left = minOf(left, x)
                    right = maxOf(right, x)
                    top = minOf(top, y)
                    bottom = maxOf(bottom, y)
                }
            }
            assertTrue("undistorted M in $path", (right - left).toDouble() / (bottom - top) in 1.6..1.85)
            assertTrue("missing white mark in $path", white)
        }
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
