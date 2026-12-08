package com.folddesk.os.apps

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import android.webkit.URLUtil
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.folddesk.os.androidintegration.AndroidIntegrationManager
import com.folddesk.os.security.SecurityManager
import com.folddesk.os.security.UrlSecurityPolicy
import com.folddesk.os.storage.BookmarkEntity
import com.folddesk.os.storage.BrowserDao
import com.folddesk.os.storage.BrowserHistoryEntity
import com.folddesk.os.windowmanager.SavedBrowserTab
import com.folddesk.os.windowmanager.WindowPayload
import kotlinx.coroutines.launch
import java.util.UUID

object BrowserTabStateManager {
    const val DEFAULT_HOME_URL = "https://duckduckgo.com"
    const val MAX_LIVE_WEBVIEWS_PER_WINDOW = 2

    fun restoreTabs(payload: WindowPayload): Pair<List<SavedBrowserTab>, String> {
        val validSaved = payload.browserTabs.filter { UrlSecurityPolicy.isAllowedNavigationUrl(it.url) }
        if (validSaved.isNotEmpty()) {
            val active = payload.activeBrowserTabId
                ?.takeIf { id -> validSaved.any { it.id == id } }
                ?: validSaved.first().id
            return Pair(validSaved, active)
        }
        val initialUrl = payload.url?.let { UrlSecurityPolicy.normalizeAndValidate(it) } ?: DEFAULT_HOME_URL
        val initialTitle = payload.customAppName ?: "Home"
        val firstTab = SavedBrowserTab(
            id = UUID.randomUUID().toString(),
            title = initialTitle,
            url = initialUrl
        )
        return Pair(listOf(firstTab), firstTab.id)
    }

    /**
     * Treats address-bar text that is clearly not a web address (contains spaces, or has no dot and no
     * scheme, e.g. "deccan traps basalt") as a search. Previously such input became "https://deccan traps basalt"
     * and was rejected as an unsafe URL. Returns null when the text should be treated as an address.
     */
    fun searchUrlIfQuery(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.contains("://")) return null
        val lower = text.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("file:") ||
            lower.startsWith("content:") || lower.startsWith("intent:") || lower.startsWith("blob:") ||
            lower.startsWith("about:")
        ) return null
        val looksLikeHost = !text.contains(' ') && (text.contains('.') || lower.startsWith("localhost"))
        if (looksLikeHost) return null
        return DEFAULT_HOME_URL + "/?q=" + java.net.URLEncoder.encode(text, "UTF-8")
    }

    fun closeTab(
        tabs: List<SavedBrowserTab>,
        activeId: String,
        targetId: String
    ): Pair<List<SavedBrowserTab>, String> {
        if (tabs.size <= 1) return Pair(tabs, activeId)
        val remaining = tabs.filterNot { it.id == targetId }
        val nextActive = if (activeId == targetId) remaining.first().id else activeId
        return Pair(remaining, nextActive)
    }

    /**
     * Returns tab IDs whose WebViews should be evicted/suspended to cap memory growth (fixes B06).
     */
    fun selectTabsToSuspend(
        liveTabIdsInMruOrder: List<String>,
        activeTabId: String,
        maxLive: Int = MAX_LIVE_WEBVIEWS_PER_WINDOW
    ): List<String> {
        val ordered = listOf(activeTabId) + liveTabIdsInMruOrder.filterNot { it == activeTabId }
        return ordered.drop(maxLive.coerceAtLeast(1))
    }
}

private enum class BrowserOverlayPanel { NONE, BOOKMARKS, HISTORY }

@Composable
fun BrowserWindow(
    payload: WindowPayload,
    isWindowVisible: Boolean,
    browserDao: BrowserDao,
    securityManager: SecurityManager,
    integrationManager: AndroidIntegrationManager,
    onPayloadChange: ((WindowPayload) -> WindowPayload) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val desktopUserAgent = payload.desktopUserAgent

    val restoredPair = remember { BrowserTabStateManager.restoreTabs(payload) }
    val tabs = remember { mutableStateListOf<SavedBrowserTab>().apply { addAll(restoredPair.first) } }
    var activeTabId by remember { mutableStateOf(restoredPair.second) }
    val activeTab = tabs.find { it.id == activeTabId } ?: tabs.first()

    var addressInput by remember(activeTabId) { mutableStateOf(activeTab.url) }
    var overlayPanel by remember { mutableStateOf(BrowserOverlayPanel.NONE) }

    // Memory-capped WebView pool: at most MAX_LIVE_WEBVIEWS_PER_WINDOW live WebViews; extra tabs suspend cleanly
    val webViewPool = remember { LinkedHashMap<String, WebView>() }
    val mruOrder = remember { mutableListOf(restoredPair.second) }
    var hostContainer by remember { mutableStateOf<FrameLayout?>(null) }

    val bookmarks by browserDao.observeBookmarks().collectAsState(initial = emptyList())
    val history by browserDao.observeHistory().collectAsState(initial = emptyList())
    val isBookmarked = bookmarks.any { it.url == activeTab.url }

    fun persistTabsToPayload() {
        val snapshot = tabs.toList()
        val currentActive = activeTabId
        onPayloadChange {
            it.copy(
                url = snapshot.find { t -> t.id == currentActive }?.url ?: it.url,
                browserTabs = snapshot,
                activeBrowserTabId = currentActive
            )
        }
    }

    fun destroyWebView(wv: WebView?) {
        if (wv == null) return
        runCatching {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.onPause()
            wv.loadUrl("about:blank")
            wv.clearHistory()
            wv.removeAllViews()
            wv.destroy()
        }
    }

    fun enforceTabMemoryCap(currentId: String) {
        mruOrder.remove(currentId)
        mruOrder.add(0, currentId)
        val evictIds = BrowserTabStateManager.selectTabsToSuspend(
            liveTabIdsInMruOrder = mruOrder.filter { webViewPool.containsKey(it) },
            activeTabId = currentId
        )
        evictIds.forEach { id ->
            destroyWebView(webViewPool.remove(id))
        }
    }

    fun getOrCreateWebView(tab: SavedBrowserTab): WebView {
        enforceTabMemoryCap(tab.id)
        return webViewPool.getOrPut(tab.id) {
            WebView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                securityManager.configureHardenedWebView(this, desktopUserAgent)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val target = request?.url?.toString() ?: return true
                        return handleNavigationDecision(target, view)
                    }

                    @Suppress("DEPRECATION")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        return handleNavigationDecision(url ?: return true, view)
                    }

                    private fun handleNavigationDecision(target: String, view: WebView? = null): Boolean {
                        if (UrlSecurityPolicy.isInsecureHttp(target) && UrlSecurityPolicy.isAllowedNavigationUrl(target)) {
                            // Links and redirects to http:// would fail (cleartext is blocked): follow the https version.
                            view?.loadUrl(UrlSecurityPolicy.upgradeToHttps(target))
                            onStatusMessage(UrlSecurityPolicy.HTTP_BLOCKED_MESSAGE)
                            return true
                        }
                        if (!UrlSecurityPolicy.isAllowedNavigationUrl(target)) {
                            onStatusMessage("Blocked unsafe navigation or redirect URL.")
                            return true
                        }
                        if (UrlSecurityPolicy.isLikelyOAuthUrl(target)) {
                            integrationManager.openUrlInCustomTab(target)
                            onStatusMessage("Handed off OAuth sign-in to secure Chrome Custom Tab.")
                            return true
                        }
                        return false
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val loaded = url ?: return
                        if (!UrlSecurityPolicy.isAllowedNavigationUrl(loaded)) return
                        val pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: loaded
                        val idx = tabs.indexOfFirst { it.id == tab.id }
                        if (idx >= 0) {
                            tabs[idx] = tabs[idx].copy(title = pageTitle, url = loaded)
                            if (activeTabId == tab.id) addressInput = loaded
                            persistTabsToPayload()
                        }
                        scope.launch {
                            browserDao.insertHistory(BrowserHistoryEntity(title = pageTitle, url = loaded))
                        }
                    }
                }
                setDownloadListener { downloadUrl, _, contentDisposition, mimeType, _ ->
                    val valid = UrlSecurityPolicy.normalizeAndValidate(downloadUrl)
                    if (valid != null) {
                        runCatching {
                            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                            val fileName = URLUtil.guessFileName(valid, contentDisposition, mimeType)
                            val req = DownloadManager.Request(Uri.parse(valid))
                                .setMimeType(mimeType)
                                .setTitle(fileName)
                                .setNotificationVisibility(
                                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                                )
                                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                            dm.enqueue(req)
                            onStatusMessage("Download started: $fileName")
                        }.onFailure {
                            integrationManager.openUrlInExternalBrowser(valid)
                        }
                    }
                }
                loadUrl(tab.url)
            }
        }
    }

    LaunchedEffect(hostContainer, activeTabId, overlayPanel) {
        val container = hostContainer ?: return@LaunchedEffect
        if (overlayPanel == BrowserOverlayPanel.NONE) {
            val activeWv = getOrCreateWebView(activeTab)
            container.removeAllViews()
            (activeWv.parent as? ViewGroup)?.removeView(activeWv)
            container.addView(activeWv)
            webViewPool.forEach { (id, wv) ->
                if (isWindowVisible && id == activeTabId) wv.onResume() else wv.onPause()
            }
        }
    }

    // Destroy ALL WebViews cleanly when window unmounts (minimized, suspended, or closed -> B06)
    DisposableEffect(Unit) {
        onDispose {
            persistTabsToPayload()
            val all = webViewPool.values.toList()
            webViewPool.clear()
            all.forEach { destroyWebView(it) }
        }
    }

    fun navigateTo(raw: String) {
        val valid = UrlSecurityPolicy.normalizeAndValidate(BrowserTabStateManager.searchUrlIfQuery(raw) ?: raw)
        if (valid == null) {
            onStatusMessage("Blocked invalid or unsafe address. Only web addresses (https://) can be opened.")
            return
        }
        if (UrlSecurityPolicy.isLikelyOAuthUrl(valid)) {
            integrationManager.openUrlInCustomTab(valid)
            onStatusMessage("Opened OAuth URL in Chrome Custom Tab.")
            return
        }
        val idx = tabs.indexOfFirst { it.id == activeTab.id }
        if (idx >= 0) tabs[idx] = tabs[idx].copy(url = valid)
        addressInput = valid
        overlayPanel = BrowserOverlayPanel.NONE
        getOrCreateWebView(activeTab.copy(url = valid)).loadUrl(valid)
        persistTabsToPayload()
    }

    Column(modifier = Modifier.fillMaxSize().padding(6.dp)) {
        // Adaptive Tab Strip (indicates suspended background tabs)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSuspended = tab.id != activeTab.id && !webViewPool.containsKey(tab.id)
                    FilterChip(
                        selected = tab.id == activeTab.id,
                        onClick = {
                            activeTabId = tab.id
                            addressInput = tab.url
                            overlayPanel = BrowserOverlayPanel.NONE
                            persistTabsToPayload()
                        },
                        label = {
                            val prefix = if (isSuspended) "[Zz] " else ""
                            Text("$prefix${tab.title.take(16)}", maxLines = 1)
                        },
                        trailingIcon = if (tabs.size > 1) {
                            {
                                IconButton(
                                    onClick = {
                                        destroyWebView(webViewPool.remove(tab.id))
                                        val (remaining, nextActive) = BrowserTabStateManager.closeTab(
                                            tabs.toList(),
                                            activeTabId,
                                            tab.id
                                        )
                                        tabs.clear()
                                        tabs.addAll(remaining)
                                        activeTabId = nextActive
                                        addressInput = tabs.find { it.id == nextActive }?.url ?: ""
                                        persistTabsToPayload()
                                    },
                                    modifier = Modifier.size(16.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close tab", modifier = Modifier.size(12.dp))
                                }
                            }
                        } else null
                    )
                }
            }
            IconButton(
                onClick = {
                    val t = SavedBrowserTab(
                        id = UUID.randomUUID().toString(),
                        title = "Tab ${tabs.size + 1}",
                        url = BrowserTabStateManager.DEFAULT_HOME_URL
                    )
                    tabs.add(t)
                    activeTabId = t.id
                    addressInput = t.url
                    overlayPanel = BrowserOverlayPanel.NONE
                    persistTabsToPayload()
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "New browser tab")
            }
        }

        // Address & Navigation Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = { webViewPool[activeTab.id]?.goBack() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { webViewPool[activeTab.id]?.goForward() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { webViewPool[activeTab.id]?.reload() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Reload", modifier = Modifier.size(18.dp))
            }
            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                singleLine = true,
                placeholder = { Text("https://...") },
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { navigateTo(addressInput) }) { Text("Go") }
            IconButton(
                onClick = {
                    scope.launch {
                        val existing = bookmarks.find { it.url == activeTab.url }
                        if (existing != null) {
                            browserDao.deleteBookmark(existing)
                            onStatusMessage("Bookmark removed.")
                        } else {
                            browserDao.insertBookmark(BookmarkEntity(title = activeTab.title, url = activeTab.url))
                            onStatusMessage("Bookmarked ${activeTab.url}.")
                        }
                    }
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    contentDescription = "Toggle Bookmark",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = {
                    overlayPanel = if (overlayPanel == BrowserOverlayPanel.BOOKMARKS) BrowserOverlayPanel.NONE
                    else BrowserOverlayPanel.BOOKMARKS
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Default.Bookmark, contentDescription = "Bookmarks", modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    overlayPanel = if (overlayPanel == BrowserOverlayPanel.HISTORY) BrowserOverlayPanel.NONE
                    else BrowserOverlayPanel.HISTORY
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Default.History, contentDescription = "History", modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    val res = integrationManager.openUrlInCustomTab(activeTab.url)
                    onStatusMessage(res.message)
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = "Open in Chrome Custom Tab", modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(4.dp))
        HorizontalDivider()

        when (overlayPanel) {
            BrowserOverlayPanel.BOOKMARKS -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { navigateTo(bm.url) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(bm.url, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                            IconButton(onClick = { scope.launch { browserDao.deleteBookmark(bm) } }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete bookmark")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }

            BrowserOverlayPanel.HISTORY -> {
                Column(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { scope.launch { browserDao.clearHistory() } }) {
                            Text("Clear History")
                        }
                    }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(history, key = { it.id }) { entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { navigateTo(entry.url) }
                                    .padding(vertical = 6.dp)
                            ) {
                                Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.url, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }

            BrowserOverlayPanel.NONE -> {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx -> FrameLayout(ctx).also { hostContainer = it } },
                    update = { container -> hostContainer = container }
                )
            }
        }
    }
}
