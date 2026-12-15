package com.garulf.musicassistanttv

import android.os.Bundle
import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

class MainActivity : ComponentActivity() {
    private val model: MusicModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { model.monitor() }
        }
        setContent { MusicApp(model) }
    }
}

private fun handleRemote(model: MusicModel, event: KeyEvent): Boolean {
    if (!model.ready || model.panel != null) return false
    val pressed = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
    when (event.keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (pressed) model.transport(Transport.TOGGLE)
        KeyEvent.KEYCODE_MEDIA_PLAY -> if (pressed) model.transport(Transport.PLAY)
        KeyEvent.KEYCODE_MEDIA_PAUSE -> if (pressed) model.transport(Transport.PAUSE)
        KeyEvent.KEYCODE_MEDIA_NEXT -> if (pressed) model.transport(Transport.NEXT)
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (pressed) model.transport(Transport.PREVIOUS)
        KeyEvent.KEYCODE_MEDIA_REWIND -> if (pressed) model.seekBy(-10)
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (pressed) model.seekBy(10)
        KeyEvent.KEYCODE_SEARCH -> if (pressed) model.navigate(Page.SEARCH)
        else -> return false
    }
    return true
}

val LocalRecords = staticCompositionLocalOf<ImageBitmap?> { null }

@Composable
fun MusicApp(model: MusicModel) {
    BackHandler(enabled = (model.fullPlayer || model.page != Page.HOME) && model.panel == null) {
        model.back()
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Sky, surface = Ink)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Ink)
                .onPreviewKeyEvent { handleRemote(model, it.nativeKeyEvent) },
        ) {
            val density = Density(constraints.maxWidth / 960f, LocalDensity.current.fontScale.coerceIn(.95f, 1.08f))
            val covers = if (model.preview) ImageBitmap.imageResource(R.drawable.records) else null
            CompositionLocalProvider(
                LocalDensity provides density, LocalContentColor provides Color.White,
                LocalRecords provides covers,
            ) {
                Box(Modifier.fillMaxSize()) {
                    if (model.ready && model.fullPlayer && model.playback.current != null) {
                        NowPlaying(model, checkNotNull(model.playback.current))
                    } else if (model.ready) {
                        Column(Modifier.fillMaxSize()) {
                            Row(Modifier.weight(1f).fillMaxWidth()) {
                                SideMenu(model)
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    if (model.page == Page.HOME) {
                                        Header(model)
                                        Box(Modifier.weight(1f)) { Discover(model) }
                                    } else {
                                        Browser(model)
                                    }
                                }
                            }
                            PlayerBar(model)
                        }
                    } else {
                        Label("Connecting to Music Assistant…", 19, modifier = Modifier.align(Alignment.Center))
                    }
                    Panels(model)
                    if (model.panel == null) {
                        model.notice?.let {
                            Label(it, 14, Ink, FontWeight.Bold, Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = if (model.fullPlayer) 16.dp else 86.dp).background(Color.White, RoundedCornerShape(8.dp))
                                .padding(horizontal = 18.dp, vertical = 10.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideMenu(model: MusicModel) {
    Column(
        Modifier.width(157.dp).fillMaxHeight().background(Surface)
            .padding(horizontal = 9.dp).focusGroup(),
    ) {
        Row(Modifier.fillMaxWidth().height(61.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(5.dp))
            Symbol(Glyph.BRAND, 24.dp)
            Spacer(Modifier.width(7.dp))
            Label("Music Assistant", 14, Color.White, FontWeight.Bold, spacing = -.4f)
        }
        MenuHeading("Explore")
        MenuItem("Discover", Glyph.COMPASS, model.page == Page.HOME) { model.navigate(Page.HOME) }
        MenuItem("Search", Glyph.SEARCH, model.page == Page.SEARCH) { model.navigate(Page.SEARCH) }
        MenuItem("Queue", Glyph.QUEUE, model.page == Page.QUEUE) { model.navigate(Page.QUEUE) }
        Spacer(Modifier.height(13.dp))
        MenuHeading("Library")
        Section.entries.forEach { section ->
            val icon = when (section) {
                Section.ALBUMS -> Glyph.RECORD
                Section.PLAYLISTS -> Glyph.PLAYLIST
                Section.TRACKS -> Glyph.TRACK
                Section.FAVORITES -> Glyph.HEART
            }
            val name = if (section == Section.FAVORITES) "Favorites" else section.label
            MenuItem(name, icon, model.page == Page.LIBRARY && model.section == section) {
                model.navigate(Page.LIBRARY, section)
            }
        }
        Spacer(Modifier.weight(1f))
        MenuItem("Settings", Glyph.SETTINGS, false) { model.panel = Panel.Server }
        Spacer(Modifier.height(11.dp))
    }
}

@Composable
private fun MenuHeading(label: String) {
    Label(label, 12, Muted, FontWeight.Medium, Modifier.padding(start = 14.dp, bottom = 7.dp))
}

@Composable
private fun MenuItem(label: String, icon: Glyph, active: Boolean, activate: () -> Unit) {
    KeyButton(label, activate, Modifier.fillMaxWidth().height(39.dp), selected = active, radius = 18.dp) {
        Spacer(Modifier.width(11.dp))
        Symbol(icon, 18.dp)
        Spacer(Modifier.width(11.dp))
        Label(label, 14, weight = if (active) FontWeight.Bold else FontWeight.Medium)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Header(model: MusicModel) {
    Row(
        Modifier.fillMaxWidth().height(61.dp).padding(horizontal = Edge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("Discover", 26, Color.White, FontWeight.Bold, spacing = -.45f)
        Spacer(Modifier.weight(1f))
        if (model.preview) {
            Box(Modifier.size(6.dp).background(Color(0xffffc471), CircleShape))
            Label("Preview mode", 12, Muted, modifier = Modifier.padding(horizontal = 8.dp))
            KeyButton("Connect server", { model.panel = Panel.Server }, Modifier.height(36.dp), tint = Sky) {
                Label("Connect server", 13, weight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp))
            }
        } else {
            Label(model.playbackError ?: model.server.removePrefix("https://"), 13, Muted,
                modifier = Modifier.widthIn(max = 350.dp))
        }
        Spacer(Modifier.width(15.dp))
        Clock()
    }
}

@Composable
fun PlayerSelector(model: MusicModel, modifier: Modifier = Modifier) {
    KeyButton("Choose player", { model.panel = Panel.Outputs }, modifier.height(38.dp), base = Frost) {
        Spacer(Modifier.width(12.dp))
        Symbol(Glyph.SPEAKER, 16.dp)
        Spacer(Modifier.width(5.dp))
        Box(Modifier.size(5.dp).background(if (model.player == null) Muted else Color(0xff8bd681), CircleShape))
        Label(model.player?.name ?: "Players", 13, modifier = Modifier
            .widthIn(max = 128.dp).padding(horizontal = 7.dp))
        Symbol(Glyph.DOWN, 12.dp)
        Spacer(Modifier.width(10.dp))
    }
}

@Composable
private fun PlayerBar(model: MusicModel) {
    val current = model.playback.current
    Row(
        Modifier.fillMaxWidth().height(76.dp).background(Surface).padding(horizontal = 15.dp)
            .focusGroup(), verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyButton("Now playing", model::openPlayer,
            Modifier.width(236.dp).height(63.dp), radius = 12.dp) {
            Spacer(Modifier.width(5.dp))
            Cover(current, Modifier.size(47.dp))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Label(current?.title ?: "Choose music", 14, weight = FontWeight.Bold)
                Label(current?.subtitle.orEmpty(), 12, LocalContentColor.current.copy(.8f))
            }
        }
        if (current != null) FavoriteButton(model, current)
        Spacer(Modifier.weight(1f))
        Column(Modifier.width(334.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                KeyButton("Previous track", { model.transport(Transport.PREVIOUS) }, Modifier.size(38.dp)) {
                    Symbol(Glyph.PREVIOUS, 19.dp)
                }
                PlayButton(model, Modifier.size(44.dp))
                KeyButton("Next track", { model.transport(Transport.NEXT) }, Modifier.size(38.dp)) {
                    Symbol(Glyph.NEXT, 19.dp)
                }
            }
            if (current != null) Timeline(model)
        }
        Spacer(Modifier.weight(1f))
        KeyButton("Open queue", { model.navigate(Page.QUEUE) }, Modifier.size(39.dp),
            selected = model.page == Page.QUEUE) { Symbol(Glyph.QUEUE, 19.dp) }
        PlayerSelector(model)
    }
}

@Composable
private fun Clock() {
    val context = LocalContext.current
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    var value by remember { mutableStateOf(format.format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            value = format.format(Date())
        }
    }
    Label(value, 14, Soft, FontWeight.SemiBold)
}
