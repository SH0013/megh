package dev.megh.tv.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `choices step round and wrap`() {
        assertEquals(SubtitleSize.LARGE, SubtitleSize.MEDIUM.next())
        assertEquals(SubtitleSize.SMALL, SubtitleSize.EXTRA_LARGE.next())
        assertEquals(SubtitlePosition.BELOW_PICTURE, SubtitlePosition.ON_PICTURE.next())
    }

    @Test
    fun `unknown saved values fall back to the default`() {
        assertEquals(SubtitleColor.WHITE, parseEnum("NEON", SubtitleColor.WHITE))
        assertEquals(SubtitleColor.WHITE, parseEnum(null, SubtitleColor.WHITE))
        assertEquals(SubtitleColor.CYAN, parseEnum("CYAN", SubtitleColor.WHITE))
    }

    @Test
    fun `neither background is see-through`() {
        val outline = SubtitleStyle(background = SubtitleBackground.NONE).mpvOptions()
        assertEquals("outline-and-shadow", outline["sub-border-style"])
        assertEquals("strip", outline["sub-ass-override"])
        assertEquals("2", outline["sub-shadow-offset"])
        val native = SubtitleStyle(overrideStyle = false, shadow = SubtitleShadow.NONE, weight = SubtitleWeight.REGULAR).mpvOptions()
        assertEquals("no", native["sub-ass-override"])
        assertEquals("no", native["sub-bold"])
        assertEquals("#00000000", native["sub-back-color"])
        assertEquals("1.5", outline["sub-border-size"])

        val solid = SubtitleStyle(background = SubtitleBackground.BLACK).mpvOptions()
        assertEquals("#FF000000", solid["sub-back-color"])
        assertEquals("background-box", solid["sub-border-style"])
    }

    @Test
    fun `below the picture is the default, and mpv follows the choice`() {
        assertEquals("yes", SubtitleStyle(position = SubtitlePosition.BELOW_PICTURE).mpvOptions()["sub-use-margins"])
        assertEquals("no", SubtitleStyle().mpvOptions()["sub-use-margins"])
    }

    @Test
    fun `mpv gets the chosen colour and size`() {
        val options = SubtitleStyle(SubtitleSize.LARGE, SubtitleColor.YELLOW).mpvOptions()
        assertEquals("#FFFFE600", options["sub-color"])
        assertEquals("48", options["sub-font-size"])
    }
}
