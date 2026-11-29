package dev.megh.tv.ui

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import dev.megh.core.legal.Legal
import dev.megh.tv.ui.theme.applyMeghTheme

/**
 * "Open-source licenses": third-party notices, then the GPL v3.0 text.
 * The ScrollView itself takes focus so D-pad Up/Down scroll it.
 */
class LicensesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyMeghTheme()
        val text = TextView(this).apply {
            // TMDb's terms ask for this notice wherever its data is shown.
            text = "Film and TV details and images: The Movie Database (TMDB), themoviedb.org.\n" +
                "This product uses the TMDB API but is not endorsed or certified by TMDB.\n\n" +
                Legal.fullText()
            typeface = Typeface.MONOSPACE
            textSize = 14f
            setPadding(64, 48, 64, 48)
        }
        setContentView(
            ScrollView(this).apply {
                isFocusable = true
                addView(text)
                requestFocus()
            },
        )
    }
}
