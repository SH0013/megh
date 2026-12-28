package dev.megh.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import dev.megh.core.media.*
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghShapes
import dev.megh.tv.R
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val LocalLibrary = staticCompositionLocalOf<AppViewModel?> { null }

@Composable
fun currentPreferences() = LocalLibrary.current?.personal?.data?.collectAsState()?.value ?: Personal()

@Composable
private fun CollectionName(onClose: () -> Unit, onName: (String) -> Unit) {
    Dialog(onDismissRequest = onClose) { CollectionEditor(onClose, onName) }
}

@Composable
internal fun CollectionEditor(onClose: () -> Unit, onName: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val save = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun focusSave() {
        keyboard?.hide()
        save.requestFocus()
    }
    Column(Modifier.background(MeghColors.Surface, MeghShapes.Surface).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Collection name")
        BasicTextField(name, { name = it.replace("/", "").take(40) },
            Modifier.fillMaxWidth().background(Color.White).padding(12.dp).focusRequester(focus)
                .onPreviewKeyEvent {
                    if (it.key != Key.DirectionDown) false else {
                        if (it.type == KeyEventType.KeyDown) focusSave()
                        true
                    }
                },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusSave() }, onNext = { focusSave() }))
        MeghButton({
            if (name.isNotBlank()) {
                onName(name.trim())
                onClose()
            }
        }, Modifier.focusRequester(save)) { Text("Save collection") }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
fun SaveFilter(filter: LibraryFilter) {
    val store = LocalLibrary.current?.personal ?: return
    var naming by remember { mutableStateOf(false) }
    MeghButton({ naming = true }, size = ButtonSize.Small) { Text("Save smart collection") }
    var savedName by remember { mutableStateOf<String?>(null) }
    if (naming) CollectionName({ naming = false }) { name -> savedName = name }
    savedName?.let { name ->
        val years = listOf(Choice(0, "Use current filters")) + (java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) downTo 1900).map {
            Choice(it, "Also require release after $it")
        }
        OptionPanel(name, years, 0, { year ->
            store.edit { it.set("smart/$name", Json.encodeToString(filter.copy(afterYear = year.takeIf { it > 0 }))) }
        }, { savedName = null })
    }
}

@Composable
fun ManageTitle(title: Title, vm: AppViewModel, close: () -> Unit) {
    val data by vm.personal.data.collectAsState()
    val key = title.info.key
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        CollectionName(close) { name -> vm.personal.edit { it.set("list/Collection · $name/$key", "yes") } }
        return
    }
    val names = listOf("Watchlist", "Favorites", "Hidden") +
        data.keys("list/Collection · ").map { it.substringAfterLast("list/").substringBeforeLast("/") }.distinct()
    val choices = names.map { name ->
        val included = data["list/$name/$key"] != null
        Choice(name, if (name == "Hidden") {
            if (included) "Show in recommendations" else "Hide from recommendations"
        } else if (included) "Remove from $name" else "Add to $name")
    } + Choice("create", "New collection") + Choice("refresh", "Refresh movie or series details")
    OptionPanel(title.info.title, choices, choices.first().value, { name ->
        when (name) {
            "create" -> naming = true
            "refresh" -> vm.refreshTitle(title)
            else -> vm.personal.edit { current ->
                val item = "list/$name/$key"
                val changed = current.set(item, if (current[item] == null) "yes" else null)
                if (name == "Watchlist") changed.set("list/Watchlist history/$key", null) else changed
            }
        }
    }, { if (!naming) close() })
}

@Composable
fun LibrarySettings(accounts: List<String>) {
    val vm = LocalLibrary.current ?: return
    val primary by vm.personal.primary.collectAsState()
    val sync by vm.personal.status.collectAsState()
    val data by vm.personal.data.collectAsState()
    var panel by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyMap<String, String>()) }
    var exports by remember { mutableStateOf(emptyList<dev.megh.core.drive.DriveFile>()) }
    var source by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("Choose ratings.csv from Drive") }
    val scope = rememberCoroutineScope()
    fun load(block: suspend () -> Unit) {
        notice = "Reading ratings…"
        scope.launch {
            try { block() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                notice = "Import failed · Existing ratings kept"
            }
        }
    }
    SettingRow(R.drawable.ic_folder, "Primary Drive", primary ?: "Choose where to sync lists and back up all accounts’ progress", { panel = "owner" })
    if (primary != null) SettingRow(R.drawable.ic_tv, "Lists and combined progress backup", sync, { vm.personal.sync() })
    SettingRow(R.drawable.ic_person, "Import Letterboxd ratings", notice, { panel = "source" })
    val smart = data.keys("smart/").toList()
    if (smart.isNotEmpty()) SettingRow(R.drawable.ic_folder, "Remove smart collection", "Saved filters only", { panel = "smart" })
    val decoders = remember {
        runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
                .filterNot { it.isEncoder }.flatMap { it.supportedTypes.toList() }.filter { it.startsWith("video/") }
                .map { it.substringAfter("/") }.distinct().sorted().joinToString()
        }.getOrDefault("Unknown")
    }
    val av1 = remember { runCatching { androidx.media3.decoder.av1.Gav1Library.isAvailable() }.getOrDefault(false) }
    Text("System video decoders · $decoders")
    Text("AV1 software decoder · " + if (av1) "Available" else "Unavailable")
    when (panel) {
        "owner", "source" -> {
            val action = panel
            OptionPanel(if (action == "owner") "Primary Drive for all progress backups and lists" else "Find ratings.csv",
                accounts.map { Choice(it, it) }, primary ?: accounts.first(), { email ->
                    if (action == "owner") vm.personal.choose(email)
                    else load {
                        source = email
                        exports = withContext(Dispatchers.IO) {
                            vm.drive(email).listFiles("trashed = false and name = 'ratings.csv'", orderBy = "modifiedTime desc").files
                        }
                        notice = if (exports.isEmpty()) "No ratings.csv found" else "Choose an export"
                        if (exports.isNotEmpty()) panel = "exports"
                    }
                }, { if (panel == action) panel = "" })
        }
        "exports" -> OptionPanel("Letterboxd exports · $source", exports.map {
            Choice(it.id, it.name + " · " + it.modifiedTime.orEmpty() + " · " + it.id.takeLast(5))
        }, exports.first().id, { id ->
            load {
                val movies = vm.catalog.value.movies
                matches = withContext(Dispatchers.IO) {
                    require((exports.first { it.id == id }.sizeBytes ?: Long.MAX_VALUE) <= 8_000_000)
                    letterboxd(vm.drive(source).download(id).decodeToString(), movies)
                }
                notice = "${matches.size} exact matches · Other ratings unchanged"
                if (matches.isNotEmpty()) panel = "confirm"
            }
        }, { if (panel == "exports") panel = "" })
        "confirm" -> {
            val sample = vm.catalog.value.movies.filter { "rating/" + it.info.key in matches }.take(3).joinToString { it.info.title }
            OptionPanel("Import ${matches.size} ratings? $sample", listOf(Choice(false, "Cancel"), Choice(true, "Import matches")), false, { ok ->
                if (ok) {
                    val now = System.currentTimeMillis()
                    vm.personal.edit { old -> Personal(old.changes + matches.mapValues { Change(now, it.value) }) }
                    notice = "Imported ${matches.size} ratings"
                }
            }, { panel = "" })
        }
        "smart" -> OptionPanel("Remove saved filter", smart.map { Choice(it, it.removePrefix("smart/")) },
            smart.first(), { key -> vm.personal.edit { it.set(key, null) } }, { panel = "" })
    }
}
