package dev.megh.tv.ui

import dev.megh.tv.ui.theme.MeghType
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.ImageLoader
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.core.media.Catalog
import dev.megh.core.media.FolderNode
import dev.megh.core.media.FolderTree
import dev.megh.core.media.WatchEntry
import dev.megh.core.tmdb.TmdbImages
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors
import androidx.compose.runtime.withFrameNanos

/**
 * Drive's own folders, like a file explorer: subfolders first, then what's
 * in this one. [folderId] null is the top level (My Drive, shared drives,
 * Shared with me). Recognised films show TMDb's picture and title, with the
 * file name underneath.
 */
@Composable
fun FolderBrowserScreen(
    tree: FolderTree,
    folderId: String?,
    catalog: Catalog,
    images: ImageLoader?,
    watch: Map<String, WatchEntry>,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (DriveFile, List<DriveFile>) -> Unit,
    onPlayAll: (List<DriveFile>) -> Unit,
    onSlideshow: (List<DriveFile>) -> Unit,
    grabFocus: Boolean,
) {
    val store = LocalLibrary.current?.personal
    val personal = currentPreferences()
    val folders = remember(tree, folderId, personal) {
        if (folderId == null) (personal.keys("pin/").mapNotNull { tree.node(it.removePrefix("pin/")) } + tree.roots).distinctBy { it.id }
        else tree.folders(folderId).sortedByDescending { personal["pin/" + it.id] != null }
    }
    val byDate = personal["sort/$folderId"] != null
    val files = remember(tree, folderId, byDate) {
        val inHere = folderId?.let(tree::files).orEmpty()
        if (byDate) inHere.sortedByDescending { it.createdTime ?: it.modifiedTime ?: "" } else inHere
    }
    val videos = files.filter { it.isVideo }
    val photos = remember(files) { PhotoActivity.availablePhotos(files) }
    val first = remember { FocusRequester() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 48.dp, top = 32.dp, end = 48.dp, bottom = 8.dp)) {
            if (folderId != null) {
                val size = tree.totalBytes(folderId)?.let { " \u00b7 " + dev.megh.core.drive.MediaLabels.bytes(it) }.orEmpty()
                Text("${tree.videoCount(folderId)} videos including subfolders$size", color = MeghColors.TextMuted)
            }
            val crumbs = folderId?.let(tree::path).orEmpty()
            Text(crumbs.lastOrNull()?.name ?: "Folders", style = MeghType.PageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (crumbs.size > 1) crumbs.dropLast(1).joinToString("  ›  ") { it.name } else summary(folders.size, files.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MeghColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(VideoCardWidth),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (folderId != null) {
                item(key = "actions", span = { GridItemSpan(maxLineSpan) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (videos.isNotEmpty()) {
                            MeghButton(onClick = { onPlayAll(videos) }, modifier = if (folders.isEmpty()) Modifier.focusRequester(first) else Modifier) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(R.drawable.ic_play, size = 18.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play ${videos.size} videos here")
                                }
                            }
                        }
                        if (photos.isNotEmpty()) {
                            MeghButton(onClick = { onSlideshow(photos) }, modifier = if (folders.isEmpty() && videos.isEmpty()) Modifier.focusRequester(first) else Modifier) {
                                Text("Slideshow")
                            }
                        }
                        MeghButton(
                            onClick = { store?.edit { it.set("sort/$folderId", if (byDate) null else "date") } },
                            modifier = if (folders.isEmpty() && videos.isEmpty() && photos.isEmpty()) Modifier.focusRequester(first) else Modifier,
                        ) { Text(if (byDate) "Sort: Newest first" else "Sort: A–Z") }
                        val pinned = personal["pin/$folderId"] != null
                        MeghButton({ store?.edit { it.set("pin/$folderId", if (pinned) null else "yes") } }) {
                            Text(if (pinned) "Unpin" else "Pin")
                        }
                    }
                }
            }
            items(folders, key = { "d:" + it.id }) { folder ->
                FolderCard(folder, tree, catalog, images, { onOpenFolder(folder.id) }, if (folder == folders.first()) Modifier.focusRequester(first) else Modifier)
            }
            items(files, key = { it.id }) { file ->
                FileCard(file, catalog, images, watch[file.id]?.takeIf { it.resumable }?.progress) { onOpenFile(file, files) }
            }
        }
    }
    LaunchedEffect(grabFocus, folders, files.isEmpty()) {
        // The grid may not be laid out on the first try.
        if (grabFocus) repeat(10) {
            withFrameNanos { }
            if (runCatching { first.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) return@LaunchedEffect
        }
    }
}

private fun summary(folders: Int, files: Int): String = listOfNotNull(
    folders.takeIf { it > 0 }?.let { "$it ${if (it == 1) "folder" else "folders"}" },
    files.takeIf { it > 0 }?.let { "$it ${if (it == 1) "file" else "files"}" },
).joinToString(" · ")

@Composable
private fun FolderCard(folder: FolderNode, tree: FolderTree, catalog: Catalog, images: ImageLoader?, onClick: () -> Unit, modifier: Modifier) {
    // A picture from inside, so folders are recognisable: a film's TMDb
    // picture first (Drive's own frames are often a censor certificate).
    val inside = remember(folder.id, tree) { tree.filesBelow(folder.id) }
    val backdrop = remember(inside, catalog) { inside.firstNotNullOfOrNull { catalog.infoOf(it)?.backdropPath }?.let(TmdbImages::backdrop) }
    // A video's frame over a photo: photos are often screenshots of private things.
    val bonusOnly = inside.isNotEmpty() && inside.all { it.id in catalog.bonusVideoIds }
    val cover = remember(inside, bonusOnly) {
        if (bonusOnly) null else inside.firstOrNull { it.isVideo && it.thumbnailLink != null }
            ?: inside.firstOrNull { it.thumbnailLink != null }
    }
    Tile(VideoCardWidth, VideoCardWidth * 9f / 16f, onClick, modifier, title = folder.name, subtitle = "${folder.count} ${if (folder.count == 1) "item" else "items"}") {
        Box(Modifier.fillMaxSize().background(MeghColors.Surface)) {
            if (backdrop != null) RemoteImage(backdrop, images, folder.name, Modifier.fillMaxSize())
            else if (bonusOnly) Icon(R.drawable.ic_movie, size = 32.dp, modifier = Modifier.align(Alignment.Center), tint = MeghColors.TextMuted)
            else if (cover != null) Thumbnail(cover, images, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to MeghColors.Scrim)))
            Icon(R.drawable.ic_folder, size = 22.dp, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp), tint = Color.White)
        }
    }
}

/** Every file the same 16:9 card: TMDb's picture for known films, Drive's otherwise. */
@Composable
private fun FileCard(file: DriveFile, catalog: Catalog, images: ImageLoader?, progress: Float?, onClick: () -> Unit) {
    val title = remember(catalog, file.id) { catalog.titleOf(file) }
    val info = title?.info
    val caption = info?.displayTitle ?: MediaLabels.title(file)
    if (title == null && file.id in catalog.bonusVideoIds) {
        WithCardMenu(CardTarget(caption, listOf(file))) {
            Tile(VideoCardWidth, VideoCardWidth * 9f / 16f, onClick, subtitle = fileKind(file)) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MeghColors.SurfaceHigh, MeghColors.Surface)))) {
                    Icon(R.drawable.ic_play, size = 16.dp, modifier = Modifier.padding(14.dp), tint = MeghColors.TextSecondary)
                    Text(caption, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                        style = MaterialTheme.typography.titleSmall, color = MeghColors.Text,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
                }
            }
        }
        return
    }
    WithCardMenu(CardTarget(caption, listOf(file), title)) { Tile(VideoCardWidth, VideoCardWidth * 9f / 16f, onClick, title = caption, subtitle = if (info != null) file.name else fileKind(file)) {
        Box(Modifier.fillMaxSize()) {
            val backdrop = TmdbImages.backdrop(info?.backdropPath)
            val poster = TmdbImages.poster(info?.posterPath)
            when {
                backdrop != null -> RemoteImage(backdrop, images, caption, Modifier.fillMaxSize())
                // A known film with only a poster: that, not Drive's frame (often the censor certificate).
                poster != null -> PosterOnBlack(poster, images, Modifier.fillMaxSize())
                file.isPdf -> Box(Modifier.fillMaxSize().background(MeghColors.Surface), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PDF", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(file.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp))
                    }
                }
                else -> Thumbnail(file, images, Modifier.fillMaxSize())
            }
            if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
        }
    } }
}

private fun fileKind(file: DriveFile): String = when {
    file.isVideo -> MediaLabels.videoDetails(file).ifEmpty { "Video" }
    file.isPdf -> "PDF"
    else -> MediaLabels.photoDetails(file).ifEmpty { "Photo" }
}
