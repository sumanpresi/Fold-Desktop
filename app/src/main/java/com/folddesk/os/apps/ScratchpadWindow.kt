package com.folddesk.os.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.folddesk.os.windowmanager.SavedScratchStroke
import com.folddesk.os.windowmanager.WindowPayload

private data class NormalizedStroke(
    val points: List<Pair<Float, Float>>,
    val color: Color,
    val widthNorm: Float
)

@Composable
fun ScratchpadWindow(
    payload: WindowPayload,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit
) {
    val strokes = remember {
        mutableStateListOf<NormalizedStroke>().apply {
            addAll(
                payload.scratchpadStrokes.map { s ->
                    NormalizedStroke(
                        points = s.points,
                        color = Color(s.colorArgb.toInt()),
                        widthNorm = s.strokeWidthNorm.coerceIn(0.002f, 0.08f)
                    )
                }
            )
        }
    }
    var activePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(400, 300)) }
    var selectedColor by remember { mutableStateOf(Color(0xFF1E293B)) }
    var strokeWidthPx by remember { mutableFloatStateOf(6f) }
    var lastInputKind by remember { mutableStateOf("Touch / Mouse / S Pen") }

    fun persistStrokes() {
        val serialized = strokes.map { s ->
            SavedScratchStroke(
                points = s.points,
                colorArgb = s.color.toArgb().toLong() and 0xFFFFFFFFL,
                strokeWidthNorm = s.widthNorm
            )
        }
        onPayloadChange { it.copy(scratchpadStrokes = serialized) }
    }

    val palette = listOf(
        Color(0xFF1E293B),
        Color(0xFF2563EB),
        Color(0xFFDC2626),
        Color(0xFF16A34A),
        Color(0xFFD97706)
    )

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            palette.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(color, CircleShape)
                        .border(
                            width = if (selectedColor == color) 2.5.dp else 1.dp,
                            color = if (selectedColor == color) MaterialTheme.colorScheme.primary else Color.Gray,
                            shape = CircleShape
                        )
                        .clickable { selectedColor = color }
                )
            }
            Slider(
                value = strokeWidthPx,
                onValueChange = { strokeWidthPx = it },
                valueRange = 2f..20f,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                if (strokes.isNotEmpty()) {
                    strokes.removeAt(strokes.lastIndex)
                    persistStrokes()
                }
            }) {
                Icon(Icons.Default.Undo, contentDescription = "Undo stroke")
            }
            IconButton(onClick = {
                strokes.clear()
                persistStrokes()
            }) {
                Icon(Icons.Default.Clear, contentDescription = "Clear scratchpad")
            }
        }
        Text(
            text = "Input: $lastInputKind • ${strokes.size} normalized strokes",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFFCFDFD))
                .onSizeChanged { if (it.width > 0 && it.height > 0) canvasSize = it }
                .pointerInput(selectedColor, strokeWidthPx) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val w = canvasSize.width.coerceAtLeast(1).toFloat()
                            val h = canvasSize.height.coerceAtLeast(1).toFloat()
                            activePoints = listOf(
                                (offset.x / w).coerceIn(0f, 1f) to (offset.y / h).coerceIn(0f, 1f)
                            )
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            lastInputKind = when (change.type) {
                                PointerType.Stylus -> "S Pen / Stylus"
                                PointerType.Eraser -> "Stylus Eraser"
                                PointerType.Mouse -> "Mouse"
                                else -> "Touch"
                            }
                            val w = canvasSize.width.coerceAtLeast(1).toFloat()
                            val h = canvasSize.height.coerceAtLeast(1).toFloat()
                            val pt = (change.position.x / w).coerceIn(0f, 1f) to
                                (change.position.y / h).coerceIn(0f, 1f)
                            activePoints = activePoints + pt
                        },
                        onDragEnd = {
                            if (activePoints.size >= 2) {
                                val minDim = minOf(canvasSize.width, canvasSize.height).coerceAtLeast(1).toFloat()
                                strokes.add(
                                    NormalizedStroke(
                                        points = activePoints,
                                        color = selectedColor,
                                        widthNorm = (strokeWidthPx / minDim).coerceIn(0.002f, 0.08f)
                                    )
                                )
                                persistStrokes()
                            }
                            activePoints = emptyList()
                        }
                    )
                }
        ) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val minDim = minOf(w, h)

            fun renderStroke(points: List<Pair<Float, Float>>, color: Color, widthPx: Float) {
                if (points.size < 2) return
                val path = Path().apply {
                    moveTo(points.first().first * w, points.first().second * h)
                    for (i in 1 until points.size) {
                        lineTo(points[i].first * w, points[i].second * h)
                    }
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            strokes.forEach { s -> renderStroke(s.points, s.color, (s.widthNorm * minDim).coerceAtLeast(1.5f)) }
            if (activePoints.size >= 2) renderStroke(activePoints, selectedColor, strokeWidthPx)
        }
    }
}
