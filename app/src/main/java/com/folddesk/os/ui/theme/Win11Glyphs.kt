package com.folddesk.os.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/**
 * Windows 11-style colour icons drawn in code (folder, drive, cloud, Recycle Bin, This PC), so File Explorer,
 * the desktop and Start look like the PC instead of flat single-colour Material outlines.
 */
object Win11Glyphs {
    val FolderBack = Color(0xFFE6A700)
    val FolderFrontTop = Color(0xFFFFD86B)
    val FolderFrontBottom = Color(0xFFF7BD2C)
}

/** Yellow Windows 11 folder: darker back with a tab, lighter front panel. */
@Composable
fun Win11FolderIcon(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawFolder() }
}

private fun DrawScope.drawFolder() {
    val w = size.width; val h = size.height
    val r = w * 0.07f
    // Back panel with tab
    val back = Path().apply {
        moveTo(w * 0.06f, h * 0.22f + r)
        quadraticTo(w * 0.06f, h * 0.18f, w * 0.06f + r, h * 0.18f)
        lineTo(w * 0.38f, h * 0.18f)
        lineTo(w * 0.47f, h * 0.27f)
        lineTo(w * 0.94f - r, h * 0.27f)
        quadraticTo(w * 0.94f, h * 0.27f, w * 0.94f, h * 0.27f + r)
        lineTo(w * 0.94f, h * 0.82f)
        lineTo(w * 0.06f, h * 0.82f)
        close()
    }
    drawPath(back, Win11Glyphs.FolderBack)
    // Paper peeking out
    drawRoundRect(Color(0xFFFFFFFF).copy(alpha = 0.9f), topLeft = Offset(w * 0.14f, h * 0.31f), size = Size(w * 0.72f, h * 0.2f), cornerRadius = CornerRadius(r * 0.6f))
    // Front panel
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Win11Glyphs.FolderFrontTop, Win11Glyphs.FolderFrontBottom), startY = h * 0.38f, endY = h * 0.84f),
        topLeft = Offset(w * 0.06f, h * 0.38f), size = Size(w * 0.88f, h * 0.46f), cornerRadius = CornerRadius(r)
    )
}

/**
 * Windows-style drive: grey body with a green activity light. [system] adds the blue four-square logo
 * (Windows shows it on the C: drive, here on Phone storage); [removable] draws the USB stick shape.
 */
@Composable
fun Win11DriveIcon(size: Dp, system: Boolean = false, removable: Boolean = false, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        if (removable) {
            drawRoundRect(Color(0xFF3A3F47), topLeft = Offset(w * 0.12f, h * 0.36f), size = Size(w * 0.76f, h * 0.4f), cornerRadius = CornerRadius(w * 0.06f))
            drawRoundRect(Color(0xFFB8C0CC), topLeft = Offset(w * 0.04f, h * 0.44f), size = Size(w * 0.1f, h * 0.24f), cornerRadius = CornerRadius(w * 0.02f))
            drawCircle(Color(0xFF3DDC84), radius = w * 0.035f, center = Offset(w * 0.78f, h * 0.56f))
            return@Canvas
        }
        // Body (top lighter, bottom strip darker), like the PC's drive icon
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFFE9ECF0), Color(0xFFC3C9D1)), startY = h * 0.42f, endY = h * 0.78f),
            topLeft = Offset(w * 0.06f, h * 0.42f), size = Size(w * 0.88f, h * 0.36f), cornerRadius = CornerRadius(w * 0.07f)
        )
        drawRoundRect(Color(0xFF7D8590), topLeft = Offset(w * 0.06f, h * 0.66f), size = Size(w * 0.88f, h * 0.12f), cornerRadius = CornerRadius(w * 0.05f))
        drawCircle(Color(0xFF3DDC84), radius = w * 0.035f, center = Offset(w * 0.8f, h * 0.72f))
        if (system) {
            val s = w * 0.13f; val g = w * 0.02f; val x = w * 0.1f; val y = h * 0.14f
            val blue = Color(0xFF1C8CE3)
            drawRect(blue, Offset(x, y), Size(s, s)); drawRect(blue, Offset(x + s + g, y), Size(s, s))
            drawRect(blue, Offset(x, y + s + g), Size(s, s)); drawRect(blue, Offset(x + s + g, y + s + g), Size(s, s))
        }
    }
}

/** Filled cloud in a brand colour (OneDrive blue, Google Drive green ...). */
@Composable
fun Win11CloudIcon(size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val light = Color(
            red = (color.red + (1f - color.red) * 0.35f), green = (color.green + (1f - color.green) * 0.35f),
            blue = (color.blue + (1f - color.blue) * 0.35f), alpha = 1f
        )
        val brush = Brush.verticalGradient(listOf(light, color), startY = h * 0.25f, endY = h * 0.8f)
        drawCircle(brush, radius = w * 0.2f, center = Offset(w * 0.36f, h * 0.52f))
        drawCircle(brush, radius = w * 0.25f, center = Offset(w * 0.56f, h * 0.42f))
        drawCircle(brush, radius = w * 0.16f, center = Offset(w * 0.76f, h * 0.58f))
        drawRoundRect(brush, topLeft = Offset(w * 0.18f, h * 0.52f), size = Size(w * 0.72f, h * 0.22f), cornerRadius = CornerRadius(w * 0.11f))
    }
}

/** Glass Recycle Bin like Windows 11; [full] shows paper inside. */
@Composable
fun Win11RecycleBinIcon(size: Dp, full: Boolean = false, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        if (full) {
            drawRoundRect(Color.White, topLeft = Offset(w * 0.3f, h * 0.14f), size = Size(w * 0.3f, h * 0.24f), cornerRadius = CornerRadius(w * 0.03f))
            drawRoundRect(Color(0xFFE6EEF8), topLeft = Offset(w * 0.44f, h * 0.18f), size = Size(w * 0.26f, h * 0.22f), cornerRadius = CornerRadius(w * 0.03f))
        }
        val body = Path().apply {
            moveTo(w * 0.2f, h * 0.3f); lineTo(w * 0.8f, h * 0.3f); lineTo(w * 0.72f, h * 0.9f); lineTo(w * 0.28f, h * 0.9f); close()
        }
        drawPath(body, Brush.verticalGradient(listOf(Color(0xFFDCE8F5).copy(alpha = 0.95f), Color(0xFF9DB4CC).copy(alpha = 0.95f))))
        val line = Color(0xFF6E8AA8).copy(alpha = 0.7f)
        for (i in 0..3) {
            val t = 0.32f + i * 0.12f
            drawLine(line, Offset(w * t, h * 0.36f), Offset(w * (0.5f + (t - 0.5f) * 0.82f), h * 0.84f), strokeWidth = w * 0.025f)
        }
        drawRoundRect(Color(0xFF8DA6C0), topLeft = Offset(w * 0.15f, h * 0.25f), size = Size(w * 0.7f, h * 0.08f), cornerRadius = CornerRadius(w * 0.03f))
        drawPath(body, Color(0xFF5F7C9C), style = Stroke(width = w * 0.025f))
    }
}

/** "This PC": monitor with a blue Windows-style screen. */
@Composable
fun Win11ThisPcIcon(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        drawRoundRect(Color(0xFF2B3440), topLeft = Offset(w * 0.06f, h * 0.14f), size = Size(w * 0.88f, h * 0.58f), cornerRadius = CornerRadius(w * 0.06f))
        drawRoundRect(
            Brush.linearGradient(listOf(Color(0xFF6FC3FF), Color(0xFF1565C0)), start = Offset(0f, h * 0.18f), end = Offset(w, h * 0.68f)),
            topLeft = Offset(w * 0.11f, h * 0.19f), size = Size(w * 0.78f, h * 0.48f), cornerRadius = CornerRadius(w * 0.03f)
        )
        drawRect(Color(0xFF8E99A6), topLeft = Offset(w * 0.44f, h * 0.72f), size = Size(w * 0.12f, h * 0.1f))
        drawRoundRect(Color(0xFFB9C2CC), topLeft = Offset(w * 0.28f, h * 0.81f), size = Size(w * 0.44f, h * 0.06f), cornerRadius = CornerRadius(w * 0.03f))
    }
}
