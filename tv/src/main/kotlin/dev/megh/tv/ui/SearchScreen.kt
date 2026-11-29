package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.DriveFile
import dev.megh.core.media.Catalog
import dev.megh.core.media.FolderTree
import dev.megh.core.media.LibrarySearch
import dev.megh.core.media.SearchResults
import dev.megh.core.media.Title
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Search the library as you type: films and shows (Telugu or English
 * titles, and how they sound), people, folders and files. Recent searches
 * are a press away while the box is empty.
 */
@Composable
fun SearchScreen(
    catalog: Catalog,
    files: List<DriveFile>,
    tree: FolderTree?,
    images: ImageLoader?,
    recent: List<String>,
    onSearched: (String) -> Unit,
    onOpenTitle: (Title) -> Unit,
    onOpenPerson: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (DriveFile, List<DriveFile>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(SearchResults()) }
    var boxFocused by remember { mutableStateOf(false) }
    val box = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun toResults() {
        keyboard?.hide()
        if (query.isNotBlank()) onSearched(query.trim())
        focusManager.moveFocus(FocusDirection.Down)
    }

    // A short pause after typing before searching, so a 2 GB stick keeps up.
    LaunchedEffect(query, catalog, files, tree) {
        delay(250)
        results = withContext(Dispatchers.Default) { LibrarySearch.search(query, catalog, files, tree) }
    }

    Column(Modifier.fillMaxSize().padding(top = 32.dp)) {
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.headlineSmall.copy(color = MeghColors.Text),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // The keyboard's Search (or Fire TV's Next) closes it and moves to the results.
            keyboardActions = KeyboardActions(onSearch = { toResults() }, onNext = { toResults() }, onDone = { toResults() }),
            modifier = Modifier
                .padding(horizontal = 48.dp)
                .fillMaxWidth(0.7f)
                .focusRequester(box)
                .onFocusChanged { boxFocused = it.isFocused }
                .background(MeghColors.Surface, RoundedCornerShape(8.dp))
                .border(2.dp, if (boxFocused) Color.White else MeghColors.SurfaceHigh, RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            decorationBox = { field ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(R.drawable.ic_search, size = 24.dp, tint = MeghColors.TextMuted)
                    Spacer(Modifier.width(12.dp))
                    Box {
                        if (query.isEmpty()) Text("Films, people, folders, files", style = MaterialTheme.typography.headlineSmall, color = MeghColors.TextMuted)
                        field()
                    }
                }
            },
        )
        Spacer(Modifier.height(16.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (query.isBlank()) {
                if (recent.isNotEmpty()) {
                    item("recent") {
                        Section("Recent searches") {
                            items(recent) { q -> MeghButton(onClick = { query = q }) { Text(q) } }
                        }
                    }
                }
                return@LazyColumn
            }
            if (results.isEmpty) {
                item("none") { Text("Nothing in your library matches \"$query\".", color = MeghColors.TextMuted, modifier = Modifier.padding(start = 48.dp)) }
            }
            val (films, shows) = results.titles.partition { it is Title.Film }
            listOf("Films" to films, "TV shows" to shows).forEach { (heading, titles) ->
                if (titles.isNotEmpty()) item(heading) {
                    Section(heading) {
                        items(titles, key = { it.info.key }) { t ->
                            TitlePoster(t, images, { onSearched(query.trim()); onOpenTitle(t) })
                        }
                    }
                }
            }
            if (results.people.isNotEmpty()) item("people") {
                Section("People") {
                    items(results.people, key = { it.name }) { person ->
                        MeghButton(onClick = { onSearched(query.trim()); onOpenPerson(person.name) }) {
                            Text("${person.name} · ${person.titles.size}")
                        }
                    }
                }
            }
            if (results.folders.isNotEmpty()) item("folders") {
                Section("Folders") {
                    items(results.folders, key = { it.id }) { folder ->
                        MeghButton(onClick = { onSearched(query.trim()); onOpenFolder(folder.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(R.drawable.ic_folder, size = 18.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("${folder.name} · ${folder.count}")
                            }
                        }
                    }
                }
            }
            if (results.files.isNotEmpty()) item("files") {
                Section("Files") {
                    items(results.files, key = { it.id }) { file ->
                        MediaTile(file, images, { onSearched(query.trim()); onOpenFile(file, results.files) })
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        runCatching { box.requestFocus() }
        keyboard?.show()
    }
}

@Composable
private fun Section(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 48.dp, bottom = 6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Everything of one person's in the library, newest first. */
@Composable
fun PersonScreen(name: String, catalog: Catalog, images: ImageLoader?, onOpenTitle: (Title) -> Unit) {
    val titles = remember(name, catalog) {
        (catalog.movies.map { Title.Film(it) } + catalog.shows.map { Title.Series(it) })
            .filter { name in it.info.cast }
            .sortedByDescending { it.info.year ?: 0 }
    }
    GridPage(name, "${titles.size} in your library", PosterWidth, grabFocus = true) { first ->
        gridItems(titles, key = { it.info.key }) { t ->
            Column(Modifier.width(PosterWidth)) {
                TitlePoster(t, images, { onOpenTitle(t) }, if (t == titles.first()) Modifier.focusRequester(first) else Modifier)
                Spacer(Modifier.height(6.dp))
                Text(listOfNotNull(t.info.year?.toString(), t.info.displayTitle).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted, maxLines = 1)
            }
        }
    }
}
