package com.garulf.musicassistanttv

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.focusable
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.garulf.musicassistanttv.speaker.TvSpeaker
import com.garulf.musicassistanttv.update.TvUpdater
import java.text.DateFormat
import java.util.Date

@Composable
private fun Setting(label: String, detail: String, symbol: Glyph, modifier: Modifier = Modifier, action: () -> Unit) {
    KeyButton(label, action, modifier.fillMaxWidth().height(61.dp), base = Frost, radius = 14.dp) {
        Spacer(Modifier.width(15.dp))
        Symbol(symbol, 21.dp)
        Spacer(Modifier.width(15.dp))
        Column(Modifier.weight(1f)) {
            Label(label, 16, weight = FontWeight.SemiBold)
            Label(detail, 13, LocalContentColor.current.copy(.73f))
        }
        Symbol(Glyph.RIGHT, 15.dp)
        Spacer(Modifier.width(14.dp))
    }
}

@Composable
fun SettingsMenu(model: MusicModel, start: FocusRequester) {
    val speaker by TvSpeaker.state.collectAsState()
    val update by model.updater.state.collectAsState()
    Label("Settings", 26, weight = FontWeight.Bold, spacing = -.5f)
    Setting("Music Assistant server", if (model.preview) "Connect to your library" else model.server,
        Glyph.LIBRARY, Modifier.focusRequester(start)) { model.panel = Panel.Server }
    Setting("This TV as a speaker", speaker.message, Glyph.SPEAKER) { model.panel = Panel.Speaker }
    Setting("Software Updates", update.version?.let { "Version $it available" }
        ?: "Version ${update.installed}  ·  ${if (update.beta) "Beta" else "Stable"}", Glyph.SETTINGS) {
        model.panel = Panel.Updates
    }
}

@Composable
fun SpeakerSettings(model: MusicModel, start: FocusRequester) {
    val context = LocalContext.current
    val status by TvSpeaker.state.collectAsState()
    Label("This TV as a speaker", 25, weight = FontWeight.Bold)
    if (model.preview) {
        Explanation("Connect Music Assistant to play songs through this TV and control it from other devices.")
        Pill("Connect server", { model.panel = Panel.Server }, Modifier.focusRequester(start), base = Frost)
        return
    }
    var name by remember { mutableStateOf(status.name) }
    var endpoint by remember { mutableStateOf(status.endpoint) }
    var invalid by remember { mutableStateOf(false) }
    var missingName by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(endpoint.isNotEmpty()) }
    Setting(if (status.enabled) "Turn speaker off" else "Turn speaker on", status.message, Glyph.SPEAKER,
        Modifier.focusRequester(start)) { TvSpeaker.setEnabled(context, !status.enabled) }
    Explanation("Choose this speaker in Music Assistant or from the player menu on this TV.")
    OutlinedTextField(
        value = name, onValueChange = { name = it; missingName = false }, singleLine = true,
        isError = missingName,
        modifier = Modifier.fillMaxWidth(), label = { Label("Speaker name") },
    )
    if (missingName) Explanation("Enter a name for this TV.")
    if (advanced) {
        Explanation("Leave this blank to use your Music Assistant connection. Use a secure WebSocket address for a separate Sendspin server.")
        OutlinedTextField(
            value = endpoint, onValueChange = { endpoint = it; invalid = false }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), label = { Label("Sendspin address") },
            placeholder = { Label("wss://speaker.example.com/sendspin", color = Muted) },
            isError = invalid,
        )
        if (invalid) Explanation("Use a wss:// address without credentials or a query string.")
    }
    Row {
        Pill("Save", {
            if (name.isBlank()) {
                missingName = true
            } else if (endpoint.trim() != status.endpoint && !TvSpeaker.setEndpoint(context, endpoint.trim())) {
                invalid = true
            } else {
                if (name.trim() != status.name) TvSpeaker.rename(context, name)
                model.panel = Panel.Outputs
            }
        }, base = Frost)
        if (!advanced) Pill("Advanced", { advanced = true })
        Pill("Cancel", model::dismiss)
    }
}

@Composable
fun Updates(updater: TvUpdater, start: FocusRequester) {
    val state by updater.state.collectAsState()
    val activity = LocalActivity.current ?: return
    var allowed by remember { mutableStateOf(updater.canInstall()) }
    LifecycleResumeEffect(updater) {
        allowed = updater.canInstall()
        onPauseOrDispose { }
    }
    Label("Software Updates", 26, weight = FontWeight.Bold)
    Label("Music Assistant TV  ·  ${state.installed}", 15, Muted)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Update channel", 15, modifier = Modifier.weight(1f))
        listOf(false, true).forEach { beta ->
            Pill(if (beta) "Beta" else "Stable", {
                if (!state.busy && state.beta != beta) {
                    updater.setBeta(beta)
                    updater.check()
                }
            }, selected = state.beta == beta)
        }
    }
    val info = when {
        state.checking -> "Checking for updates…"
        state.progress != null -> "Downloading and verifying  ·  ${state.progress}%"
        state.ready -> "Version ${state.version} is ready. Android will ask you to confirm the installation."
        state.version != null -> "Version ${state.version} is available."
        state.checkedAt != null -> "Up to date. Last checked ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(state.checkedAt!!))}."
        else -> "Check for a newer signed release on GitHub."
    }
    Explanation(info)
    state.error?.let { Text(it, fontSize = 14.sp, color = Blush) }
    if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    Row {
        Pill("Check for Updates", { updater.check() }, Modifier.focusRequester(start), base = Frost)
        if (state.version != null && !state.busy) {
            when {
                !state.ready -> Pill("Download", updater::download, base = Frost)
                !allowed -> Pill("Allow installation", { updater.requestInstallAccess(activity) }, base = Frost)
                else -> Pill("Install update", { updater.install(activity) }, base = Frost)
            }
        }
    }
    if (state.notes.isNotBlank()) {
        Label("Release notes", 16, weight = FontWeight.Bold)
        Text(state.notes, color = Soft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.focusable())
    }
}

@Composable
private fun Explanation(message: String) {
    Text(message, color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
}
