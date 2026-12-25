package com.example.ui.screens

import android.annotation.SuppressLint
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
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.ConsoleLogEntry
import com.example.data.model.PreviewWidthMode
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectType
import com.example.data.preview.LocalPreviewServer
import com.example.data.preview.PreviewSession
import com.example.util.CodeValidator
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BorderStrong
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.BrandVioletSoft
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeBackground
import com.example.ui.theme.CodeComment
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.CodeGutterBg
import com.example.ui.theme.CodePlain
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class BrowserWorkspaceMode(val label: String) {
    BROWSER("Browser"),
    CODE("Code"),
    SPLIT("Split")
}

@Composable
fun PreviewScreen(
    project: Project?,
    files: List<ProjectFile>,
    widthMode: PreviewWidthMode,
    refreshKey: Int,
    consoleLogs: List<ConsoleLogEntry>,
    onWidthModeChange: (PreviewWidthMode) -> Unit,
    onRefresh: () -> Unit,
    onConsoleLog: (ConsoleLogEntry) -> Unit,
    onClearConsole: () -> Unit,
    onExportZip: () -> Unit,
    onOpenCode: () -> Unit,
    onOpenChat: () -> Unit,
    onSaveProjectFile: (ProjectFile, String, Boolean) -> Unit = { _, _, _ -> },
    onShowMessage: (String) -> Unit = {},
    onSendHtmlToLab: (String) -> Unit = {},
    secretValuesToRedact: List<String> = emptyList()
) {
    val clipboard = LocalClipboardManager.current
    var isFullscreen by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    var isLoadingPage by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var workspaceMode by remember { mutableStateOf(BrowserWorkspaceMode.BROWSER) }
    var splitFraction by remember { mutableFloatStateOf(0.45f) }
    var customServerUrl by remember(project?.id) { mutableStateOf<String?>(null) }
    var showConnectServerDialog by remember { mutableStateOf(false) }
    var serverUrlDraft by remember { mutableStateOf("") }

    var session by remember(project?.id) {
        mutableStateOf(
            project?.let { LocalPreviewServer.createSession(it.id, it.name, customServerUrl) }
        )
    }
    var currentUrl by remember(session?.host) { mutableStateOf(session?.homeUrl.orEmpty()) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var activeSplitFilePath by remember(files.map { it.path }) {
        mutableStateOf(files.firstOrNull { it.path.equals("index.html", true) }?.path ?: files.firstOrNull()?.path)
    }

    // Re-create isolated session when project changes or custom server URL updates
    LaunchedEffect(project?.id, customServerUrl) {
        if (project != null) {
            val next = LocalPreviewServer.createSession(project.id, project.name, customServerUrl)
            session = next
            currentUrl = next.homeUrl
            pageError = null
        }
    }

    // Release preview session safely when leaving screen
    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.loadUrl("about:blank")
        }
    }

    val hasHtmlEntry = remember(files) {
        files.any { it.path.endsWith(".html", ignoreCase = true) }
    }
    val canServeLocally = remember(project?.frameworkEnum, hasHtmlEntry, customServerUrl) {
        !customServerUrl.isNullOrBlank() ||
            (project?.frameworkEnum == ProjectFramework.HTML_JS && hasHtmlEntry) ||
            (project?.frameworkEnum == ProjectFramework.REACT_WEB && hasHtmlEntry &&
                files.none { it.path.endsWith(".tsx", true) || it.path.endsWith(".jsx", true) })
    }
    val errorCount = consoleLogs.count { it.level == "ERROR" }

    if (files.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SurfacePearl)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            EmptyWorkspaceCard(
                icon = Icons.Outlined.Smartphone,
                title = "ABHI Live Browser",
                subtitle = "Submit a prompt like \"Create a calculator app\" to generate files, start the isolated preview server, and run your app right here.",
                action = { Button(onClick = onOpenChat) { Text("Create an App") } }
            )
        }
        return
    }

    if (!canServeLocally) {
        if (project?.projectTypeEnum == ProjectType.ANDROID) {
            AndroidBuildAndEmulatorCard(
                project = project,
                files = files,
                onOpenCode = onOpenCode,
                onExportZip = onExportZip,
                onCopyCommand = { cmd ->
                    clipboard.setText(AnnotatedString(cmd))
                    onShowMessage("Copied: $cmd")
                },
                onConnectDevServer = {
                    serverUrlDraft = customServerUrl.orEmpty()
                    showConnectServerDialog = true
                }
            )
        } else {
            NonWebBuildStatusCard(
                project = project,
                fileCount = files.size,
                onOpenCode = onOpenCode,
                onExportZip = onExportZip,
                onConnectDevServer = {
                    serverUrlDraft = customServerUrl.orEmpty()
                    showConnectServerDialog = true
                }
            )
        }
        if (showConnectServerDialog) {
            ConnectDevServerDialog(
                urlDraft = serverUrlDraft,
                onUrlChange = { serverUrlDraft = it },
                onConnect = { url ->
                    if (LocalPreviewServer.isSafeRemotePreviewUrl(url)) {
                        customServerUrl = url.trim()
                        showConnectServerDialog = false
                        onShowMessage("Connected ABHI Live Browser to HTTPS preview server.")
                    } else {
                        onShowMessage("Enter a valid HTTPS preview server URL.")
                    }
                },
                onDisconnect = {
                    customServerUrl = null
                    showConnectServerDialog = false
                },
                onDismiss = { showConnectServerDialog = false }
            )
        }
        return
    }

    val activeSession = session ?: return

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
    ) {
        // ABHI Live Browser Top Chrome + Address Bar
        Surface(
            color = CanvasWhite,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline)
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                // Navigation & Address Bar Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { webViewRef?.goBack() },
                        enabled = canGoBack && activeSession.active,
                        modifier = Modifier.testTag("browser_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = if (canGoBack) BrandViolet else InkMuted
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.goForward() },
                        enabled = canGoForward && activeSession.active,
                        modifier = Modifier.testTag("browser_forward_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "Forward",
                            tint = if (canGoForward) BrandViolet else InkMuted
                        )
                    }
                    IconButton(
                        onClick = {
                            pageError = null
                            if (!activeSession.active) {
                                session = activeSession.copy(active = true)
                            }
                            onRefresh()
                            webViewRef?.reload()
                        },
                        modifier = Modifier.testTag("preview_refresh_button")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reload", tint = BrandViolet)
                    }
                    IconButton(
                        onClick = {
                            pageError = null
                            if (!activeSession.active) session = activeSession.copy(active = true)
                            currentUrl = activeSession.homeUrl
                            webViewRef?.loadUrl(activeSession.homeUrl)
                        },
                        modifier = Modifier.testTag("browser_home_button")
                    ) {
                        Icon(Icons.Outlined.Home, contentDescription = "Home", tint = BrandBlue)
                    }

                    // Isolated Address Bar
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfacePearl,
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(currentUrl))
                                onShowMessage("Copied live preview URL")
                            }
                            .testTag("browser_address_bar")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = "Isolated origin",
                                tint = if (activeSession.active) EmeraldSuccess else AmberWarning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = currentUrl.ifBlank { activeSession.homeUrl },
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Outlined.ContentCopy, null, tint = InkMuted, modifier = Modifier.size(13.dp))
                        }
                    }

                    IconButton(
                        onClick = {
                            val nextActive = !activeSession.active
                            session = activeSession.copy(active = nextActive)
                            if (!nextActive) {
                                webViewRef?.stopLoading()
                                webViewRef?.loadUrl("about:blank")
                                onShowMessage("Preview session stopped.")
                            } else {
                                onRefresh()
                            }
                        },
                        modifier = Modifier.testTag("browser_stop_session_button")
                    ) {
                        Icon(
                            if (activeSession.active) Icons.Outlined.StopCircle else Icons.Outlined.PlayArrow,
                            contentDescription = if (activeSession.active) "Stop preview session" else "Start preview session",
                            tint = if (activeSession.active) RoseError else EmeraldSuccess
                        )
                    }
                }

                // Controls Strip: Workspace Mode, Viewport, Dev Server, Fullscreen, Console
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BrowserWorkspaceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = workspaceMode == mode,
                            onClick = { workspaceMode = mode },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("browser_mode_${mode.name.lowercase()}")
                        )
                    }
                    PreviewWidthMode.entries.forEach { mode ->
                        FilterChip(
                            selected = widthMode == mode,
                            onClick = { onWidthModeChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                    IconButton(
                        onClick = {
                            serverUrlDraft = customServerUrl.orEmpty()
                            showConnectServerDialog = true
                        },
                        modifier = Modifier.testTag("browser_connect_server_button")
                    ) {
                        Icon(Icons.Outlined.Link, contentDescription = "Connect HTTPS dev server", tint = BrandBlue)
                    }
                    IconButton(onClick = { isFullscreen = !isFullscreen }, modifier = Modifier.testTag("preview_fullscreen_button")) {
                        Icon(
                            if (isFullscreen) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                            contentDescription = "Toggle fullscreen preview",
                            tint = BrandBlue
                        )
                    }
                    IconButton(onClick = { showConsole = !showConsole }, modifier = Modifier.testTag("preview_console_button")) {
                        Box {
                            Icon(
                                Icons.Outlined.Terminal,
                                contentDescription = "Toggle console",
                                tint = if (errorCount > 0) RoseError else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (errorCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(RoseError)
                                        .align(Alignment.TopEnd)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Loading Progress Bar
        if (isLoadingPage && activeSession.active) {
            LinearProgressIndicator(
                progress = { (loadProgress.coerceIn(5, 100)) / 100f },
                color = BrandViolet,
                trackColor = BrandVioletMist,
                modifier = Modifier.fillMaxWidth().height(3.dp)
            )
        }

        // Preview Error Banner with Retry
        AnimatedVisibility(visible = !pageError.isNullOrBlank()) {
            Surface(color = RoseSoft, modifier = Modifier.fillMaxWidth().border(1.dp, RoseError.copy(alpha = 0.35f))) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.ErrorOutline, null, tint = RoseError, modifier = Modifier.size(18.dp))
                    Text(pageError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = RoseError, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        pageError = null
                        onRefresh()
                        webViewRef?.reload()
                    }) { Text("Retry") }
                }
            }
        }

        // Main Workspace: Browser / Inline Code / Split View
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWide = maxWidth >= 680.dp
            val density = LocalDensity.current

            val browserPane: @Composable (Modifier) -> Unit = { mod ->
                Box(
                    modifier = mod
                        .padding(if (isFullscreen || widthMode == PreviewWidthMode.FULL) 0.dp else 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!activeSession.active) {
                        EmptyWorkspaceCard(
                            icon = Icons.Outlined.StopCircle,
                            title = "Preview session paused",
                            subtitle = "Tap Start to spin up a fresh isolated virtual preview server for this project.",
                            action = {
                                Button(onClick = {
                                    session = project?.let { LocalPreviewServer.createSession(it.id, it.name, customServerUrl) }
                                    onRefresh()
                                }) { Text("Restart Session") }
                            }
                        )
                    } else {
                        val isDesktop = widthMode == PreviewWidthMode.DESKTOP && !isFullscreen
                        val frameModifier = if (isFullscreen || widthMode == PreviewWidthMode.FULL) {
                            Modifier.fillMaxSize()
                        } else if (isDesktop) {
                            Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(BorderStrong)
                                .padding(2.dp)
                        } else {
                            val maxW = (widthMode.maxWidthDp ?: 390).dp
                            Modifier
                                .widthIn(max = maxW)
                                .fillMaxWidth()
                                .then(
                                    if (widthMode == PreviewWidthMode.MOBILE || widthMode == PreviewWidthMode.COMPACT) {
                                        Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                )
                                .clip(RoundedCornerShape(30.dp))
                                .background(InkPrimary)
                                .padding(6.dp)
                        }
                        Box(
                            modifier = frameModifier
                                .clip(
                                    RoundedCornerShape(
                                        when {
                                            isFullscreen || widthMode == PreviewWidthMode.FULL -> 0.dp
                                            isDesktop -> 12.dp
                                            else -> 24.dp
                                        }
                                    )
                                )
                                .background(CanvasWhite)
                        ) {
                            LiveBrowserWebView(
                                session = activeSession,
                                files = files,
                                refreshKey = refreshKey,
                                secretsToRedact = secretValuesToRedact,
                                onWebViewCreated = { webViewRef = it },
                                onUrlChange = { currentUrl = it },
                                onHistoryChange = { back, fwd ->
                                    canGoBack = back
                                    canGoForward = fwd
                                },
                                onProgressChange = { pct ->
                                    loadProgress = pct
                                    isLoadingPage = pct in 1..99
                                },
                                onError = { msg -> pageError = msg },
                                onConsoleLog = onConsoleLog
                            )
                        }
                    }
                }
            }

            when (workspaceMode) {
                BrowserWorkspaceMode.BROWSER -> browserPane(Modifier.fillMaxSize())
                BrowserWorkspaceMode.CODE -> InlineProjectCodePane(
                    files = files,
                    selectedPath = activeSplitFilePath,
                    onSelectPath = { activeSplitFilePath = it },
                    onSaveFile = { f, content ->
                        onSaveProjectFile(f, content, true)
                        onRefresh()
                    },
                    onSendHtmlToLab = onSendHtmlToLab,
                    modifier = Modifier.fillMaxSize()
                )
                BrowserWorkspaceMode.SPLIT -> {
                    if (isWide) {
                        val totalPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
                        Row(Modifier.fillMaxSize()) {
                            InlineProjectCodePane(
                                files = files,
                                selectedPath = activeSplitFilePath,
                                onSelectPath = { activeSplitFilePath = it },
                                onSaveFile = { f, content ->
                                    onSaveProjectFile(f, content, true)
                                    onRefresh()
                                },
                                onSendHtmlToLab = onSendHtmlToLab,
                                modifier = Modifier.weight(splitFraction.coerceIn(0.28f, 0.72f)).fillMaxHeight()
                            )
                            Box(
                                modifier = Modifier
                                    .width(12.dp)
                                    .fillMaxHeight()
                                    .background(SurfacePearl)
                                    .border(1.dp, BorderHairline)
                                    .draggable(
                                        orientation = Orientation.Horizontal,
                                        state = rememberDraggableState { delta ->
                                            splitFraction = (splitFraction + delta / totalPx).coerceIn(0.28f, 0.72f)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.width(4.dp).height(42.dp).clip(CircleShape).background(BorderStrong))
                            }
                            browserPane(Modifier.weight((1f - splitFraction).coerceIn(0.28f, 0.72f)).fillMaxHeight())
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            browserPane(Modifier.weight(0.55f).fillMaxWidth())
                            InlineProjectCodePane(
                                files = files,
                                selectedPath = activeSplitFilePath,
                                onSelectPath = { activeSplitFilePath = it },
                                onSaveFile = { f, content ->
                                    onSaveProjectFile(f, content, true)
                                    onRefresh()
                                },
                                onSendHtmlToLab = onSendHtmlToLab,
                                modifier = Modifier.weight(0.45f).fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        // Console & Runtime Error Panel
        AnimatedVisibility(visible = showConsole) {
            ConsolePanel(
                logs = consoleLogs,
                onClear = onClearConsole,
                onClose = { showConsole = false }
            )
        }
    }

    if (showConnectServerDialog) {
        ConnectDevServerDialog(
            urlDraft = serverUrlDraft,
            onUrlChange = { serverUrlDraft = it },
            onConnect = { url ->
                if (LocalPreviewServer.isSafeRemotePreviewUrl(url)) {
                    customServerUrl = url.trim()
                    showConnectServerDialog = false
                    onShowMessage("Connected ABHI Live Browser to HTTPS preview server.")
                } else {
                    onShowMessage("Enter a valid HTTPS preview server URL.")
                }
            },
            onDisconnect = {
                customServerUrl = null
                showConnectServerDialog = false
            },
            onDismiss = { showConnectServerDialog = false }
        )
    }
}

@Composable
private fun InlineProjectCodePane(
    files: List<ProjectFile>,
    selectedPath: String?,
    onSelectPath: (String) -> Unit,
    onSaveFile: (ProjectFile, String) -> Unit,
    onSendHtmlToLab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val active = remember(files, selectedPath) {
        files.firstOrNull { it.path == selectedPath } ?: files.firstOrNull()
    }
    var draft by remember(active?.id, active?.version) { mutableStateOf(active?.content.orEmpty()) }
    val isDirty = active != null && draft != active.content
    val highlight = remember(active?.language) { SyntaxHighlightTransformation(active?.language.orEmpty()) }

    Column(modifier = modifier.background(CodeBackground).border(1.dp, BorderHairline)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfacePearl)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            files.forEach { f ->
                FilterChip(
                    selected = f.path == active?.path,
                    onClick = { onSelectPath(f.path) },
                    label = { Text(f.path.substringAfterLast('/')) }
                )
            }
            if (active != null && isDirty) {
                Button(onClick = { onSaveFile(active, draft) }) {
                    Icon(Icons.Outlined.Save, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save & Reload")
                }
            }
            if (active != null && active.path.endsWith(".html", ignoreCase = true)) {
                OutlinedButton(onClick = { onSendHtmlToLab(draft) }) {
                    Text("Open in Lab")
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                val lines = remember(draft) { draft.count { it == '\n' } + 1 }
                Column(
                    modifier = Modifier
                        .background(CodeGutterBg)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        (1..lines).joinToString("\n"),
                        style = TextStyle(fontFamily = CodeFontFamily, fontSize = 12.sp, lineHeight = 19.sp, color = CodeComment)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(fontFamily = CodeFontFamily, fontSize = 12.sp, lineHeight = 19.sp, color = CodePlain),
                        cursorBrush = SolidColor(BrandViolet),
                        visualTransformation = highlight,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LiveBrowserWebView(
    session: PreviewSession,
    files: List<ProjectFile>,
    refreshKey: Int,
    secretsToRedact: List<String>,
    onWebViewCreated: (WebView) -> Unit,
    onUrlChange: (String) -> Unit,
    onHistoryChange: (Boolean, Boolean) -> Unit,
    onProgressChange: (Int) -> Unit,
    onError: (String) -> Unit,
    onConsoleLog: (ConsoleLogEntry) -> Unit
) {
    val currentSession by rememberUpdatedState(session)
    val currentFiles by rememberUpdatedState(files)
    val currentSecrets by rememberUpdatedState(secretsToRedact)
    val currentOnUrlChange by rememberUpdatedState(onUrlChange)
    val currentOnHistoryChange by rememberUpdatedState(onHistoryChange)
    val currentOnProgressChange by rememberUpdatedState(onProgressChange)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnConsoleLog by rememberUpdatedState(onConsoleLog)
    val lastSig = remember { mutableStateOf("") }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    databaseEnabled = false
                    setGeolocationEnabled(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = false
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return null
                        return LocalPreviewServer.interceptRequest(currentSession, currentFiles, uri, currentSecrets)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return true
                        val host = uri.host?.lowercase().orEmpty()
                        val allowedCustom = currentSession.customServerUrl?.let { runCatching { java.net.URI(it).host?.lowercase() }.getOrNull() }
                        return host != currentSession.host.lowercase() && (allowedCustom == null || host != allowedCustom)
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        if (!url.isNullOrBlank()) currentOnUrlChange(url)
                        currentOnHistoryChange(view?.canGoBack() == true, view?.canGoForward() == true)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (!url.isNullOrBlank()) currentOnUrlChange(url)
                        currentOnHistoryChange(view?.canGoBack() == true, view?.canGoForward() == true)
                        currentOnProgressChange(100)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true) {
                            currentOnError(error?.description?.toString() ?: "Failed to load preview.")
                        }
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        currentOnProgressChange(newProgress)
                    }

                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        if (consoleMessage != null) {
                            val level = when (consoleMessage.messageLevel()) {
                                ConsoleMessage.MessageLevel.ERROR -> "ERROR"
                                ConsoleMessage.MessageLevel.WARNING -> "WARN"
                                else -> "LOG"
                            }
                            currentOnConsoleLog(
                                ConsoleLogEntry(
                                    level = level,
                                    message = consoleMessage.message().orEmpty(),
                                    source = "${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}"
                                )
                            )
                        }
                        return true
                    }
                }
                onWebViewCreated(this)
            }
        },
        update = { webView ->
            val contentHash = files.sumOf { it.content.hashCode() }
            val sig = "${session.host}:$refreshKey:$contentHash:${session.customServerUrl.orEmpty()}"
            if (lastSig.value != sig) {
                lastSig.value = sig
                webView.loadUrl(session.homeUrl)
            }
        }
    )
}

@Composable
private fun ConnectDevServerDialog(
    urlDraft: String,
    onUrlChange: (String) -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect Live Dev Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Connect ABHI Live Browser to a real HTTPS Vite, React, Node.js, or web preview server URL. No mock previews are simulated.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = onUrlChange,
                    label = { Text("HTTPS Server URL") },
                    placeholder = { Text("https://your-preview.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConnect(urlDraft) }) { Text("Connect") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDisconnect) { Text("Use Local") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun ConsolePanel(
    logs: List<ConsoleLogEntry>,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    Surface(
        color = CodeBackground,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .border(1.dp, BorderHairline)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfacePearl)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Console & Errors (${logs.size})", style = MaterialTheme.typography.titleSmall)
                Row {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear console", modifier = Modifier.size(18.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BrandVioletSoft,
                        modifier = Modifier.clickable { onClose() }.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("Hide", style = MaterialTheme.typography.labelSmall, color = BrandViolet)
                    }
                }
            }
            if (logs.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    Text("No console logs or runtime errors yet.", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(logs) { entry ->
                        val (bg, fg) = when (entry.level) {
                            "ERROR" -> RoseSoft to RoseError
                            "WARN" -> AmberSoft to AmberWarning
                            else -> Color.Transparent to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(shape = RoundedCornerShape(6.dp), color = bg, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "[${timeFmt.format(Date(entry.timestampMs))}] ${entry.level}: ${entry.message}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                color = fg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NonWebBuildStatusCard(
    project: Project?,
    fileCount: Int,
    onOpenCode: () -> Unit,
    onExportZip: () -> Unit,
    onConnectDevServer: () -> Unit
) {
    val fw = project?.frameworkEnum ?: ProjectFramework.FLUTTER_DART
    val explanation = when (fw) {
        ProjectFramework.FLUTTER_DART ->
            "Flutter / Android apps require a real Flutter SDK or remote build environment to compile and run natively. ABHI Live Browser never pretends an HTML iframe can run a Flutter APK."
        ProjectFramework.REACT_WEB ->
            "React / Vite projects with JSX/TSX modules require a Vite dev server to compile and hot-reload. Connect your real HTTPS dev server URL or export the ZIP to run locally."
        ProjectFramework.NODE_API ->
            "Node.js APIs require a server runtime. Connect your hosted HTTPS server URL or download the ZIP bundle to run locally."
        ProjectFramework.PYTHON_APP ->
            "Python apps require a Python runtime. Download the ZIP archive with requirements.txt and run instructions."
        else -> "This project requires an external runtime."
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CanvasWhite,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .border(1.dp, BorderHairline, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Outlined.BuildCircle, null, tint = BrandViolet, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("${fw.label} Runtime Required", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(explanation, style = MaterialTheme.typography.bodyMedium, color = InkMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(10.dp), color = AmberSoft) {
                    Text(
                        text = "$fileCount verified source file(s) ready",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AmberWarning,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onConnectDevServer) {
                        Icon(Icons.Outlined.Link, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Connect Server")
                    }
                    OutlinedButton(onClick = onExportZip) {
                        Icon(Icons.Outlined.FolderZip, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ZIP")
                    }
                    OutlinedButton(onClick = onOpenCode) {
                        Icon(Icons.Outlined.Code, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Code")
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidBuildAndEmulatorCard(
    project: Project?,
    files: List<ProjectFile>,
    onOpenCode: () -> Unit,
    onExportZip: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onConnectDevServer: () -> Unit
) {
    val issues = remember(files) {
        CodeValidator.validateProjectFiles(files, ProjectFramework.ANDROID_COMPOSE)
    }
    val errorCount = issues.count { it.severity == "ERROR" }
    val warnCount = issues.count { it.severity == "WARNING" }
    val hasManifest = remember(files) { files.any { it.path.endsWith("AndroidManifest.xml", true) } }
    val hasGradle = remember(files) { files.any { it.path.endsWith("build.gradle.kts", true) || it.path.endsWith("build.gradle", true) } }
    val hasSettings = remember(files) { files.any { it.path.endsWith("settings.gradle.kts", true) || it.path.endsWith("settings.gradle", true) } }
    val ktCount = remember(files) { files.count { it.path.endsWith(".kt", true) } }
    val hasStrings = remember(files) { files.any { it.path.endsWith("strings.xml", true) } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CanvasWhite,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .border(1.dp, BorderHairline, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(EmeraldSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Smartphone, null, tint = EmeraldSuccess, modifier = Modifier.size(26.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            project?.name?.ifBlank { "Android App" } ?: "Android App",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Native Kotlin + Jetpack Compose • projectType = \"android\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }

                // Real Static Build Validation Banner
                val (statusBg, statusFg, statusText) = when {
                    errorCount > 0 -> Triple(RoseSoft, RoseError, "Build validation found $errorCount error(s) and $warnCount warning(s)")
                    warnCount > 0 -> Triple(AmberSoft, AmberWarning, "Source ready with $warnCount warning(s) • 0 errors")
                    else -> Triple(EmeraldSoft, EmeraldSuccess, "Static checks passed • Ready for Gradle / Android Studio")
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusBg,
                    modifier = Modifier.fillMaxWidth().testTag("android_build_status_banner")
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusFg,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }

                // Real Structure Checklist
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfacePearl)
                        .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("ANDROID PROJECT STRUCTURE", style = MaterialTheme.typography.labelSmall, color = InkMuted, fontWeight = FontWeight.Bold)
                    AndroidCheckRow("Gradle settings & module files", hasGradle && hasSettings)
                    AndroidCheckRow("AndroidManifest.xml & permissions", hasManifest)
                    AndroidCheckRow("Kotlin Compose sources ($ktCount file(s))", ktCount > 0)
                    AndroidCheckRow("String resources (strings.xml)", hasStrings)
                }

                if (issues.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(RoseSoft.copy(alpha = 0.45f))
                            .border(1.dp, RoseError.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("BUILD DIAGNOSTICS", style = MaterialTheme.typography.labelSmall, color = RoseError, fontWeight = FontWeight.Bold)
                        issues.take(6).forEach { issue ->
                            Text(
                                "[${issue.severity}] ${issue.filePath}: ${issue.message}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = CodeFontFamily,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Honest Emulator & APK/AAB status
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BrandVioletMist,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Emulator & APK / AAB Export Status",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = BrandViolet
                        )
                        Text(
                            "An Android phone cannot run Gradle, compile an APK/AAB, or boot a nested Android Emulator inside a WebView. " +
                                "No fake emulator or binary is simulated. Connect a real HTTPS Android build/streaming emulator server or export the Android Studio ZIP to build:",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CanvasWhite,
                                modifier = Modifier
                                    .border(1.dp, BorderHairline, RoundedCornerShape(8.dp))
                                    .clickable { onCopyCommand("./gradlew assembleDebug") }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("./gradlew assembleDebug", fontFamily = CodeFontFamily, style = MaterialTheme.typography.labelSmall)
                                    Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(12.dp), tint = BrandViolet)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CanvasWhite,
                                modifier = Modifier
                                    .border(1.dp, BorderHairline, RoundedCornerShape(8.dp))
                                    .clickable { onCopyCommand("./gradlew bundleRelease") }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("./gradlew bundleRelease", fontFamily = CodeFontFamily, style = MaterialTheme.typography.labelSmall)
                                    Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(12.dp), tint = BrandViolet)
                                }
                            }
                        }
                    }
                }

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportZip,
                        modifier = Modifier.testTag("android_export_zip_button")
                    ) {
                        Icon(Icons.Outlined.FolderZip, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Android ZIP")
                    }
                    OutlinedButton(
                        onClick = onConnectDevServer,
                        modifier = Modifier.testTag("android_connect_emulator_button")
                    ) {
                        Icon(Icons.Outlined.Link, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Connect Emulator URL")
                    }
                    OutlinedButton(onClick = onOpenCode) {
                        Icon(Icons.Outlined.Code, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Inspect Code")
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidCheckRow(label: String, present: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (present) EmeraldSuccess else AmberWarning)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (present) MaterialTheme.colorScheme.onSurface else InkMuted,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (present) "OK" else "Missing",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (present) EmeraldSuccess else AmberWarning
        )
    }
}

