package dev.megh.tv.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps the look in one place: screens take their corners from MeghShapes
 * and their colours from MeghColors, so a one-off radius or grey can't creep
 * back in. Only the theme package defines them.
 */
class DesignGuardTest {
    /** The subtitle preview's sample picture: light, mid and dark, to judge the style on. */
    private val allowed = listOf("Color(0xFFE8E4DA), Color(0xFF6E7F92), Color(0xFF101418)")

    @Test fun screensUseTheThemesShapesAndColours() {
        val root = listOf(File("src/main/kotlin"), File("tv/src/main/kotlin")).first { it.isDirectory }
        val found = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && "${File.separator}theme${File.separator}" !in it.path }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    val bad = ("RoundedCornerShape(" in line || "Color(0x" in line) && allowed.none { it in line }
                    if (bad) "${file.name}:${i + 1}: ${line.trim()}" else null
                }
            }
            .toList()
        assertTrue("Use MeghShapes / MeghColors instead:\n" + found.joinToString("\n"), found.isEmpty())
    }
}
