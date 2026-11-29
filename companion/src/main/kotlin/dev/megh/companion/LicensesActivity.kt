package dev.megh.companion

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import dev.megh.core.legal.Legal

/** "Open-source licenses": third-party notices, then the GPL v3.0 text. */
class LicensesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply {
            text = Legal.fullText()
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(32, 32, 32, 32)
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply { addView(text) })
    }
}
