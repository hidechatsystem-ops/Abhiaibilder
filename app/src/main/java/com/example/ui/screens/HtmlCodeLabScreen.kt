package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.UiState
import com.example.data.preview.HtmlLabVersion
import com.example.data.preview.LocalPreviewServer
import com.example.ui.components.GlowingHtmlLabIcon
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BorderStrong
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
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
import kotlinx.coroutines.delay
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HtmlLabViewMode(val label: String) {
    CODE("Code"),
    PREVIEW("Preview"),
    SPLIT("Split")
}

private enum class HtmlLabDeviceMode(val label: String) {
    MOBILE("9:16"),
    DESKTOP("Desktop")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlCodeLabScreen(
    htmlCode: String,
    versions: List<HtmlLabVersion>,
    lastSavedAtMs: Long,
    hasActiveProject: Boolean,
    pendingAiProposedHtml: UiState<String>?,
    onCodeAutoSave: (String) -> Unit,
    onCreateVersionSnapshot: (String, String) -> Unit,
    onRestoreVersion: (HtmlLabVersion) -> Unit,
    onSyncToProjectIndexHtml: (String) -> Unit,
    onRequestAiUpdate: (currentHtml: String, instruction: String) -> Unit,
    onApproveAiUpdate: (String) -> Unit,
    onDismissAiUpdate: () -> Unit,
    onDownloadHtml: (OutputStream, String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    var editorText by remember { mutableStateOf(htmlCode) }
    var renderedHtml by remember { mutableStateOf(htmlCode) }
    var runCount by remember { mutableIntStateOf(1) }
    var autoSaveStatus by remember(lastSavedAtMs) {
        mutableStateOf(if (lastSavedAtMs > 0L) "Saved ${timeFmt.format(Date(lastSavedAtMs))}" else "Auto-save ready")
    }
    var viewMode by remember { mutableStateOf(HtmlLabViewMode.CODE) }
    var deviceMode by remember { mutableStateOf(HtmlLabDeviceMode.MOBILE) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showVersionSheet by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }
    var aiInstruction by remember { mutableStateOf("") }
    var isPreviewFullscreen by remember { mutableStateOf(false) }
    val runtimeErrors = remember { mutableStateListOf<String>() }

    // Keep editor synced when external source updates (Send to HTML Lab / Restore / AI Approved)
    LaunchedEffect(htmlCode) {
        if (htmlCode != editorText) {
            editorText = htmlCode
            renderedHtml = htmlCode
            runtimeErrors.clear()
            runCount++
        }
    }

    // Debounced auto-save
    LaunchedEffect(editorText) {
        if (editorText == htmlCode) return@LaunchedEffect
        autoSaveStatus = "Saving..."
        delay(1200L)
        onCodeAutoSave(editorText)
        autoSaveStatus = "Saved ${timeFmt.format(Date())}"
    }

    val downloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                onDownloadHtml(os, editorText)
            }
        }
    }

    fun triggerRunPreview(switchToPreviewOnMobile: Boolean) {
        runtimeErrors.clear()
        renderedHtml = editorText
        runCount++
        onCodeAutoSave(editorText)
        onCreateVersionSnapshot("Run Preview", editorText)
        autoSaveStatus = "Saved ${timeFmt.format(Date())}"
        if (switchToPreviewOnMobile) {
            viewMode = HtmlLabViewMode.PREVIEW
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
    ) {
        // Dedicated HTML Code Lab Header Bar (hidden in fullscreen preview mode)
        if (!isPreviewFullscreen) Surface(
            color = CanvasWhite,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("html_lab_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    GlowingHtmlLabIcon(size = 34.dp, selected = true)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "HTML Code Lab",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BrandViolet
                        )
                        Text(
                            "index.html • $autoSaveStatus",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                    Button(
                        onClick = { triggerRunPreview(switchToPreviewOnMobile = viewMode == HtmlLabViewMode.CODE) },
                        modifier = Modifier.testTag("html_lab_run_preview_button")
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Run")
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(editorText))
                            onShowMessage("Copied index.html to clipboard")
                        },
                        modifier = Modifier.testTag("html_lab_copy_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                    FilledTonalButton(
                        onClick = { downloadLauncher.launch("index.html") },
                        modifier = Modifier.testTag("html_lab_download_button")
                    ) {
                        Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Download")
                    }
                    FilledTonalButton(
                        onClick = {
                            aiInstruction = ""
                            showAiDialog = true
                        },
                        modifier = Modifier.testTag("html_lab_ai_edit_button")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Update")
                    }
                    if (hasActiveProject) {
                        OutlinedButton(
                            onClick = {
                                onCreateVersionSnapshot("Before project sync", editorText)
                                onSyncToProjectIndexHtml(editorText)
                            },
                            modifier = Modifier.testTag("html_lab_sync_project_button")
                        ) {
                            Icon(Icons.Outlined.Sync, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save to Project")
                        }
                    }
                    OutlinedButton(
                        onClick = { showVersionSheet = true },
                        modifier = Modifier.testTag("html_lab_versions_button")
                    ) {
                        Icon(Icons.Outlined.History, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Versions (${versions.size})")
                    }
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.testTag("html_lab_clear_button")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, null, tint = RoseError, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear", color = RoseError)
                    }
                }
            }
        }

        // Responsive Split Workspace (Desktop: draggable side-by-side; Mobile: Code / Preview / Split tabs)
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWide = maxWidth >= 680.dp
            val density = LocalDensity.current

            if (isPreviewFullscreen) {
                HtmlSandboxPreviewPane(
                    html = renderedHtml,
                    runCount = runCount,
                    deviceMode = deviceMode,
                    runtimeErrors = runtimeErrors,
                    isFullscreen = true,
                    onToggleFullscreen = { isPreviewFullscreen = false },
                    onDeviceModeChange = { deviceMode = it },
                    onClearErrors = { runtimeErrors.clear() },
                    onRuntimeError = { err -> if (err !in runtimeErrors) runtimeErrors.add(err) },
                    onReRun = { triggerRunPreview(false) },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (!isWide) {
                Column(modifier = Modifier.fillMaxSize()) {
                    TabRow(
                        selectedTabIndex = viewMode.ordinal,
                        containerColor = CanvasWhite
                    ) {
                        HtmlLabViewMode.entries.forEach { mode ->
                            Tab(
                                selected = viewMode == mode,
                                onClick = {
                                    if (mode != HtmlLabViewMode.CODE) {
                                        renderedHtml = editorText
                                        runCount++
                                    }
                                    viewMode = mode
                                },
                                text = {
                                    Text(
                                        if (mode == HtmlLabViewMode.PREVIEW && runtimeErrors.isNotEmpty())
                                            "${mode.label} (${runtimeErrors.size}!)"
                                        else mode.label
                                    )
                                },
                                modifier = Modifier.testTag("html_lab_tab_${mode.name.lowercase()}")
                            )
                        }
                    }

                    when (viewMode) {
                        HtmlLabViewMode.CODE -> HtmlEditorPane(
                            text = editorText,
                            onTextChange = { editorText = it },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        HtmlLabViewMode.PREVIEW -> HtmlSandboxPreviewPane(
                            html = renderedHtml,
                            runCount = runCount,
                            deviceMode = deviceMode,
                            runtimeErrors = runtimeErrors,
                            isFullscreen = false,
                            onToggleFullscreen = { isPreviewFullscreen = true },
                            onDeviceModeChange = { deviceMode = it },
                            onClearErrors = { runtimeErrors.clear() },
                            onRuntimeError = { err -> if (err !in runtimeErrors) runtimeErrors.add(err) },
                            onReRun = { triggerRunPreview(false) },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        HtmlLabViewMode.SPLIT -> Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            HtmlEditorPane(
                                text = editorText,
                                onTextChange = { editorText = it },
                                modifier = Modifier.weight(splitFraction.coerceIn(0.3f, 0.7f)).fillMaxWidth()
                            )
                            val totalPx = with(density) { this@BoxWithConstraints.maxHeight.toPx().coerceAtLeast(1f) }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(16.dp)
                                    .background(SurfacePearl)
                                    .border(1.dp, BorderHairline)
                                    .draggable(
                                        orientation = Orientation.Vertical,
                                        state = rememberDraggableState { delta ->
                                            splitFraction = (splitFraction + delta / totalPx).coerceIn(0.28f, 0.72f)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(42.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(BorderStrong)
                                )
                            }
                            HtmlSandboxPreviewPane(
                                html = renderedHtml,
                                runCount = runCount,
                                deviceMode = deviceMode,
                                runtimeErrors = runtimeErrors,
                                onDeviceModeChange = { deviceMode = it },
                                onClearErrors = { runtimeErrors.clear() },
                                onRuntimeError = { err -> if (err !in runtimeErrors) runtimeErrors.add(err) },
                                onReRun = { triggerRunPreview(false) },
                                modifier = Modifier.weight((1f - splitFraction).coerceIn(0.3f, 0.7f)).fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                // Desktop / Tablet side-by-side split view with draggable vertical divider
                val totalPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
                Row(modifier = Modifier.fillMaxSize()) {
                    HtmlEditorPane(
                        text = editorText,
                        onTextChange = { editorText = it },
                        modifier = Modifier
                            .weight(splitFraction.coerceIn(0.28f, 0.72f))
                            .fillMaxHeight()
                    )
                    Box(
                        modifier = Modifier
                            .width(14.dp)
                            .fillMaxHeight()
                            .background(SurfacePearl)
                            .border(1.dp, BorderHairline)
                            .draggable(
                                orientation = Orientation.Horizontal,
                                state = rememberDraggableState { delta ->
                                    splitFraction = (splitFraction + delta / totalPx).coerceIn(0.28f, 0.72f)
                                }
                            )
                            .testTag("html_lab_draggable_divider"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(BorderStrong)
                        )
                    }
                    HtmlSandboxPreviewPane(
                        html = renderedHtml,
                        runCount = runCount,
                        deviceMode = deviceMode,
                        runtimeErrors = runtimeErrors,
                        onDeviceModeChange = { deviceMode = it },
                        onClearErrors = { runtimeErrors.clear() },
                        onRuntimeError = { err -> if (err !in runtimeErrors) runtimeErrors.add(err) },
                        onReRun = { triggerRunPreview(false) },
                        modifier = Modifier
                            .weight((1f - splitFraction).coerceIn(0.28f, 0.72f))
                            .fillMaxHeight()
                    )
                }
            }
        }
    }

    // Clear Confirmation Dialog
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear index.html?") },
            text = { Text("A snapshot of your current code will be saved in Version History before clearing.") },
            confirmButton = {
                Button(onClick = {
                    onCreateVersionSnapshot("Before clear", editorText)
                    editorText = ""
                    renderedHtml = ""
                    runtimeErrors.clear()
                    runCount++
                    onCodeAutoSave("")
                    showClearConfirm = false
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    // Version History Sheet
    if (showVersionSheet) {
        ModalBottomSheet(onDismissRequest = { showVersionSheet = false }, containerColor = CanvasWhite) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("HTML Lab Versions (${versions.size})", style = MaterialTheme.typography.titleLarge)
                    FilledTonalButton(onClick = {
                        onCreateVersionSnapshot("Manual save", editorText)
                        onShowMessage("Saved HTML snapshot.")
                    }) {
                        Icon(Icons.Outlined.Save, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Snapshot")
                    }
                }
                if (versions.isEmpty()) {
                    Text("No saved versions yet. Run Preview or tap Snapshot to save versions.", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(versions, key = { it.id }) { ver ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfacePearl,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ver.label, style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            "${timeFmt.format(Date(ver.savedAtMs))} • ${ver.content.lines().size} lines",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkMuted
                                        )
                                    }
                                    FilledTonalButton(onClick = {
                                        onRestoreVersion(ver)
                                        editorText = ver.content
                                        renderedHtml = ver.content
                                        runCount++
                                        showVersionSheet = false
                                    }) { Text("Restore") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // AI Update Instruction Dialog
    if (showAiDialog) {
        AlertDialog(
            onDismissRequest = { showAiDialog = false },
            title = { Text("Ask AI to Update index.html") },
            text = {
                OutlinedTextField(
                    value = aiInstruction,
                    onValueChange = { aiInstruction = it },
                    label = { Text("Describe the change") },
                    placeholder = { Text("e.g. Turn this into a modern BMI calculator with smooth animations") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("html_lab_ai_instruction_input")
                )
            },
            confirmButton = {
                Button(
                    enabled = aiInstruction.isNotBlank(),
                    onClick = {
                        val prompt = aiInstruction.trim()
                        showAiDialog = false
                        onRequestAiUpdate(editorText, prompt)
                    }
                ) { Text("Generate Proposal") }
            },
            dismissButton = {
                TextButton(onClick = { showAiDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Explicit Approval Dialog for AI-Proposed index.html Update
    pendingAiProposedHtml?.let { state ->
        AlertDialog(
            onDismissRequest = onDismissAiUpdate,
            title = { Text("Approve AI Update to index.html") },
            text = {
                when (state) {
                    is UiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = BrandViolet)
                        Spacer(Modifier.width(10.dp))
                        Text("Generating updated index.html for review...")
                    }
                    is UiState.Error -> Text(state.message, color = RoseError, style = MaterialTheme.typography.bodySmall)
                    is UiState.Success -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Your current code will be saved to Version History before replacing (${state.data.lines().size} lines proposed).",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CodeBackground,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .border(1.dp, BorderHairline, RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = state.data.take(3500),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (state is UiState.Success) {
                    Button(
                        onClick = {
                            onCreateVersionSnapshot("Before AI update", editorText)
                            onApproveAiUpdate(state.data)
                            editorText = state.data
                            renderedHtml = state.data
                            runCount++
                        },
                        modifier = Modifier.testTag("html_lab_approve_ai_update_button")
                    ) { Text("Approve & Apply") }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAiUpdate) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun HtmlEditorPane(
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val lineCount = remember(text) { text.count { it == '\n' } + 1 }
    val highlight = remember { SyntaxHighlightTransformation("html") }

    Column(modifier = modifier.background(CodeBackground)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(vScroll)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .background(CodeGutterBg)
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = remember(lineCount) { (1..lineCount).joinToString("\n") },
                        style = TextStyle(
                            fontFamily = CodeFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 20.sp,
                            color = CodeComment
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        textStyle = TextStyle(
                            fontFamily = CodeFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 20.sp,
                            color = CodePlain
                        ),
                        cursorBrush = SolidColor(BrandViolet),
                        visualTransformation = highlight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("html_lab_editor_input")
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlSandboxPreviewPane(
    html: String,
    runCount: Int,
    deviceMode: HtmlLabDeviceMode,
    runtimeErrors: List<String>,
    onDeviceModeChange: (HtmlLabDeviceMode) -> Unit,
    onClearErrors: () -> Unit,
    onRuntimeError: (String) -> Unit,
    onReRun: () -> Unit,
    modifier: Modifier = Modifier,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null
) {
    Column(modifier = modifier.background(SurfacePearl)) {
        // Preview controls bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CanvasWhite)
                .border(1.dp, BorderHairline)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = deviceMode == HtmlLabDeviceMode.MOBILE,
                onClick = { onDeviceModeChange(HtmlLabDeviceMode.MOBILE) },
                leadingIcon = { Icon(Icons.Outlined.Smartphone, null, modifier = Modifier.size(16.dp)) },
                label = { Text("9:16") }
            )
            FilterChip(
                selected = deviceMode == HtmlLabDeviceMode.DESKTOP,
                onClick = { onDeviceModeChange(HtmlLabDeviceMode.DESKTOP) },
                leadingIcon = { Icon(Icons.Outlined.DesktopWindows, null, modifier = Modifier.size(16.dp)) },
                label = { Text("Desktop") }
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = onReRun,
                modifier = Modifier.testTag("html_lab_refresh_preview_button")
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh preview", tint = BrandViolet, modifier = Modifier.size(20.dp))
            }
            if (onToggleFullscreen != null) {
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.testTag("html_lab_fullscreen_button")
                ) {
                    Icon(
                        if (isFullscreen) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                        contentDescription = if (isFullscreen) "Exit full screen" else "Full screen preview",
                        tint = BrandBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Safe JS Runtime Error Banner
        AnimatedVisibility(visible = runtimeErrors.isNotEmpty()) {
            Surface(
                color = RoseSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, RoseError.copy(alpha = 0.35f))
                    .testTag("html_lab_error_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.ErrorOutline, null, tint = RoseError, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Preview JavaScript Error (${runtimeErrors.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = RoseError,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            runtimeErrors.last(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    TextButton(onClick = onClearErrors) { Text("Dismiss") }
                }
            }
        }

        // Isolated Sandboxed WebView
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(if (deviceMode == HtmlLabDeviceMode.DESKTOP) 8.dp else 14.dp),
            contentAlignment = Alignment.Center
        ) {
            val frameModifier = if (deviceMode == HtmlLabDeviceMode.MOBILE) {
                Modifier
                    .widthIn(max = 390.dp)
                    .fillMaxWidth()
                    .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(28.dp))
                    .background(InkPrimary)
                    .padding(6.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BorderStrong)
                    .padding(2.dp)
            }

            Box(
                modifier = frameModifier
                    .clip(RoundedCornerShape(if (deviceMode == HtmlLabDeviceMode.MOBILE) 22.dp else 12.dp))
                    .background(CanvasWhite)
            ) {
                val safeHtml = remember(html) { LocalPreviewServer.injectRuntimeBridge(html) }
                val currentOnRuntimeError by rememberUpdatedState(onRuntimeError)
                val lastSig = remember { mutableStateOf("") }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                databaseEnabled = false
                                setGeolocationEnabled(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                loadWithOverviewMode = true
                                useWideViewPort = true
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val host = request?.url?.host?.lowercase().orEmpty()
                                    // Strictly trap navigation inside isolated sandbox origin
                                    return host != LocalPreviewServer.HTML_LAB_HOST
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                                    if (msg?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                        val detail = buildString {
                                            append(msg.message().orEmpty())
                                            if (msg.lineNumber() > 0) append(" (line ${msg.lineNumber()})")
                                        }
                                        currentOnRuntimeError(detail)
                                    }
                                    return true
                                }
                            }
                        }
                    },
                    update = { webView ->
                        val sig = "$runCount:${safeHtml.hashCode()}"
                        if (lastSig.value != sig) {
                            lastSig.value = sig
                            webView.loadDataWithBaseURL(
                                LocalPreviewServer.HTML_LAB_ORIGIN,
                                safeHtml,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    }
                )
            }
        }
    }
}
