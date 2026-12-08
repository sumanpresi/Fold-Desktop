package com.folddesk.os.windowmanager

import kotlinx.serialization.Serializable

enum class InternalAppType(val defaultTitle: String, val isHeavyResource: Boolean = false) {
    FILE_MANAGER("File Explorer"),
    DOCUMENT_VIEWER("Document Viewer", isHeavyResource = true),
    TEXT_EDITOR("Text Editor"),
    WEB_BROWSER("Web Browser", isHeavyResource = true),
    CALCULATOR("Calculator"),
    NOTES("Notes"),
    TASKS("To-Do List"),
    CALENDAR("Calendar"),
    CLIPBOARD("Clipboard"),
    SCRATCHPAD("Scratchpad"),
    APP_LAUNCHER("Android Apps"),
    WEB_APP_MANAGER("Web Apps"),
    CUSTOM_WEB_APP("Web App", isHeavyResource = true),
    SETTINGS("Settings")
}

enum class WindowLayoutMode {
    FREEFORM,
    SIDE_BY_SIDE,
    FOUR_GRID,
    CASCADE
}

/**
 * Explicit window lifecycle states (fixes B06 & B07).
 * Only ACTIVE and VISIBLE windows are mounted into the active Compose surface;
 * MINIMIZED and SUSPENDED windows release expensive native resources while preserving WindowPayload.
 */
enum class WindowLifecycleState(val badgeLabel: String) {
    ACTIVE("Active"),
    VISIBLE("Visible"),
    BACKGROUND("Background"),
    MINIMIZED("Min"),
    SUSPENDED("Suspended"),
    CLOSED("Closed")
}

enum class InputUiMode {
    AUTO,
    DESKTOP,
    TOUCH
}

@Serializable
data class SavedBrowserTab(
    val id: String,
    val title: String,
    val url: String
)

@Serializable
data class SavedScratchStroke(
    val points: List<Pair<Float, Float>>,
    val colorArgb: Long,
    val strokeWidthNorm: Float
)

@Serializable
data class WindowPayload(
    val uri: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val url: String? = null,
    val customAppName: String? = null,
    val desktopUserAgent: Boolean = true,
    val preferExternalBrowser: Boolean = false,
    val dualPane: Boolean = false,
    val leftPanePath: List<String> = emptyList(),
    val rightPanePath: List<String> = emptyList(),
    /** Per-pane storage location (SAF tree URI). Null = the main authorized folder. */
    val leftRootUri: String? = null,
    val rightRootUri: String? = null,
    val fileSearchQuery: String = "",
    val pdfPageIndex: Int = 0,
    val viewerZoom: Float = 1f,
    val scrollOffset: Int = 0,
    val activeEditorDocId: String? = null,
    val previewMarkdown: Boolean = false,
    val editorFontSizeSp: Int = 14,
    val distractionFree: Boolean = false,
    val selectedNoteId: Long? = null,
    val browserTabs: List<SavedBrowserTab> = emptyList(),
    val activeBrowserTabId: String? = null,
    val scratchpadStrokes: List<SavedScratchStroke> = emptyList(),
    val calcDisplay: String = "0",
    val calcHistory: List<String> = emptyList()
)

@Serializable
data class WindowRectDp(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

data class DesktopWindow(
    val id: String,
    val appType: InternalAppType,
    val title: String,
    val rect: WindowRectDp,
    val restoreRect: WindowRectDp? = null,
    val zIndex: Int,
    val pageIndex: Int = 0,
    val isMinimized: Boolean = false,
    val isMaximized: Boolean = false,
    val lifecycleState: WindowLifecycleState = WindowLifecycleState.VISIBLE,
    val lastFocusedAt: Long = System.currentTimeMillis(),
    val payload: WindowPayload = WindowPayload()
)

data class HingeGeometryDp(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val isVertical: Boolean,
    val isSeparating: Boolean = true
)

data class DesktopRegionDp(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

data class SnapTargetPreview(
    val label: String,
    val rect: WindowRectDp,
    val isMaximize: Boolean = false
)
