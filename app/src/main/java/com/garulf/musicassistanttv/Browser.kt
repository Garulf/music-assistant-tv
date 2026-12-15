package com.garulf.musicassistanttv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
    var listMode by remember { mutableStateOf(false) }
    val content = remember { FocusRequester() }
    val focusGrid = page == Page.LIBRARY && model.catalog.isNotEmpty()
    InitialFocus(if (focusGrid) content else start, page, model.section)
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = Edge).fillMaxWidth().height(65.dp).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(if (page == Page.LIBRARY) model.section.label else page.label, 26, Color.White, FontWeight.Bold)
            Spacer(Modifier.width(20.dp))
            when (page) {
                Page.LIBRARY -> {
                    if (model.section == Section.FAVORITES) {
                        listOf(Section.TRACKS, Section.ALBUMS, Section.PLAYLISTS).forEach { filter ->
                            Pill(filter.label, { model.filterFavorites(filter) },
                                selected = model.favoriteSection == filter)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    KeyButton(if (listMode) "Grid view" else "List view", { listMode = !listMode },
                        Modifier.size(40.dp).focusRequester(start), base = Frost) {
                        Symbol(if (listMode) Glyph.GRID else Glyph.LIST)
                    }
                }
                Page.SEARCH -> SearchBox(model, start)
                Page.QUEUE -> {
                    Label(if (model.playback.total == 1) "1 track" else "${model.playback.total} tracks", 15, Muted)
                    Spacer(Modifier.weight(1f))
                    Pill("Back to player", model::openPlayer,
                        Modifier.focusRequester(start), base = Frost, icon = Glyph.WAVE)
                }
                Page.HOME -> Unit
            }
        }
        if (model.catalog.isEmpty()) {
            val message = when (page) {
                Page.QUEUE -> "The queue is empty. Choose music from your library."
                Page.SEARCH -> if (model.query.isBlank()) "Search for a track, album or playlist."
                    else "No matches. Try another title or artist."
                else -> "Nothing in ${model.section.label.lowercase()} yet."
            }
            EmptyCatalog(model, message, Modifier.fillMaxSize())
        } else if (page == Page.QUEUE || (page == Page.LIBRARY && listMode)) {
            key(page, model.section) { CatalogList(model, content) }
        } else {
            key(model.section, page, model.query) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.focusRequester(content),
                    contentPadding = PaddingValues(horizontal = Edge - 4.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    items(model.catalog) { item ->
                        ArtworkTile(item, { model.panel = Panel.Actions(item) })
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
        delay(380)
        model.reload()
    }
    OutlinedTextField(
        value = model.query,
        onValueChange = { model.query = it },
        modifier = Modifier.width(470.dp).focusRequester(start),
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
        Pill("Clear", { model.query = ""; start.requestFocus() })
    }
}

@Composable
private fun CatalogList(model: MusicModel, content: FocusRequester) {
    val queue = model.page == Page.QUEUE
    LazyColumn(
        Modifier.fillMaxWidth().focusRequester(content),
        contentPadding = PaddingValues(horizontal = Edge - 3.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(model.catalog) { index, item ->
            val playing = queue && index == model.playback.index
            val label = if (queue) "Play ${item.title}" else "Options for ${item.title}"
            KeyButton(label, {
                if (queue) model.jump(index) else model.panel = Panel.Actions(item)
            }, Modifier.fillMaxWidth().height(58.dp),
                base = if (playing) Blue.copy(.25f) else Color.White.copy(.045f), radius = 7.dp) {
                Box(Modifier.width(50.dp), contentAlignment = Alignment.Center) {
                    if (playing) Symbol(Glyph.WAVE) else Label((index + 1).toString())
                }
                Cover(item, Modifier.size(43.dp))
                Spacer(Modifier.width(16.dp))
                Label(item.title, 16, weight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
                Label(item.subtitle, 14, LocalContentColor.current.copy(.75f), modifier = Modifier.weight(1f))
                if (item.favorite) {
                    Symbol(Glyph.HEART_FILLED, 15.dp)
                    Spacer(Modifier.width(15.dp))
                }
                Label(if (item.duration > 0) timeLabel(item.duration) else "", 13)
                Spacer(Modifier.width(22.dp))
            }
        }
        if (model.hasMore || model.loading) item { More(model) }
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
