package com.garulf.musicassistanttv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun Home(model: MusicModel) {
    val start = remember { FocusRequester() }
    val current = model.playback.current
    InitialFocus(start, current != null, model.player?.id)
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = Edge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(current, Modifier.size(198.dp).shadow(14.dp))
            Spacer(Modifier.width(29.dp))
            Column(Modifier.weight(1f).height(198.dp), verticalArrangement = Arrangement.Center) {
                if (current == null) {
                    Label(if (model.player == null) "Choose a player" else "Ready to play",
                        33, Color.White, FontWeight.Bold)
                    Label(model.playbackError ?: "Pick an album, playlist or track to start listening.",
                        14, Soft, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                    if (model.player == null) {
                        Pill("Players", { model.panel = Panel.Outputs },
                            Modifier.focusRequester(start), base = Frost, icon = Glyph.SPEAKER)
                    } else {
                        Pill("Browse library", { model.navigate(Page.LIBRARY) },
                            Modifier.focusRequester(start), base = Frost, icon = Glyph.LIBRARY)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Symbol(Glyph.WAVE, 14.dp, Sky)
                        Spacer(Modifier.width(6.dp))
                        Label(if (model.playback.playing) "NOW PLAYING" else "PAUSED", 11,
                            Sky, FontWeight.Bold, spacing = 1.45f)
                    }
                    Spacer(Modifier.height(6.dp))
                    val titleSize = when {
                        current.title.length > 26 -> 23
                        current.title.length > 18 -> 30
                        else -> 38
                    }
                    Label(current.title, titleSize, Color.White, FontWeight.ExtraBold, spacing = -.9f)
                    Label(current.subtitle, 18, Soft, FontWeight.Medium, Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(11.dp))
                    Timeline(model)
                    Spacer(Modifier.height(10.dp))
                    TransportBar(model, start)
                }
            }
            Spacer(Modifier.width(38.dp))
            Box(Modifier.height(183.dp).width(1.dp).background(Color.White.copy(.11f)))
            Spacer(Modifier.width(24.dp))
            Upcoming(model)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = Edge, end = Edge - 7.dp).height(39.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("Albums", 20, Color.White, FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            KeyButton("View all albums", { model.navigate(Page.LIBRARY, Section.ALBUMS) },
                Modifier.height(34.dp), tint = Sky) {
                Label("View all", 13, weight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
                Symbol(Glyph.RIGHT, 15.dp)
                Spacer(Modifier.width(6.dp))
            }
        }
        if (model.albums.isEmpty()) {
            EmptyCatalog(model, "Your albums will appear here.", Modifier.height(181.dp))
        } else {
            LazyRow(
                Modifier.fillMaxWidth().height(181.dp).focusGroup(),
                contentPadding = PaddingValues(horizontal = Edge - 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(model.albums) { item ->
                    ArtworkTile(item, { model.panel = Panel.Actions(item) }, Modifier.width(129.dp))
                }
            }
        }
    }
}

@Composable
private fun Timeline(model: MusicModel) {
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
        Label(timeLabel(elapsed), 12, if (focused) Sky else Soft, modifier = Modifier.testTag("elapsed"))
        val ratio = (elapsed.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(.20f), CircleShape))
            if (duration > 0) {
                Box(Modifier.fillMaxWidth(ratio).height(if (focused) 6.dp else 4.dp)
                    .background(if (focused) Color.White else Blue, CircleShape))
                if (focused) {
                    Box(Modifier.fillMaxWidth(ratio), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.size(11.dp).background(Color.White, CircleShape))
                    }
                }
            }
        }
        Label(if (duration > 0) timeLabel(duration) else "LIVE", 12, Muted)
    }
}

@Composable
private fun TransportBar(model: MusicModel, start: FocusRequester) {
    val state = model.playback
    Row(
        Modifier.fillMaxWidth().height(52.dp).focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KeyButton("Previous track", { model.transport(Transport.PREVIOUS) }, Modifier.size(43.dp)) {
            Symbol(Glyph.PREVIOUS, 22.dp)
        }
        KeyButton(if (state.playing) "Pause" else "Play", { model.transport(Transport.TOGGLE) },
            Modifier.size(51.dp).focusRequester(start), base = Blue, tint = Ink) {
            Symbol(if (state.playing) Glyph.PAUSE else Glyph.PLAY, 24.dp)
        }
        KeyButton("Next track", { model.transport(Transport.NEXT) }, Modifier.size(43.dp)) {
            Symbol(Glyph.NEXT, 22.dp)
        }
        KeyButton(if (state.shuffled) "Turn shuffle off" else "Turn shuffle on",
            model::shuffle, Modifier.size(42.dp), base = if (state.shuffled) Sky else Color.Transparent,
            tint = if (state.shuffled) Ink else Soft) {
            Symbol(Glyph.SHUFFLE, 19.dp)
        }
        Spacer(Modifier.weight(1f))
        model.player?.volume?.let { level ->
            KeyButton("Volume down", { model.transport(Transport.VOLUME_DOWN) }, Modifier.size(36.dp)) {
                Symbol(Glyph.MINUS, 15.dp)
            }
            Symbol(Glyph.VOLUME, 18.dp, Soft)
            Label(level.toString(), 13, Soft)
            KeyButton("Volume up", { model.transport(Transport.VOLUME_UP) }, Modifier.size(36.dp)) {
                Symbol(Glyph.PLUS, 15.dp)
            }
        }
    }
}

@Composable
private fun Upcoming(model: MusicModel) {
    Column(Modifier.width(223.dp).height(198.dp).focusGroup()) {
        KeyButton("Open queue", { model.navigate(Page.QUEUE) }, Modifier.height(32.dp), tint = Muted) {
            Label("UP NEXT", 11, weight = FontWeight.Bold, spacing = 1.4f,
                modifier = Modifier.padding(start = 5.dp))
            Symbol(Glyph.RIGHT, 14.dp)
            Spacer(Modifier.width(6.dp))
        }
        if (model.upcoming.isEmpty()) {
            Label("No more tracks queued", 13, Muted, modifier = Modifier.padding(8.dp))
        }
        model.upcoming.forEachIndexed { index, item ->
            val position = model.playback.index + 1 + index
            KeyButton("Play ${item.title}", { model.jump(position) }, Modifier.fillMaxWidth().height(54.dp),
                radius = 6.dp) {
                Spacer(Modifier.width(5.dp))
                Cover(item, Modifier.size(39.dp))
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Label(item.title, 14, weight = FontWeight.Bold)
                    Label(item.subtitle, 12, color = androidx.compose.material3.LocalContentColor.current.copy(.72f))
                }
                Spacer(Modifier.width(6.dp))
            }
        }
    }
}
