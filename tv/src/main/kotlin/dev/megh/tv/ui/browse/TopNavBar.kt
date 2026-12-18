package dev.megh.tv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.megh.tv.R
import dev.megh.tv.ui.*
import dev.megh.tv.ui.theme.MeghColors

/** Lazy content may attach a frame after the shell, especially on a cold launch. */
internal suspend fun FocusRequester.focusWhenPlaced() {
    repeat(10) {
        withFrameNanos { }
        if (requestFocus(FocusDirection.Enter)) return
    }
}

/**
 * Netflix's TV bar: profile at the left, Search as an icon, then the
 * destinations, the current one a white pill. No wordmark: the pictures are the brand.
 * [account] is the signed-in email or "All accounts": only its initial shows.
 */
@Composable
internal fun TopNavBar(
    tabs: List<String>, current: String, account: String, selected: FocusRequester,
    onFocus: (Boolean) -> Unit,
    /** The avatar: accounts and settings, as a Netflix profile opens them. Null: a plain mark. */
    onAccount: (() -> Unit)? = null,
    /** In Settings: no tab is current, the avatar is, and Up lands on it. */
    accountCurrent: Boolean = false,
    onSelect: (String) -> Unit,
) {
    var barFocused by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(64.dp)
            .background(Brush.verticalGradient(listOf(MeghColors.Band, Color.Transparent)))
            .onFocusChanged { barFocused = it.hasFocus; onFocus(it.hasFocus) }
            // Up into the bar lands on the current tab, not whichever item is nearest (the avatar).
            .focusProperties { onEnter = { selected.requestFocus() } }
            .focusGroup(),
    ) {
        var avatarFocused by remember { mutableStateOf(false) }
        if (avatarFocused) Text("Settings", color = Color.White, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = RowStart + 44.dp))
        Avatar(
            account, onAccount,
            Modifier.align(Alignment.CenterStart).padding(start = RowStart).onFocusChanged { avatarFocused = it.isFocused }
                .then(if (accountCurrent) Modifier.focusRequester(selected) else Modifier),
            current = accountCurrent && !barFocused,
        )
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { label ->
                NavItem(
                    label = label,
                    current = label == current,
                    barFocused = barFocused,
                    onClick = { onSelect(label) },
                    modifier = if (current == label) Modifier.focusRequester(selected) else Modifier,
                )
            }
        }
    }
}

/**
 * A round initial, the way a profile shows on Netflix; never the whole address.
 * Pressed, it opens accounts and settings; a white ring in focus.
 */
@Composable
private fun Avatar(account: String, onClick: (() -> Unit)?, modifier: Modifier, current: Boolean = false) {
    if (onClick == null) return Box(modifier.size(32.dp).clip(CircleShape).background(MeghColors.Disc), Alignment.Center) { AvatarFace(account) }
    // Current (in Settings), the same white ring as in focus: it is where you are.
    val ring = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), inset = 3.dp, shape = CircleShape)
    Surface(
        onClick = onClick,
        modifier = modifier.size(34.dp).semantics { contentDescription = "Accounts and settings" },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MeghColors.Disc, focusedContainerColor = MeghColors.Disc,
            contentColor = Color.White, focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (current) ring else androidx.tv.material3.Border.None,
            focusedBorder = ring,
        ),
    ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AvatarFace(account) } }
}

@Composable
private fun AvatarFace(account: String) {
    val all = account.isBlank() || account.equals("All accounts", ignoreCase = true)
    run {
        if (all) {
            // Two people: the combined library of every linked account.
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White))
                Box(Modifier.size(14.dp).clip(CircleShape).background(MeghColors.TextMuted))
            }
        } else {
            Text(
                account.trim().first().uppercaseChar().toString(),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun NavItem(label: String, current: Boolean, barFocused: Boolean, onClick: () -> Unit, modifier: Modifier) {
    // The current tab is the white pill until focus comes into the bar; then the focused one is.
    val resting = when {
        current && !barFocused -> Color.White
        current -> MeghColors.Button
        else -> Color.Transparent
    }
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            if (label == "Search") contentDescription = label
            selected = current
        },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = resting,
            contentColor = if (current && !barFocused) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Box(Modifier.height(36.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            if (label == "Search") {
                Icon(R.drawable.ic_search, size = 20.dp, tint = LocalContentColor.current)
            } else {
                Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }
}
