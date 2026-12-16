package com.garulf.musicassistanttv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: MusicModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { model.monitor() }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { OverwatchStatus.observe(this@MainActivity, model) }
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
val LocalMixes = staticCompositionLocalOf<ImageBitmap?> { null }

@Composable
fun MusicApp(model: MusicModel) {
    val canGoBack = model.fullPlayer || model.playlist != null || model.page != Page.HOME
    BackHandler(enabled = canGoBack && model.panel == null) {
        model.back()
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Blush, surface = Surface, background = Ink)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Ink)
                .onPreviewKeyEvent { handleRemote(model, it.nativeKeyEvent) },
        ) {
            val density = Density(constraints.maxWidth / 960f, LocalDensity.current.fontScale.coerceIn(.95f, 1.08f))
            CompositionLocalProvider(
                LocalDensity provides density, LocalContentColor provides Color.White,
                LocalRecords provides if (model.preview) ImageBitmap.imageResource(R.drawable.records) else null,
                LocalMixes provides if (model.preview) ImageBitmap.imageResource(R.drawable.playlists) else null,
            ) {
                Box(Modifier.fillMaxSize()) {
                    val current = model.playback.current
                    if (model.ready && model.fullPlayer && current != null) {
                        NowPlaying(model, current)
                    } else if (model.ready) {
                        Backdrop()
                        Column(Modifier.fillMaxSize()) {
                            Navigation(model)
                            when {
                                model.playlist != null -> Playlist(model)
                                model.page == Page.HOME -> Discover(model)
                                else -> Browser(model)
                            }
                        }
                    } else {
                        Label("Connecting to Music Assistant…", 19, modifier = Modifier.align(Alignment.Center))
                    }
                    Panels(model)
                    if (model.panel == null) {
                        (model.notice ?: model.playbackError)?.let {
                            Label(it, 14, Ink, FontWeight.Bold, Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 20.dp).background(Color.White, CircleShape)
                                .padding(horizontal = 18.dp, vertical = 10.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Backdrop() {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.radialGradient(listOf(Color(0xff40202f), Ink), Offset(w * .08f, -h * .2f), w * .73f))
        drawRect(Brush.radialGradient(
            listOf(Color(0x9933304d), Color.Transparent), Offset(w * .93f, 0f), w * .65f,
        ))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xff0d0d10)), endY = h * 1.06f))
    }
}

@Composable
private fun Navigation(model: MusicModel) {
    val update by model.updater.state.collectAsState()
    val home = remember { FocusRequester() }
    val empty = model.page == Page.HOME && model.playlist == null && model.shelves.isEmpty()
    if (empty && model.panel == null) InitialFocus(home)
    Row(
        Modifier.fillMaxWidth().height(73.dp).padding(horizontal = Edge - 9.dp).focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyButton(if (model.preview) "Connect server" else "Music Assistant",
            { model.panel = Panel.Server }, Modifier.height(52.dp), radius = 13.dp) {
            Spacer(Modifier.width(9.dp))
            Symbol(Glyph.BRAND, 27.dp)
            Spacer(Modifier.width(9.dp))
            Column {
                Label(if (model.preview) "Connect server" else "Music Assistant", 15,
                    weight = FontWeight.Bold, spacing = -.35f)
                if (model.preview) Label("Preview mode", 11, LocalContentColor.current.copy(.72f))
            }
            Spacer(Modifier.width(9.dp))
        }
        Spacer(Modifier.weight(1f))
        Page.entries.forEach { page ->
            KeyButton(page.label, { model.navigate(page) },
                Modifier.height(40.dp).then(if (page == Page.HOME) Modifier.focusRequester(home) else Modifier),
                selected = model.page == page, tint = Muted) {
                Spacer(Modifier.width(14.dp))
                Label(page.label, 15, weight = FontWeight.SemiBold, spacing = -.2f)
                Spacer(Modifier.width(14.dp))
            }
        }
        KeyButton("Now playing", model::openPlayer, Modifier.height(40.dp)) {
            Spacer(Modifier.width(13.dp))
            Symbol(Glyph.WAVE, 15.dp, if (model.playback.playing) Accent else Muted)
            Spacer(Modifier.width(6.dp))
            Label("Now Playing", 15, weight = FontWeight.SemiBold, spacing = -.25f)
            Spacer(Modifier.width(13.dp))
        }
        Spacer(Modifier.weight(1f))
        PlayerSelector(model)
        Box {
            KeyButton("Settings", { model.panel = Panel.Settings }, Modifier.size(42.dp)) {
                Symbol(Glyph.SETTINGS, 20.dp)
            }
            if (update.version != null) Box(Modifier.align(Alignment.TopEnd).padding(5.dp)
                .size(7.dp).background(Accent, CircleShape))
        }
    }
}

@Composable
fun PlayerSelector(model: MusicModel, modifier: Modifier = Modifier) {
    KeyButton("Choose player", { model.panel = Panel.Outputs }, modifier.height(40.dp), base = Frost) {
        Spacer(Modifier.width(12.dp))
        Symbol(Glyph.SPEAKER, 16.dp)
        Label(model.player?.name ?: "Players", 13, modifier = Modifier
            .widthIn(max = 110.dp).padding(horizontal = 7.dp))
        Symbol(Glyph.DOWN, 11.dp)
        Spacer(Modifier.width(11.dp))
    }
}
