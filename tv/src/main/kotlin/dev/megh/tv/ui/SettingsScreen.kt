package dev.megh.tv.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import dev.megh.tv.BuildConfig
import dev.megh.tv.R
import dev.megh.tv.settings.AppSettings
import dev.megh.tv.ui.theme.MeghColors

@Composable
fun SettingsScreen(
    accounts: List<String>,
    shownEmail: String?,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAddAccount: () -> Unit,
    onLicenses: () -> Unit,
    grabFocus: Boolean,
) {
    var menuFor by remember { mutableStateOf<String?>(null) }
    var showSubtitles by remember { mutableStateOf(false) }
    var backFromSubtitles by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val subtitlesRow = remember { FocusRequester() }
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    if (showSubtitles) {
        SubtitleSettingsScreen(onBack = { showSubtitles = false })
        return
    }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, top = 32.dp, end = 40.dp)) {
        Text("Settings", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(16.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
            modifier = Modifier.fillMaxWidth(0.7f),
        ) {
            val showingAll = shownEmail == AppViewModel.ALL
            if (accounts.size > 1) {
                item("all") {
                    SettingRow(
                        icon = R.drawable.ic_folder,
                        title = "All accounts",
                        subtitle = if (showingAll) "Showing every account as one library" else "Show every account as one library",
                        onClick = { onSelect(AppViewModel.ALL) },
                        modifier = Modifier.focusRequester(first),
                    )
                }
            }
            items(accounts, key = { it }) { email ->
                SettingRow(
                    icon = R.drawable.ic_person,
                    title = email,
                    subtitle = when {
                        email == shownEmail -> "Showing only this library"
                        showingAll -> "Part of All accounts"
                        else -> "Linked account"
                    },
                    onClick = { menuFor = email },
                    modifier = if (accounts.size == 1 && email == accounts.first()) Modifier.focusRequester(first) else Modifier,
                )
            }
            item("add") {
                SettingRow(
                    icon = R.drawable.ic_add,
                    title = "Add account",
                    subtitle = "Sign in with another Google account",
                    onClick = onAddAccount,
                    modifier = if (accounts.isEmpty()) Modifier.focusRequester(first) else Modifier,
                )
            }
            item("audio") {
                var audio by remember { mutableStateOf(settings.audioLanguage) }
                SettingRow(
                    icon = R.drawable.ic_subtitles,
                    title = "Audio language",
                    subtitle = audio?.let { "${java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH)} first, when a film has it" }
                        ?: "As each file has it",
                    onClick = {
                        val choices = AppSettings.AUDIO_LANGUAGES
                        audio = choices[(choices.indexOf(audio) + 1) % choices.size]
                        settings.audioLanguage = audio
                    },
                )
            }
            item("english") {
                var english by remember { mutableStateOf(settings.englishSubtitles) }
                val home = settings.audioLanguage ?: "te"
                val homeName = java.util.Locale(home).getDisplayLanguage(java.util.Locale.ENGLISH)
                SettingRow(
                    icon = R.drawable.ic_subtitles,
                    title = "English subtitles for other languages",
                    subtitle = if (english) "On · non-$homeName films and shows start with English subtitles" else "Off · subtitles only when you choose them",
                    onClick = {
                        english = !english
                        settings.englishSubtitles = english
                    },
                )
            }
            if (accounts.isNotEmpty()) item("sync") {
                // Accounts signed in before Megh asked for its hidden Drive folder can't sync until signed in again.
                val results = remember(accounts) { accounts.associateWith { dev.megh.tv.library.WatchSyncer.lastResult(context, it) } }
                val waiting = results.filterValues { it == dev.megh.tv.library.WatchSyncer.Result.NEEDS_SIGN_IN }.keys
                val synced = results.count { it.value == dev.megh.tv.library.WatchSyncer.Result.SYNCED }
                SettingRow(
                    icon = R.drawable.ic_tv,
                    title = "Watch history on every TV",
                    subtitle = when {
                        waiting.isNotEmpty() -> "To include " + waiting.joinToString { it.substringBefore('@') } + ", choose Add account and sign in with it again"
                        synced > 0 -> "On · Continue watching follows you to any TV signed in to the same account"
                        else -> "Checking…"
                    },
                    onClick = { if (waiting.isNotEmpty()) onAddAccount() },
                )
            }
            item("framerate") {
                var match by remember { mutableStateOf(settings.matchFrameRate) }
                SettingRow(
                    icon = R.drawable.ic_tv,
                    title = "Match frame rate",
                    subtitle = if (match) {
                        "On · smoother pans; the screen goes black for a moment when a video starts and ends"
                    } else {
                        "Off · videos start instantly"
                    },
                    onClick = {
                        match = !match
                        settings.matchFrameRate = match
                    },
                )
            }
            item("subtitles") {
                SettingRow(
                    icon = R.drawable.ic_subtitles,
                    title = "Subtitles",
                    subtitle = settings.subtitleStyle.let { "${it.size.label} · ${it.color.label} · ${it.background.label}" },
                    onClick = {
                        showSubtitles = true
                        backFromSubtitles = true
                    },
                    modifier = Modifier.focusRequester(subtitlesRow),
                )
            }
            item("licenses") {
                SettingRow(
                    icon = R.drawable.ic_info,
                    title = "About Megh",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} · Open-source licenses",
                    onClick = onLicenses,
                )
            }
        }
    }
    LaunchedEffect(grabFocus) {
        if (grabFocus) runCatching { (if (backFromSubtitles) subtitlesRow else first).requestFocus() }
    }

    menuFor?.let { email ->
        AccountDialog(
            email = email,
            isShown = email == shownEmail,
            onShow = { onSelect(email); menuFor = null },
            onRemove = { onRemove(email); menuFor = null },
            onDismiss = { menuFor = null },
        )
    }
}

@Composable
fun SettingRow(
    icon: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MeghColors.Surface,
            contentColor = MeghColors.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, size = 22.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                // Follows the row's colour: grey at rest, dark grey on white when focused.
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.65f))
            }
        }
    }
}

@Composable
private fun AccountDialog(
    email: String,
    isShown: Boolean,
    onShow: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            colors = SurfaceDefaults.colors(containerColor = MeghColors.Surface, contentColor = MeghColors.Text),
        ) {
            Column(Modifier.padding(24.dp).width(380.dp)) {
                Text(
                    if (confirming) "Remove this account?" else email,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (confirming) {
                        "Megh forgets $email and gives up its Drive access. Sign in again to add it back."
                    } else {
                        "Linked Google account"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MeghColors.TextMuted,
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        confirming -> {
                            MeghButton(onClick = onRemove, modifier = Modifier.focusRequester(focus)) { Text("Remove") }
                            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                        }
                        !isShown -> {
                            MeghButton(onClick = onShow, modifier = Modifier.focusRequester(focus)) { Text("Show this library") }
                            OutlinedButton(onClick = { confirming = true }) { Text("Remove account") }
                        }
                        else -> {
                            OutlinedButton(onClick = { confirming = true }, modifier = Modifier.focusRequester(focus)) { Text("Remove account") }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(confirming) { runCatching { focus.requestFocus() } }
}
