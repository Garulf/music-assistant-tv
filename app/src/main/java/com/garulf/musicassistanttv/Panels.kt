package com.garulf.musicassistanttv

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.garulf.musicassistanttv.speaker.TvSpeaker

@Composable
fun Panels(model: MusicModel, headerBottom: Dp) {
    val panel = model.panel ?: return
    val server = panel == Panel.Server
    val activity = LocalActivity.current
    Dialog(
        onDismissRequest = { if (model.ready) model.dismiss() else activity?.finish() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = if (server) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
    ) {
        val start = remember(panel) { FocusRequester() }
        InitialFocus(start, panel)
        Column(
            Modifier.imePadding().padding(top = headerBottom, bottom = 22.dp)
                .width(if (panel == Panel.Outputs || panel is Panel.Actions) 414.dp else 516.dp)
                .background(Surface, RoundedCornerShape(23.dp))
                .verticalScroll(rememberScrollState()).padding(25.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (panel) {
                Panel.Settings -> SettingsMenu(model, start)
                Panel.Updates -> Updates(model.updater, start)
                Panel.Speaker -> SpeakerSettings(model, start)
                is Panel.Actions -> Actions(model, panel.item, start)
                Panel.Outputs -> Outputs(model, start)
                Panel.Server -> ServerForm(model, start)
            }
            model.notice?.let { Text(it, color = Color(0xffffc471), fontSize = 14.sp) }
        }
    }
}

@Composable
private fun Actions(model: MusicModel, item: MusicItem, start: FocusRequester) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(item, Modifier.size(84.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Label(item.kind.uppercase(), 11, Blush, FontWeight.Bold, spacing = 1.5f)
            Label(item.title, 23, Color.White, FontWeight.Bold)
            Label(item.subtitle, 14, Soft)
        }
    }
    if (model.player == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("Choose player", { model.panel = Panel.Outputs }, Modifier.focusRequester(start), base = Frost)
            FavoriteButton(model, item)
        }
    } else {
        Label("On ${model.player?.name}", 13, Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("Play now", { model.play(item, false) }, Modifier.focusRequester(start),
                base = Frost, icon = Glyph.PLAY)
            Pill("Add to queue", { model.play(item, true) }, base = Frost, icon = Glyph.PLUS)
            FavoriteButton(model, item)
        }
    }
}

@Composable
private fun Outputs(model: MusicModel, start: FocusRequester) {
    val speaker by TvSpeaker.state.collectAsState()
    var switching by remember { mutableStateOf<Player?>(null) }
    LaunchedEffect(switching) {
        switching?.let { model.choose(it) }
        switching = null
    }
    Label(switching?.let { "Switching to ${it.name}…" } ?: "Choose player", 24, Color.White, FontWeight.Bold)
    if (!model.preview && speaker.enabled && !speaker.connected) {
        Text(speaker.message, color = Soft, fontSize = 14.sp)
    } else if (model.outputs.isEmpty()) {
        Text(model.playbackError ?: "No players online. Check your Music Assistant server.", color = Soft)
    }
    model.outputs.forEach { device ->
        val selected = model.player == device
        val initial = selected || (model.player == null && device == model.outputs.first())
        KeyButton(device.name, { switching = device },
            Modifier.fillMaxWidth().height(48.dp).then(if (initial) Modifier.focusRequester(start) else Modifier),
            selected = selected, base = Frost, radius = 7.dp) {
            Spacer(Modifier.width(12.dp))
            Symbol(Glyph.SPEAKER, 19.dp)
            Label(device.name, 15, modifier = Modifier.padding(horizontal = 10.dp).weight(1f))
            if (!model.preview && speaker.playerId == device.id) {
                Label("This TV", 13, modifier = Modifier.padding(end = 12.dp))
            }
            if (selected) Symbol(Glyph.CHECK, 18.dp)
            Spacer(Modifier.width(12.dp))
        }
    }
    Pill(if (model.preview) "Connect server" else "This TV as a speaker",
        { model.panel = if (model.preview) Panel.Server else Panel.Speaker },
        if (model.outputs.isEmpty()) Modifier.focusRequester(start) else Modifier, icon = Glyph.SETTINGS)
}

@Composable
private fun ServerForm(model: MusicModel, start: FocusRequester) {
    var url by remember { mutableStateOf(model.server) }
    val token = remember { TextFieldState() }
    var confirmForget by remember { mutableStateOf(false) }
    val password = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        keyboard?.hide()
        if (!model.connecting) model.connect(url, token.text.toString())
    }
    Label(if (model.saved) "Server settings" else "Connect Music Assistant", 25, Color.White, FontWeight.Bold)
    Text(
        "Enter your HTTPS address and a long-lived access token from Settings › Profile in Music Assistant.",
        color = Soft, fontSize = 14.sp, lineHeight = 20.sp,
    )
    OutlinedTextField(
        value = url, onValueChange = { url = it }, singleLine = true,
        modifier = Modifier.fillMaxWidth().focusRequester(start),
        label = { Label("Server address") }, placeholder = { Label("https://music.example.com", color = Muted) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { password.requestFocus() }),
    )
    OutlinedSecureTextField(
        state = token,
        modifier = Modifier.fillMaxWidth().focusRequester(password),
        label = { Label("Access token") }, textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        onKeyboardAction = { submit() },
    )
    model.connectionError?.let { Text(it, fontSize = 14.sp, lineHeight = 18.sp, color = Color(0xffffbc96)) }
    if (model.connecting) {
        Label("Checking server…", color = Blush)
    } else {
        Row {
            Pill("Connect", submit, base = Frost)
            if (model.saved) {
                Pill("Retry saved", model::restore)
                Pill(if (confirmForget) "Confirm forget" else "Forget server",
                    { if (confirmForget) model.forget() else confirmForget = true })
            }
            if (model.ready) Pill("Cancel", model::dismiss)
        }
    }
}
