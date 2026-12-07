package com.folddesk.os.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.files.SafFileRepository
import com.folddesk.os.windowmanager.WindowPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
fun DocumentViewerWindow(
    payload: WindowPayload,
    fileRepository: SafFileRepository,
    integrationManager: AndroidIntegrationManager,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit,
    onRequestPickFile: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val uri = remember(payload.uri) { payload.uri?.let { Uri.parse(it) } }
    val name = payload.fileName ?: "No Document Selected"
    val lowerName = name.lowercase()
    val effectiveMime = payload.mimeType ?: ""

    var zoom by remember { mutableFloatStateOf(payload.viewerZoom.coerceIn(0.5f, 3f)) }
    var textContent by remember { mutableStateOf<String?>(null) }
    var wasTruncated by remember { mutableStateOf(false) }
    var imageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pdfPageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pdfPageIndex by remember { mutableIntStateOf(payload.pdfPageIndex.coerceAtLeast(0)) }
    var pdfPageCount by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val verticalScrollState = rememberScrollState(initial = payload.scrollOffset.coerceAtLeast(0))

    // Persist scroll offset debounced so minimize/restart restores scroll position
    LaunchedEffect(verticalScrollState) {
        snapshotFlow { verticalScrollState.value }
            .debounce(400)
            .collect { offset ->
                onPayloadChange { it.copy(scrollOffset = offset) }
            }
    }

    val isPdf = effectiveMime == "application/pdf" || lowerName.endsWith(".pdf")
    val isImage = effectiveMime.startsWith("image/") ||
        lowerName.endsWith(".png") || lowerName.endsWith(".jpg") ||
        lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp")
    val isCsv = effectiveMime == "text/csv" || lowerName.endsWith(".csv")
    val isMarkdown = effectiveMime == "text/markdown" || lowerName.endsWith(".md")
    val isText = effectiveMime.startsWith("text/") ||
        lowerName.endsWith(".txt") || lowerName.endsWith(".json") || lowerName.endsWith(".log")
    val isOffice = lowerName.endsWith(".docx") || lowerName.endsWith(".xlsx") || lowerName.endsWith(".pptx")

    LaunchedEffect(uri, pdfPageIndex) {
        errorMsg = null
        wasTruncated = false
        if (uri == null) return@LaunchedEffect
        try {
            when {
                isPdf -> {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                pdfPageCount = renderer.pageCount
                                val safeIndex = pdfPageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                                renderer.openPage(safeIndex).use { page ->
                                    // Scale width and height by the SAME factor. Capping them separately
                                    // stretched large or landscape pages (e.g. A0 maps) out of proportion.
                                    val scale = minOf(
                                        2f,
                                        2400f / page.width.coerceAtLeast(1),
                                        3200f / page.height.coerceAtLeast(1)
                                    )
                                    val bmp = Bitmap.createBitmap(
                                        (page.width * scale).toInt().coerceAtLeast(1),
                                        (page.height * scale).toInt().coerceAtLeast(1),
                                        Bitmap.Config.ARGB_8888
                                    )
                                    Canvas(bmp).drawColor(AndroidColor.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    pdfPageBitmap = bmp
                                }
                            }
                        }
                    }
                }
                isImage -> {
                    imageBitmap = withContext(Dispatchers.IO) {
                        // Decode large photos/scans at a bounded size (longest side <= ~4096 px) instead of
                        // full resolution, which could exhaust memory and crash the app.
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 4096) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    }
                }
                isCsv || isMarkdown || isText -> {
                    val result = fileRepository.readTextFileBounded(uri)
                    textContent = result.text
                    wasTruncated = result.truncated
                }
            }
        } catch (e: Exception) {
            errorMsg = "Could not open file (permission may have expired): ${e.message}"
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(onClick = onRequestPickFile) {
                Text("Open File")
            }
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            if (isPdf || isImage) {
                IconButton(onClick = {
                    zoom = (zoom - 0.25f).coerceAtLeast(0.5f)
                    onPayloadChange { it.copy(viewerZoom = zoom) }
                }) {
                    Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
                }
                IconButton(onClick = {
                    zoom = (zoom + 0.25f).coerceAtMost(3f)
                    onPayloadChange { it.copy(viewerZoom = zoom) }
                }) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
                }
            }
            if (uri != null) {
                IconButton(onClick = {
                    val res = integrationManager.openUriExternally(uri, payload.mimeType)
                    onStatusMessage(res.message)
                }) {
                    Icon(Icons.Default.OpenInNew, contentDescription = "Open externally")
                }
            }
        }

        if (wasTruncated) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                Text(
                    text = "Showing first 512 KB of large file via bounded streaming to protect memory.",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(6.dp)
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

        if (uri == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Select a PDF, image, text, Markdown, CSV, or Office file to inspect.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        if (errorMsg != null) {
            Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
            return
        }

        when {
            isOffice -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Office Document: $name", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Open this document using an installed Android Office suite (Microsoft 365, Google Docs/Sheets, Collabora, etc.).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        val res = integrationManager.openUriExternally(uri, effectiveMime)
                        onStatusMessage(res.message)
                    }) {
                        Text("Open with External App")
                    }
                }
            }

            isPdf -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    IconButton(
                        onClick = {
                            if (pdfPageIndex > 0) {
                                pdfPageIndex--
                                onPayloadChange { it.copy(pdfPageIndex = pdfPageIndex) }
                            }
                        },
                        enabled = pdfPageIndex > 0
                    ) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Previous page")
                    }
                    Text("Page ${pdfPageIndex + 1} / ${pdfPageCount.coerceAtLeast(1)}")
                    IconButton(
                        onClick = {
                            if (pdfPageIndex < pdfPageCount - 1) {
                                pdfPageIndex++
                                onPayloadChange { it.copy(pdfPageIndex = pdfPageIndex) }
                            }
                        },
                        enabled = pdfPageIndex < pdfPageCount - 1
                    ) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "Next page")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScrollState)
                        .horizontalScroll(rememberScrollState()),
                    contentAlignment = Alignment.TopCenter
                ) {
                    pdfPageBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page ${pdfPageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(scaleX = zoom, scaleY = zoom)
                        )
                    }
                }
            }

            isImage -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScrollState)
                        .horizontalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    imageBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(scaleX = zoom, scaleY = zoom)
                        )
                    }
                }
            }

            isCsv -> {
                val rows = remember(textContent) { CsvParser.parse(textContent.orEmpty()) }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScrollState)
                        .horizontalScroll(rememberScrollState())
                ) {
                    rows.forEachIndexed { rIdx, row ->
                        Row(
                            modifier = Modifier
                                .background(
                                    if (rIdx == 0) MaterialTheme.colorScheme.primaryContainer
                                    else if (rIdx % 2 == 0) MaterialTheme.colorScheme.surface
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                )
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            row.forEach { cell ->
                                Text(
                                    text = cell,
                                    modifier = Modifier.width(130.dp).padding(horizontal = 6.dp),
                                    fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }

            isMarkdown -> {
                MarkdownPreviewView(textContent.orEmpty(), scrollState = verticalScrollState)
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScrollState)
                        .padding(6.dp)
                ) {
                    Text(
                        text = textContent.orEmpty(),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
fun MarkdownPreviewView(
    markdown: String,
    modifier: Modifier = Modifier,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState()
) {
    val lines = remember(markdown) { markdown.lines() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        lines.forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.startsWith("### ") -> Text(
                    text = line.removePrefix("### "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                line.startsWith("## ") -> Text(
                    text = line.removePrefix("## "),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                line.startsWith("# ") -> Text(
                    text = line.removePrefix("# "),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                line.startsWith("- ") || line.startsWith("* ") -> Text(
                    text = "• ${line.drop(2)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 8.dp)
                )
                line.startsWith("> ") -> Text(
                    text = line.removePrefix("> "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 12.dp)
                )
                line.startsWith("```") -> HorizontalDivider()
                else -> Text(text = line, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
