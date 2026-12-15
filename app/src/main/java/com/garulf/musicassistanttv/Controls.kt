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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage

val Ink = Color(0xff0c1723)
val Soft = Color(0xffdfe6ef)
val Muted = Color(0xffa7b6c6)
val Sky = Color(0xff67c4ff)
val Blue = Color(0xff1a9fff)
val Frost = Color.White.copy(alpha = .10f)
val Edge = 33.dp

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
        selected -> Color.White.copy(.19f)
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
            .then(if (focused) Modifier.border(1.5.dp, Color.White.copy(.65f), shape) else Modifier)
            .padding(3.dp)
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
fun Cover(item: MusicItem?, modifier: Modifier) {
    val art = item?.image
    Box(
        modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xff233649)),
        contentAlignment = Alignment.Center,
    ) {
        Symbol(Glyph.RECORD, 28.dp, Muted)
        if (art != null && art.startsWith("cover:")) {
            val id = art.substringAfter(':').toInt()
            val records = checkNotNull(LocalRecords.current)
            val width = records.width / 3
            Canvas(Modifier.fillMaxSize()) {
                drawImage(
                    records, srcOffset = IntOffset(id % 3 * width + 2, id / 3 * width + 2),
                    srcSize = IntSize(width - 4, width - 4),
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
    val scale by animateFloatAsState(if (focused) 1.045f else 1f, tween(120))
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
                .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(7.dp))
                .padding(3.5.dp),
        ) {
            Cover(item, Modifier.fillMaxSize())
        }
        Label(item.title, 13, Color.White, FontWeight.Bold, Modifier.padding(start = 4.dp, top = 3.dp))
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
