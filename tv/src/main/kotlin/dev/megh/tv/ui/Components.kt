package dev.megh.tv.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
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
import androidx.compose.ui.unit.sp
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
import dev.megh.core.drive.VideoBadges
import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.MediaLabels
import dev.megh.tv.R
import dev.megh.tv.ui.theme.MeghColors
import dev.megh.tv.ui.theme.MeghShapes
import dev.megh.tv.ui.theme.MeghSpacing
import dev.megh.tv.ui.theme.MeghType
import dev.megh.tv.ui.theme.tabular

val VideoCardWidth = 200.dp
val PhotoCardWidth = 148.dp
/** Artwork corners; see [MeghShapes]. */
private val CardShape = MeghShapes.Card

/** Menus and pickers: a slightly translucent panel over the page. */
private val PanelShape = MeghShapes.Surface
private val PanelColor = MeghColors.Panel

/** Longest side asked of Drive for card thumbnails; sharp on a 4K stick, small to fetch. */
const val THUMB_PX = 640

/** Longest side for large backdrops. */
const val BACKDROP_PX = 960

@Composable
fun MeghLogo(modifier: Modifier = Modifier, markSize: Dp = 34.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_megh_mark), contentDescription = null, Modifier.size(markSize))
        Spacer(Modifier.width(markSize * 0.15f))
        Text("megh", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = dev.megh.tv.ui.theme.Sora, letterSpacing = (-0.2).sp, fontSize = MaterialTheme.typography.headlineSmall.fontSize * (markSize.value / 34f)))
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
    // Drive's links are signed and change on every listing: the newest one
    // for this file, kept apart from the library so a new link isn't a rebuild.
    val url = MediaLabels.sizedThumbnail(DriveImages.thumbnailLink(file), sizePx)
    if (url == null || images == null) {
        ThumbnailFallback(file.isVideo, modifier)
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Plain AsyncImage over the icon, not SubcomposeAsyncImage: a sub-tree per
    // card made scrolling rows stutter on the stick.
    // Keyed by file and size, not link: a new link for a picture already shown isn't a reload.
    val loaded = remember(file.id, sizePx) { androidx.compose.runtime.mutableStateOf(false) }
    Box(modifier) {
        if (!loaded.value) ThumbnailFallback(file.isVideo, Modifier.fillMaxSize())
        AsyncImage(
            model = remember(url, file.account) { DriveImages.request(context, url, file, sizePx) },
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
        focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.dp, MeghColors.Focus), shape = CardShape),
    )

/** Holds the last tile clicked, so Back can return focus to it. */
class ReturnFocus {
    var lastClicked: FocusRequester? = null
}

val LocalReturnFocus = compositionLocalOf { ReturnFocus() }

/** What holding Select on a card opens; cards provide it around themselves. Null: no menu. */
val LocalCardMenu = compositionLocalOf<(() -> Unit)?> { null }

/** What a card's menu is about: a film or show, or just files. */
data class CardTarget(
    val label: String,
    val files: List<DriveFile>,
    val title: dev.megh.core.media.Title? = null,
)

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
    onManage: (() -> Unit)? = null,
    title: String,
    watched: Boolean,
    inProgress: Boolean,
    onWatched: ((Boolean) -> Unit)?,
    onRemoveFromContinue: (() -> Unit)?,
    onShowInFolder: (() -> Unit)?,
    onWrongMatch: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = PanelShape,
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = PanelColor, contentColor = MeghColors.Text),
        ) {
            Column(Modifier.padding(28.dp).width(440.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                if (onWatched != null) MeghButton(onClick = { onWatched(!watched); onDismiss() }, modifier = Modifier.fillMaxWidth().focusRequester(first)) {
                    Text(if (watched) "Mark as unwatched" else "Mark as watched")
                }
                if (onManage != null) MeghButton({ onDismiss(); onManage() }, Modifier.fillMaxWidth()) { Text("Lists & details") }
                if (inProgress && onRemoveFromContinue != null) {
                    MeghButton(onClick = { onRemoveFromContinue(); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Remove from Continue watching") }
                }
                if (onShowInFolder != null) {
                    MeghButton(onClick = { onDismiss(); onShowInFolder() }, modifier = Modifier.fillMaxWidth()
                        .then(if (onWatched == null) Modifier.focusRequester(first) else Modifier)) { Text("Show in folder") }
                }
                if (onWrongMatch != null) {
                    MeghButton(onClick = { onDismiss(); onWrongMatch() }, modifier = Modifier.fillMaxWidth()) { Text("Wrong match?") }
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
internal fun VersionMenu(
    title: String, files: List<DriveFile>, currentId: String,
    onDismiss: () -> Unit, onSelect: (DriveFile) -> Unit,
) {
    val selected = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.width(640.dp).heightIn(max = 450.dp),
            shape = PanelShape,
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = PanelColor, contentColor = MeghColors.Text),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val list = androidx.compose.foundation.lazy.rememberLazyListState(
                    initialFirstVisibleItemIndex = files.indexOfFirst { it.id == currentId }.coerceAtLeast(0),
                )
                androidx.compose.foundation.lazy.LazyColumn(
                    state = list,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(files.size, key = { files[it].id }) { index ->
                        val file = files[index]
                        val checked = file.id == currentId
                        val details = listOfNotNull(VideoBadges.codec(file)) + VideoBadges.of(file) +
                            listOfNotNull(file.sizeBytes?.let(MediaLabels::bytes))
                        ListRow(
                            onClick = { onSelect(file) },
                            title = details.joinToString(" · ").ifEmpty { MediaLabels.videoDetails(file).ifBlank { file.name } },
                            subtitle = file.account,
                            checked = checked,
                            modifier = if (checked) Modifier.focusRequester(selected) else Modifier,
                            wrapText = true,
                            onPanel = false,
                        )
                    }
                }
            }
        }
        androidx.compose.runtime.LaunchedEffect(currentId) {
            // Wait for the dialog to lay out the lazy rows before moving D-pad focus.
            androidx.compose.runtime.withFrameNanos { }
            selected.requestFocus()
        }
    }
}

/** How far a row's cards start from the page edge (inside the content area). */
val RowStart = 48.dp

/**
 * Room around a focused card for its lift and ring, inside the row's clip.
 * A card grows by 5% of its width on each side (scale 1.1) plus the 3 dp
 * ring: 15 dp for a 240 dp Continue watching card. 10 dp cut the ring off.
 * At most the gap between cards (16 dp), or the previous card shows as a sliver.
 */
private val RowLiftRoom = 16.dp

/**
 * A row of cards, Netflix-style: the focused card sits at the row's left edge,
 * and cards before it are cut off cleanly there, not left as a sliver.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CardRow(
    modifier: Modifier = Modifier,
    state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    spacing: Dp = 16.dp,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val liftPx = with(androidx.compose.ui.platform.LocalDensity.current) { RowLiftRoom.toPx() }
    val pin = remember(liftPx) { PinToStart(liftPx) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pin) {
        androidx.compose.foundation.lazy.LazyRow(
            // Lazy rows clip to their bounds: starting them here is what hides the previous card.
            modifier = modifier.padding(start = RowStart - RowLiftRoom),
            state = state,
            contentPadding = PaddingValues(start = RowLiftRoom, end = RowStart, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/**
 * Scrolls only what's needed to bring something fully into view, and nothing
 * when it already is: the TV default keeps focus mid-screen, which cut page
 * headings and logos off the top of pages that fit.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
object OnlyWhenNeeded : androidx.compose.foundation.gestures.BringIntoViewSpec {
    // Already fully in view: stay. Otherwise bring it to the top, as Netflix moves rows up.
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (offset >= 0 && offset + size <= containerSize) 0f else offset
}

/** Scrolls so the focused card starts at the row's start. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class PinToStart(private val startPx: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - startPx
}

/**
 * "Marked as watched · Undo": a rounded bar at the bottom for a few seconds
 * after a change that can be taken back. Undo takes focus so one press
 * reverses it; Back or waiting puts it away.
 */
@Composable
fun UndoBar(label: String, onUndo: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val undo = remember { FocusRequester() }
    Row(
        modifier
            .clip(PanelShape)
            .background(PanelColor)
            .border(1.dp, MeghColors.PanelEdge, PanelShape)
            .padding(start = 28.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            .onKeyEvent { e ->
                val back = e.key == Key.Back && e.type == KeyEventType.KeyUp
                if (back) onDismiss()
                back
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        MeghButton(onClick = onUndo, modifier = Modifier.focusRequester(undo)) { Text("Undo") }
    }
    androidx.compose.runtime.LaunchedEffect(label) {
        repeat(5) {
            if (runCatching { undo.requestFocus() }.isSuccess) return@repeat
            kotlinx.coroutines.delay(50)
        }
        kotlinx.coroutines.delay(8_000)
        onDismiss()
    }
}

/** One choice in an [OptionPanel]: its value, what it says, and how many titles it has. */
data class Choice<T>(val value: T, val label: String, val count: Int? = null)

/**
 * A list to pick from with one press, as Netflix's Genres menu: opens on the
 * current choice, shows how many titles each has, closes on a pick or Back.
 */
@Composable
fun <T> OptionPanel(title: String, choices: List<Choice<T>>, selected: T, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    val current = remember { FocusRequester() }
    val list = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = (choices.indexOfFirst { it.value == selected } - 3).coerceAtLeast(0),
    )
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = PanelShape,
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = PanelColor, contentColor = MeghColors.Text),
        ) {
            Column(Modifier.padding(vertical = 28.dp).width(480.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp))
                Spacer(Modifier.height(12.dp))
                androidx.compose.foundation.lazy.LazyColumn(
                    state = list,
                    modifier = Modifier.heightIn(max = 400.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(choices.size) { i ->
                        val choice = choices[i]
                        val isSelected = choice.value == selected
                        ListRow(
                            onClick = { onPick(choice.value); onDismiss() },
                            modifier = if (isSelected) Modifier.focusRequester(current) else Modifier,
                            title = choice.label, checked = isSelected,
                            trailing = choice.count?.toString(),
                        )
                    }
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // The list may need a frame to lay out the chosen row.
        repeat(5) {
            if (runCatching { current.requestFocus() }.isSuccess) return@LaunchedEffect
            kotlinx.coroutines.delay(50)
        }
    }
}

/**
 * Room between a card and its caption. Cards don't grow in focus (a ring
 * marks it), so this is the same for every card.
 */
@Suppress("UNUSED_PARAMETER")
fun captionGap(cardHeight: Dp): Dp = 8.dp

/** An artwork tile: a white ring in focus, as every card in Megh, with an optional caption below. */
@Composable
fun Tile(
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    /** Every focus change, for cards that show something only while focused. */
    onFocusChange: (Boolean) -> Unit = {},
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
                .onFocusChanged {
                    if (it.isFocused) onFocused()
                    onFocusChange(it.isFocused)
                }
                .onKeyEvent { event ->
                    val open = menu != null && event.key == Key.Menu && event.type == KeyEventType.KeyUp
                    if (open) {
                        returnFocus.lastClicked = self
                        menu!!.invoke()
                    }
                    open
                },
            shape = ClickableSurfaceDefaults.shape(CardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            border = focusBorder,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = MeghColors.Surface,
                focusedContainerColor = MeghColors.Surface,
            ),
        ) { image() }
        val lift = captionGap(height)
        if (title != null) {
            Spacer(Modifier.height(lift))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (subtitle != null) {
            if (title == null) Spacer(Modifier.height(lift))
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

/**
 * What a file is, as small outlined chips ("4K", "Atmos", "Telugu"), like
 * Netflix's "HD" and "5.1": one line, never wrapping under the buttons.
 */
@Composable
fun Badges(labels: List<String>, modifier: Modifier = Modifier) {
    if (labels.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { label ->
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MeghColors.TextMuted,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .border(1.dp, MeghColors.Hairline, MeghShapes.Badge)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

/** A thin watched-so-far bar along the bottom of a card. */
@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).background(MeghColors.Track)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(MeghColors.Fill))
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

/** Primary is Play: near-white at rest. Secondary is everything else: translucent grey. */
enum class ButtonVariant { Primary, Secondary }

/** Large: a title page's stacked buttons. Medium: the default. Small: filter pills and page tools. */
enum class ButtonSize(val height: Dp, val padding: Dp) { Large(44.dp, 22.dp), Medium(40.dp, 20.dp), Small(32.dp, 14.dp) }

/**
 * Megh's one button, as on Netflix and Apple TV: a pill, translucent grey at
 * rest, white with black text in
 * focus and a small lift. Every button in the app is this one, so none is
 * ever square on one screen and round on the next.
 */
@Composable
fun MeghButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Secondary,
    size: ButtonSize = ButtonSize.Medium,
    /** Where the content sits when the button is wider than it (a fixed-width stack): centred by default. */
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    // Like cards, a button that opens a page gets focus back when it closes.
    val self = remember { FocusRequester() }
    val returnFocus = LocalReturnFocus.current
    val primary = variant == ButtonVariant.Primary
    Surface(
        onClick = {
            returnFocus.lastClicked = self
            onClick()
        },
        modifier = modifier.focusRequester(self),
        shape = ClickableSurfaceDefaults.shape(MeghShapes.Pill),
        // White fill is the focus; a small lift, no halo (a glow reads as cheap on a TV).
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) MeghColors.ButtonPrimary else MeghColors.Button,
            contentColor = if (primary) Color.White else MeghColors.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Box(
            Modifier.heightIn(min = size.height).padding(horizontal = size.padding, vertical = 6.dp),
            contentAlignment = contentAlignment,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.tv.material3.LocalTextStyle provides
                    if (size == ButtonSize.Small) MaterialTheme.typography.labelMedium
                    else MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
            ) { content() }
        }
    }
}

/**
 * Megh's one list row: Settings, menus, the player's track lists, wrong-match
 * results. A [MeghShapes.Surface] that turns white with black text in focus.
 * [checked] reserves a check column so every label starts at the same place.
 */
@Composable
fun ListRow(
    onClick: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    /** Null: no check column. True or false: a column, with the check when true. */
    checked: Boolean? = null,
    trailing: String? = null,
    /** Rows on a floating panel have no fill at rest; rows on a page sit on a grey surface. */
    onPanel: Boolean = true,
    muted: Boolean = false,
    wrapText: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { if (checked != null) selected = checked },
        shape = ClickableSurfaceDefaults.shape(MeghShapes.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (onPanel) Color.Transparent else MeghColors.Surface,
            contentColor = if (onPanel) MeghColors.PanelText else MeghColors.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = if (subtitle != null) 10.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (checked != null) Box(Modifier.width(28.dp)) { if (checked) Icon(R.drawable.ic_check, 18.dp) }
            if (icon != null) {
                Icon(icon, size = 22.dp)
                Spacer(Modifier.width(14.dp))
            }
            leading?.let { it(); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    maxLines = if (wrapText) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                    color = if (muted) LocalContentColor.current.copy(alpha = 0.7f) else LocalContentColor.current,
                )
                // Follows the row's colour: grey at rest, dark grey on white when focused.
                if (subtitle != null) Text(
                    subtitle, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.7f),
                    maxLines = if (wrapText) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) Text(
                trailing, style = MaterialTheme.typography.labelLarge.tabular(),
                color = LocalContentColor.current.copy(alpha = 0.75f), maxLines = 1,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** A row or section heading: "Continue watching", "Cast", "Seasons". */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MeghType.SectionTitle, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A page's name, with an optional quiet line under it ("658 films · A–Z"). */
@Composable
fun PageHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = MeghSpacing.Page, end = MeghSpacing.Page)) {
        Text(title, style = MeghType.PageTitle, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = MeghType.Body, color = MeghColors.TextMuted, maxLines = 1)
    }
}

/**
 * A label with a drawn icon before or after it ("▶ Play", "Genres ⌄"): icons
 * are vectors in the content colour, never text glyphs, so they follow focus.
 */
@Composable
fun IconText(
    text: String,
    @DrawableRes leading: Int? = null,
    @DrawableRes trailing: Int? = null,
    iconSize: Dp = 18.dp,
    modifier: Modifier = Modifier,
) {
    // Not a Row with weight: in a scrolling row (unbounded width) a weighted
    // label is measured at zero and vanishes. Icons first, the label gets the rest.
    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = {
            if (leading != null) Icon(leading, iconSize)
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) Icon(trailing, iconSize)
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val lead = if (leading != null) measurables.first().measure(loose) else null
        val trail = if (trailing != null) measurables.last().measure(loose) else null
        val label = measurables[if (leading != null) 1 else 0]
        val gapLead = if (lead != null) 8.dp.roundToPx() else 0
        val gapTrail = if (trail != null) 6.dp.roundToPx() else 0
        val icons = (lead?.width ?: 0) + gapLead + (trail?.width ?: 0) + gapTrail
        val labelMax = if (constraints.hasBoundedWidth) (constraints.maxWidth - icons).coerceAtLeast(0) else Int.MAX_VALUE
        val text = label.measure(loose.copy(maxWidth = labelMax))
        val width = (icons + text.width).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = maxOf(text.height, lead?.height ?: 0, trail?.height ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            var x = 0
            if (lead != null) { lead.place(x, (height - lead.height) / 2); x += lead.width + gapLead }
            text.place(x, (height - text.height) / 2); x += text.width
            if (trail != null) trail.place(x + gapTrail, (height - trail.height) / 2)
        }
    }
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
