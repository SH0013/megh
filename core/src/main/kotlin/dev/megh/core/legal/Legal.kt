package dev.megh.core.legal

/**
 * License texts bundled into both apps from the repo root (see
 * core/build.gradle.kts). Shown on the in-app "Open-source licenses" screen,
 * which the GPL and Apache-2.0 dependencies require when distributing.
 */
object Legal {
    private const val BASE = "/dev/megh/legal/"

    /** Megh's own license: the full GNU GPL v3.0 text. */
    fun license(): String = read("LICENSE")

    /** Third-party components, their licenses, and where to get GPL sources. */
    fun thirdPartyNotices(): String = read("THIRD_PARTY_NOTICES.md")

    /** The bundled Sora font's license, which must ship with it. */
    fun fontLicense(): String = read("OFL.txt")

    /** The bundled Inter font's license (the TV app's text face), which must ship with it. */
    fun interLicense(): String = read("Inter-OFL.txt")

    /** Everything for the licenses screen, notices first. */
    fun fullText(): String = listOf(thirdPartyNotices(), license(), fontLicense(), interLicense())
        .joinToString("\n\n" + "─".repeat(40) + "\n\n") { it.trimEnd() }

    private fun read(name: String): String =
        Legal::class.java.getResourceAsStream(BASE + name)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing bundled resource $name")
}
