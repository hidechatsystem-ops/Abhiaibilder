package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Html
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectType
import com.example.data.model.ValidationIssue
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl
import com.example.util.PublishService
import com.example.util.PublishState
import com.example.util.PublishStatus
import java.io.OutputStream

@Composable
fun PublishScreen(
    project: Project?,
    files: List<ProjectFile>,
    validationIssues: List<ValidationIssue>,
    missingEnvCount: Int,
    publishState: PublishState,
    isZipExporting: Boolean,
    onExportZip: () -> Unit,
    onExportStandaloneHtml: (OutputStream) -> Unit,
    onPublishToWebhook: (String) -> Unit,
    onClearPublishState: () -> Unit,
    onOpenEnvKeys: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenCode: () -> Unit,
    onSwitchToAndroidProject: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var webhookUrl by rememberSaveable { mutableStateOf("") }

    val htmlExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                onExportStandaloneHtml(os)
            }
        }
    }

    val errorIssues = remember(validationIssues) { validationIssues.filter { it.severity == "ERROR" } }
    val warningIssues = remember(validationIssues) { validationIssues.filter { it.severity == "WARNING" } }
    val hasHtml = remember(files) {
        files.any { it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".htm", ignoreCase = true) }
    }
    val isAndroid = project?.projectTypeEnum == ProjectType.ANDROID
    val androidReady = remember(files) { PublishService.isAndroidGradleReady(files) }

    val readinessLabel = when {
        project == null || files.isEmpty() -> "No Project"
        errorIssues.isNotEmpty() -> "Issues Found"
        warningIssues.isNotEmpty() -> "Ready (Warnings)"
        else -> "Ready"
    }
    val readinessBg = when {
        project == null || files.isEmpty() -> SurfacePearl
        errorIssues.isNotEmpty() -> RoseSoft
        warningIssues.isNotEmpty() -> AmberSoft
        else -> EmeraldSoft
    }
    val readinessFg = when {
        project == null || files.isEmpty() -> InkMuted
        errorIssues.isNotEmpty() -> RoseError
        warningIssues.isNotEmpty() -> AmberWarning
        else -> EmeraldSuccess
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
            .testTag("publish_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header Card with Glowing Orb & Real Build Readiness Status
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CanvasWhite,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlowingAiOrb(
                            active = publishState.status == PublishStatus.DEPLOYING || isZipExporting,
                            sizeDp = 42
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Publish & Export",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary
                            )
                            Text(
                                text = project?.name?.ifBlank { "Untitled Project" } ?: "Select or generate a project",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill(
                            text = readinessLabel,
                            bgColor = readinessBg,
                            fgColor = readinessFg
                        )
                    }

                    if (project != null && files.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SummaryStatChip("Type", project.projectTypeEnum.shortLabel, Modifier.weight(1f))
                            SummaryStatChip("Files", "${files.size}", Modifier.weight(1f))
                            SummaryStatChip("Version", "v${project.versionNumber}", Modifier.weight(1f))
                            SummaryStatChip("Errors", "${errorIssues.size}", Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (project == null || files.isEmpty()) {
            item {
                EmptyWorkspaceCard(
                    icon = Icons.Outlined.CloudUpload,
                    title = "Nothing ready to publish yet",
                    subtitle = "Select Android App or Website in Chat and generate your app files. Once generated, you can validate, export ZIP/HTML, share, or publish online here."
                )
            }
        } else {
            // Export Actions Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Real Project Exports",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        Text(
                            text = "Every exported bundle is verified and automatically redacts stored API keys and secrets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )

                        Button(
                            onClick = onExportZip,
                            enabled = !isZipExporting,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandViolet),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("publish_download_zip_button")
                        ) {
                            if (isZipExporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = CanvasWhite,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Packing ZIP...")
                            } else {
                                Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isAndroid) "Export Android Project (.zip)" else "Download ZIP")
                            }
                        }

                        if (!isAndroid && hasHtml) {
                            FilledTonalButton(
                                onClick = {
                                    val slug = project.name.lowercase()
                                        .replace(Regex("[^a-z0-9]+"), "-")
                                        .trim('-')
                                        .ifBlank { "abhi-site" }
                                    htmlExportLauncher.launch("$slug.html")
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("publish_export_html_button")
                            ) {
                                Icon(Icons.Outlined.Html, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Export Standalone HTML")
                            }
                        }

                        if (!isAndroid) {
                            OutlinedButton(
                                onClick = onSwitchToAndroidProject,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("publish_export_android_button")
                            ) {
                                Icon(Icons.Outlined.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Create / Export Android Project")
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (androidReady) EmeraldSoft else AmberSoft,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (androidReady) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = if (androidReady) EmeraldSuccess else AmberWarning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (androidReady) {
                                            "AndroidManifest.xml and Kotlin Compose files found — ready to open in Android Studio."
                                        } else {
                                            "Missing AndroidManifest.xml or Kotlin source files. Run Code tab or regenerate before building APK."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (androidReady) EmeraldSuccess else AmberWarning
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val summary = PublishService.buildShareSummary(
                                        project = project,
                                        files = files,
                                        issues = validationIssues,
                                        deployedUrl = publishState.deployedUrl
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, project.name.ifBlank { "ABHI Project" })
                                        putExtra(Intent.EXTRA_TEXT, summary)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share project summary"))
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("publish_share_button")
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share", maxLines = 1)
                            }
                            if (!isAndroid && hasHtml) {
                                OutlinedButton(
                                    onClick = onOpenPreview,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("publish_open_preview_button")
                                ) {
                                    Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Preview", maxLines = 1)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onOpenCode,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("publish_open_code_button")
                                ) {
                                    Text("View Code", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Honest Publish Website Card (Real HTTPS Webhook Only)
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Publish Website",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary
                            )
                            StatusPill(
                                text = when (publishState.status) {
                                    PublishStatus.DEPLOYED -> "Live"
                                    PublishStatus.DEPLOYING -> "Publishing..."
                                    PublishStatus.ERROR -> "Failed"
                                    PublishStatus.IDLE -> "Not Deployed"
                                },
                                bgColor = when (publishState.status) {
                                    PublishStatus.DEPLOYED -> EmeraldSoft
                                    PublishStatus.DEPLOYING -> BrandBlueSoft
                                    PublishStatus.ERROR -> RoseSoft
                                    PublishStatus.IDLE -> SurfacePearl
                                },
                                fgColor = when (publishState.status) {
                                    PublishStatus.DEPLOYED -> EmeraldSuccess
                                    PublishStatus.DEPLOYING -> BrandBlue
                                    PublishStatus.ERROR -> RoseError
                                    PublishStatus.IDLE -> InkMuted
                                }
                            )
                        }

                        Text(
                            text = "Connect your own HTTPS deploy endpoint (for example, a CI/CD webhook or hosting API) to POST the sanitized project JSON. ABHI never generates fake hosting URLs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )

                        OutlinedTextField(
                            value = webhookUrl,
                            onValueChange = {
                                webhookUrl = it
                                if (publishState.status == PublishStatus.ERROR) onClearPublishState()
                            },
                            label = { Text("HTTPS Deploy Webhook URL") },
                            placeholder = { Text("https://api.example.com/deploy") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("publish_webhook_input")
                        )

                        Button(
                            onClick = { onPublishToWebhook(webhookUrl) },
                            enabled = publishState.status != PublishStatus.DEPLOYING && files.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("publish_website_button")
                        ) {
                            if (publishState.status == PublishStatus.DEPLOYING) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = CanvasWhite,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Uploading Bundle...")
                            } else {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Publish Website")
                            }
                        }

                        if (publishState.message.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when (publishState.status) {
                                    PublishStatus.DEPLOYED -> EmeraldSoft
                                    PublishStatus.ERROR -> RoseSoft
                                    else -> BrandVioletMist
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("publish_status_banner")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (publishState.status == PublishStatus.DEPLOYED) {
                                                Icons.Outlined.CheckCircle
                                            } else {
                                                Icons.Outlined.ErrorOutline
                                            },
                                            contentDescription = null,
                                            tint = if (publishState.status == PublishStatus.DEPLOYED) EmeraldSuccess else RoseError,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = publishState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (publishState.status == PublishStatus.DEPLOYED) EmeraldSuccess else RoseError
                                        )
                                    }
                                    val liveUrl = publishState.deployedUrl
                                    if (!liveUrl.isNullOrBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = liveUrl,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = CodeFontFamily,
                                                color = BrandBlue,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = {
                                                clipboard.setText(AnnotatedString(liveUrl))
                                                onShowMessage("Copied deployed URL")
                                            }) {
                                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy URL", tint = BrandBlue)
                                            }
                                            IconButton(onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(liveUrl)))
                                                }.onFailure {
                                                    onShowMessage("Could not open browser for URL.")
                                                }
                                            }) {
                                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open URL", tint = BrandBlue)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Build Validation Report Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Validation Check",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        if (validationIssues.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "No syntax, structure, or hardcoded-secret issues detected across ${files.size} file(s).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldSuccess
                                )
                            }
                        } else {
                            validationIssues.take(8).forEachIndexed { idx, issue ->
                                if (idx > 0) HorizontalDivider(color = BorderHairline)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (issue.severity == "ERROR") Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = if (issue.severity == "ERROR") RoseError else AmberWarning,
                                        modifier = Modifier.size(16.dp).padding(top = 2.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = issue.filePath,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = CodeFontFamily,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = issue.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkSecondary
                                        )
                                    }
                                }
                            }
                            if (validationIssues.size > 8) {
                                Text(
                                    text = "+${validationIssues.size - 8} more issue(s) — open Code tab to inspect all files.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Access to ENV & API Keys
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = CanvasWhite,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .border(1.dp, BorderHairline, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = if (missingEnvCount > 0) AmberWarning else BrandViolet
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ENV & API Keys",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = InkPrimary
                        )
                        Text(
                            text = if (missingEnvCount > 0) {
                                "$missingEnvCount required key(s) not configured"
                            } else {
                                "Manage encrypted keys & .env.example"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (missingEnvCount > 0) AmberWarning else InkMuted
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenEnvKeys,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("publish_open_env_button")
                    ) {
                        Text("Configure")
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfacePearl,
        modifier = modifier.border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = InkMuted)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = InkPrimary,
                maxLines = 1
            )
        }
    }
}
