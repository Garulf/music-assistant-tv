package com.garulf.musicassistanttv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Glyph {
    WAVE, HOME, SEARCH, LIBRARY, QUEUE, SPEAKER, SETTINGS, DOWN, RIGHT, SHUFFLE,
    PREVIOUS, PLAY, PAUSE, NEXT, VOLUME, MINUS, PLUS, BACK, CHECK, RECORD,
    COMPASS, HEART, HEART_FILLED, TRACK, PLAYLIST, GRID, LIST, BRAND,
}

@Composable
fun Symbol(icon: Glyph, size: Dp = 20.dp, color: Color = LocalContentColor.current) {
    Canvas(Modifier.size(size)) {
        scale(this.size.minDimension / 24f, pivot = Offset.Zero) {
            drawGlyph(icon, color)
        }
    }
}

private val outline = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.drawGlyph(icon: Glyph, color: Color) {
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 2f) {
        drawLine(color, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)
    }

    fun trace(shape: Path.() -> Unit) {
        drawPath(Path().apply(shape), color, style = outline)
    }

    fun play(start: Float, tip: Float, halfHeight: Float) {
        val inset = if (tip > start) 1.5f else -1.5f
        drawPath(
            Path().apply {
                moveTo(start, 14f - halfHeight)
                quadraticTo(start, 11.6f - halfHeight, start + inset, 12.5f - halfHeight)
                lineTo(tip - inset, 11f)
                quadraticTo(tip + inset * 0.25f, 12f, tip - inset, 13f)
                lineTo(start + inset, 11.5f + halfHeight)
                quadraticTo(start, 12.4f + halfHeight, start, 10f + halfHeight)
                close()
            },
            color,
        )
    }

    when (icon) {
        Glyph.BRAND -> drawBrand()
        Glyph.WAVE -> {
            line(3f, 10f, 3f, 14f, 3f)
            line(7.5f, 5.5f, 7.5f, 18.5f, 3f)
            line(12f, 2.5f, 12f, 21.5f, 3f)
            line(16.5f, 7.5f, 16.5f, 16.5f, 3f)
            line(21f, 10.5f, 21f, 13.5f, 3f)
        }
        Glyph.HOME -> trace {
            moveTo(3f, 10f)
            lineTo(12f, 2.5f)
            lineTo(21f, 10f)
            lineTo(21f, 19f)
            quadraticTo(21f, 21f, 19f, 21f)
            lineTo(15f, 21f)
            lineTo(15f, 14f)
            lineTo(9f, 14f)
            lineTo(9f, 21f)
            lineTo(5f, 21f)
            quadraticTo(3f, 21f, 3f, 19f)
            close()
        }
        Glyph.SEARCH -> {
            drawCircle(color, 7.5f, Offset(10.5f, 10.5f), style = outline)
            line(16f, 16f, 21f, 21f)
        }
        Glyph.COMPASS -> {
            drawCircle(color, 10f, Offset(12f, 12f), style = outline)
            trace {
                moveTo(17f, 7f)
                lineTo(14f, 14f)
                lineTo(7f, 17f)
                lineTo(10f, 10f)
                close()
            }
        }
        Glyph.HEART, Glyph.HEART_FILLED -> {
            val heart = Path().apply {
                moveTo(12f, 21f)
                cubicTo(10f, 19.3f, 2f, 13.7f, 2f, 9f)
                cubicTo(2f, 3.3f, 8.5f, 1.5f, 12f, 6f)
                cubicTo(15.5f, 1.5f, 22f, 3.3f, 22f, 9f)
                cubicTo(22f, 13.7f, 14f, 19.3f, 12f, 21f)
                close()
            }
            if (icon == Glyph.HEART_FILLED) drawPath(heart, color)
            drawPath(heart, color, style = outline)
        }
        Glyph.TRACK -> {
            drawCircle(color, 4.5f, Offset(8.5f, 17f))
            line(12f, 17f, 12f, 3.5f)
            drawRoundRect(color, Offset(11f, 2.5f), Size(9f, 5f), CornerRadius(1f))
        }
        Glyph.PLAYLIST -> {
            line(3f, 5f, 13f, 5f)
            line(3f, 11f, 13f, 11f)
            line(3f, 17f, 8f, 17f)
            drawCircle(color, 3.5f, Offset(14.5f, 17.5f))
            line(17f, 17.5f, 17f, 5f)
            drawRoundRect(color, Offset(16f, 4f), Size(6.5f, 4f), CornerRadius(1f))
        }
        Glyph.GRID -> {
            for (row in 0..1) {
                for (column in 0..1) {
                    val corner = Offset(3f + column * 11f, 3f + row * 11f)
                    drawRoundRect(color, corner, Size(7f, 7f), CornerRadius(1.25f), style = outline)
                }
            }
        }
        Glyph.LIST -> {
            for (row in 0..2) {
                val y = 5f + row * 7f
                drawCircle(color, 1.5f, Offset(4f, y))
                line(9f, y, 21f, y)
            }
        }
        Glyph.LIBRARY -> {
            line(3f, 4f, 3f, 20f)
            line(8f, 4f, 8f, 20f)
            line(13f, 4f, 13f, 20f)
            line(17f, 5f, 21f, 20f)
        }
        Glyph.QUEUE -> {
            line(3f, 5f, 21f, 5f)
            line(3f, 12f, 11f, 12f)
            line(3f, 19f, 11f, 19f)
            drawPath(Path().apply {
                moveTo(15f, 10f)
                lineTo(22.5f, 15.5f)
                lineTo(15f, 21f)
                close()
            }, color)
        }
        Glyph.SPEAKER -> {
            drawRoundRect(color, Offset(4.5f, 2f), Size(15f, 20f), CornerRadius(2.5f), style = outline)
            drawCircle(color, 1.4f, Offset(12f, 6.5f))
            drawCircle(color, 3.8f, Offset(12f, 14.5f), style = outline)
        }
        Glyph.SETTINGS -> {
            trace {
                moveTo(10f, 2f)
                lineTo(14f, 2f)
                lineTo(15f, 5f)
                lineTo(17f, 6.2f)
                lineTo(20f, 5.5f)
                lineTo(22f, 9f)
                lineTo(20f, 11f)
                lineTo(20f, 13f)
                lineTo(22f, 15f)
                lineTo(20f, 18.5f)
                lineTo(17f, 17.8f)
                lineTo(15f, 19f)
                lineTo(14f, 22f)
                lineTo(10f, 22f)
                lineTo(9f, 19f)
                lineTo(7f, 17.8f)
                lineTo(4f, 18.5f)
                lineTo(2f, 15f)
                lineTo(4f, 13f)
                lineTo(4f, 11f)
                lineTo(2f, 9f)
                lineTo(4f, 5.5f)
                lineTo(7f, 6.2f)
                lineTo(9f, 5f)
                close()
            }
            drawCircle(color, 3.5f, Offset(12f, 12f), style = outline)
        }
        Glyph.DOWN -> trace {
            moveTo(6f, 9f)
            lineTo(12f, 15f)
            lineTo(18f, 9f)
        }
        Glyph.RIGHT -> trace {
            moveTo(9f, 6f)
            lineTo(15f, 12f)
            lineTo(9f, 18f)
        }
        Glyph.SHUFFLE -> trace {
            moveTo(2f, 6f)
            cubicTo(11f, 6f, 11f, 18f, 18f, 18f)
            lineTo(21f, 18f)
            moveTo(18f, 15f)
            lineTo(21f, 18f)
            lineTo(18f, 21f)
            moveTo(2f, 18f)
            quadraticTo(6f, 18f, 8.5f, 15f)
            moveTo(13.5f, 9f)
            quadraticTo(15.8f, 6f, 18f, 6f)
            lineTo(21f, 6f)
            moveTo(18f, 3f)
            lineTo(21f, 6f)
            lineTo(18f, 9f)
        }
        Glyph.PREVIOUS -> {
            line(5.5f, 5.5f, 5.5f, 18.5f, 3f)
            play(20f, 7f, 8f)
        }
        Glyph.PLAY -> play(5.5f, 22f, 9.5f)
        Glyph.PAUSE -> {
            drawRoundRect(color, Offset(5f, 4f), Size(5f, 16f), CornerRadius(1.2f))
            drawRoundRect(color, Offset(14f, 4f), Size(5f, 16f), CornerRadius(1.2f))
        }
        Glyph.NEXT -> {
            play(4f, 17f, 8f)
            line(18.5f, 5.5f, 18.5f, 18.5f, 3f)
        }
        Glyph.VOLUME -> trace {
            moveTo(2f, 9f)
            lineTo(6f, 9f)
            lineTo(12f, 4f)
            lineTo(12f, 20f)
            lineTo(6f, 15f)
            lineTo(2f, 15f)
            close()
            moveTo(16f, 8.5f)
            quadraticTo(19f, 12f, 16f, 15.5f)
            moveTo(19f, 5.5f)
            quadraticTo(24.5f, 12f, 19f, 18.5f)
        }
        Glyph.MINUS -> line(4f, 12f, 20f, 12f)
        Glyph.PLUS -> {
            line(4f, 12f, 20f, 12f)
            line(12f, 4f, 12f, 20f)
        }
        Glyph.BACK -> {
            line(4f, 12f, 21f, 12f)
            trace {
                moveTo(11f, 5f)
                lineTo(4f, 12f)
                lineTo(11f, 19f)
            }
        }
        Glyph.CHECK -> trace {
            moveTo(3f, 12.5f)
            lineTo(9f, 18.5f)
            lineTo(21f, 5.5f)
        }
        Glyph.RECORD -> {
            drawCircle(color, 10f, Offset(12f, 12f), style = outline)
            drawCircle(color, 3f, Offset(12f, 12f), style = outline)
            drawArc(color, 192f, 66f, false, Offset(5.5f, 5.5f), Size(13f, 13f), style = outline)
            drawArc(color, 12f, 66f, false, Offset(5.5f, 5.5f), Size(13f, 13f), style = outline)
        }
    }
}

private fun DrawScope.drawBrand() {
    val house = Path().apply {
        moveTo(10.9f, 0.8f)
        quadraticTo(12f, -0.3f, 13.1f, 0.8f)
        lineTo(23f, 10.7f)
        quadraticTo(24f, 11.7f, 24f, 13.2f)
        lineTo(24f, 22.1f)
        quadraticTo(24f, 23.7f, 22.4f, 23.7f)
        lineTo(1.6f, 23.7f)
        quadraticTo(0f, 23.7f, 0f, 22.1f)
        lineTo(0f, 13.2f)
        quadraticTo(0f, 11.7f, 1f, 10.7f)
        close()
    }
    drawPath(house, Color(0xFF18BCF2))

    fun level(x: Float, height: Float) {
        drawLine(Color.White, Offset(x, 14f - height / 2), Offset(x, 14f + height / 2), 2.25f, StrokeCap.Round)
    }
    level(4f, 3f)
    level(8f, 9f)
    level(12f, 13f)
    level(16f, 6.5f)
    level(20f, 3f)
}
