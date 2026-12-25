package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProjectFile
import com.example.data.model.UiState
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.BrandVioletSoft
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeAttr
import com.example.ui.theme.CodeBackground
import com.example.ui.theme.CodeComment
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.CodeGutterBg
import com.example.ui.theme.CodeKeyword
import com.example.ui.theme.CodeNumber
import com.example.ui.theme.CodePlain
import com.example.ui.theme.CodeString
import com.example.ui.theme.CodeTag
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseError
import com.example.ui.theme.SurfacePearl
import kotlinx.coroutines.delay
import java.io.OutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeEditorScreen(
    files: List<ProjectFile>,
    selectedFilePath: String?,
    aiActionOutput: UiState<String>?,
    onSelectFile: (String) -> Unit,
    onSaveFile: (ProjectFile, String, Boolean) -> Unit,
    onExplainCode: (ProjectFile, String) -> Unit,
    onDebugCode: (ProjectFile, String) -> Unit,
    onAiEditCode: (ProjectFile, String, (String) -> Unit) -> Unit,
    onDismissAiOutput: () -> Unit,
    onDownloadFile: (OutputStream, ProjectFile) -> Unit,
    onCopiedMessage: (String) -> Unit,
    onOpenChat: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val activeFile = remember(files, selectedFilePath) {
        files.firstOrNull { it.path == selectedFilePath } ?: files.firstOrNull()
    }
    var editorText by remember(activeFile?.id, activeFile?.version) {
        mutableStateOf(activeFile?.content.orEmpty())
    }
    var showExplorer by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showAiEditDialog by remember { mutableStateOf(false) }
    var aiEditInstruction by remember { mutableStateOf("") }
    var autoSaveLabel by remember { mutableStateOf<String?>(null) }

    val isDirty = activeFile != null && editorText != activeFile.content

    LaunchedEffect(activeFile?.id) {
        editorText = activeFile?.content.orEmpty()
        autoSaveLabel = null
    }

    // Debounced cloud auto-save
    LaunchedEffect(editorText, activeFile?.id, isDirty) {
        val file = activeFile ?: return@LaunchedEffect
        if (!isDirty) return@LaunchedEffect
        autoSaveLabel = "Unsaved..."
        delay(2200L)
        autoSaveLabel = "Auto-saving..."
        onSaveFile(file, editorText, true)
        delay(700L)
        autoSaveLabel = "Auto-saved"
    }

    val saveSingleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val file = activeFile ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                onDownloadFile(os, file.copy(content = editorText))
            }
        }
    }

    if (files.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SurfacePearl)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            EmptyWorkspaceCard(
                icon = Icons.Outlined.Code,
                title = "No project files yet",
                subtitle = "Describe your app in the Chat tab and the AI agent will generate organized source files here.",
                action = { Button(onClick = onOpenChat) { Text("Start Building") } }
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasWhite)
    ) {
        // Editor Header Toolbar
        Surface(
            color = SurfacePearl,
            modifier = Modifier
                .fillMaxWidth()
                .border(width = 1.dp, color = BorderHairline)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CanvasWhite,
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                            .clickable { showExplorer = true }
                            .testTag("code_explorer_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, tint = BrandViolet, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = (activeFile?.path ?: "Select file") + if (isDirty) " •" else "",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${files.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandBlue
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            activeFile?.let {
                                autoSaveLabel = "Saved"
                                onSaveFile(it, editorText, false)
                            }
                        },
                        enabled = isDirty
                    ) {
                        Icon(
                            Icons.Outlined.Save,
                            contentDescription = "Save file",
                            tint = if (isDirty) BrandViolet else InkMuted
                        )
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(editorText))
                            onCopiedMessage("Copied ${activeFile?.path ?: "code"}")
                        }
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy code", tint = BrandBlue)
                    }
                    IconButton(
                        onClick = {
                            val name = activeFile?.path?.substringAfterLast('/') ?: "code.txt"
                            saveSingleFileLauncher.launch(name)
                        }
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download file", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            activeFile?.let { onExplainCode(it, editorText) }
                        },
                        modifier = Modifier.testTag("code_ai_explain_button")
                    ) {
                        Icon(Icons.Outlined.Psychology, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Explain")
                    }
                    FilledTonalButton(
                        onClick = {
                            activeFile?.let { onDebugCode(it, editorText) }
                        },
                        modifier = Modifier.testTag("code_ai_debug_button")
                    ) {
                        Icon(Icons.Outlined.BugReport, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Debug")
                    }
                    FilledTonalButton(
                        onClick = {
                            aiEditInstruction = ""
                            showAiEditDialog = true
                        },
                        modifier = Modifier.testTag("code_ai_edit_button")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Edit")
                    }
                    activeFile?.let { file ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = BrandVioletMist,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            Text(
                                text = listOfNotNull(
                                    "${file.language.uppercase()} • ${editorText.lines().size} lines",
                                    autoSaveLabel
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandViolet,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Syntax-Highlighted Editable Code Surface with Line Numbers Gutter
        val vScroll = rememberScrollState()
        val hScroll = rememberScrollState()
        val lineCount = remember(editorText) { editorText.count { it == '\n' } + 1 }
        val syntaxTransformation = remember(activeFile?.language) {
            SyntaxHighlightTransformation(activeFile?.language.orEmpty())
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(CodeBackground)
                .verticalScroll(vScroll)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                // Line number gutter
                Column(
                    modifier = Modifier
                        .background(CodeGutterBg)
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    val numbers = remember(lineCount) {
                        (1..lineCount).joinToString("\n")
                    }
                    Text(
                        text = numbers,
                        style = TextStyle(
                            fontFamily = CodeFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 20.sp,
                            color = CodeComment
                        )
                    )
                }

                // Editable syntax-highlighted text
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    BasicTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        textStyle = TextStyle(
                            fontFamily = CodeFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 20.sp,
                            color = CodePlain
                        ),
                        cursorBrush = SolidColor(BrandViolet),
                        visualTransformation = syntaxTransformation,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("code_editor_textfield")
                    )
                }
            }
        }
    }

    if (showExplorer) {
        val filteredFiles = remember(files, searchQuery) {
            if (searchQuery.isBlank()) files
            else files.filter { it.path.contains(searchQuery, ignoreCase = true) }
        }
        ModalBottomSheet(
            onDismissRequest = { showExplorer = false },
            containerColor = CanvasWhite
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text("Project Files (${files.size})", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search files...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredFiles, key = { it.id }) { file ->
                        val selected = file.path == activeFile?.path
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) BrandVioletMist else SurfacePearl,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) BrandViolet else BorderHairline,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onSelectFile(file.path)
                                    showExplorer = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Code, null, tint = if (selected) BrandViolet else BrandBlue, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.path, style = MaterialTheme.typography.labelLarge, fontFamily = CodeFontFamily)
                                    Text(
                                        "${file.language} • ${file.content.lines().size} lines • v${file.version}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAiEditDialog && activeFile != null) {
        AlertDialog(
            onDismissRequest = { showAiEditDialog = false },
            title = { Text("AI Edit ${activeFile.path}") },
            text = {
                OutlinedTextField(
                    value = aiEditInstruction,
                    onValueChange = { aiEditInstruction = it },
                    label = { Text("Describe the change") },
                    placeholder = { Text("e.g. Add search bar filtering and smoother card shadows") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = aiEditInstruction.isNotBlank(),
                    onClick = {
                        val prompt = aiEditInstruction.trim()
                        showAiEditDialog = false
                        onAiEditCode(activeFile, prompt) { updated -> editorText = updated }
                    }
                ) { Text("Apply AI Edit") }
            },
            dismissButton = {
                TextButton(onClick = { showAiEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    aiActionOutput?.let { state ->
        AlertDialog(
            onDismissRequest = onDismissAiOutput,
            title = { Text("AI Code Assistant") },
            text = {
                Box(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    when (state) {
                        is UiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Analyzing code...")
                        }
                        is UiState.Success -> Text(state.data, style = MaterialTheme.typography.bodyMedium)
                        is UiState.Error -> Text(state.message, color = RoseError, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismissAiOutput) { Text("Done") }
            }
        )
    }
}

internal class SyntaxHighlightTransformation(private val language: String) : VisualTransformation {
    private val keywordRegex = Regex(
        "\\b(const|let|var|function|return|if|else|for|while|switch|case|break|import|export|from|default|class|extends|new|async|await|try|catch|finally|def|final|void|Widget|State|StatelessWidget|StatefulWidget|override|true|false|null|none|None|True|False)\\b"
    )
    private val stringRegex = Regex("""("[^"\n]*"|'[^'\n]*'|`[^`]*`)""")
    private val commentRegex = Regex("""(//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*|<!--[\s\S]*?-->)""")
    private val numberRegex = Regex("""\b\d+(?:\.\d+)?(?:px|rem|em|%|vh|vw|dp|sp)?\b""")
    private val tagRegex = Regex("""</?[a-zA-Z][a-zA-Z0-9\-]*""")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        // Cap highlighting length for ultra-smooth 60fps typing on huge files
        if (raw.length > 25_000) return TransformedText(text, OffsetMapping.Identity)

        val annotated = buildAnnotatedString {
            append(raw)
            keywordRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = CodeKeyword, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
            }
            if (language.equals("html", true) || language.equals("xml", true) || language.equals("jsx", true) || language.equals("tsx", true)) {
                tagRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = CodeTag), m.range.first, m.range.last + 1)
                }
            }
            numberRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = CodeNumber), m.range.first, m.range.last + 1)
            }
            stringRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = CodeString), m.range.first, m.range.last + 1)
            }
            commentRegex.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = CodeComment), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }
}
