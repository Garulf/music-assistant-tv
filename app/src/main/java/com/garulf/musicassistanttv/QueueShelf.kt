package com.garulf.musicassistanttv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val WINDOW_STEP = 16

@Composable
fun QueueShelf(
    model: MusicModel,
    play: FocusRequester,
    covers: MutableMap<Int, FocusRequester>,
    onBrowsing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback = model.playback
    val current = playback.index.coerceIn(0, playback.total - 1)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current)
    val window by remember { derivedStateOf { list.firstVisibleItemIndex / WINDOW_STEP } }
    var offset by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf(emptyList<MusicItem>()) }
    var cursor by remember { mutableIntStateOf(current) }
    var browsing by remember { mutableStateOf(false) }

    LaunchedEffect(playback.queueId, playback.total, playback.shuffled, window, current) {
        val start = ((window - 1) * WINDOW_STEP).coerceAtLeast(0)
        while (true) {
            val result = model.fetchQueue(playback.queueId, start, WINDOW_STEP * 3)
            if (result != null) {
                offset = start
                tracks = result
            }
            delay(15_000)
        }
    }
    LaunchedEffect(playback.queueId, current, browsing) {
        if (!browsing) {
            cursor = current
            list.scrollToItem((current - 1).coerceAtLeast(0))
        }
    }

    Column(modifier.fillMaxWidth().height(116.dp)) {
        Row(
            Modifier.fillMaxWidth().height(23.dp).padding(horizontal = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("Queue", 14, Color.White, FontWeight.Bold)
            Label("  ${cursor + 1} / ${playback.total}", 12, Muted)
            Spacer(Modifier.width(15.dp))
            val target = tracks.getOrNull(cursor - offset)
            if (browsing && target != null) {
                Label(listOf(target.title, target.subtitle).filter { it.isNotEmpty() }.joinToString("  ·  "),
                    14, Color.White, FontWeight.SemiBold)
            }
        }
        LazyRow(
            Modifier.fillMaxWidth().height(93.dp).padding(horizontal = 48.dp)
                .onFocusChanged { browsing = it.hasFocus; onBrowsing(it.hasFocus) }.focusGroup(),
            state = list,
            contentPadding = PaddingValues(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(playback.total) { index ->
                val active = index == current
                val item = if (active) playback.current else tracks.getOrNull(index - offset)
                val focus = remember { FocusRequester() }
                DisposableEffect(index, focus) {
                    covers[index] = focus
                    onDispose { covers.remove(index, focus) }
                }
                QueueCover(
                    item, index, active, playback.playing,
                    Modifier.focusRequester(focus).focusProperties { up = play }
                        .onFocusChanged { if (it.isFocused) cursor = index },
                ) {
                    play.requestFocus()
                    if (!active && item != null) model.jump(index)
                }
            }
        }
    }
}

@Composable
private fun QueueCover(
    item: MusicItem?,
    index: Int,
    active: Boolean,
    playing: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(115))
    val outline = when {
        focused -> Color.White
        active -> Accent
        else -> Color.Transparent
    }
    Box(
        modifier.size(84.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .border(2.dp, outline, RoundedCornerShape(10.dp))
            .padding(4.dp)
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                contentDescription = "Queue item ${index + 1}, ${item?.title ?: "Loading"}"
                selected = active
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, role = Role.Button, onClick = onClick,
            ),
    ) {
        Cover(item, Modifier.fillMaxSize(), 6.dp)
        if (active) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(5.dp).size(22.dp)
                    .background(Color.Black.copy(.77f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Symbol(if (playing) Glyph.WAVE else Glyph.PAUSE, 14.dp, Color.White) }
        }
    }
}
