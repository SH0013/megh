package dev.megh.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.megh.companion.R
import dev.megh.companion.nsd.DiscoveredTv
import dev.megh.companion.nsd.TvAddress
import dev.megh.companion.nsd.TvDiscovery

private val PageModifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp, vertical = 24.dp)

@Composable
private fun Logo(markSize: Int = 40) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_megh_mark), contentDescription = null, Modifier.size(markSize.dp))
        Spacer(Modifier.width((markSize * 0.15f).dp))
        Text("megh", style = MaterialTheme.typography.titleLarge.copy(fontSize = (markSize * 0.62f).sp))
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, busy: Boolean = false, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(14.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MeghColors.Text)
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun Problem(text: String?) {
    if (text == null) return
    Spacer(Modifier.height(12.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

@Composable
fun WelcomeScreen(notice: String?, onSignIn: () -> Unit, onLicenses: () -> Unit) {
    Column(PageModifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Logo(markSize = 92)
        Spacer(Modifier.height(32.dp))
        Text("Your Drive, on your TV", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            "Sign in once, connect your TV, and your videos and photos are there. No server to set up.",
            style = MaterialTheme.typography.bodyLarge,
            color = MeghColors.TextMuted,
            textAlign = TextAlign.Center,
        )
        if (notice != null) {
            Spacer(Modifier.height(20.dp))
            Text(
                notice,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MeghColors.Surface)
                    .padding(14.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton("Sign in with Google", onSignIn)
        Spacer(Modifier.height(10.dp))
        Text(
            "Megh only reads your Drive. It can't change or delete anything.",
            style = MaterialTheme.typography.bodySmall,
            color = MeghColors.TextMuted,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onLicenses) { Text("Open-source licenses", style = MaterialTheme.typography.bodySmall, color = MeghColors.TextMuted) }
    }
}

@Composable
fun ConnectScreen(email: String, onTv: (DiscoveredTv) -> Unit) {
    val context = LocalContext.current
    val tvs = remember { mutableStateListOf<DiscoveredTv>() }
    var showAddress by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val discovery = TvDiscovery(context)
        discovery.start(object : TvDiscovery.Listener {
            override fun onTvFound(tv: DiscoveredTv) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (tvs.none { it.name == tv.name }) tvs += tv
                }
            }

            override fun onTvLost(name: String) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { tvs.removeAll { it.name == name } }
            }

            override fun onError(message: String) = Unit
        })
        onDispose { runCatching { discovery.stop() } }
    }

    Column(PageModifier.verticalScroll(rememberScrollState())) {
        Logo(markSize = 32)
        Spacer(Modifier.height(32.dp))
        Text("Connect your TV", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("Signed in as $email", style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
        Spacer(Modifier.height(28.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MeghColors.Surface)
                .padding(18.dp),
        ) {
            Text("Scan the code on your TV", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Open Megh on the TV, then point your phone's camera at the code on screen.",
                style = MaterialTheme.typography.bodyMedium,
                color = MeghColors.TextMuted,
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            if (tvs.isEmpty()) "Looking for TVs on this Wi-Fi…" else "TVs on this Wi-Fi",
            style = MaterialTheme.typography.bodyMedium,
            color = MeghColors.TextMuted,
        )
        Spacer(Modifier.height(8.dp))
        tvs.forEach { tv ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MeghColors.Surface)
                    .clickable { onTv(tv) }
                    .padding(16.dp),
            ) { Text(tv.name, style = MaterialTheme.typography.titleMedium) }
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { showAddress = true }) { Text("TV not listed? Enter its address", color = MeghColors.Lilac) }
    }

    if (showAddress) AddressDialog(onDismiss = { showAddress = false }, onTv = { showAddress = false; onTv(it) })
}

@Composable
private fun AddressDialog(onDismiss: () -> Unit, onTv: (DiscoveredTv) -> Unit) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MeghColors.Surface,
        title = { Text("Enter TV address", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text("It's on the TV's pairing screen.", style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; invalid = false },
                    singleLine = true,
                    placeholder = { Text("192.168.1.20:35608") },
                    isError = invalid,
                    supportingText = if (invalid) ({ Text("Enter it like 192.168.1.20:35608") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val tv = TvAddress.parseManual(text)
                if (tv == null) invalid = true else onTv(tv)
            }) { Text("Connect", color = MeghColors.Lilac) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = MeghColors.TextMuted) } },
    )
}

/** After a QR scan: one tap. Links can come from anywhere, so this is never skipped. */
@Composable
fun ConfirmScanScreen(step: Step.ConfirmScan, email: String, onConnect: () -> Unit, onCancel: () -> Unit) {
    Column(PageModifier) {
        Logo(markSize = 32)
        Spacer(Modifier.height(32.dp))
        Text("Connect this TV?", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            "The TV at ${step.link.host} will be able to read the Google Drive of $email.",
            style = MaterialTheme.typography.bodyLarge,
            color = MeghColors.TextMuted,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Only continue if you just scanned the code on your own TV.",
            style = MaterialTheme.typography.bodyMedium,
            color = MeghColors.TextMuted,
        )
        Problem(step.problem)
        Spacer(Modifier.weight(1f))
        PrimaryButton("Connect", onConnect, busy = step.busy)
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Not now", color = MeghColors.TextMuted) }
    }
}

/** Picked from the list or typed: compare the certificate, enter the code. */
@Composable
fun ConfirmManualScreen(step: Step.ConfirmManual, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
    var code by remember { mutableStateOf("") }
    Column(PageModifier.verticalScroll(rememberScrollState())) {
        Logo(markSize = 32)
        Spacer(Modifier.height(32.dp))
        Text("Check it's your TV", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(step.tv.name, style = MaterialTheme.typography.bodyMedium, color = MeghColors.TextMuted)
        Spacer(Modifier.height(20.dp))
        Text("This should match the certificate shown on the TV:", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MeghColors.Surface)
                .padding(14.dp),
        ) {
            if (step.fingerprint != null) {
                Text(step.fingerprint, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp)
            } else if (step.problem == null) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MeghColors.Lilac)
            }
        }
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter(Char::isDigit).take(6) },
            label = { Text("6-digit code from the TV") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Problem(step.problem)
        Spacer(Modifier.height(24.dp))
        PrimaryButton("It matches, connect", { onConfirm(code) }, busy = step.busy, enabled = step.fingerprint != null)
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Back", color = MeghColors.TextMuted) }
    }
}

@Composable
fun DoneScreen(onAnother: () -> Unit, onClose: () -> Unit) {
    Column(PageModifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Spacer(Modifier.weight(1f))
        Image(painterResource(R.drawable.ic_megh_mark), contentDescription = null, Modifier.size(110.dp))
        Spacer(Modifier.height(24.dp))
        Text("You're all set", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        Text(
            "Your Drive is on the TV now. You won't need your phone to watch.",
            style = MaterialTheme.typography.bodyLarge,
            color = MeghColors.TextMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        PrimaryButton("Done", onClose)
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onAnother) { Text("Connect another TV", color = MeghColors.Lilac) }
    }
}
