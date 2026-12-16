package com.garulf.musicassistanttv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun Playlist(model: MusicModel) {
    val item = model.playlist ?: return
    val tracks = model.playlistTracks
    val start = remember { FocusRequester() }
    val track = remember { FocusRequester() }
    val initialTrack = remember { model.playlistTrackIndex }
    InitialFocus(if (initialTrack >= 0) track else start)
    Row(Modifier.fillMaxSize().padding(start = Edge, bottom = 20.dp)) {
        Column(Modifier.width(292.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Cover(item, Modifier.size(268.dp).shadow(18.dp, RoundedCornerShape(14.dp)), 14.dp)
            Spacer(Modifier.height(16.dp))
            Label("PLAYLIST", 11, Blush, FontWeight.Bold, spacing = 1.5f)
            Label(item.title, 24, weight = FontWeight.Bold, spacing = -.6f)
            if (item.subtitle.isNotBlank()) Label(item.subtitle, 14, Muted)
            if (tracks != null) {
                val count = if (tracks.size == 1) "1 track" else "${tracks.size} tracks"
                val duration = remember(tracks) {
                    if (tracks.isNotEmpty() && tracks.all { it.duration > 0 }) timeLabel(tracks.sumOf { it.duration })
                    else null
                }
                val details = listOfNotNull(count.takeUnless { it == item.subtitle }, duration)
                if (details.isNotEmpty()) Label(details.joinToString("  ·  "), 14, Muted)
            }
        }
        Column(Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Edge - 3.dp).focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val player = model.player
                if (player == null) {
                    Pill("Choose player", { model.panel = Panel.Outputs }, Modifier.focusRequester(start), base = Frost)
                } else {
                    Pill("Play now", { model.play(item, false) }, Modifier.focusRequester(start),
                        base = Accent, icon = Glyph.PLAY)
                    Pill("Add to queue", { model.play(item, true) }, base = Frost, icon = Glyph.PLUS)
                }
                FavoriteButton(model, item)
                Spacer(Modifier.weight(1f))
                if (player != null) Label("On ${player.name}", 13, Muted)
            }
            if (!tracks.isNullOrEmpty()) {
                CatalogList(model, track, initialTrack.coerceAtLeast(0))
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    val error = model.playlistError
                    Label(error ?: if (tracks == null) "Loading…" else "This playlist is empty.", 15, Muted)
                    if (error != null) Pill("Try again", model::loadPlaylist, base = Frost)
                }
            }
        }
    }
}
