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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
    BackHandler(enabled = model.page != Page.HOME && model.panel == null) {
        model.navigate(Page.HOME)
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Sky, surface = Ink)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Color(0xff06090d))
                .onPreviewKeyEvent { handleRemote(model, it.nativeKeyEvent) },
        ) {
            val density = Density(constraints.maxWidth / 960f, LocalDensity.current.fontScale.coerceIn(.95f, 1.08f))
            val covers = if (model.preview) ImageBitmap.imageResource(R.drawable.records) else null
            CompositionLocalProvider(
                LocalDensity provides density, LocalContentColor provides Color.White,
                LocalRecords provides covers,
            ) {
                val width = constraints.maxWidth.toFloat()
                Box(
                    Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xff142331), Color(0xff070c12))))
                        .background(Brush.radialGradient(
                            listOf(Color(0xff2a5270).copy(.72f), Color.Transparent),
                            Offset(width * .16f, width * .08f), width * .54f,
                        )),
                ) {
                    if (model.ready) {
                        Column(Modifier.fillMaxSize()) {
                            Header(model)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when (model.page) {
                                    Page.HOME -> Home(model)
                                    Page.LIBRARY, Page.SEARCH, Page.QUEUE -> Browser(model)
                                }
                            }
                            Footer(model)
                        }
                    } else {
                        Label("Connecting to Music Assistant…", 19, modifier = Modifier.align(Alignment.Center))
                    }
                    Panels(model)
                    if (model.panel == null) {
                        model.notice?.let {
                            Label(it, 14, Ink, FontWeight.Bold, Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 46.dp).background(Color.White, RoundedCornerShape(8.dp))
                                .padding(horizontal = 18.dp, vertical = 10.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(model: MusicModel) {
    Row(
        Modifier.fillMaxWidth().height(61.dp).padding(horizontal = Edge).focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(Glyph.WAVE, 26.dp, Sky)
        Spacer(Modifier.width(9.dp))
        Label("Music Assistant", 19, Color.White, FontWeight.Bold, spacing = -.55f)
        Spacer(Modifier.width(41.dp))
        Page.entries.forEach { page ->
            val icon = when (page) {
                Page.HOME -> Glyph.HOME
                Page.LIBRARY -> Glyph.LIBRARY
                Page.SEARCH -> Glyph.SEARCH
                Page.QUEUE -> Glyph.QUEUE
            }
            Pill(page.label, { model.navigate(page) }, selected = page == model.page, icon = icon)
        }
        Spacer(Modifier.weight(1f))
        KeyButton("Choose player", { model.panel = Panel.Outputs }, Modifier.height(38.dp)) {
            Spacer(Modifier.width(7.dp))
            Symbol(Glyph.SPEAKER, 17.dp)
            Label(model.player?.name ?: "Players", 13, modifier = Modifier
                .widthIn(max = 128.dp).padding(horizontal = 7.dp))
            Symbol(Glyph.DOWN, 12.dp)
            Spacer(Modifier.width(6.dp))
        }
        KeyButton("Server settings", { model.panel = Panel.Server }, Modifier.size(38.dp)) {
            Symbol(Glyph.SETTINGS, 19.dp)
        }
        Spacer(Modifier.width(13.dp))
        Clock()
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

@Composable
private fun Footer(model: MusicModel) {
    Row(
        Modifier.fillMaxWidth().height(35.dp).background(Color.Black.copy(.38f))
            .padding(horizontal = Edge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(
            if (model.preview || model.playbackError != null) Color(0xffffc471) else Color(0xff7dcb5c),
            CircleShape,
        ))
        Spacer(Modifier.width(7.dp))
        if (model.preview) {
            Label("Preview mode", 12, Muted)
            Spacer(Modifier.width(6.dp))
            KeyButton("Connect server", { model.panel = Panel.Server }, Modifier.height(32.dp), tint = Sky) {
                Label("Connect server", 12, weight = FontWeight.Bold, modifier = Modifier.padding(start = 9.dp))
                Symbol(Glyph.RIGHT, 14.dp)
                Spacer(Modifier.width(6.dp))
            }
        } else {
            Label(model.playbackError ?: model.server.removePrefix("https://"), 12, Muted,
                modifier = Modifier.widthIn(max = 490.dp))
        }
        Spacer(Modifier.weight(1f))
        Label("OK", 10, Ink, FontWeight.Black, Modifier.background(Soft, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp))
        Label("SELECT", 10, Soft, FontWeight.Bold, Modifier.padding(start = 7.dp, end = 20.dp), .7f)
        Symbol(Glyph.BACK, 16.dp, Soft)
        Label("BACK", 10, Soft, FontWeight.Bold, Modifier.padding(start = 6.dp), .7f)
    }
}
