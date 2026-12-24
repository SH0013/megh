package dev.megh.tv.playback

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import dev.megh.tv.R
import dev.megh.tv.settings.SubtitleBackground
import dev.megh.tv.settings.SubtitleStyle
import dev.megh.tv.settings.SubtitleWeight

@OptIn(UnstableApi::class)
internal class StyledSubtitles(context: Context) : FrameLayout(context) {
    private val original = SubtitleView(context)
    private val text = CaptionText(context)

    init {
        addView(original)
        addView(text)
        original.setStyle(CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null))
    }

    fun show(cues: List<Cue>, style: SubtitleStyle, bottom: Float, line: Float?) {
        original.setBottomPaddingFraction(bottom)
        original.setFractionalTextSize(style.size.fraction)
        val native = if (style.overrideStyle) cues.filter { it.bitmap != null } else cues
        original.setCues(if (bottom < .27f) native else native.map { cue ->
            // Bitmap subtitles often have an explicit bottom coordinate that ignores view padding.
            if (cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line > .6f) {
                cue.buildUpon().setLine(1f - bottom, Cue.LINE_TYPE_FRACTION)
                    .setLineAnchor(Cue.ANCHOR_TYPE_END).build()
            } else cue
        })
        // Plain strings discard file-supplied spans and cue windows, including opaque boxes.
        val words = if (style.overrideStyle) cues.mapNotNull { it.text?.toString() }.joinToString("\n") else ""
        text.show(words, style, bottom, line)
    }
}

/** Lay out once per caption. Stroke and fill share glyph positions even for wrapped text. */
internal class CaptionText(context: Context) : View(context) {
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val box = Paint().apply { color = Color.BLACK }
    private var style = SubtitleStyle()
    private var words = ""
    private var bottom = 0f
    private var line: Float? = null
    private var lines: StaticLayout? = null

    fun show(value: String, next: SubtitleStyle, padding: Float, start: Float? = null) {
        if (value == words && next == style && bottom == padding && start == line) return
        words = value
        style = next
        bottom = padding
        line = start
        lines = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        lines = null
    }

    override fun onDraw(canvas: Canvas) {
        if (words.isBlank() || width == 0) return
        val layout = lines ?: run {
            ink.textSize = resources.displayMetrics.heightPixels * style.size.fraction
            ink.typeface = ResourcesCompat.getFont(context,
                if (style.weight == SubtitleWeight.BOLD) R.font.inter_semibold else R.font.inter_regular)
            StaticLayout.Builder.obtain(words, 0, words.length, ink, (width * .92f).toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build().also { lines = it }
        }
        val top = line?.times(height) ?: (height * (1f - bottom) - layout.height)
        canvas.save()
        canvas.translate((width - layout.width) / 2f, top.coerceIn(0f, (height - layout.height).coerceAtLeast(0).toFloat()))
        val unit = ink.textSize / 38f
        if (style.background == SubtitleBackground.BLACK) {
            for (i in 0 until layout.lineCount) {
                canvas.drawRect(layout.getLineLeft(i) - 5 * unit, layout.getLineTop(i).toFloat(),
                    layout.getLineRight(i) + 5 * unit, layout.getLineBottom(i).toFloat(), box)
            }
        }
        if (style.outline.width > 0) {
            ink.style = Paint.Style.STROKE
            ink.strokeJoin = Paint.Join.ROUND
            ink.strokeWidth = 2 * style.outline.width * unit
            ink.color = Color.BLACK
            layout.draw(canvas)
        }
        ink.style = Paint.Style.FILL
        ink.color = style.color.argb.toInt()
        val offset = style.shadow.offset * unit
        if (offset > 0) ink.setShadowLayer(offset * 1.5f, 0f, offset, Color.BLACK)
        layout.draw(canvas)
        ink.clearShadowLayer()
        canvas.restore()
    }
}
