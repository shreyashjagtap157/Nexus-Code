package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AdsClick
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Http
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.PublicOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.storage.PathGuard
import com.example.core.tools.WebPreviewEngine
import com.example.core.tools.WebPreviewEngine.ConsoleFilter
import com.example.core.tools.WebPreviewEngine.DomTreeNode
import com.example.core.tools.WebPreviewEngine.InspectedElementInfo
import com.example.core.tools.WebPreviewEngine.InspectorTab
import com.example.core.tools.WebPreviewEngine.NetworkRequestEntry
import com.example.ui.OpenFileState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private data class PreviewInterceptorSnapshot(
    val guard: PathGuard?,
    val inMemoryFiles: Map<String, String>,
    val syntheticEntries: Map<String, String>,
    val allowExternalNetwork: Boolean
)

/**
 * Embedded HTML/CSS/JS/SVG live preview pane backed by a sandboxed Android [WebView]
 * with live unsaved-buffer interception, a 3-tab Developer Inspector (Console + JS Eval,
 * Network Requests, DOM Elements & Computed Styles), responsive viewport presets, and auto-reload.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPreviewPane(
    workspaceRoot: File?,
    activeFile: OpenFileState?,
    openTabs: List<OpenFileState>,
    isExpanded: Boolean = false,
    showExpandToggle: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onCreateStarterHtml: (() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val consoleIdSeq = remember { AtomicLong(1L) }
    val networkIdSeq = remember { AtomicLong(1L) }

    val workspaceHtmlFiles = remember(workspaceRoot, openTabs) {
        val guard = workspaceRoot?.takeIf { it.exists() }?.let { PathGuard(it) }
        val diskHtml = WebPreviewEngine.discoverHtmlEntries(workspaceRoot, guard)
        val tabHtml = openTabs.map { it.relativePath }.filter { WebPreviewEngine.isHtmlFile(it) }
        (tabHtml + diskHtml).distinct()
    }

    var selectedHtmlOverride by remember(workspaceRoot?.absolutePath) { mutableStateOf<String?>(null) }
    var forceActiveFileHarness by remember(activeFile?.relativePath) { mutableStateOf(false) }

    val effectiveSelectedHtml = remember(activeFile?.relativePath, workspaceHtmlFiles, selectedHtmlOverride, forceActiveFileHarness) {
        when {
            forceActiveFileHarness && activeFile != null && !WebPreviewEngine.isHtmlFile(activeFile.relativePath) -> null
            activeFile != null && WebPreviewEngine.isHtmlFile(activeFile.relativePath) -> activeFile.relativePath
            selectedHtmlOverride != null && selectedHtmlOverride in workspaceHtmlFiles -> selectedHtmlOverride
            activeFile != null && WebPreviewEngine.isWebPreviewableFile(activeFile.relativePath) -> {
                workspaceHtmlFiles.firstOrNull { it.equals("index.html", ignoreCase = true) }
            }
            else -> workspaceHtmlFiles.firstOrNull()
        }
    }

    val previewEntry = remember(effectiveSelectedHtml, activeFile?.relativePath, activeFile?.content, ext.isDark) {
        WebPreviewEngine.buildPreviewEntry(
            selectedHtmlPath = effectiveSelectedHtml,
            activeFilePath = activeFile?.relativePath,
            activeFileContent = activeFile?.content,
            isDarkTheme = ext.isDark
        )
    }

    val inMemoryFiles = remember(openTabs) {
        openTabs.associate { it.relativePath.trimStart('/') to it.content }
    }
    val guard = remember(workspaceRoot?.absolutePath) {
        workspaceRoot?.takeIf { it.exists() }?.let { PathGuard(it) }
    }

    var autoReload by remember { mutableStateOf(true) }
    var allowExternalNetwork by remember { mutableStateOf(false) }
    var viewport by remember { mutableStateOf(WebPreviewEngine.PreviewViewport.RESPONSIVE) }
    var showInspector by remember { mutableStateOf(false) }
    var tallInspector by remember { mutableStateOf(false) }
    var inspectorTab by remember { mutableStateOf(InspectorTab.CONSOLE) }
    var consoleFilter by remember { mutableStateOf(ConsoleFilter.ALL) }
    var networkErrorsOnly by remember { mutableStateOf(false) }
    var inspectModeEnabled by remember { mutableStateOf(false) }

    var showEntryPicker by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var pageTitle by remember { mutableStateOf("") }
    var currentUrl by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var manualReloadNonce by remember { mutableIntStateOf(0) }
    var lastHandledManualNonce by remember { mutableIntStateOf(0) }
    var lastLoadedSignature by remember { mutableStateOf("") }
    var lastReloadMs by remember { mutableLongStateOf(0L) }
    var jsEvalInput by remember { mutableStateOf("") }

    val consoleEntries = remember { mutableStateListOf<WebPreviewEngine.ConsoleEntry>() }
    val networkEntries = remember { mutableStateListOf<NetworkRequestEntry>() }
    var selectedElement by remember { mutableStateOf<InspectedElementInfo?>(null) }
    var domTreeNodes by remember { mutableStateOf<List<DomTreeNode>>(emptyList()) }

    val consoleListState = rememberLazyListState()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun appendConsole(level: WebPreviewEngine.ConsoleLevel, msg: String, source: String = "sandbox", line: Int = 0) {
        mainHandler.post {
            if (consoleEntries.size >= 250) consoleEntries.removeAt(0)
            consoleEntries += WebPreviewEngine.ConsoleEntry(
                id = consoleIdSeq.getAndIncrement(),
                level = level,
                message = msg,
                sourceId = source.removePrefix("${WebPreviewEngine.PREVIEW_ORIGIN}/"),
                lineNumber = line,
                timestampMs = System.currentTimeMillis()
            )
        }
    }

    fun appendNetwork(
        method: String,
        url: String,
        statusCode: Int,
        statusText: String,
        mimeType: String,
        sourceLabel: String,
        byteCount: Long,
        durationMs: Long,
        blockedExternal: Boolean
    ) {
        val cleanPath = url
            .removePrefix(WebPreviewEngine.PREVIEW_ORIGIN)
            .ifBlank { url }
        mainHandler.post {
            if (networkEntries.size >= 200) networkEntries.removeAt(0)
            networkEntries += NetworkRequestEntry(
                id = networkIdSeq.getAndIncrement(),
                method = method.uppercase(),
                url = url,
                displayPath = cleanPath,
                statusCode = statusCode,
                statusText = statusText,
                mimeType = mimeType,
                sourceLabel = sourceLabel,
                byteCount = byteCount,
                durationMs = durationMs,
                blockedExternal = blockedExternal,
                timestampMs = System.currentTimeMillis()
            )
        }
    }

    val interceptorSnapshot = remember {
        AtomicReference(
            PreviewInterceptorSnapshot(
                guard = guard,
                inMemoryFiles = inMemoryFiles,
                syntheticEntries = previewEntry?.syntheticEntries.orEmpty(),
                allowExternalNetwork = allowExternalNetwork
            )
        )
    }
    interceptorSnapshot.set(
        PreviewInterceptorSnapshot(
            guard = guard,
            inMemoryFiles = inMemoryFiles,
            syntheticEntries = previewEntry?.syntheticEntries.orEmpty(),
            allowExternalNetwork = allowExternalNetwork
        )
    )

    val latestInspectMode = remember { AtomicReference(inspectModeEnabled) }
    latestInspectMode.set(inspectModeEnabled)

    val errorCount = consoleEntries.count { it.level == WebPreviewEngine.ConsoleLevel.ERROR }
    val warnCount = consoleEntries.count { it.level == WebPreviewEngine.ConsoleLevel.WARN }
    val netFailureCount = networkEntries.count { it.statusCode >= 400 || it.blockedExternal }

    val filteredConsoleEntries = remember(consoleEntries.size, consoleFilter) {
        when (consoleFilter) {
            ConsoleFilter.ALL -> consoleEntries.toList()
            ConsoleFilter.WARN -> consoleEntries.filter {
                it.level == WebPreviewEngine.ConsoleLevel.WARN || it.level == WebPreviewEngine.ConsoleLevel.ERROR
            }
            ConsoleFilter.ERROR -> consoleEntries.filter { it.level == WebPreviewEngine.ConsoleLevel.ERROR }
        }
    }

    val filteredNetworkEntries = remember(networkEntries.size, networkErrorsOnly) {
        val list = if (networkErrorsOnly) {
            networkEntries.filter { it.statusCode >= 400 || it.blockedExternal }
        } else {
            networkEntries.toList()
        }
        list.asReversed()
    }

    LaunchedEffect(consoleEntries.size, showInspector, inspectorTab) {
        if (showInspector && inspectorTab == InspectorTab.CONSOLE && filteredConsoleEntries.isNotEmpty()) {
            consoleListState.animateScrollToItem(filteredConsoleEntries.lastIndex)
        }
    }

    LaunchedEffect(inspectModeEnabled, webViewRef) {
        webViewRef?.evaluateJavascript(WebPreviewEngine.buildInspectModeScript(inspectModeEnabled), null)
    }

    // Build deterministic content signature so auto-reload debounces editor typing cleanly
    val contentSignature = remember(previewEntry, inMemoryFiles, allowExternalNetwork, manualReloadNonce) {
        val buffersSig = inMemoryFiles.entries.sortedBy { it.key }.joinToString("|") { "${it.key}:${it.value.hashCode()}" }
        "${previewEntry?.virtualUrl.orEmpty()}#$buffersSig#$allowExternalNetwork#$manualReloadNonce"
    }

    LaunchedEffect(contentSignature, autoReload, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val target = previewEntry ?: return@LaunchedEffect
        val isManualReload = manualReloadNonce != lastHandledManualNonce
        if (!autoReload && lastLoadedSignature.isNotEmpty() && !isManualReload) return@LaunchedEffect
        val isEntrySwitch = lastLoadedSignature.isEmpty() || !lastLoadedSignature.startsWith(target.virtualUrl)
        if (!isEntrySwitch && !isManualReload && autoReload) {
            delay(350)
        }
        lastHandledManualNonce = manualReloadNonce
        lastLoadedSignature = contentSignature
        lastReloadMs = System.currentTimeMillis()
        wv.loadUrl(target.virtualUrl)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                webChromeClient = null
                destroy()
            }
            webViewRef = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .testTag("web_preview_pane")
    ) {
        // Header Bar
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            onClick = { showEntryPicker = true },
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                                .testTag("web_preview_entry_selector")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = previewEntry?.sourceRelativePath?.substringAfterLast('/')
                                        ?: pageTitle.ifBlank { "Live Preview" },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                previewEntry?.let {
                                    Text(
                                        text = it.modeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        DropdownMenu(expanded = showEntryPicker, onDismissRequest = { showEntryPicker = false }) {
                            workspaceHtmlFiles.forEach { htmlPath ->
                                DropdownMenuItem(
                                    text = { Text(htmlPath, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp) },
                                    onClick = {
                                        forceActiveFileHarness = false
                                        selectedHtmlOverride = htmlPath
                                        manualReloadNonce++
                                        showEntryPicker = false
                                    }
                                )
                            }
                            if (activeFile != null &&
                                WebPreviewEngine.isWebPreviewableFile(activeFile.relativePath) &&
                                !WebPreviewEngine.isHtmlFile(activeFile.relativePath)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Sandbox harness: ${activeFile.relativePath}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 12.sp
                                        )
                                    },
                                    onClick = {
                                        forceActiveFileHarness = true
                                        manualReloadNonce++
                                        showEntryPicker = false
                                    }
                                )
                            }
                            if (workspaceHtmlFiles.isEmpty() && onCreateStarterHtml != null) {
                                DropdownMenuItem(
                                    text = { Text("Create index.html starter") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                    onClick = {
                                        showEntryPicker = false
                                        onCreateStarterHtml()
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { webViewRef?.goBack() },
                        enabled = canGoBack,
                        modifier = Modifier.testTag("web_preview_back")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { webViewRef?.goForward() },
                        enabled = canGoForward,
                        modifier = Modifier.testTag("web_preview_forward")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { manualReloadNonce++ },
                        modifier = Modifier.testTag("web_preview_reload")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reload preview", modifier = Modifier.size(18.dp))
                    }
                    if (showExpandToggle) {
                        IconButton(onClick = onToggleExpand, modifier = Modifier.testTag("web_preview_expand")) {
                            Icon(
                                if (isExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.OpenInFull,
                                contentDescription = if (isExpanded) "Restore preview size" else "Expand preview",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("web_preview_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close live preview", modifier = Modifier.size(18.dp))
                    }
                }

                // Controls strip: Auto-reload, Viewport, Sandbox Network, Element Inspect, DevTools Inspector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = autoReload,
                        onClick = { autoReload = !autoReload },
                        label = { Text("Auto", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("web_preview_auto_reload")
                    )
                    FilterChip(
                        selected = viewport != WebPreviewEngine.PreviewViewport.RESPONSIVE,
                        onClick = {
                            val values = WebPreviewEngine.PreviewViewport.entries
                            viewport = values[(values.indexOf(viewport) + 1) % values.size]
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.Devices, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        label = { Text(viewport.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("web_preview_viewport")
                    )
                    FilterChip(
                        selected = allowExternalNetwork,
                        onClick = {
                            allowExternalNetwork = !allowExternalNetwork
                            manualReloadNonce++
                        },
                        leadingIcon = {
                            Icon(
                                if (allowExternalNetwork) Icons.Outlined.Public else Icons.Outlined.PublicOff,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                if (allowExternalNetwork) "Net On" else "Offline",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("web_preview_network_toggle")
                    )
                    FilterChip(
                        selected = inspectModeEnabled,
                        onClick = {
                            val next = !inspectModeEnabled
                            inspectModeEnabled = next
                            if (next) {
                                showInspector = true
                                inspectorTab = InspectorTab.ELEMENTS
                                webViewRef?.evaluateJavascript(WebPreviewEngine.buildDomTreeSnapshotScript(), null)
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.AdsClick, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        label = { Text("Inspect", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("web_preview_inspect_toggle")
                    )
                    FilterChip(
                        selected = showInspector,
                        onClick = { showInspector = !showInspector },
                        leadingIcon = {
                            Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        label = {
                            val badge = buildString {
                                append("Inspector (${consoleEntries.size}/${networkEntries.size})")
                                if (errorCount + netFailureCount > 0) append(" • ${errorCount + netFailureCount} err")
                                else if (warnCount > 0) append(" • $warnCount warn")
                            }
                            Text(
                                badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (errorCount + netFailureCount > 0) ext.danger else Color.Unspecified
                            )
                        },
                        modifier = Modifier.testTag("web_preview_console_toggle")
                    )
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                }
            }
        }

        HorizontalDivider()

        if (previewEntry == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        "No HTML, CSS, JS, or SVG file detected",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "Open an .html, .css, .js, or .svg file in the editor, or create a live HTML5 starter page to preview and test web apps right here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (onCreateStarterHtml != null) {
                        Button(
                            onClick = onCreateStarterHtml,
                            modifier = Modifier.testTag("web_preview_create_starter")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create index.html Starter")
                        }
                    }
                }
            }
        } else {
            // Viewport area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.TopCenter
            ) {
                val frameWidth = viewport.widthDp?.dp
                val frameModifier = if (frameWidth == null) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp)
                        .width(frameWidth)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                }

                Box(modifier = frameModifier) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    setSupportMultipleWindows(false)
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    cacheMode = WebSettings.LOAD_NO_CACHE
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUrl = request?.url?.toString() ?: return null
                                        val method = request.method ?: "GET"
                                        val startedNs = System.nanoTime()
                                        val snap = interceptorSnapshot.get()
                                        val headers = mapOf(
                                            "Access-Control-Allow-Origin" to WebPreviewEngine.PREVIEW_ORIGIN,
                                            "Cache-Control" to "no-store"
                                        )
                                        val res = WebPreviewEngine.resolveRequest(
                                            urlString = reqUrl,
                                            guard = snap.guard,
                                            inMemoryFiles = snap.inMemoryFiles,
                                            syntheticEntries = snap.syntheticEntries,
                                            allowExternalNetwork = snap.allowExternalNetwork
                                        )
                                        val durationMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
                                        return when (res) {
                                            is WebPreviewEngine.ResourceResolution.LocalBytes -> {
                                                val relKey = reqUrl.removePrefix("${WebPreviewEngine.PREVIEW_ORIGIN}/")
                                                val source = if (relKey in snap.syntheticEntries) "Harness" else "Live Buffer"
                                                appendNetwork(
                                                    method = method,
                                                    url = reqUrl,
                                                    statusCode = 200,
                                                    statusText = "OK",
                                                    mimeType = res.mimeType,
                                                    sourceLabel = source,
                                                    byteCount = res.bytes.size.toLong(),
                                                    durationMs = durationMs,
                                                    blockedExternal = false
                                                )
                                                WebResourceResponse(
                                                    res.mimeType,
                                                    res.encoding,
                                                    200,
                                                    "OK",
                                                    headers,
                                                    ByteArrayInputStream(res.bytes)
                                                )
                                            }
                                            is WebPreviewEngine.ResourceResolution.LocalFile -> {
                                                appendNetwork(
                                                    method = method,
                                                    url = reqUrl,
                                                    statusCode = 200,
                                                    statusText = "OK",
                                                    mimeType = res.mimeType,
                                                    sourceLabel = "Disk",
                                                    byteCount = res.file.length(),
                                                    durationMs = durationMs,
                                                    blockedExternal = false
                                                )
                                                WebResourceResponse(
                                                    res.mimeType,
                                                    res.encoding,
                                                    200,
                                                    "OK",
                                                    headers,
                                                    FileInputStream(res.file)
                                                )
                                            }
                                            is WebPreviewEngine.ResourceResolution.Blocked -> {
                                                appendNetwork(
                                                    method = method,
                                                    url = reqUrl,
                                                    statusCode = res.statusCode,
                                                    statusText = res.reason,
                                                    mimeType = "text/plain",
                                                    sourceLabel = if (res.blockedExternalUrl != null) "Offline Block" else "Sandbox Block",
                                                    byteCount = res.reason.length.toLong(),
                                                    durationMs = durationMs,
                                                    blockedExternal = res.blockedExternalUrl != null
                                                )
                                                if (res.blockedExternalUrl != null) {
                                                    appendConsole(
                                                        WebPreviewEngine.ConsoleLevel.WARN,
                                                        "Offline sandbox blocked external request: ${res.blockedExternalUrl} (enable 'Net On' to allow)"
                                                    )
                                                } else {
                                                    appendConsole(
                                                        WebPreviewEngine.ConsoleLevel.ERROR,
                                                        "Blocked (${res.statusCode}): ${res.reason}"
                                                    )
                                                }
                                                WebResourceResponse(
                                                    "text/plain",
                                                    "utf-8",
                                                    res.statusCode,
                                                    res.reason,
                                                    headers,
                                                    ByteArrayInputStream(res.reason.toByteArray(StandardCharsets.UTF_8))
                                                )
                                            }
                                            WebPreviewEngine.ResourceResolution.NotFound -> {
                                                appendNetwork(
                                                    method = method,
                                                    url = reqUrl,
                                                    statusCode = 404,
                                                    statusText = "Not Found",
                                                    mimeType = "text/plain",
                                                    sourceLabel = "Missing",
                                                    byteCount = 9L,
                                                    durationMs = durationMs,
                                                    blockedExternal = false
                                                )
                                                WebResourceResponse(
                                                    "text/plain",
                                                    "utf-8",
                                                    404,
                                                    "Not Found",
                                                    headers,
                                                    ByteArrayInputStream("Not Found".toByteArray(StandardCharsets.UTF_8))
                                                )
                                            }
                                            WebPreviewEngine.ResourceResolution.PassThrough -> {
                                                appendNetwork(
                                                    method = method,
                                                    url = reqUrl,
                                                    statusCode = 200,
                                                    statusText = "PassThrough",
                                                    mimeType = "external",
                                                    sourceLabel = "External",
                                                    byteCount = -1L,
                                                    durationMs = durationMs,
                                                    blockedExternal = false
                                                )
                                                null
                                            }
                                        }
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString().orEmpty()
                                        val snap = interceptorSnapshot.get()
                                        return if (WebPreviewEngine.isSafeNavigationUrl(targetUrl, snap.allowExternalNetwork)) {
                                            false
                                        } else {
                                            appendConsole(
                                                WebPreviewEngine.ConsoleLevel.WARN,
                                                "Blocked navigation to $targetUrl"
                                            )
                                            true
                                        }
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                        currentUrl = url.orEmpty()
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        currentUrl = url.orEmpty()
                                        pageTitle = view?.title.orEmpty()
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        if (latestInspectMode.get()) {
                                            view?.evaluateJavascript(WebPreviewEngine.buildInspectModeScript(true), null)
                                        }
                                        view?.evaluateJavascript(WebPreviewEngine.buildDomTreeSnapshotScript(), null)
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            isLoading = false
                                        }
                                        val desc = error?.description?.toString() ?: "Load error"
                                        appendConsole(
                                            WebPreviewEngine.ConsoleLevel.ERROR,
                                            "$desc (${request?.url})",
                                            line = 0
                                        )
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        pageTitle = title.orEmpty()
                                    }

                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        consoleMessage ?: return false
                                        val raw = consoleMessage.message().orEmpty()
                                        if (raw.startsWith(WebPreviewEngine.INSPECT_CHANNEL_PREFIX)) {
                                            val payload = raw.removePrefix(WebPreviewEngine.INSPECT_CHANNEL_PREFIX)
                                            val parsed = WebPreviewEngine.parseInspectedElementJson(payload)
                                            if (parsed != null) {
                                                mainHandler.post {
                                                    selectedElement = parsed
                                                    showInspector = true
                                                    inspectorTab = InspectorTab.ELEMENTS
                                                }
                                            }
                                            return true
                                        }
                                        if (raw.startsWith(WebPreviewEngine.DOM_TREE_CHANNEL_PREFIX)) {
                                            val payload = raw.removePrefix(WebPreviewEngine.DOM_TREE_CHANNEL_PREFIX)
                                            val nodes = WebPreviewEngine.parseDomTreeJson(payload)
                                            mainHandler.post {
                                                domTreeNodes = nodes
                                            }
                                            return true
                                        }
                                        val level = when (consoleMessage.messageLevel()) {
                                            ConsoleMessage.MessageLevel.ERROR -> WebPreviewEngine.ConsoleLevel.ERROR
                                            ConsoleMessage.MessageLevel.WARNING -> WebPreviewEngine.ConsoleLevel.WARN
                                            ConsoleMessage.MessageLevel.TIP,
                                            ConsoleMessage.MessageLevel.LOG -> WebPreviewEngine.ConsoleLevel.LOG
                                            ConsoleMessage.MessageLevel.DEBUG -> WebPreviewEngine.ConsoleLevel.INFO
                                        }
                                        appendConsole(
                                            level = level,
                                            msg = raw,
                                            source = consoleMessage.sourceId().orEmpty(),
                                            line = consoleMessage.lineNumber()
                                        )
                                        return true
                                    }
                                }
                                webViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Collapsible 3-Tab Developer Console Inspector (Console / Network / Elements)
        HorizontalDivider()
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(
                        onClick = { showInspector = !showInspector },
                        modifier = Modifier.testTag("web_preview_console_bar")
                    ) {
                        Icon(
                            if (showInspector) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = if (showInspector) "Collapse inspector" else "Expand inspector",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("DevTools Inspector", style = MaterialTheme.typography.labelMedium)
                    }
                    if (errorCount > 0) {
                        Surface(color = ext.dangerContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "$errorCount console",
                                color = ext.danger,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (netFailureCount > 0) {
                        Surface(color = ext.warningContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "$netFailureCount net",
                                color = ext.warning,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (lastReloadMs > 0L) {
                        Text(
                            text = currentUrl.removePrefix("${WebPreviewEngine.PREVIEW_ORIGIN}/").ifBlank { "ready" },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(86.dp)
                        )
                    }
                    if (showInspector) {
                        IconButton(
                            onClick = { tallInspector = !tallInspector },
                            modifier = Modifier.testTag("web_preview_inspector_height")
                        ) {
                            Icon(
                                if (tallInspector) Icons.Rounded.UnfoldLess else Icons.Rounded.OpenInFull,
                                contentDescription = if (tallInspector) "Shrink inspector" else "Expand inspector height",
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            when (inspectorTab) {
                                InspectorTab.CONSOLE -> consoleEntries.clear()
                                InspectorTab.NETWORK -> networkEntries.clear()
                                InspectorTab.ELEMENTS -> selectedElement = null
                            }
                        },
                        modifier = Modifier.testTag("web_preview_clear_console")
                    ) {
                        Icon(
                            Icons.Outlined.DeleteSweep,
                            contentDescription = "Clear active inspector tab",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = showInspector) {
                    val drawerHeight = if (tallInspector) 320.dp else 220.dp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(drawerHeight)
                            .background(ext.codeSurface)
                    ) {
                        HorizontalDivider()
                        SecondaryTabRow(
                            selectedTabIndex = inspectorTab.ordinal,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            InspectorTab.entries.forEach { tab ->
                                val title = when (tab) {
                                    InspectorTab.CONSOLE -> "Console (${consoleEntries.size})"
                                    InspectorTab.NETWORK -> "Network (${networkEntries.size})"
                                    InspectorTab.ELEMENTS -> "Elements (${domTreeNodes.size})"
                                }
                                Tab(
                                    selected = inspectorTab == tab,
                                    onClick = {
                                        inspectorTab = tab
                                        if (tab == InspectorTab.ELEMENTS && domTreeNodes.isEmpty()) {
                                            webViewRef?.evaluateJavascript(WebPreviewEngine.buildDomTreeSnapshotScript(), null)
                                        }
                                    },
                                    text = {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("inspector_tab_${tab.name.lowercase()}")
                                )
                            }
                        }

                        when (inspectorTab) {
                            InspectorTab.CONSOLE -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ConsoleFilter.entries.forEach { f ->
                                        FilterChip(
                                            selected = consoleFilter == f,
                                            onClick = { consoleFilter = f },
                                            label = { Text(f.label, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("console_filter_${f.name.lowercase()}")
                                        )
                                    }
                                }
                                LazyColumn(
                                    state = consoleListState,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    if (filteredConsoleEntries.isEmpty()) {
                                        item {
                                            Text(
                                                "No matching console entries. console.log(), warnings, runtime errors, and JS eval results appear here.",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        items(filteredConsoleEntries, key = { it.id }) { entry ->
                                            val tint = when (entry.level) {
                                                WebPreviewEngine.ConsoleLevel.ERROR -> ext.danger
                                                WebPreviewEngine.ConsoleLevel.WARN -> ext.warning
                                                WebPreviewEngine.ConsoleLevel.INFO -> MaterialTheme.colorScheme.primary
                                                WebPreviewEngine.ConsoleLevel.LOG -> MaterialTheme.colorScheme.onSurface
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = entry.level.label.take(3),
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = tint
                                                )
                                                Text(
                                                    text = entry.message,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 11.sp,
                                                    color = tint,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (entry.sourceId.isNotBlank() && entry.lineNumber > 0) {
                                                    Text(
                                                        text = "${entry.sourceId.substringAfterLast('/')}:${entry.lineNumber}",
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider()
                                val runJsEval = {
                                    val script = jsEvalInput.trim()
                                    val wv = webViewRef
                                    if (script.isNotEmpty() && wv != null) {
                                        appendConsole(WebPreviewEngine.ConsoleLevel.INFO, "> $script")
                                        jsEvalInput = ""
                                        wv.evaluateJavascript(script) { rawResult ->
                                            val formatted = rawResult?.takeUnless { it == "null" } ?: "undefined"
                                            appendConsole(WebPreviewEngine.ConsoleLevel.LOG, "< $formatted")
                                            wv.evaluateJavascript(WebPreviewEngine.buildDomTreeSnapshotScript(), null)
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = jsEvalInput,
                                        onValueChange = { jsEvalInput = it },
                                        placeholder = { Text("Run JS in page (e.g. document.title)", fontSize = 11.sp) },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp
                                        ),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { runJsEval() }),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("web_preview_js_eval_input")
                                    )
                                    IconButton(
                                        onClick = runJsEval,
                                        enabled = jsEvalInput.isNotBlank() && previewEntry != null,
                                        modifier = Modifier.testTag("web_preview_js_eval_run")
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run JS expression")
                                    }
                                }
                            }

                            InspectorTab.NETWORK -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = networkErrorsOnly,
                                        onClick = { networkErrorsOnly = !networkErrorsOnly },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Http, contentDescription = null, modifier = Modifier.size(15.dp))
                                        },
                                        label = { Text("Blocked / 4xx+ ($netFailureCount)", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("network_filter_errors")
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "${networkEntries.size} reqs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider()
                                LazyColumn(
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .testTag("network_inspector_list")
                                ) {
                                    if (filteredNetworkEntries.isEmpty()) {
                                        item {
                                            Text(
                                                "No intercepted network or asset requests yet. Reload the page or fetch assets to inspect traffic.",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        items(filteredNetworkEntries, key = { it.id }) { req ->
                                            val (statusBg, statusFg) = when {
                                                req.blockedExternal || req.statusCode >= 500 -> ext.dangerContainer to ext.danger
                                                req.statusCode >= 400 -> ext.warningContainer to ext.warning
                                                else -> ext.successContainer to ext.success
                                            }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainer,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Surface(color = statusBg, shape = RoundedCornerShape(4.dp)) {
                                                            Text(
                                                                text = "${req.statusCode}",
                                                                fontFamily = JetBrainsMonoFontFamily,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = statusFg,
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                        Text(
                                                            text = req.method,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(
                                                            text = req.displayPath,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = req.sourceLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (req.blockedExternal) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        Text(
                                                            text = req.mimeType,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        Spacer(Modifier.weight(1f))
                                                        Text(
                                                            text = "${WebPreviewEngine.formatByteCount(req.byteCount)} • ${req.durationMs}ms",
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            InspectorTab.ELEMENTS -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = inspectModeEnabled,
                                        onClick = { inspectModeEnabled = !inspectModeEnabled },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.AdsClick, contentDescription = null, modifier = Modifier.size(15.dp))
                                        },
                                        label = {
                                            Text(
                                                if (inspectModeEnabled) "Tap Page: ON" else "Tap Page",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier.testTag("elements_tap_inspect_chip")
                                    )
                                    TextButton(
                                        onClick = {
                                            webViewRef?.evaluateJavascript(WebPreviewEngine.buildDomTreeSnapshotScript(), null)
                                        },
                                        modifier = Modifier.testTag("elements_refresh_dom")
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Refresh DOM", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    selectedElement?.let { el ->
                                        Text(
                                            text = "<${el.tag}>",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                HorizontalDivider()
                                LazyColumn(
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .testTag("elements_inspector_list")
                                ) {
                                    selectedElement?.let { el ->
                                        item(key = "selected_element_card") {
                                            InspectedElementDetailCard(el = el)
                                        }
                                    }

                                    item(key = "dom_tree_header") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Code,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                "DOM Outline (tap node to highlight & inspect)",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (domTreeNodes.isEmpty()) {
                                        item(key = "empty_dom_tree") {
                                            Text(
                                                "No DOM nodes captured yet. Enable Tap Page or click Refresh DOM.",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        items(domTreeNodes, key = { "${it.selector}_${it.depth}" }) { node ->
                                            val nodeLabel = buildString {
                                                append("<${node.tag}")
                                                if (node.idAttr.isNotBlank()) append("#${node.idAttr}")
                                                if (node.classList.isNotBlank()) {
                                                    val firstClass = node.classList.split(' ').firstOrNull { it.isNotBlank() }
                                                    if (firstClass != null) append(".$firstClass")
                                                }
                                                append(">")
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        webViewRef?.evaluateJavascript(
                                                            WebPreviewEngine.buildInspectSelectorScript(node.selector),
                                                            null
                                                        )
                                                    }
                                                    .padding(
                                                        start = (8 + node.depth * 10).dp,
                                                        end = 8.dp,
                                                        top = 6.dp,
                                                        bottom = 6.dp
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = nodeLabel,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (node.childCount > 0) {
                                                    Text(
                                                        text = "${node.childCount} ch",
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectedElementDetailCard(el: InspectedElementInfo) {
    val ext = LocalAnvilColors.current
    val headline = buildString {
        append("<${el.tag}")
        if (el.idAttr.isNotBlank()) append(" id=\"${el.idAttr}\"")
        if (el.classList.isNotBlank()) append(" class=\"${el.classList}\"")
        append(">")
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .testTag("inspected_element_detail_card")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = headline,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (el.domPath.isNotBlank()) {
                Text(
                    text = el.domPath,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = "Box ${el.rectSummary}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = "${el.childCount} children",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (el.textPreview.isNotBlank()) {
                Text(
                    text = "Text: \"${el.textPreview}\"",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (el.attributes.isNotEmpty()) {
                HorizontalDivider(color = ext.borderSubtle)
                Text("Attributes", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                el.attributes.forEach { (k, v) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = k,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = v.ifBlank { "\"\"" },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (el.computedStyles.isNotEmpty()) {
                HorizontalDivider(color = ext.borderSubtle)
                Text("Computed Styles", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                el.computedStyles.filter { it.second.isNotBlank() }.forEach { (prop, value) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = prop,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = value,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
