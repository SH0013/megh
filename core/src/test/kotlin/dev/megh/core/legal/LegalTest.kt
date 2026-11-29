package dev.megh.core.legal

import org.junit.Assert.assertTrue
import org.junit.Test

class LegalTest {

    @Test
    fun `bundles the full GPL v3 text`() {
        val license = Legal.license()
        assertTrue(license.contains("GNU GENERAL PUBLIC LICENSE"))
        assertTrue(license.contains("Version 3, 29 June 2007"))
        assertTrue(license.contains("END OF TERMS AND CONDITIONS"))
    }

    @Test
    fun `bundles the third-party notices`() {
        val notices = Legal.thirdPartyNotices()
        assertTrue(notices.contains("FFmpeg"))
        assertTrue(notices.contains("mpv"))
    }

    @Test
    fun `full text puts notices before the license`() {
        val text = Legal.fullText()
        assertTrue(text.indexOf("Third-party licenses") < text.indexOf("GNU GENERAL PUBLIC LICENSE"))
        assertTrue(text.contains("SIL OPEN FONT LICENSE"))
    }
}
