package dev.megh.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendSelectorTest {

    private fun stream(mime: String, supported: Boolean = true, codecs: String? = null) =
        StreamInfo(mime, codecs, supported)

    @Test fun av1FallbackRespectsDecoderSupportAndRememberedHevcCopy() {
        val av1 = dev.megh.core.drive.DriveFile("a", "Movie.AV1.mkv", "video/x-matroska", account = "first")
        val same = av1.copy(id = "b", name = "Movie.x265.mkv")
        val other = av1.copy(id = "c", name = "Movie.HEVC.mkv", account = "second")
        val copies = listOf(av1, other, same)
        val unsupported = playableMkv.copy(video = listOf(stream("video/av01", false)))
        assertEquals(other, BackendSelector.hevcAlternative(av1, copies, other.id, unsupported))
        assertEquals(same, BackendSelector.hevcAlternative(av1, copies, av1.id, unsupported))
        assertEquals(null, BackendSelector.hevcAlternative(av1, copies, null,
            playableMkv.copy(video = listOf(stream("video/av01")))))
        assertEquals(null, BackendSelector.hevcAlternative(av1, listOf(av1), null, unsupported))
        assertEquals(null, BackendSelector.hevcAlternative(same, copies, null, null))
        assertEquals(other, BackendSelector.hevcAlternative(av1, listOf(av1, other), null, null))
    }

    @Test fun unsupportedMovieCannotSilentlyPlayOnlySound() {
        assertTrue(BackendSelector.missingPicture(playableMkv.copy(video = listOf(stream("video/av01", false))), true))
        assertTrue(BackendSelector.missingPicture(playableMkv.copy(video = emptyList()), true))
        assertFalse(BackendSelector.missingPicture(playableMkv.copy(video = emptyList()), false))
        assertFalse(BackendSelector.missingPicture(playableMkv, true))
    }

    private val playableMkv = ProbeReport(
        video = listOf(stream("video/hevc")),
        audio = listOf(stream("audio/eac3")),
        text = listOf(stream("application/x-subrip")),
    )

    @Test
    fun `containers without a Media3 extractor go straight to mpv`() {
        assertEquals(Backend.MPV, BackendSelector.initial("video/x-ms-wmv", "a.wmv"))
        assertEquals(Backend.MPV, BackendSelector.initial("application/octet-stream", "Old.Show.RMVB"))
        assertEquals(Backend.MPV, BackendSelector.initial("video/x-flv", "clip"))
    }

    @Test
    fun `common containers start on Media3`() {
        assertEquals(Backend.MEDIA3, BackendSelector.initial("video/x-matroska", "Movie.2160p.mkv"))
        assertEquals(Backend.MEDIA3, BackendSelector.initial("video/mp4", "clip.mp4"))
        assertEquals(Backend.MEDIA3, BackendSelector.initial("video/x-msvideo", "old.avi"))
    }

    @Test
    fun `fully supported file stays on Media3`() {
        assertEquals(Decision.Keep, BackendSelector.afterProbe(playableMkv))
    }

    @Test
    fun `unsupported video codec switches to mpv`() {
        val vc1 = playableMkv.copy(video = listOf(stream("video/wvc1", supported = false)))
        assertTrue(BackendSelector.afterProbe(vc1) is Decision.SwitchToMpv)
    }

    @Test
    fun `one supported audio track among several is enough`() {
        val mixed = playableMkv.copy(
            audio = listOf(stream("audio/true-hd", supported = false), stream("audio/ac3")),
        )
        assertEquals(Decision.Keep, BackendSelector.afterProbe(mixed))
    }

    @Test
    fun `no supported audio switches to mpv`() {
        val dtsOnly = playableMkv.copy(audio = listOf(stream("audio/vnd.dts.hd", supported = false)))
        assertTrue(BackendSelector.afterProbe(dtsOnly) is Decision.SwitchToMpv)
    }

    @Test
    fun `ASS subtitles switch to mpv, including when Media3 pre-parsed them to cues`() {
        val raw = playableMkv.copy(text = listOf(stream("text/x-ssa")))
        val preParsed = playableMkv.copy(
            text = listOf(stream("application/x-media3-cues", codecs = "text/x-ssa")),
        )
        assertTrue(BackendSelector.afterProbe(raw) is Decision.SwitchToMpv)
        assertTrue(BackendSelector.afterProbe(preParsed) is Decision.SwitchToMpv)
    }

    @Test
    fun `audio-only file without video is fine`() {
        val music = ProbeReport(video = emptyList(), audio = listOf(stream("audio/flac")), text = emptyList())
        assertEquals(Decision.Keep, BackendSelector.afterProbe(music))
    }

    @Test
    fun `only container and decoder errors fall back to mpv`() {
        assertTrue(BackendSelector.fallbackOnError(ErrorCategory.FORMAT))
        assertTrue(BackendSelector.fallbackOnError(ErrorCategory.DECODER))
        assertFalse(BackendSelector.fallbackOnError(ErrorCategory.NETWORK))
        assertFalse(BackendSelector.fallbackOnError(ErrorCategory.OTHER))
    }

    @Test
    fun `Media3 error codes map to categories by range`() {
        assertEquals(ErrorCategory.NETWORK, Media3Engine.category(2004)) // IO_BAD_HTTP_STATUS
        assertEquals(ErrorCategory.FORMAT, Media3Engine.category(3003)) // PARSING_CONTAINER_UNSUPPORTED
        assertEquals(ErrorCategory.DECODER, Media3Engine.category(4003)) // DECODING_FAILED
        assertEquals(ErrorCategory.DECODER, Media3Engine.category(5001)) // AUDIO_TRACK_INIT_FAILED
        assertEquals(ErrorCategory.OTHER, Media3Engine.category(1000)) // UNSPECIFIED
        // An HDMI reset killing the audio output is retried; a broken file isn't.
        assertTrue(Media3Engine.recoverable(5002)) // AUDIO_TRACK_WRITE_FAILED
        assertTrue(Media3Engine.recoverable(1000)) // UNSPECIFIED ("Unexpected runtime error")
        assertFalse(Media3Engine.recoverable(3003)) // PARSING_CONTAINER_UNSUPPORTED
        assertFalse(Media3Engine.recoverable(4001)) // DECODER_INIT_FAILED
        // Sony XAVC S 4:2:2 10-bit, as in the wedding footage; an ordinary High profile file isn't.
        assertTrue(Media3Engine.isCameraFormat("video/avc", "avc1.7A002A"))
        assertTrue(Media3Engine.isCameraFormat("video/avc", "avc1.6e0028"))
        assertFalse(Media3Engine.isCameraFormat("video/avc", "avc1.640028"))
        assertFalse(Media3Engine.isCameraFormat("video/hevc", "hvc1.2.4.L150.90"))
    }
}
