package com.folddesk.os.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Built-in wallpapers (key to label). */
val WallpaperPresets: List<Pair<String, String>> = listOf(
    "deep_slate" to "Deep Slate",
    "ocean_blue" to "Ocean",
    "forest_dusk" to "Forest",
    "win11_bloom" to "Blue Petals (dark)",
    "blue_swirl" to "Blue Swirl (light)",
    "sunset_glow" to "Sunset",
    "aurora" to "Aurora",
    "graphite" to "Graphite",
    "light_mist" to "Light Mist"
)

fun wallpaperBrushFor(preset: String): Brush = when (preset) {
    "ocean_blue" -> Brush.linearGradient(listOf(Color(0xFF0C2D48), Color(0xFF145DA0), Color(0xFF0F172A)))
    "forest_dusk" -> Brush.linearGradient(listOf(Color(0xFF0B2B26), Color(0xFF1E4D3B), Color(0xFF0F1F1C)))
    "win11_bloom" -> Brush.radialGradient(listOf(Color(0xFF0E2D6E), Color(0xFF081C48), Color(0xFF040E2A), Color(0xFF020818)))
    "sunset_glow" -> Brush.linearGradient(listOf(Color(0xFF2B1055), Color(0xFF7A2E73), Color(0xFFD7656B), Color(0xFFF0A868)))
    "aurora" -> Brush.linearGradient(listOf(Color(0xFF041C32), Color(0xFF04293A), Color(0xFF0F766E), Color(0xFF6EE7B7)))
    "graphite" -> Brush.linearGradient(listOf(Color(0xFF111111), Color(0xFF2A2A2A), Color(0xFF1B1B1B)))
    "blue_swirl" -> Brush.linearGradient(listOf(Color(0xFFD4E1EF), Color(0xFFB4C9E1), Color(0xFF9DB7D6)))
    "light_mist" -> Brush.linearGradient(listOf(Color(0xFFE0EAFC), Color(0xFFCFDEF3), Color(0xFFB8C6DB)))
    else -> Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E3A5F), Color(0xFF132238)))
}

@Composable
fun WallpaperPickerDialog(
    currentPreset: String,
    hasCustomPhoto: Boolean,
    onPickPreset: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wallpaper", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WallpaperPresets.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (key, label) ->
                            val selected = !hasCustomPhoto && key == currentPreset
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f).clickable { onPickPreset(key) }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(wallpaperBrushFor(key))
                                        .border(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f),
                                            RoundedCornerShape(8.dp)
                                        )
                                ) {
                                    if (selected) Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                OutlinedButton(onClick = onPickPhoto, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (hasCustomPhoto) "Choose another photo" else "Choose a photo from your gallery")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}


/**
 * FoldDesk's own "Blue Swirl": soft overlapping blue petals on a pale sky, drawn in code
 * (inspired by the light Windows 11 look, not a copy of any Microsoft artwork).
 */
fun Modifier.wallpaperDecor(preset: String): Modifier = when (preset) {
    "win11_bloom" -> this.drawBehind { drawBluePetals() }
    "blue_swirl" -> this.blueSwirl()
    else -> this
}

/**
 * FoldDesk's own "Blue Petals": five soft, rounded petals in blues on a deep navy background, drawn in code
 * (our artwork, in the spirit of a Windows 11 desktop; no Microsoft image is used).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBluePetals() {
    val w = size.width
    val h = size.height
    val s = minOf(w, h)
    val cx = w * 0.5f
    val cy = h * 0.56f
    // angle (0 = up), length, width, tip colour, base colour
    data class P(val angle: Float, val len: Float, val wid: Float, val tip: Color, val base: Color, val dy: Float = 0f)
    val petals = listOf(
        P(-66f, 0.31f, 0.18f, Color(0xFF3F7BF0), Color(0xFF1C47C9)),
        P(66f, 0.31f, 0.18f, Color(0xFF1B9BE0), Color(0xFF1560C8)),
        P(0f, 0.34f, 0.15f, Color(0xFF6FB2FF), Color(0xFF2D6BE8)),
        P(-16f, 0.22f, 0.11f, Color(0xFF39B6F2), Color(0xFF1E74D8)),
        P(180f, 0.22f, 0.25f, Color(0xFF2A63E6), Color(0xFF7DB4FF), dy = -0.03f)
    )
    // Soft glow behind the flower.
    drawCircle(
        brush = Brush.radialGradient(listOf(Color(0xFF1E5BD8).copy(alpha = 0.35f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(cx, cy), radius = s * 0.55f),
        radius = s * 0.55f,
        center = androidx.compose.ui.geometry.Offset(cx, cy)
    )
    petals.forEach { p ->
        val len = s * p.len
        val wid = s * p.wid
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, 0f)
            cubicTo(-wid * 0.95f, -len * 0.20f, -wid * 1.05f, -len * 0.98f, 0f, -len)
            cubicTo(wid * 1.05f, -len * 0.98f, wid * 0.95f, -len * 0.20f, 0f, 0f)
            close()
        }
        val pivotY = cy + s * p.dy
        rotate(p.angle, pivot = androidx.compose.ui.geometry.Offset(cx, pivotY)) {
            translate(cx, pivotY) {
                // Shadow first, slightly offset, for depth.
                translate(s * 0.008f, s * 0.012f) {
                    drawPath(path, Color.Black.copy(alpha = 0.28f))
                }
                drawPath(
                    path,
                    Brush.linearGradient(
                        listOf(p.tip, p.base),
                        start = androidx.compose.ui.geometry.Offset(0f, -len),
                        end = androidx.compose.ui.geometry.Offset(0f, 0f)
                    )
                )
            }
        }
    }
}

private fun Modifier.blueSwirl(): Modifier = this.drawBehind {
        val w = size.width
        val h = size.height
        val cx = w * 0.62f
        val cy = h * 0.62f
        val petals = listOf(
            Triple(-35f, Color(0xFF0A3FC7), 0.95f),
            Triple(10f, Color(0xFF1560F0), 0.85f),
            Triple(55f, Color(0xFF2F7BFF), 0.75f),
            Triple(100f, Color(0xFF0B47D9), 0.8f),
            Triple(145f, Color(0xFF3D8BFF), 0.6f),
            Triple(190f, Color(0xFF0E52E6), 0.7f)
        )
        petals.forEachIndexed { i, (angle, color, alpha) ->
            rotate(angle, pivot = androidx.compose.ui.geometry.Offset(cx, cy)) {
                val pw = w * (0.46f - i * 0.03f)
                val ph = h * (0.30f - i * 0.015f)
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.55f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(cx + pw * 0.25f, cy),
                        radius = pw * 0.75f
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(cx - pw * 0.15f, cy - ph / 2f),
                    size = androidx.compose.ui.geometry.Size(pw, ph)
                )
            }
        }
        // Soft highlight in the centre of the swirl.
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFF9CC7FF).copy(alpha = 0.55f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(cx, cy),
                radius = minOf(w, h) * 0.22f
            ),
            radius = minOf(w, h) * 0.22f,
            center = androidx.compose.ui.geometry.Offset(cx, cy)
        )
    }
