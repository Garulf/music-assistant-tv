package com.garulf.musicassistanttv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun Discover(model: MusicModel) {
    Column(Modifier.fillMaxSize()) {
        ShelfHeading("Players")
        PlayersShelf(model)
        Spacer(Modifier.height(8.dp))
        ShelfHeading("From your library") { model.navigate(Page.LIBRARY, Section.ALBUMS) }
        if (model.albums.isEmpty()) {
            EmptyCatalog(model, "Your albums will appear here.", Modifier.height(166.dp))
        } else {
            LazyRow(
                Modifier.fillMaxWidth().height(166.dp).padding(horizontal = Edge - 8.dp).focusGroup(),
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(model.albums) { item ->
                    ArtworkTile(item, { model.panel = Panel.Actions(item) }, Modifier.width(122.dp))
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        ShelfHeading("Favorite tracks")
        if (model.favorites.isEmpty()) {
            Row(Modifier.height(64.dp).padding(horizontal = Edge), verticalAlignment = Alignment.CenterVertically) {
                Symbol(Glyph.HEART, 18.dp, Blush)
                Spacer(Modifier.width(10.dp))
                Label(if (model.loading) "Loading…" else "Select the heart on a track to save it here.", 13, Muted)
            }
        } else {
            LazyRow(
                Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Edge - 8.dp).focusGroup(),
                contentPadding = PaddingValues(horizontal = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(model.favorites, key = { it.uri }) { item ->
                    KeyButton(
                        "Track options for ${item.title}", { model.panel = Panel.Actions(item) },
                        Modifier.width(250.dp).height(58.dp), base = Surface, radius = 10.dp,
                    ) {
                        Spacer(Modifier.width(6.dp))
                        Cover(item, Modifier.size(40.dp))
                        CardText(item.title, item.subtitle)
                        if (item.duration > 0) Label(timeLabel(item.duration), 12)
                        Spacer(Modifier.width(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfHeading(title: String, viewAlbums: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().height(28.dp).padding(start = Edge, end = Edge - 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(title, 16, Color.White, FontWeight.Bold, Modifier.weight(1f))
        if (viewAlbums != null) {
            KeyButton("View all albums", viewAlbums, Modifier.fillMaxHeight(), tint = Sky) {
                Spacer(Modifier.width(10.dp))
                Label("View all", 12, weight = FontWeight.SemiBold)
                Symbol(Glyph.RIGHT, 14.dp)
                Spacer(Modifier.width(5.dp))
            }
        }
    }
}

@Composable
private fun PlayersShelf(model: MusicModel) {
    val start = remember { FocusRequester() }
    val initialId = remember(model.server) { model.player?.id }
    val devices = remember(model.outputs, initialId) { model.outputs.sortedByDescending { it.id == initialId } }
    InitialFocus(start, model.server)
    if (devices.isEmpty()) {
        Row(Modifier.height(64.dp).padding(horizontal = Edge), verticalAlignment = Alignment.CenterVertically) {
            Label(model.playbackError ?: "No players online", 13, Muted, modifier = Modifier.weight(1f))
            Pill("Player settings", { model.panel = Panel.Outputs }, Modifier.focusRequester(start), base = Frost)
        }
        return
    }
    LazyRow(
        Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Edge - 8.dp).focusRequester(start).focusGroup(),
        contentPadding = PaddingValues(horizontal = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(devices, key = { it.id }) { device ->
            val selected = model.player?.id == device.id
            val current = if (selected) model.playback.current else null
            val playing = selected && model.playback.playing
            val state = when {
                playing -> "Playing"
                current != null -> "Paused"
                selected -> "Idle"
                else -> device.volume?.let { "Volume $it%" } ?: "Available"
            }
            KeyButton(
                if (selected) "Open ${device.name}, $state" else "Select ${device.name}, $state",
                { if (selected) model.openPlayer() else model.choose(device) },
                Modifier.width(250.dp).height(58.dp), selected = selected, base = Surface, radius = 10.dp,
            ) {
                Spacer(Modifier.width(6.dp))
                if (current != null) {
                    Cover(current, Modifier.size(40.dp))
                } else {
                    Box(
                        Modifier.size(40.dp).background(LocalContentColor.current.copy(.09f), RoundedCornerShape(7.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Symbol(Glyph.SPEAKER, 23.dp) }
                }
                CardText(device.name, current?.title ?: state)
                if (selected) {
                    val status = when {
                        playing -> Glyph.WAVE
                        current != null -> Glyph.PAUSE
                        else -> Glyph.CHECK
                    }
                    Box(Modifier.size(26.dp).background(Color(0xff00344c), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Symbol(status, 15.dp, Sky)
                    }
                }
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

@Composable
private fun RowScope.CardText(title: String, subtitle: String) {
    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
        Label(title, 14, weight = FontWeight.Bold)
        if (subtitle.isNotBlank()) Label(subtitle, 12, LocalContentColor.current.copy(.78f))
    }
}
