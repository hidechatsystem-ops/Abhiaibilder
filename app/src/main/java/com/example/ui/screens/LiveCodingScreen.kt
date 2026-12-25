package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.LiveCodingPhase
import com.example.data.ai.LiveCodingUiState
import com.example.data.ai.LiveFileProgress
import com.example.data.ai.LiveFileStatus
import com.example.data.model.ProjectType
import com.example.ui.components.AbhiBrandLogo
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.BrandVioletSoft
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeBackground
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.CodeGutterBg
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LiveCodingScreen(
    state: LiveCodingUiState,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onOpenCode: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenChat: () -> Unit,
    onExportZip: () -> Unit
) {
    var liveElapsedMs by remember(state.startedAtMs, state.phase) {
        mutableLongStateOf(state.elapsedMs)
    }
    LaunchedEffect(state.phase, state.startedAtMs) {
        if ((state.phase == LiveCodingPhase.STREAMING || state.phase == LiveCodingPhase.VALIDATING) && state.startedAtMs > 0L) {
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - state.startedAtMs).coerceAtLeast(0L)
                delay(250L)
            }
        } else {
            liveElapsedMs = state.elapsedMs
        }
    }

    val isActive = state.phase == LiveCodingPhase.STREAMING || state.phase == LiveCodingPhase.VALIDATING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
            .testTag("live_coding_screen")
    ) {
        // Workspace Header
        Surface(
            color = CanvasWhite,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlowingAiOrb(active = isActive, sizeDp = 36)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Coding Assistant",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = when (state.phase) {
                            LiveCodingPhase.IDLE -> "Ready for direct prompt-to-code"
                            LiveCodingPhase.STREAMING -> state.activeFilePath?.let { "Writing $it..." } ?: "Connecting to AI stream..."
                            LiveCodingPhase.VALIDATING -> "Saving & validating generated files..."
                            LiveCodingPhase.READY -> "${state.files.size} file(s) ready • ${formatDuration(liveElapsedMs)}"
                            LiveCodingPhase.ERROR -> "Stopped with an error"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                when (state.phase) {
                    LiveCodingPhase.STREAMING, LiveCodingPhase.VALIDATING -> {
                        StatusPill(
                            text = if (state.phase == LiveCodingPhase.VALIDATING) "Validating" else "Live Coding",
                            bgColor = BrandVioletSoft,
                            fgColor = BrandViolet,
                            pulsing = true,
                            modifier = Modifier.testTag("live_coding_status_pill")
                        )
                    }
                    LiveCodingPhase.READY -> StatusPill(
                        text = "Ready",
                        bgColor = EmeraldSoft,
                        fgColor = EmeraldSuccess,
                        modifier = Modifier.testTag("live_coding_status_pill")
                    )
                    LiveCodingPhase.ERROR -> StatusPill(
                        text = "Error",
                        bgColor = RoseSoft,
                        fgColor = RoseError,
                        modifier = Modifier.testTag("live_coding_status_pill")
                    )
                    LiveCodingPhase.IDLE -> StatusPill(
                        text = "Idle",
                        bgColor = SurfacePearl,
                        fgColor = InkMuted,
                        modifier = Modifier.testTag("live_coding_status_pill")
                    )
                }
            }
        }

        if (state.phase == LiveCodingPhase.IDLE) {
            IdleLiveCodingState(onOpenChat = onOpenChat)
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Glowing Animated AI Hero Card
            item {
                AnimatedHeroStatusCard(
                    state = state,
                    elapsedMs = liveElapsedMs,
                    isActive = isActive,
                    onStop = onStop,
                    onRetry = onRetry,
                    onOpenCode = onOpenCode,
                    onOpenPreview = onOpenPreview,
                    onExportZip = onExportZip
                )
            }

            // Error Card (honest diagnostics, zero faked previews)
            if (state.phase == LiveCodingPhase.ERROR && !state.errorMessage.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RoseSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, RoseError.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                            .testTag("live_coding_error_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = RoseError)
                                Text(
                                    text = "Generation could not complete",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RoseError,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRetry,
                                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                                    modifier = Modifier.testTag("live_coding_retry_button")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry Generation")
                                }
                                if (state.files.any { it.status == LiveFileStatus.SAVED }) {
                                    OutlinedButton(onClick = onOpenCode) {
                                        Text("Inspect Saved Files")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Real File Generation Queue
            if (state.files.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Project Files",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                            val savedCount = state.files.count { it.status == LiveFileStatus.SAVED }
                            Text(
                                text = "$savedCount of ${state.files.size} saved",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("live_coding_files_row")
                        ) {
                            items(state.files, key = { it.path }) { file ->
                                LiveFileChip(
                                    file = file,
                                    isCurrent = file.path == state.activeFilePath && isActive,
                                    onClick = onOpenCode
                                )
                            }
                        }
                    }
                }
            }

            // Live Syntax-Highlighted Code Canvas
            item {
                LiveCodeStreamCard(
                    activeFilePath = state.activeFilePath,
                    activeLanguage = state.activeLanguage,
                    codeBuffer = state.liveCodeBuffer,
                    isStreaming = state.phase == LiveCodingPhase.STREAMING,
                    totalChars = state.totalCharsReceived,
                    onOpenCode = onOpenCode
                )
            }
        }
    }
}

@Composable
private fun IdleLiveCodingState(onOpenChat: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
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
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlowingAiOrb(active = false, sizeDp = 64)
                Text(
                    text = "Direct AI Coding Workspace",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
                Text(
                    text = "Select Android App or Web App in Chat and send your prompt. Real code will stream right here immediately—no analysis pauses.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                Button(
                    onClick = onOpenChat,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandViolet),
                    modifier = Modifier.testTag("live_coding_go_chat_button")
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start in Chat")
                }
            }
        }
    }
}

@Composable
private fun AnimatedHeroStatusCard(
    state: LiveCodingUiState,
    elapsedMs: Long,
    isActive: Boolean,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onOpenCode: () -> Unit,
    onOpenPreview: () -> Unit,
    onExportZip: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "heroParticles")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "particlePhase"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = CanvasWhite,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(BrandViolet.copy(alpha = 0.28f), BrandBlue.copy(alpha = 0.28f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Soft luminous light-mode gradient + subtle floating particles
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp))
            ) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BrandViolet.copy(alpha = if (isActive) 0.14f else 0.08f),
                            BrandBlue.copy(alpha = if (isActive) 0.09f else 0.04f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.25f),
                        radius = size.width * 0.9f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BrandBlue.copy(alpha = if (isActive) 0.12f else 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.8f),
                        radius = size.width * 0.65f
                    )
                )
                if (isActive) {
                    val particles = 12
                    for (i in 0 until particles) {
                        val angle = phase + i * 0.55f
                        val px = size.width * ((i + 0.5f) / particles) + sin(angle) * 14f
                        val py = size.height * (0.2f + (i % 3) * 0.28f) + cos(angle * 1.3f) * 12f
                        drawCircle(
                            color = if (i % 2 == 0) BrandViolet.copy(alpha = 0.24f) else BrandBlue.copy(alpha = 0.22f),
                            radius = (2.5f + (i % 3) * 1.4f),
                            center = Offset(px, py)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    GlowingAiOrb(active = isActive, sizeDp = 52)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = when (state.phase) {
                                LiveCodingPhase.READY -> "Your App Is Ready!"
                                LiveCodingPhase.ERROR -> "Build Interrupted"
                                LiveCodingPhase.VALIDATING -> "Validating preview & files..."
                                else -> "AI is building your application..."
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        Text(
                            text = when {
                                state.phase == LiveCodingPhase.READY ->
                                    state.summaryMessage.ifBlank { "Your application has been successfully created." }
                                state.prompt.isNotBlank() -> state.prompt
                                else -> "Streaming code directly to your workspace."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Real telemetry strip (never faked percentages)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricChip(label = state.projectType.shortLabel)
                    if (state.providerLabel.isNotBlank()) {
                        MetricChip(label = state.providerLabel.substringBefore(" • "))
                    }
                    MetricChip(label = "${formatDuration(elapsedMs)}")
                    if (state.totalCharsReceived > 0L) {
                        MetricChip(label = "${(state.totalCharsReceived / 1024f).let { String.format("%.1f", it) }} KB")
                    }
                }

                if (isActive) {
                    LinearProgressIndicator(
                        color = BrandViolet,
                        trackColor = BrandVioletSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }

                // Contextual action row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isActive) {
                        OutlinedButton(
                            onClick = onStop,
                            modifier = Modifier.testTag("live_coding_stop_button")
                        ) {
                            Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp), tint = RoseError)
                            Spacer(Modifier.width(6.dp))
                            Text("Stop", color = RoseError)
                        }
                        FilledTonalButton(
                            onClick = onOpenCode,
                            modifier = Modifier.testTag("live_coding_open_code_button")
                        ) {
                            Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Code Tab")
                        }
                    } else if (state.phase == LiveCodingPhase.READY) {
                        if (state.supportsWebPreview) {
                            Button(
                                onClick = onOpenPreview,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandViolet),
                                modifier = Modifier.testTag("live_coding_open_preview_button")
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open Preview")
                            }
                        }
                        FilledTonalButton(onClick = onOpenCode) {
                            Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("View Code")
                        }
                        OutlinedButton(onClick = onExportZip) {
                            Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ZIP")
                        }
                    } else if (state.phase == LiveCodingPhase.ERROR) {
                        FilledTonalButton(onClick = onRetry) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveFileChip(
    file: LiveFileProgress,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    val (bg, fg, borderColor) = when {
        file.status == LiveFileStatus.SAVED -> Triple(EmeraldSoft.copy(alpha = 0.7f), EmeraldSuccess, EmeraldSuccess.copy(alpha = 0.25f))
        file.status == LiveFileStatus.ISSUE -> Triple(RoseSoft, RoseError, RoseError.copy(alpha = 0.3f))
        isCurrent -> Triple(BrandVioletMist, BrandViolet, BrandViolet)
        else -> Triple(CanvasWhite, InkSecondary, BorderHairline)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier
            .border(if (isCurrent) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (file.status) {
                LiveFileStatus.SAVED -> Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                LiveFileStatus.ISSUE -> Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                LiveFileStatus.CREATING -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    color = fg,
                    strokeWidth = 2.dp
                )
            }
            Column {
                Text(
                    text = file.path,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = CodeFontFamily,
                    color = InkPrimary,
                    maxLines = 1
                )
                Text(
                    text = when (file.status) {
                        LiveFileStatus.CREATING -> "Creating..."
                        LiveFileStatus.SAVED -> "Saved • ${file.charCount} chars"
                        LiveFileStatus.ISSUE -> "Needs fix"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LiveCodeStreamCard(
    activeFilePath: String?,
    activeLanguage: String,
    codeBuffer: String,
    isStreaming: Boolean,
    totalChars: Long,
    onOpenCode: () -> Unit
) {
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    val caretAlpha = if (isStreaming) {
        val transition = rememberInfiniteTransition(label = "caretBlink")
        val a by transition.animateFloat(
            initialValue = 0.15f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(460), RepeatMode.Reverse),
            label = "caretAlpha"
        )
        a
    } else 0f

    LaunchedEffect(codeBuffer.length) {
        if (isStreaming) {
            verticalScroll.animateScrollTo(verticalScroll.maxValue)
        }
    }

    val highlighted = remember(codeBuffer, activeLanguage) {
        highlightCodeSyntax(codeBuffer, activeLanguage)
    }
    val lineCount = remember(codeBuffer) {
        if (codeBuffer.isEmpty()) 1 else codeBuffer.count { it == '\n' } + 1
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CodeBackground,
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
            .testTag("live_code_output_card")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Code pane bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CanvasWhite)
                    .border(1.dp, BorderHairline)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Description, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(16.dp))
                Text(
                    text = activeFilePath ?: if (isStreaming) "Waiting for first file..." else "Generated code",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = CodeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = InkPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${totalChars} chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BrandBlueSoft,
                    modifier = Modifier
                        .clickable(onClick = onOpenCode)
                        .testTag("live_code_open_editor_chip")
                ) {
                    Text(
                        text = "Open Code",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandBlue,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (codeBuffer.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isStreaming) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = BrandViolet, strokeWidth = 2.5.dp)
                            Text(
                                text = "Starting direct code stream from AI...",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        } else {
                            Text(
                                text = "No streamed code captured yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScroll)
                ) {
                    // Line gutter
                    Column(
                        modifier = Modifier
                            .background(CodeGutterBg)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        for (line in 1..lineCount) {
                            Text(
                                text = line.toString(),
                                fontFamily = CodeFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 18.sp,
                                color = InkMuted
                            )
                        }
                    }
                    // Highlighted code + blinking caret
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(horizontalScroll)
                            .padding(10.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = highlighted,
                            fontFamily = CodeFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        AnimatedVisibility(
                            visible = isStreaming,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 2.dp, bottom = 2.dp)
                                    .width(2.5.dp)
                                    .height(14.dp)
                                    .alpha(caretAlpha)
                                    .background(BrandViolet)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlowingAiOrb(
    active: Boolean,
    sizeDp: Int,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "aiOrbGlow")
    val pulse by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "orbScale"
    )
    val glowScale = if (active) pulse else 0.9f

    Box(
        modifier = modifier.size(sizeDp.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = (size.minDimension / 2f) * glowScale
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandViolet.copy(alpha = if (active) 0.42f else 0.16f),
                        BrandBlue.copy(alpha = if (active) 0.25f else 0.08f),
                        Color.Transparent
                    ),
                    radius = radius * 1.15f
                ),
                radius = radius * 1.15f
            )
        }
        AbhiBrandLogo(size = (sizeDp * 0.74f).dp)
    }
}

@Composable
private fun MetricChip(label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = CanvasWhite.copy(alpha = 0.92f),
        modifier = Modifier.border(1.dp, BorderHairline, RoundedCornerShape(999.dp))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatDuration(ms: Long): String {
    val secs = (ms / 1000L).coerceAtLeast(0L)
    return if (secs < 60L) "${secs}s" else "${secs / 60L}m ${secs % 60L}s"
}
