package com.garulf.musicassistanttv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

val MusicModel.shelves get() = buildList {
    if (playlists.isNotEmpty()) add(Shelf("Your Playlists", playlists))
    if (albums.isNotEmpty()) add(Shelf("From Your Library", albums))
    if (favorites.isNotEmpty()) add(Shelf("Favorite Tracks", favorites))
    addAll(recommendations)
}

@Composable
fun Discover(model: MusicModel, top: Dp) {
    val rows = model.shelves
    if (rows.isEmpty()) {
        EmptyCatalog(model, "Your music will appear here when you add it to your library.", Modifier.fillMaxSize())
        return
    }
    val initial = remember { FocusRequester() }
    val compact = ((top - 12.dp) / 45.dp).coerceIn(0f, 1f)
    val returnTo = model.lastPlaylistUri
    val firstShelf = rows.indexOfFirst { shelf -> shelf.items.any { it.uri == returnTo } }.coerceAtLeast(0)
    InitialFocus(initial)
    LazyColumn(
        Modifier.fillMaxSize(),
        state = rememberLazyListState(firstShelf),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp - 9.dp * compact),
    ) {
        itemsIndexed(rows, key = { index, shelf -> "$index:${shelf.title}" }) { index, shelf ->
            val group = remember { BringIntoViewRequester() }
            val scope = rememberCoroutineScope()
            val firstItem = shelf.items.indexOfFirst { it.uri == returnTo }.coerceAtLeast(0)
            val featured = shelf.items.first().kind == "playlist" && shelf.items.all { it.kind == "playlist" }
            Column(Modifier.fillMaxWidth().bringIntoViewRequester(group)
                .onFocusChanged { if (it.hasFocus) scope.launch { group.bringIntoView() } }.focusGroup()) {
                Row(Modifier.padding(start = Edge).height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(shelf.title, 22, Color.White, FontWeight.Bold, spacing = -.55f)
                }
                LazyRow(
                    Modifier.fillMaxWidth(),
                    state = rememberLazyListState(firstItem),
                    contentPadding = PaddingValues(horizontal = Edge - 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    itemsIndexed(shelf.items) { position, item ->
                        val start = if (index == firstShelf && position == firstItem) Modifier.focusRequester(initial) else Modifier
                        val choose = { model.openItem(item) }
                        if (featured) PlaylistTile(item, choose, start.width(291.dp).height(151.dp - 19.dp * compact))
                        else ArtworkTile(item, choose, start.width(141.dp - 19.dp * compact))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistTile(item: MusicItem, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.035f else 1f, tween(150))
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .border(2.5.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
            .padding(4.dp).clip(RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Cover(item, Modifier.fillMaxSize(), 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Transparent, .32f to Color.Transparent, 1f to Color.Black.copy(.83f),
        )))
        Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(item.title, 21, Color.White, FontWeight.Bold, spacing = -.65f)
                if (item.subtitle.isNotBlank()) Label(item.subtitle, 13, Soft)
            }
            Box(Modifier.size(33.dp).background(Color.White.copy(.20f), CircleShape),
                contentAlignment = Alignment.Center) {
                Symbol(Glyph.PLAYLIST, 18.dp, Color.White)
            }
        }
    }
}
