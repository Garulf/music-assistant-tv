package com.garulf.musicassistanttv

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.delay

@Composable
fun NowPlaying(model: MusicModel, item: MusicItem) {
    val play = remember { FocusRequester() }
    InitialFocus(play)
    var showControls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    val playing = model.playback.playing
    val hasQueue = model.playback.total > 0
    var browsing by remember(hasQueue) { mutableStateOf(false) }
    val covers = remember(model.playback.queueId) { mutableMapOf<Int, FocusRequester>() }
    fun focusCurrent(): Boolean = covers[model.playback.index.coerceAtLeast(0)]?.requestFocus() == true
    LaunchedEffect(interaction, item.uri, playing, model.panel, browsing) {
        showControls = true
        if (playing && model.panel == null && !browsing) {
            delay(8000)
            showControls = false
        }
    }
    val opacity by animateFloatAsState(if (showControls) 1f else 0f, tween(280))
    val artwork by animateDpAsState(
        if (hasQueue) { if (showControls) 218.dp else 280.dp }
        else if (showControls) 288.dp else 349.dp, tween(400),
    )
    val top by animateDpAsState(
        if (hasQueue) { if (showControls) 18.dp else 36.dp }
        else if (showControls) 31.dp else 51.dp, tween(400),
    )
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            interaction++
            if (showControls || event.key == Key.Back) return@onPreviewKeyEvent false
            showControls = true
            if (event.key == Key.DirectionDown && focusCurrent()) return@onPreviewKeyEvent true
            play.requestFocus()
            event.key != Key.DirectionCenter && event.key != Key.Enter
        },
    ) {
        AmbientArt(item.image)
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = top).widthIn(max = 715.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Cover(item, Modifier.size(artwork).shadow(26.dp, RoundedCornerShape(12.dp)), 12.dp)
            Spacer(Modifier.height(if (hasQueue) 9.dp else 15.dp))
            Label(item.title, 27, Color.White, FontWeight.Bold, spacing = -.55f)
            Label(listOf(item.subtitle, item.album).filter { it.isNotBlank() }.distinct().joinToString("  ·  "),
                17, Color.White.copy(.8f), modifier = Modifier.padding(top = 3.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 34.dp, vertical = 25.dp)
                .graphicsLayer { alpha = opacity },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KeyButton("Close player", model::back, Modifier.size(41.dp), base = Frost) {
                Symbol(Glyph.DOWN, 19.dp)
            }
            Spacer(Modifier.width(9.dp))
            Label("Now Playing", 15, Color.White, FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            PlayerSelector(model)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 53.dp, end = 53.dp, bottom = if (hasQueue) 138.dp else 30.dp)
                .graphicsLayer { alpha = opacity },
        ) {
            Timeline(model, cinema = true)
            Spacer(Modifier.height(if (hasQueue) 7.dp else 13.dp))
            Box(
                Modifier.fillMaxWidth().onPreviewKeyEvent {
                    it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown &&
                        focusCurrent()
                },
                contentAlignment = Alignment.Center,
            ) {
                Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                    FavoriteButton(model, item)
                    Spacer(Modifier.width(11.dp))
                    KeyButton(if (model.playback.shuffled) "Turn shuffle off" else "Turn shuffle on",
                        model::shuffle, Modifier.size(43.dp), selected = model.playback.shuffled) {
                        Symbol(Glyph.SHUFFLE, 23.dp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(23.dp)) {
                    KeyButton("Previous track", { model.transport(Transport.PREVIOUS) }, Modifier.size(51.dp)) {
                        Symbol(Glyph.PREVIOUS, 29.dp)
                    }
                    PlayButton(model, Modifier.size(61.dp).focusRequester(play), cinema = true)
                    KeyButton("Next track", { model.transport(Transport.NEXT) }, Modifier.size(51.dp)) {
                        Symbol(Glyph.NEXT, 29.dp)
                    }
                }
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                    model.player?.volume?.let { level ->
                        KeyButton("Volume down", { model.transport(Transport.VOLUME_DOWN) }, Modifier.size(39.dp)) {
                            Symbol(Glyph.MINUS, 17.dp)
                        }
                        Symbol(Glyph.VOLUME, 20.dp, Soft)
                        Label(" $level", 14, Soft)
                        KeyButton("Volume up", { model.transport(Transport.VOLUME_UP) }, Modifier.size(39.dp)) {
                            Symbol(Glyph.PLUS, 17.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Pill("Queue", { model.navigate(Page.QUEUE) }, base = Frost, icon = Glyph.QUEUE)
                }
            }
        }
        if (hasQueue) {
            key(model.playback.queueId) {
                QueueShelf(
                    model, play, covers, { browsing = it },
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)
                        .graphicsLayer { alpha = .72f + opacity * .28f },
                )
            }
        }
    }
}

@Composable
private fun AmbientArt(art: String?) {
    val index = art?.substringAfter("cover:", "")?.toIntOrNull()
    val bitmap = when {
        index != null -> LocalRecords.current?.asAndroidBitmap()
        art != null -> {
            val context = LocalContext.current
            val request = remember(art, context) {
                ImageRequest.Builder(context).data(art).size(128).allowHardware(false).build()
            }
            val state by rememberAsyncImagePainter(request).state.collectAsState()
            ((state as? AsyncImagePainter.State.Success)?.result?.image as? BitmapImage)?.bitmap
        }
        else -> null
    }
    val tones = remember(bitmap, index) { bitmap?.let { recordColors(it, index) } }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xff13151e))
        if (tones != null) {
            val (w, h) = size
            fun glow(color: Color, x: Float, y: Float, radius: Float) {
                drawRect(Brush.radialGradient(
                    listOf(color, color.copy(alpha = 0f)), Offset(x * w, y * h), w * radius,
                ))
            }
            glow(tones[0], .12f, .12f, .83f)
            glow(tones[1], .87f, .08f, .72f)
            glow(tones[2], .1f, .9f, .59f)
            glow(tones[3], .84f, 1.1f, .71f)
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(.26f), Color.Black.copy(.62f))))
        }
    }
}

private fun recordColors(bitmap: Bitmap, index: Int?): List<Color> {
    val cells = if (index == null) 1 else 3
    val width = bitmap.width / cells
    val height = bitmap.height / cells
    val left = ((index ?: 0) % 3) * width
    val top = ((index ?: 0) / 3) * height
    fun swatch(x: Float, y: Float): Color {
        var red = 0
        var green = 0
        var blue = 0
        for (dx in -2..2) for (dy in -2..2) {
            val pixel = bitmap.getPixel(
                left + ((x + dx * .05f) * width).toInt(),
                top + ((y + dy * .05f) * height).toInt(),
            )
            red += android.graphics.Color.red(pixel)
            green += android.graphics.Color.green(pixel)
            blue += android.graphics.Color.blue(pixel)
        }
        return Color(red / 25, green / 25, blue / 25)
    }
    return listOf(swatch(.45f, .29f), swatch(.84f, .16f), swatch(.21f, .73f), swatch(.67f, .82f))
}

@Composable
fun Timeline(model: MusicModel, cinema: Boolean = false) {
    val state = model.playback
    val duration = state.current?.duration ?: 0
    var elapsed by remember(state) { mutableIntStateOf(state.elapsed) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        while (state.playing && (duration == 0 || elapsed < duration)) {
            delay(1000)
            elapsed++
        }
    }
    val input = if (duration <= 0) Modifier else Modifier
        .onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent {
            val delta = when (it.key) {
                Key.DirectionLeft -> -10
                Key.DirectionRight -> 10
                else -> return@onPreviewKeyEvent false
            }
            if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) model.seekBy(delta)
            true
        }
        .semantics { contentDescription = "Seek ten seconds with left or right" }
        .focusable()
    Row(Modifier.height(24.dp).fillMaxWidth().then(input), verticalAlignment = Alignment.CenterVertically) {
        Label(timeLabel(elapsed), if (cinema) 14 else 12, if (focused) Color.White else Soft, modifier = Modifier.testTag("elapsed"))
        val ratio = (elapsed.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(.20f), CircleShape))
            if (duration > 0) {
                Box(Modifier.fillMaxWidth(ratio).height(if (focused) 6.dp else 4.dp)
                    .background(if (focused || cinema) Color.White else Blue, CircleShape))
                if (focused) {
                    Box(Modifier.fillMaxWidth(ratio), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.size(11.dp).background(Color.White, CircleShape))
                    }
                }
            }
        }
        Label(if (duration == 0) "LIVE" else if (cinema) "−" + timeLabel((duration - elapsed).coerceAtLeast(0)) else timeLabel(duration),
            if (cinema) 14 else 12, if (cinema) Soft else Muted)
    }
}

@Composable
fun PlayButton(model: MusicModel, modifier: Modifier, cinema: Boolean = false) {
    val playing = model.playback.playing
    KeyButton(if (playing) "Pause" else "Play", { model.transport(Transport.TOGGLE) },
        modifier, base = if (cinema) Frost else Blue, tint = if (cinema) Color.White else Ink) {
        Symbol(if (playing) Glyph.PAUSE else Glyph.PLAY, if (cinema) 30.dp else 23.dp)
    }
}
