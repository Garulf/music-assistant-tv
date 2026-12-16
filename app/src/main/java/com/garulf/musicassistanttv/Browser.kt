package com.garulf.musicassistanttv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun Browser(model: MusicModel) {
    val start = remember { FocusRequester() }
    val page = model.page
    val listMode = model.libraryListMode
    val content = remember { FocusRequester() }
    val returning = model.lastPlaylistUri
    val first = if (returning == null) 0 else model.catalog.indexOfFirst { it.uri == returning }.coerceAtLeast(0)
    val focusCatalog = (page == Page.LIBRARY || returning != null) && model.catalog.isNotEmpty()
    InitialFocus(if (focusCatalog) content else start, page, model.section, model.favoriteSection)
    if (page == Page.QUEUE) {
        QueuePage(model, start, content)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = Edge).focusGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            if (page == Page.LIBRARY) {
                Label("Library", 27, Color.White, FontWeight.Bold, spacing = -.7f)
                Spacer(Modifier.width(28.dp))
                Section.entries.forEach { section ->
                    Pill(section.label, { model.navigate(Page.LIBRARY, section) }, selected = model.section == section)
                }
                Spacer(Modifier.weight(1f))
                KeyButton(if (listMode) "Grid view" else "List view", { model.libraryListMode = !listMode },
                    Modifier.size(40.dp).focusRequester(start), base = Frost) {
                    Symbol(if (listMode) Glyph.GRID else Glyph.LIST)
                }
            } else {
                Label("Search", 27, Color.White, FontWeight.Bold, spacing = -.7f)
                Spacer(Modifier.width(28.dp))
                SearchBox(model, start)
            }
        }
        if (page == Page.LIBRARY && model.section == Section.FAVORITES) {
            Row(Modifier.padding(horizontal = Edge).focusGroup()) {
                listOf(Section.TRACKS, Section.ALBUMS, Section.PLAYLISTS).forEach { filter ->
                    Pill(filter.label, { model.filterFavorites(filter) }, selected = model.favoriteSection == filter)
                }
            }
        }
        if (page == Page.SEARCH && model.query.isBlank() && model.albums.isNotEmpty()) {
            Label("Browse Albums", 19, weight = FontWeight.Bold,
                modifier = Modifier.padding(start = Edge, top = 18.dp, bottom = 8.dp))
            LazyVerticalGrid(columns = GridCells.Fixed(6),
                contentPadding = PaddingValues(horizontal = Edge - 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(model.albums) { item -> ArtworkTile(item, { model.openItem(item) }) }
            }
            return@Column
        }
        if (model.catalog.isEmpty()) {
            val message = when (page) {
                Page.SEARCH -> if (model.query.isBlank()) "Search for a track, album or playlist."
                    else "No matches. Try another title or artist."
                else -> "Nothing in ${model.section.label.lowercase()} yet."
            }
            EmptyCatalog(model, message, Modifier.fillMaxSize())
        } else if (page == Page.LIBRARY && listMode) {
            key(page, model.section, model.favoriteSection) { CatalogList(model, content, first) }
        } else {
            key(model.section, model.favoriteSection, page, model.query) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    state = rememberLazyGridState(first),
                    contentPadding = PaddingValues(horizontal = Edge - 4.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    itemsIndexed(model.catalog) { index, item ->
                        ArtworkTile(item, { model.openItem(item) },
                            if (index == first) Modifier.focusRequester(content) else Modifier)
                    }
                    if (model.hasMore || model.loading) {
                        item(span = { GridItemSpan(maxLineSpan) }) { More(model) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBox(model: MusicModel, start: FocusRequester) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(model.query) {
        if (model.lastPlaylistUri == null && model.query.isNotBlank()) {
            delay(380)
            model.reload()
        }
    }
    OutlinedTextField(
        value = model.query,
        onValueChange = model::search,
        modifier = Modifier.width(575.dp).focusRequester(start),
        shape = RoundedCornerShape(24.dp),
        placeholder = { Label("Tracks, albums and playlists", 15, Muted) },
        leadingIcon = { Symbol(Glyph.SEARCH, 20.dp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            keyboard?.hide()
            focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
        }),
    )
    if (model.query.isNotBlank()) {
        Pill("Clear", { model.search(""); start.requestFocus() })
    }
}

@Composable
private fun QueuePage(model: MusicModel, start: FocusRequester, content: FocusRequester) {
    val song = model.playback.current
    Row(Modifier.fillMaxSize().padding(start = Edge, bottom = 20.dp)) {
        Column(Modifier.width(292.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Cover(song, Modifier.size(258.dp), 12.dp)
            Spacer(Modifier.height(12.dp))
            Label(song?.title ?: "Nothing playing", 21, weight = FontWeight.Bold, spacing = -.35f)
            Label(song?.subtitle ?: model.player?.name.orEmpty(), 15, Muted)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song != null) {
                    PlayButton(model, Modifier.size(48.dp))
                    FavoriteButton(model, song)
                    Pill("Back to player", model::openPlayer, Modifier.focusRequester(start), base = Frost, icon = Glyph.WAVE)
                } else {
                    Pill("Browse music", { model.navigate(Page.HOME) }, Modifier.focusRequester(start), base = Frost)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Row(Modifier.padding(horizontal = Edge).height(45.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Label("Queue", 25, weight = FontWeight.Bold, spacing = -.6f)
                Spacer(Modifier.width(14.dp))
                Label(if (model.playback.total == 1) "1 track" else "${model.playback.total} tracks", 14, Muted)
            }
            if (model.catalog.isEmpty()) EmptyCatalog(model, "The queue is empty.", Modifier.fillMaxSize())
            else CatalogList(model, content)
        }
    }
}

@Composable
internal fun CatalogList(model: MusicModel, content: FocusRequester, first: Int = 0) {
    val queue = model.page == Page.QUEUE
    val tracks = if (model.playlist != null) model.playlistTracks.orEmpty() else model.catalog
    LazyColumn(
        Modifier.fillMaxWidth(),
        state = rememberLazyListState(first),
        contentPadding = PaddingValues(horizontal = Edge - 3.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(tracks) { index, item ->
            val playing = queue && index == model.playback.index
            val label = if (queue) "Play ${item.title}" else "Options for ${item.title}"
            KeyButton(label, {
                if (queue) model.jump(index) else model.openItem(item, index)
            }, Modifier.fillMaxWidth().height(58.dp)
                .then(if (index == first) Modifier.focusRequester(content) else Modifier),
                base = if (playing) Accent.copy(.28f) else Color.White.copy(.055f), radius = 12.dp) {
                Box(Modifier.width(50.dp), contentAlignment = Alignment.Center) {
                    if (playing) Symbol(Glyph.WAVE) else Label((index + 1).toString())
                }
                Cover(item, Modifier.size(43.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Label(item.title, 15, weight = FontWeight.SemiBold)
                    Label(item.subtitle, 13, LocalContentColor.current.copy(.75f))
                }
                if (item.favorite) {
                    Symbol(Glyph.HEART_FILLED, 15.dp)
                    Spacer(Modifier.width(15.dp))
                }
                Label(if (item.duration > 0) timeLabel(item.duration) else "", 13)
                Spacer(Modifier.width(22.dp))
            }
        }
        if (model.playlist == null && (model.hasMore || model.loading)) item { More(model) }
    }
}

@Composable
private fun More(model: MusicModel) {
    Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        model.catalogError?.let { Label(it, 13, Muted) }
        Pill(if (model.loading) "Loading…" else "Load more", { model.reload(more = true) }, base = Frost)
    }
}

@Composable
fun EmptyCatalog(model: MusicModel, message: String, modifier: Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Label(if (model.loading) "Loading…" else model.catalogError ?: message, 15, Muted)
        if (model.catalogError != null) Pill("Try again", { model.reload() }, base = Frost)
    }
}
