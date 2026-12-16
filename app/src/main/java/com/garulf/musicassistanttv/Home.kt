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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.delay

@Composable
fun NowPlaying(model: MusicModel, item: MusicItem, top: Dp) {
    val play = remember { FocusRequester() }
    val volumeOrQueue = remember { FocusRequester() }
    InitialFocus(play)
    var showControls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var transportFocused by remember { mutableStateOf(true) }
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
        if (hasQueue) { if (showControls) 287.dp else 322.dp }
        else if (showControls) 330.dp else 368.dp, tween(370),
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
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = top + 4.dp)
            .graphicsLayer { alpha = opacity }, verticalAlignment = Alignment.CenterVertically) {
            KeyButton("Close player", model::back, Modifier.size(41.dp), base = Frost) {
                Symbol(Glyph.DOWN, 18.dp)
            }
            Spacer(Modifier.width(12.dp))
            val heading = if (model.panel == null) "Now Playing"
                else listOf(item.title, item.subtitle).filter { it.isNotBlank() }.joinToString("  ·  ")
            Label(heading, 16, Color.White, FontWeight.SemiBold, Modifier.weight(1f))
            KeyButton("Choose player", { model.panel = Panel.Outputs }, Modifier.height(42.dp), base = Frost) {
                Spacer(Modifier.width(14.dp))
                Symbol(Glyph.SPEAKER, 18.dp)
                Label(model.player?.name ?: "Choose speaker", 14, weight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp).widthIn(max = 240.dp))
                Symbol(Glyph.DOWN, 13.dp)
                Spacer(Modifier.width(13.dp))
            }
        }
        Row(
            Modifier.fillMaxSize().padding(start = 58.dp, end = 67.dp, top = top + 45.dp,
                bottom = if (hasQueue) 129.dp else 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(340.dp), contentAlignment = Alignment.Center) {
                Cover(item, Modifier.widthIn(max = artwork).aspectRatio(1f).shadow(30.dp, RoundedCornerShape(16.dp)), 16.dp)
            }
            Spacer(Modifier.width(39.dp))
            Column(Modifier.weight(1f)) {
                if (item.album.isNotBlank()) {
                    Label(item.album, 16, Color.White.copy(.72f), FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                }
                Label(item.title, 37, Color.White, FontWeight.Bold, spacing = -1.2f)
                if (item.subtitle.isNotBlank()) {
                    Label(item.subtitle, 22, Color.White.copy(.88f), FontWeight.Medium, spacing = -.4f)
                }
                Spacer(Modifier.height(23.dp))
                Timeline(model, cinema = true)
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = opacity }.onPreviewKeyEvent {
                        if (it.type != KeyEventType.KeyDown || it.key != Key.DirectionDown) false
                        else if (transportFocused) focusCurrent() else volumeOrQueue.requestFocus()
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        KeyButton(if (model.playback.shuffled) "Turn shuffle off" else "Turn shuffle on",
                            model::shuffle, Modifier.size(44.dp), selected = model.playback.shuffled) {
                            Symbol(Glyph.SHUFFLE, 22.dp)
                        }
                        KeyButton("Previous track", { model.transport(Transport.PREVIOUS) }, Modifier.size(54.dp)) {
                            Symbol(Glyph.PREVIOUS, 31.dp)
                        }
                        PlayButton(model, Modifier.size(67.dp).focusRequester(play).onFocusChanged { transportFocused = it.isFocused }, cinema = true)
                        KeyButton("Next track", { model.transport(Transport.NEXT) }, Modifier.size(54.dp)) {
                            Symbol(Glyph.NEXT, 31.dp)
                        }
                        FavoriteButton(model, item)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().graphicsLayer { alpha = opacity },
                    verticalAlignment = Alignment.CenterVertically) {
                    model.player?.volume?.let { level ->
                        KeyButton("Volume down", { model.transport(Transport.VOLUME_DOWN) }, Modifier.size(38.dp)) {
                            Symbol(Glyph.MINUS, 16.dp)
                        }
                        Symbol(Glyph.VOLUME, 18.dp, Soft)
                        Label(" $level", 14, Soft)
                        KeyButton("Volume up", { model.transport(Transport.VOLUME_UP) }, Modifier.size(38.dp)) {
                            Symbol(Glyph.PLUS, 16.dp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Pill("Queue", { model.navigate(Page.QUEUE) }, Modifier.focusRequester(volumeOrQueue), base = Frost, icon = Glyph.QUEUE)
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
internal fun elapsedSeconds(state: Playback): Int {
    val duration = state.current?.duration ?: 0
    var elapsed by remember(state) { mutableIntStateOf(state.elapsed) }
    LaunchedEffect(state) {
        while (state.playing && (duration == 0 || elapsed < duration)) {
            delay(1000)
            elapsed++
        }
    }
    return elapsed
}

@Composable
fun Timeline(model: MusicModel, cinema: Boolean = false) {
    val state = model.playback
    val duration = state.current?.duration ?: 0
    val elapsed = elapsedSeconds(state)
    var focused by remember { mutableStateOf(false) }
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
                    .background(if (focused || cinema) Color.White else Accent, CircleShape))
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
        modifier, base = if (cinema) Frost else Accent, tint = if (cinema) Color.White else Color.White) {
        Symbol(if (playing) Glyph.PAUSE else Glyph.PLAY, if (cinema) 30.dp else 23.dp)
    }
}
