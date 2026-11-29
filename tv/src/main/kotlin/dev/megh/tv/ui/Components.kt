package dev.megh.tv.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.ImageLoader
import coil.compose.AsyncImage
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors

val VideoCardWidth = 200.dp
val PhotoCardWidth = 148.dp
private val CardShape = RoundedCornerShape(10.dp)

/** Longest side asked of Drive for card thumbnails; sharp on a 4K stick, small to fetch. */
const val THUMB_PX = 640

/** Longest side for large backdrops. */
const val BACKDROP_PX = 960

@Composable
fun MeghLogo(modifier: Modifier = Modifier, markSize: Dp = 34.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_megh_mark), contentDescription = null, Modifier.size(markSize))
        Spacer(Modifier.width(markSize * 0.15f))
        Text("megh", style = MaterialTheme.typography.headlineSmall.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize * (markSize.value / 34f)))
    }
}

/** A Drive thumbnail, or an icon while loading and when Drive has none (many MKVs). */
@Composable
fun Thumbnail(
    file: DriveFile,
    images: ImageLoader?,
    modifier: Modifier = Modifier,
    sizePx: Int = THUMB_PX,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val url = MediaLabels.sizedThumbnail(file, sizePx)
    if (url == null || images == null) {
        ThumbnailFallback(file.isVideo, modifier)
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Plain AsyncImage over the icon, not SubcomposeAsyncImage: a sub-tree per
    // card made scrolling rows stutter on the stick.
    val loaded = remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    Box(modifier) {
        if (!loaded.value) ThumbnailFallback(file.isVideo, Modifier.fillMaxSize())
        AsyncImage(
            model = remember(url, file.account) { DriveImages.request(context, url, file) },
            imageLoader = images,
            contentDescription = null,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded.value = true },
        )
    }
}

@Composable
private fun ThumbnailFallback(isVideo: Boolean, modifier: Modifier) {
    Box(modifier.background(MeghColors.Surface), contentAlignment = Alignment.Center) {
        Icon(if (isVideo) R.drawable.ic_movie else R.drawable.ic_photo, size = 28.dp)
    }
}

@Composable
fun Icon(@DrawableRes icon: Int, size: Dp = 24.dp, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Image(painterResource(icon), contentDescription = null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

private val focusBorder
    @Composable get() = ClickableSurfaceDefaults.border(
        focusedBorder = Border(androidx.compose.foundation.BorderStroke(2.dp, MeghColors.Focus), shape = CardShape),
    )

/** Holds the last tile clicked, so Back can return focus to it. */
class ReturnFocus {
    var lastClicked: FocusRequester? = null
}

val LocalReturnFocus = compositionLocalOf { ReturnFocus() }

/** What holding Select on a card opens; cards provide it around themselves. Null: no menu. */
val LocalCardMenu = compositionLocalOf<(() -> Unit)?> { null }

/** What a card's menu is about: a film or show, or just files. */
data class CardTarget(val label: String, val files: List<DriveFile>, val title: dev.megh.core.media.Title? = null)

/** Opens the menu for a card; the app provides it. */
val LocalCardOpener = compositionLocalOf<((CardTarget) -> Unit)?> { null }

/** Gives the card(s) in [content] a menu about [target]. */
@Composable
fun WithCardMenu(target: CardTarget, content: @Composable () -> Unit) {
    val opener = LocalCardOpener.current
    androidx.compose.runtime.CompositionLocalProvider(LocalCardMenu provides opener?.let { { it(target) } }, content = content)
}

/**
 * A card's options: watched or not, off Continue watching, its folder, and
 * "Wrong match?". [watched] decides which way the first option goes.
 */
@Composable
fun CardMenu(
    title: String,
    watched: Boolean,
    inProgress: Boolean,
    onWatched: (Boolean) -> Unit,
    onRemoveFromContinue: (() -> Unit)?,
    onShowInFolder: (() -> Unit)?,
    onWrongMatch: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = androidx.tv.material3.SurfaceDefaults.shape,
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = MeghColors.Surface, contentColor = MeghColors.Text),
        ) {
            Column(Modifier.padding(24.dp).width(380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                MeghButton(onClick = { onWatched(!watched); onDismiss() }, modifier = Modifier.fillMaxWidth().focusRequester(first)) {
                    Text(if (watched) "Mark as unwatched" else "Mark as watched")
                }
                if (inProgress && onRemoveFromContinue != null) {
                    MeghButton(onClick = { onRemoveFromContinue(); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Remove from Continue watching") }
                }
                if (onShowInFolder != null) {
                    MeghButton(onClick = { onDismiss(); onShowInFolder() }, modifier = Modifier.fillMaxWidth()) { Text("Show in folder") }
                }
                if (onWrongMatch != null) {
                    MeghButton(onClick = { onDismiss(); onWrongMatch() }, modifier = Modifier.fillMaxWidth()) { Text("Wrong match?") }
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

/** A rounded image tile that lifts on focus, with an optional caption below. */
@Composable
fun Tile(
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    image: @Composable () -> Unit,
) {
    val self = remember { FocusRequester() }
    val returnFocus = LocalReturnFocus.current
    // Hold Select, or press Menu, for the card's options (see CardMenu).
    val menu = LocalCardMenu.current
    Column(modifier.width(width)) {
        Surface(
            onClick = {
                returnFocus.lastClicked = self
                onClick()
            },
            onLongClick = menu?.let { { returnFocus.lastClicked = self; it() } },
            modifier = Modifier
                .focusRequester(self)
                .width(width)
                .height(height)
                .onFocusChanged { if (it.isFocused) onFocused() }
                .onKeyEvent { event ->
                    val open = menu != null && event.key == Key.Menu && event.type == KeyEventType.KeyUp
                    if (open) {
                        returnFocus.lastClicked = self
                        menu!!.invoke()
                    }
                    open
                },
            shape = ClickableSurfaceDefaults.shape(CardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            border = focusBorder,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = MeghColors.Surface,
                focusedContainerColor = MeghColors.Surface,
            ),
        ) { image() }
        if (title != null) {
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun MediaTile(
    file: DriveFile,
    images: ImageLoader?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    /** How far through it is, for Continue watching; null hides the bar. */
    progress: Float? = null,
) {
    val width = if (file.isVideo) VideoCardWidth else PhotoCardWidth
    val height = if (file.isVideo) VideoCardWidth * 9f / 16f else PhotoCardWidth * 3f / 4f
    WithCardMenu(CardTarget(MediaLabels.title(file), listOf(file))) { Tile(
        width = width,
        height = height,
        onClick = onClick,
        modifier = modifier,
        title = MediaLabels.title(file),
        onFocused = onFocused,
    ) {
        Box(Modifier.fillMaxSize()) {
            Thumbnail(file, images, Modifier.fillMaxSize())
            if (progress != null) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
        }
    } }
}

/** A thin watched-so-far bar along the bottom of a card. */
@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(MeghColors.Indigo))
    }
}

/** Placeholder rows while the very first library load runs. */
@Composable
fun SkeletonRow(cards: Int = 4, width: Dp = VideoCardWidth, height: Dp = VideoCardWidth * 9f / 16f) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(cards) {
            Box(Modifier.width(width).height(height).clip(CardShape).background(MeghColors.Surface))
        }
    }
}

/** Buttons as on Netflix: translucent grey at rest, white with black text when focused. */
@Composable
fun MeghButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // Like cards, a button that opens a page gets focus back when it closes.
    val self = remember { FocusRequester() }
    val returnFocus = LocalReturnFocus.current
    Button(
        onClick = {
            returnFocus.lastClicked = self
            onClick()
        },
        modifier = modifier.focusRequester(self),
        shape = ButtonDefaults.shape(RoundedCornerShape(6.dp)),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
        colors = ButtonDefaults.colors(
            containerColor = MeghColors.Button,
            contentColor = MeghColors.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) { content() }
}

/** A calm full-screen message with one thing to do. */
@Composable
fun MessageScreen(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
    focus: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MeghLogo(markSize = 56.dp)
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MeghColors.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.6f),
        )
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            MeghButton(onClick = onAction, modifier = focus) { Text(action) }
        }
    }
}

/** One-line banner above the content, e.g. "offline, showing your saved library". */
@Composable
fun NoticeBar(title: String, message: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MeghColors.Surface)
            .border(1.dp, MeghColors.SurfaceHigh, CardShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (action != null) {
            Spacer(Modifier.width(16.dp))
            MeghButton(onClick = onAction) { Text(action) }
        }
    }
}
