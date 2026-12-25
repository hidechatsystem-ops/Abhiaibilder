package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AgentTraceStep
import com.example.data.model.ProjectStatus
import com.example.data.model.TraceStatus
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeBackground
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.ui.platform.LocalUriHandler
import com.example.data.ai.ClassificationResult
import com.example.data.ai.MultiModelComparisonReport
import com.example.data.ai.ResearchReport
import com.example.data.ai.TraceMetaCodec
import com.example.ui.theme.BrandBlueSoft

@Composable
fun AgentTraceScreen(
    traceSteps: List<AgentTraceStep>,
    projectStatus: ProjectStatus,
    hasRestorableVersion: Boolean,
    isRunning: Boolean,
    isPaused: Boolean,
    bannerText: String,
    streamingLog: String,
    agentError: String?,
    missingEnvCount: Int,
    lastClassification: ClassificationResult? = null,
    lastResearchReport: ResearchReport? = null,
    lastComparisonReport: MultiModelComparisonReport? = null,
    onPauseToggle: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRecoverProject: () -> Unit,
    onExportZip: () -> Unit,
    onOpenCode: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenEnv: () -> Unit,
    onOpenChat: () -> Unit
) {
    val orderedSteps = remember(traceSteps) { traceSteps.sortedBy { it.stepIndex } }
    val completedCount = orderedSteps.count { it.statusEnum == TraceStatus.COMPLETED }
    val totalCount = orderedSteps.size.coerceAtLeast(1)
    val progress = completedCount.toFloat() / totalCount.toFloat()
    val isBuildComplete = !isRunning && agentError.isNullOrBlank() && orderedSteps.isNotEmpty() && completedCount == orderedSteps.size
    val needsRecovery = !isRunning && (projectStatus == ProjectStatus.ERROR || projectStatus == ProjectStatus.BUILDING)
    val totalElapsedSec = remember(orderedSteps) {
        val minStart = orderedSteps.mapNotNull { it.startedAtMs.takeIf { ts -> ts > 0L } }.minOrNull() ?: 0L
        val maxEnd = orderedSteps.maxOfOrNull { it.finishedAtMs } ?: 0L
        if (maxEnd > minStart && minStart > 0L) (maxEnd - minStart) / 1000.0 else 0.0
    }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CanvasWhite,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Live Agent Workspace", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    isPaused -> "Paused — press Resume to continue"
                                    isRunning -> bannerText
                                    !agentError.isNullOrBlank() -> "Stopped with an error"
                                    orderedSteps.isNotEmpty() && completedCount == orderedSteps.size -> "All steps finished cleanly"
                                    else -> "Waiting for a build prompt"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        when {
                            isRunning && !isPaused -> StatusPill("Running", BrandVioletMist, BrandViolet, pulsing = true)
                            isPaused -> StatusPill("Paused", AmberSoft, AmberWarning)
                            !agentError.isNullOrBlank() -> StatusPill("Error", RoseSoft, RoseError)
                            orderedSteps.isNotEmpty() && completedCount == orderedSteps.size -> StatusPill("Done", EmeraldSoft, EmeraldSuccess)
                            else -> StatusPill("Idle", SurfacePearl, InkMuted)
                        }
                    }

                    if (orderedSteps.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(
                            progress = { if (isRunning && progress < 0.08f) 0.08f else progress },
                            color = if (!agentError.isNullOrBlank()) RoseError else BrandViolet,
                            trackColor = BrandVioletMist,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "$completedCount of ${orderedSteps.size} stages completed",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                            lastClassification?.let { cls ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(BrandBlueSoft)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("trace_complexity_badge")
                                ) {
                                    Text(
                                        "${cls.complexity.badge} • ${cls.recommendedAgents.size} agents",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrandBlue,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isRunning) {
                            FilledTonalButton(
                                onClick = onPauseToggle,
                                modifier = Modifier.testTag("trace_pause_button")
                            ) {
                                Icon(if (isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPaused) "Resume" else "Pause")
                            }
                            OutlinedButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("trace_cancel_button")
                            ) {
                                Icon(Icons.Outlined.Cancel, null, tint = RoseError, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel", color = RoseError)
                            }
                        } else if (!agentError.isNullOrBlank()) {
                            Button(onClick = onRetry, modifier = Modifier.testTag("trace_retry_button")) {
                                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry Build")
                            }
                        }
                        FilledTonalButton(onClick = onOpenCode) {
                            Icon(Icons.Outlined.Code, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("View Files")
                        }
                        FilledTonalButton(onClick = onOpenPreview) {
                            Icon(Icons.Outlined.Smartphone, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Preview")
                        }
                    }
                }
            }
        }

        // Animated Build Completion Celebration Card
        item {
            AnimatedVisibility(
                visible = isBuildComplete,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.92f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                )
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = EmeraldSoft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, EmeraldSuccess.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .testTag("build_complete_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(EmeraldSuccess),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = "Build complete",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            "Build Completed Successfully!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSuccess
                        )
                        Text(
                            text = if (totalElapsedSec > 0.0) {
                                "${orderedSteps.size} stages finished in ${"%.1f".format(totalElapsedSec)}s • Auto-saved to cloud"
                            } else {
                                "${orderedSteps.size} stages finished • Auto-saved to cloud"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(onClick = onOpenPreview, modifier = Modifier.testTag("complete_preview_button")) {
                                Icon(Icons.Outlined.Smartphone, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Live Preview")
                            }
                            FilledTonalButton(onClick = onOpenCode) {
                                Icon(Icons.Outlined.Code, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Code")
                            }
                            OutlinedButton(onClick = onExportZip) {
                                Icon(Icons.Outlined.FolderZip, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ZIP")
                            }
                        }
                    }
                }
            }
        }

        // Project Recovery Banner
        if (needsRecovery) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AmberSoft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AmberWarning.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .testTag("project_recovery_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.Restore, contentDescription = null, tint = AmberWarning)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Project Recovery Available",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberWarning
                            )
                            Text(
                                if (hasRestorableVersion) "Restore your last working version snapshot or retry the build."
                                else "Reset the interrupted status and retry building safely.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        FilledTonalButton(
                            onClick = onRecoverProject,
                            modifier = Modifier.testTag("recover_project_button")
                        ) {
                            Text(if (hasRestorableVersion) "Restore" else "Recover")
                        }
                    }
                }
            }
        }

        if (missingEnvCount > 0) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AmberSoft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenEnv() }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.Key, null, tint = AmberWarning)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "$missingEnvCount required API key(s) missing",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberWarning
                            )
                            Text(
                                "Open ENV & API KEYS to enter credentials securely.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text("Configure →", style = MaterialTheme.typography.labelLarge, color = AmberWarning)
                    }
                }
            }
        }

        if (!agentError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = RoseSoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, null, tint = RoseError)
                        Text(agentError, style = MaterialTheme.typography.bodySmall, color = RoseError)
                    }
                }
            }
        }

        // Verified Research Findings & Sources Card
        if (lastResearchReport != null) {
            item {
                val uriHandler = LocalUriHandler.current
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(18.dp))
                        .testTag("research_sources_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Research Findings", style = MaterialTheme.typography.titleSmall, color = BrandBlue)
                            Text(
                                if (lastResearchReport.groundingUsed) "Grounded Search" else "Model Analysis",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (lastResearchReport.groundingUsed) EmeraldSuccess else InkMuted
                            )
                        }
                        Text(
                            "${lastResearchReport.groundingNote} • ${timeFmt.format(Date(lastResearchReport.timestampMs))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        if (lastResearchReport.citations.isNotEmpty()) {
                            lastResearchReport.citations.take(6).forEach { src ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = BrandBlueSoft.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { runCatching { uriHandler.openUri(src.url) } }
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text(src.title, style = MaterialTheme.typography.labelMedium, color = BrandBlue, maxLines = 1)
                                        Text("${src.domain} • ${src.url}", style = MaterialTheme.typography.labelSmall, color = InkMuted, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Multi-Model Comparison Winner Card
        if (lastComparisonReport != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BrandViolet.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .testTag("comparison_report_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Multi-Model Comparison Result", style = MaterialTheme.typography.titleSmall, color = BrandViolet)
                        Text(
                            "Winner: ${lastComparisonReport.winnerModelId.ifBlank { "Pending" }}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(lastComparisonReport.winnerReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (lastComparisonReport.reviewNotes.isNotBlank()) {
                            Text("Disagreements: ${lastComparisonReport.reviewNotes}", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                        }
                        lastComparisonReport.entries.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(entry.modelLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    if (entry.succeeded) "OK • ${entry.latencyMs}ms" else "ERR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (entry.succeeded) EmeraldSuccess else RoseError
                                )
                            }
                        }
                    }
                }
            }
        }

        if (orderedSteps.isEmpty() && !isRunning) {
            item {
                EmptyWorkspaceCard(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "No active agent trace",
                    subtitle = "Submit a prompt in the Chat tab to watch real-time planning, code generation, validation, and preview preparation.",
                    action = {
                        Button(onClick = onOpenChat) { Text("Go to Chat") }
                    }
                )
            }
        } else {
            items(orderedSteps, key = { it.id }) { step ->
                TraceStepCard(step, timeFmt)
            }
        }

        if (streamingLog.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CodeBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Live Agent Output Stream", style = MaterialTheme.typography.titleSmall, color = BrandBlue)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = streamingLog.takeLast(2200),
                            fontFamily = CodeFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TraceStepCard(step: AgentTraceStep, timeFmt: SimpleDateFormat) {
    var expanded by remember(step.id, step.status) {
        mutableStateOf(step.statusEnum in setOf(TraceStatus.RUNNING, TraceStatus.FAILED))
    }
    val status = step.statusEnum
    val (bg, fg) = when (status) {
        TraceStatus.COMPLETED -> EmeraldSoft to EmeraldSuccess
        TraceStatus.RUNNING -> BrandVioletMist to BrandViolet
        TraceStatus.FAILED -> RoseSoft to RoseError
        TraceStatus.PAUSED -> AmberSoft to AmberWarning
        TraceStatus.CANCELLED -> SurfacePearl to InkMuted
        TraceStatus.PENDING -> SurfacePearl to InkMuted
    }
    val durationText = if (step.finishedAtMs > step.startedAtMs && step.startedAtMs > 0L) {
        "${((step.finishedAtMs - step.startedAtMs) / 1000.0).let { "%.1fs".format(it) }}"
    } else ""

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CanvasWhite,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                if (status == TraceStatus.RUNNING) 1.5.dp else 1.dp,
                if (status == TraceStatus.RUNNING) BrandViolet else BorderHairline,
                RoundedCornerShape(18.dp)
            )
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (status == TraceStatus.RUNNING) Brush.linearGradient(listOf(BrandViolet, BrandBlue))
                            else Brush.linearGradient(listOf(bg, bg))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when (status) {
                        TraceStatus.RUNNING -> CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        TraceStatus.COMPLETED -> Icon(Icons.Outlined.CheckCircle, null, tint = fg, modifier = Modifier.size(18.dp))
                        TraceStatus.FAILED -> Icon(Icons.Outlined.ErrorOutline, null, tint = fg, modifier = Modifier.size(18.dp))
                        else -> Icon(Icons.Outlined.Schedule, null, tint = fg, modifier = Modifier.size(17.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val parsed = remember(step.detail) { TraceMetaCodec.parse(step.detail) }
                    Text(step.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val startedLabel = if (step.startedAtMs > 0L) timeFmt.format(Date(step.startedAtMs)) else "Queued"
                    Text(
                        text = listOfNotNull(
                            startedLabel,
                            durationText.ifBlank { null },
                            parsed.agentName ?: step.phase
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    if (!parsed.modelLabel.isNullOrBlank() || parsed.retryAttempt > 0) {
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!parsed.modelLabel.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(BrandVioletMist)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        parsed.modelLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrandViolet,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (parsed.retryAttempt > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(AmberSoft)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        "Retry ${parsed.retryAttempt}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarning
                                    )
                                }
                            }
                        }
                    }
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = "Toggle details",
                    tint = InkMuted
                )
            }
            AnimatedVisibility(visible = expanded) {
                val parsed = remember(step.detail) { TraceMetaCodec.parse(step.detail) }
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfacePearl,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = parsed.body.ifBlank { "Waiting to start..." },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = if (parsed.body.contains("\n")) CodeFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}
