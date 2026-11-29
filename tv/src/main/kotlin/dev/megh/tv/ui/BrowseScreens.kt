package dev.megh.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.megh.tv.ui.theme.MeghColors

/**
 * A titled, scrolling grid of [cellWidth]-wide cards; the first takes focus.
 * [header] goes between the title and the grid (e.g. sort and filter buttons).
 */
@Composable
fun GridPage(
    title: String,
    subtitle: String,
    cellWidth: Dp,
    grabFocus: Boolean,
    header: (@Composable () -> Unit)? = null,
    content: LazyGridScope.(FocusRequester) -> Unit,
) {
    val first = remember { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 48.dp, top = 32.dp, bottom = 12.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
        }
        header?.invoke()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(cellWidth),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 12.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
        ) { content(first) }
    }
    LaunchedEffect(grabFocus) {
        if (grabFocus) runCatching { first.requestFocus() }
    }
}
