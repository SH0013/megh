package dev.megh.tv.ui

import dev.megh.tv.ui.theme.MeghShapes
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.focusGroup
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
    clearHistory: () -> Unit,
    onSearched: (String) -> Unit,
    onOpenTitle: (Title) -> Unit,
    onOpenPerson: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (DriveFile, List<DriveFile>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var matches by remember(query, catalog, files, tree) { mutableStateOf<SearchResults?>(null) }
    val results = matches
    var boxFocused by remember { mutableStateOf(false) }
    val box = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val resultGroup = remember { FocusRequester() }
    var submitted by remember { mutableStateOf<String?>(null) }
    fun toResults(value: String = query) {
        keyboard?.hide()
        if (value.isBlank()) return
        onSearched(value.trim())
        submitted = value
    }

    LaunchedEffect(query, catalog, files, tree) {
        val term = query.trim()
        if (term.isEmpty()) return@LaunchedEffect
        delay(250)
        matches = withContext(Dispatchers.Default) { LibrarySearch.search(term, catalog, files, tree) }
    }
    LaunchedEffect(submitted, results) {
        if (submitted != query || results == null) return@LaunchedEffect
        val target = if (results.isEmpty) box else resultGroup
        repeat(8) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { target.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) {
                submitted = null
                return@LaunchedEffect
            }
        }
        submitted = null
    }

    Column(Modifier.fillMaxSize().padding(top = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = query,
                onValueChange = { submitted = null; query = it },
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
                    .semantics { contentDescription = "Search library" }
                    .onFocusChanged { boxFocused = it.isFocused }
                    .background(MeghColors.Surface, MeghShapes.Surface)
                    .border(2.dp, if (boxFocused) Color.White else MeghColors.SurfaceHigh, MeghShapes.Surface)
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
            if (query.isNotEmpty()) MeghButton(onClick = {
                submitted = null
                query = ""
                box.requestFocus()
                keyboard?.show()
            }) { Text("Clear search") }
        }
        Spacer(Modifier.height(16.dp))
        LazyColumn(
            modifier = Modifier.focusRequester(resultGroup).focusGroup(),
            state = androidx.compose.runtime.key(query) { androidx.compose.foundation.lazy.rememberLazyListState() },
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (query.isBlank()) {
                if (recent.isNotEmpty()) {
                    item("recent") {
                        Section("Recent searches") {
                            items(recent) { q -> MeghButton(onClick = {
                                box.requestFocus()
                                query = q
                                toResults(q)
                            }) { Text(q) } }
                            item { MeghButton(onClick = { box.requestFocus(); clearHistory() }) { Text("Clear history") } }
                        }
                    }
                }
                return@LazyColumn
            }
            if (results == null) {
                item("pending") { Text("Searching…", color = MeghColors.TextMuted, modifier = Modifier.padding(start = 48.dp)) }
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
                            TitleCard(t, images, { onSearched(query.trim()); onOpenTitle(t) }, SearchCardWidth)
                        }
                    }
                }
            }
            if (results.people.isNotEmpty()) item("people") {
                Section("People") {
                    items(results.people, key = { it.name }) { person ->
                        MeghButton(onClick = { onSearched(query.trim()); onOpenPerson(person.name) }) {
                            val roles = person.titles.flatMap { item -> item.info.crew.filter { it.name == person.name }.map { it.job } }.distinct()
                            Text(listOf(person.name, roles.joinToString().ifEmpty { "Cast" }, person.titles.size.toString()).joinToString(" · "))
                        }
                    }
                }
            }
            if (results.collaborators.isNotEmpty()) item("collaborators") {
                Section("Frequent collaborators") {
                    items(results.collaborators, key = { it.name }) { person ->
                        MeghButton(onClick = { onSearched(query.trim()); onOpenPerson(person.name) }) {
                            Text("${person.name} \u00b7 ${person.titles.size} together")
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
                                Text(listOfNotNull(folder.name, tree?.path(folder.id)?.dropLast(1)?.lastOrNull()?.name, folder.count.toString()).joinToString(" · "))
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

/** Search's cards: the same as a row's on the 960 dp screen. */
private val SearchCardWidth = 206.dp

@Composable
private fun Section(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        SectionTitle(title, Modifier.padding(start = RowStart, bottom = 6.dp))
        // The focused result sits at the row's start, earlier ones cut cleanly (as on Home).
        CardRow(spacing = 16.dp, content = content)
    }
}
