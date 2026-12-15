package com.garulf.musicassistanttv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage

val Ink = Color(0xff100f14)
val Soft = Color(0xffecebf0)
val Muted = Color(0xffb8b4bf)
val Accent = Color(0xffff5071)
val Blush = Color(0xffff8298)
val Surface = Color(0xff252329)
val Frost = Color.White.copy(alpha = .11f)
val Edge = 38.dp

@Composable
fun InitialFocus(target: FocusRequester, vararg keys: Any?) {
    val input = LocalInputModeManager.current
    LaunchedEffect(target, *keys) {
        input.requestInputMode(InputMode.Keyboard)
        withFrameNanos { }
        target.requestFocus()
    }
}

@Composable
fun Label(
    text: String,
    size: Int = 14,
    color: Color = LocalContentColor.current,
    weight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
    spacing: Float = 0f,
) {
    Text(
        text, modifier, color, fontSize = size.sp, fontWeight = weight,
        letterSpacing = spacing.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        lineHeight = (size + 4).sp,
    )
}

@Composable
fun KeyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    base: Color = Color.Transparent,
    tint: Color = Soft,
    radius: Dp = 24.dp,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.045f else 1f, tween(110))
    val shape = RoundedCornerShape(radius)
    val fill = when {
        focused -> Color.White
        selected -> Color.White.copy(.16f)
        else -> base
    }
    val foreground = when {
        focused -> Ink
        selected -> Color.White
        else -> tint
    }
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .padding(2.dp)
            .background(fill, shape)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, role = Role.Button, onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides foreground) { content() }
    }
}

@Composable
fun Pill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    base: Color = Color.Transparent,
    icon: Glyph? = null,
) {
    KeyButton(label, onClick, modifier.height(38.dp), selected, base) {
        Spacer(Modifier.width(13.dp))
        if (icon != null) {
            Symbol(icon, 15.dp)
            Spacer(Modifier.width(7.dp))
        }
        Label(label, 13, weight = FontWeight.SemiBold)
        Spacer(Modifier.width(13.dp))
    }
}

@Composable
fun Cover(item: MusicItem?, modifier: Modifier, radius: Dp = 8.dp) {
    val art = item?.image
    val colors = listOf(Color(0xff8e3651), Color(0xff335371), Color(0xff4c347d), Color(0xff357267))
    val color = colors[(item?.title.hashCode()).mod(colors.size)]
    Box(
        modifier.clip(RoundedCornerShape(radius)).background(Brush.linearGradient(listOf(color, Ink))),
        contentAlignment = Alignment.Center,
    ) {
        Symbol(if (item?.kind == "playlist") Glyph.PLAYLIST else Glyph.TRACK, 28.dp, Soft.copy(.6f))
        if (art != null && (art.startsWith("cover:") || art.startsWith("mix:"))) {
            val mix = art.startsWith("mix:")
            val id = art.substringAfter(':').toInt()
            val records = checkNotNull(if (mix) LocalMixes.current else LocalRecords.current)
            val width = records.width / if (mix) 1 else 3
            val height = records.height / 3
            Canvas(Modifier.fillMaxSize()) {
                val ratio = size.width / size.height
                val sw = minOf(width, (height * ratio).toInt()) - 4
                val sh = minOf(height, (width / ratio).toInt()) - 4
                drawImage(
                    records, srcOffset = IntOffset((if (mix) 0 else id % 3 * width) + (width - sw) / 2,
                        (if (mix) id else id / 3) * height + (height - sh) / 2),
                    srcSize = IntSize(sw, sh),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        } else if (art != null) {
            AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun ArtworkTile(item: MusicItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.055f else 1f, tween(145))
    Column(
        modifier.onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, role = Role.Button, onClick = onClick,
            ),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(2.5.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(11.dp))
                .padding(3.5.dp),
        ) {
            Cover(item, Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 3.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Label(item.title, 14, Color.White, FontWeight.SemiBold, Modifier.weight(1f), spacing = -.2f)
            if (item.favorite) Symbol(Glyph.HEART_FILLED, 13.dp, Blush)
        }
        Label(item.subtitle.ifBlank { item.kind.replaceFirstChar { it.uppercase() } }, 12,
            if (focused) Soft else Muted, modifier = Modifier.padding(start = 4.dp))
    }
}

fun timeLabel(seconds: Int): String {
    val minutes = seconds / 60
    val rest = (seconds % 60).toString().padStart(2, '0')
    if (minutes < 60) return "$minutes:$rest"
    return "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$rest"
}

@Composable
fun FavoriteButton(model: MusicModel, item: MusicItem) {
    if (item.kind !in listOf("album", "playlist", "track") || (!model.preview && "://" !in item.uri)) return
    KeyButton(
        if (item.favorite) "Remove from favorites" else "Add to favorites",
        { model.toggleFavorite(item) },
        Modifier.size(40.dp),
        tint = if (item.favorite) Blush else Soft,
    ) {
        Symbol(if (item.favorite) Glyph.HEART_FILLED else Glyph.HEART, 20.dp)
    }
}
