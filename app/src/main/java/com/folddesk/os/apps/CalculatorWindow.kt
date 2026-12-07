package com.folddesk.os.apps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.folddesk.os.windowmanager.WindowPayload

data class CalculatorState(
    val display: String = "0",
    val accumulator: Double? = null,
    val pendingOp: String? = null,
    val freshInput: Boolean = true,
    val history: List<String> = emptyList()
)

class CalculatorEngine {
    fun press(state: CalculatorState, key: String): CalculatorState {
        return when (key) {
            "C" -> CalculatorState(history = state.history)
            "CE" -> state.copy(display = "0", freshInput = true)
            "⌫" -> {
                if (state.freshInput || state.display.length <= 1) state.copy(display = "0", freshInput = true)
                else state.copy(display = state.display.dropLast(1))
            }
            "±" -> {
                val value = state.display.toDoubleOrNull() ?: return state
                state.copy(display = formatNumber(-value))
            }
            "%" -> {
                val value = state.display.toDoubleOrNull() ?: return state
                state.copy(display = formatNumber(value / 100.0), freshInput = true)
            }
            "+", "-", "*", "/" -> {
                val current = state.display.toDoubleOrNull() ?: 0.0
                if (state.pendingOp != null && state.accumulator != null && !state.freshInput) {
                    val computed = evaluate(state.accumulator, current, state.pendingOp)
                    val formatted = formatNumber(computed)
                    state.copy(
                        display = formatted,
                        accumulator = computed,
                        pendingOp = key,
                        freshInput = true
                    )
                } else {
                    state.copy(accumulator = current, pendingOp = key, freshInput = true)
                }
            }
            "=" -> {
                val op = state.pendingOp ?: return state
                val left = state.accumulator ?: return state
                val right = state.display.toDoubleOrNull() ?: return state
                val result = evaluate(left, right, op)
                val formatted = if (result.isNaN() || result.isInfinite()) "Error" else formatNumber(result)
                val entry = "${formatNumber(left)} $op ${formatNumber(right)} = $formatted"
                state.copy(
                    display = formatted,
                    accumulator = null,
                    pendingOp = null,
                    freshInput = true,
                    history = (listOf(entry) + state.history).take(15)
                )
            }
            "." -> {
                if (state.freshInput) state.copy(display = "0.", freshInput = false)
                else if (state.display.contains(".")) state
                else state.copy(display = state.display + ".")
            }
            else -> {
                if (key.length == 1 && key[0].isDigit()) {
                    val next = if (state.freshInput || state.display == "0") key else state.display + key
                    state.copy(display = next, freshInput = false)
                } else state
            }
        }
    }

    private fun evaluate(a: Double, b: Double, op: String): Double = when (op) {
        "+" -> a + b
        "-" -> a - b
        "*" -> a * b
        "/" -> if (b == 0.0) Double.NaN else a / b
        else -> b
    }

    private fun formatNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "Error"
        val asLong = value.toLong()
        return if (value == asLong.toDouble()) asLong.toString() else "%.8f".format(value).trimEnd('0').trimEnd('.')
    }
}

@Composable
fun CalculatorWindow(
    payload: WindowPayload = WindowPayload(),
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit = {},
    onStatusMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val engine = remember { CalculatorEngine() }
    var state by remember {
        mutableStateOf(
            CalculatorState(
                display = payload.calcDisplay.ifBlank { "0" },
                history = payload.calcHistory
            )
        )
    }

    fun applyKey(k: String) {
        state = engine.press(state, k)
        onPayloadChange { it.copy(calcDisplay = state.display, calcHistory = state.history) }
    }

    val rows = listOf(
        listOf("C", "⌫", "%", "/"),
        listOf("7", "8", "9", "*"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("±", "0", ".", "=")
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val mapped = when (ev.key) {
                    Key.Zero, Key.NumPad0 -> "0"
                    Key.One, Key.NumPad1 -> "1"
                    Key.Two, Key.NumPad2 -> "2"
                    Key.Three, Key.NumPad3 -> "3"
                    Key.Four, Key.NumPad4 -> "4"
                    Key.Five, Key.NumPad5 -> "5"
                    Key.Six, Key.NumPad6 -> "6"
                    Key.Seven, Key.NumPad7 -> "7"
                    Key.Eight, Key.NumPad8 -> "8"
                    Key.Nine, Key.NumPad9 -> "9"
                    Key.NumPadAdd, Key.Plus -> "+"
                    Key.NumPadSubtract, Key.Minus -> "-"
                    Key.NumPadMultiply, Key.Multiply -> "*"
                    Key.NumPadDivide, Key.Slash -> "/"
                    Key.Period, Key.NumPadDot -> "."
                    Key.Enter, Key.NumPadEnter, Key.Equals -> "="
                    Key.Backspace -> "⌫"
                    else -> null
                }
                if (mapped != null) {
                    applyKey(mapped)
                    true
                } else false
            }
    ) {
        val showSideHistory = maxWidth >= 460.dp

        Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Calculator Result", state.display))
                            onStatusMessage("Copied result '${state.display}' to clipboard.")
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy calculator result")
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            if (state.pendingOp != null && state.accumulator != null) {
                                Text(
                                    text = "${state.accumulator} ${state.pendingOp}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = state.display,
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                textAlign = TextAlign.End,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (!showSideHistory && state.history.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(state.history.first(), style = MaterialTheme.typography.labelSmall)
                        TextButton(onClick = {
                            state = state.copy(history = emptyList())
                            onPayloadChange { it.copy(calcHistory = emptyList()) }
                        }) { Text("Clear") }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            row.forEach { label ->
                                Button(
                                    onClick = { applyKey(label) },
                                    modifier = Modifier.weight(1f).fillMaxSize()
                                ) {
                                    Text(label, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }

            if (showSideHistory) {
                VerticalDivider(modifier = Modifier.padding(horizontal = 8.dp))
                Column(modifier = Modifier.width(160.dp).fillMaxHeight()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            state = state.copy(history = emptyList())
                            onPayloadChange { it.copy(calcHistory = emptyList()) }
                        }) { Text("Clear") }
                    }
                    HorizontalDivider()
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(state.history) { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
