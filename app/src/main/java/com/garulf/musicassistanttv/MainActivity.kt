package com.garulf.musicassistanttv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
private val HeaderHeight = 66.dp

internal fun statusBarClearance(heightPx: Int, systemDensity: Float, tvDensity: Float, measuredPx: Int): Float {
    // Overwatch uses Android density, up to 110% UI scale and a 90% centered picture.
    val strip = 30 * systemDensity * 1.1f
    val maximum = maxOf(strip, heightPx * .05f + strip * .9f)
    val clearance = if (measuredPx < 0) maximum else measuredPx.toFloat().coerceAtMost(maximum + 2f)
    return (clearance / tvDensity).coerceAtLeast(6f)
}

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
            val measured = OverwatchStatus.barHeightPx
            val safeTop = statusBarClearance(constraints.maxHeight, LocalDensity.current.density, density.density, measured)
            val top by animateDpAsState(safeTop.dp)
            CompositionLocalProvider(
                LocalDensity provides density, LocalContentColor provides Color.White,
                LocalRecords provides if (model.preview) ImageBitmap.imageResource(R.drawable.records) else null,
                LocalMixes provides if (model.preview) ImageBitmap.imageResource(R.drawable.playlists) else null,
            ) {
                Box(Modifier.fillMaxSize()) {
                    val current = model.playback.current
                    if (model.ready && model.fullPlayer && current != null) {
                        NowPlaying(model, current, if (measured >= 0 && model.panel == null) 13.dp else top)
                    } else if (model.ready) {
                        Backdrop()
                        Column(Modifier.fillMaxSize().padding(top = top)) {
                            Navigation(model)
                            when {
                                model.playlist != null -> Playlist(model)
                                model.page == Page.HOME -> Discover(model, top)
                                else -> Browser(model)
                            }
                        }
                    } else {
                        Label("Connecting to Music Assistant…", 19, modifier = Modifier.align(Alignment.Center))
                    }
                    Panels(model, top + HeaderHeight)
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
        Modifier.fillMaxWidth().height(HeaderHeight).padding(horizontal = Edge - 9.dp).focusGroup(),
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
                Spacer(Modifier.width(13.dp))
                Label(page.label, 15, weight = FontWeight.SemiBold, spacing = -.2f)
                Spacer(Modifier.width(13.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        MiniPlayer(model)
        Spacer(Modifier.width(12.dp))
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
private fun MiniPlayer(model: MusicModel) {
    val state = model.playback
    val track = state.current
    val speaker = model.player?.name ?: "Choose speaker"
    val status = when {
        track == null -> "Nothing playing"
        state.playing -> "Playing"
        else -> "Paused"
    }
    KeyButton(
        if (track == null) "Choose player" else "Now playing", model::openPlayer,
        Modifier.width(318.dp).height(56.dp).semantics { stateDescription = status },
        base = Color.White.copy(.085f), radius = 14.dp,
    ) {
        Spacer(Modifier.width(6.dp))
        if (track == null) {
            Box(Modifier.size(40.dp).background(Accent.copy(.16f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center) {
                Symbol(Glyph.SPEAKER, 23.dp)
            }
        } else {
            Cover(track, Modifier.size(40.dp), 9.dp)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            if (track == null) {
                Label(speaker, 15, weight = FontWeight.SemiBold)
                Label("Nothing playing", 12, LocalContentColor.current.copy(.74f))
            } else {
                Label(track.title, 15, weight = FontWeight.Bold, spacing = -.25f)
                TrackDetails(track, speaker)
                if (track.duration > 0) TrackProgress(state, track.duration)
            }
        }
        Spacer(Modifier.width(13.dp))
        when {
            track == null -> Symbol(Glyph.DOWN, 16.dp)
            state.playing -> Symbol(Glyph.WAVE, 17.dp, Accent)
            else -> Symbol(Glyph.PAUSE, 17.dp)
        }
        Spacer(Modifier.width(14.dp))
    }
}

@Composable
private fun TrackDetails(track: MusicItem, speaker: String) {
    val artist = track.subtitle.ifBlank { track.album }
    val color = LocalContentColor.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (artist.isNotBlank()) {
            Label(artist, 12, color.copy(.74f), modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(10.dp))
        }
        Symbol(Glyph.SPEAKER, 13.dp, color.copy(.86f))
        Spacer(Modifier.width(4.dp))
        Label(speaker, 12, color.copy(.9f), modifier = if (artist.isBlank()) Modifier else Modifier.widthIn(max = 116.dp))
    }
}

@Composable
private fun TrackProgress(state: Playback, duration: Int) {
    val fraction = (elapsedSeconds(state).toFloat() / duration).coerceIn(0f, 1f)
    Spacer(Modifier.height(3.dp))
    Box(Modifier.fillMaxWidth().height(2.dp).background(LocalContentColor.current.copy(.18f), CircleShape)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Accent, CircleShape))
    }
}
