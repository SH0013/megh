package dev.megh.tv.playback

import android.content.Context
import android.graphics.Color
import androidx.annotation.OptIn
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import dev.megh.tv.R
import dev.megh.tv.settings.SubtitleBackground
import dev.megh.tv.settings.SubtitleStyle

/**
 * Applies Megh's subtitle look to Media3's view, for the player and for the
 * Settings preview, so what you pick is exactly what you get. Styles embedded
 * in the file are ignored in favour of the viewer's choice. Picture-based
 * subtitles (PGS, VobSub) are images and can't be restyled.
 */
@OptIn(UnstableApi::class)
fun SubtitleView.applyMeghStyle(style: SubtitleStyle, context: Context) {
    setApplyEmbeddedStyles(false)
    setApplyEmbeddedFontSizes(false)
    setFractionalTextSize(style.size.fraction)
    val solid = style.background == SubtitleBackground.BLACK
    setStyle(
        CaptionStyleCompat(
            style.color.argb.toInt(),
            if (solid) Color.BLACK else Color.TRANSPARENT,
            Color.TRANSPARENT,
            if (solid) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            Color.BLACK,
            ResourcesCompat.getFont(context, R.font.sora_semibold),
        ),
    )
}
