package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AttachmentItem
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.Project
import com.example.data.model.ProjectType
import com.example.ui.components.AbhiBrandLogo
import com.example.ui.components.InfoChip
import com.example.ui.components.ProjectTypeBadge
import com.example.ui.components.ProjectTypeSelectorRow
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.BrandVioletSoft
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl

private val webStarterPrompts = listOf(
    "Create a complete WhatsApp-like chat web app with messaging, status updates, online users, profile, and modern light UI.",
    "Build a personal expense tracker website with category filters, add expense form, balance summary card, and interactive charts.",
    "Create a responsive Pomodoro focus timer & habit streak web app with smooth progress ring and daily checklist.",
    "Build a modern React SaaS landing page with pricing toggle, feature cards, FAQ accordion, and contact form."
)

private val androidStarterPrompts = listOf(
    "Create a native Android expense tracker app in Kotlin and Jetpack Compose with Material 3 cards, add expense dialog, and category summary.",
    "Build a Kotlin + Jetpack Compose habit streak & Pomodoro timer app with bottom navigation, timer ring, and notifications permission.",
    "Create a native Android chat app UI in Jetpack Compose with login screen, conversation list, real-time style message view, and profile tab.",
    "Build a native Android notes & checklist app in Kotlin + Compose with search bar, tag filters, and clean light Material 3 design."
)

private val normalStarterPrompts = listOf(
    "Hi! What can you help me with today?",
    "Explain the difference between Kotlin Coroutines and Flow in simple words.",
    "Attach an image and ask: 'Change the background to a bright studio gradient.'",
    "Select Android App or Web App below whenever you're ready to build a full project."
)

@Composable
fun ChatScreen(
    activeProject: Project?,
    messages: List<ChatMessage>,
    promptDraft: String,
    attachments: List<AttachmentItem>,
    isAgentRunning: Boolean,
    providerLabel: String,
    onPromptChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttachUri: (android.net.Uri) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onOpenTrace: () -> Unit,
    selectedProjectType: ProjectType? = null,
    onSelectProjectType: (ProjectType?) -> Unit = {},
    hasProjectHtml: Boolean = false,
    onSendToHtmlLab: () -> Unit = {},
    normalChatMessages: List<ChatMessage> = emptyList(),
    isNormalChatTyping: Boolean = false,
    editedImages: Map<String, android.graphics.Bitmap> = emptyMap(),
    onSaveEditedImage: (java.io.OutputStream, android.graphics.Bitmap) -> Unit = { _, _ -> },
    onRetryNormalChat: () -> Unit = {},
    onOpenApiSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var pendingSaveBitmap = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<android.graphics.Bitmap?>(null)
    }

    val saveImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val bmp = pendingSaveBitmap.value
        pendingSaveBitmap.value = null
        if (uri != null && bmp != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                onSaveEditedImage(os, bmp)
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onAttachUri(uri) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onAttachUri(uri) }

    val displayedMessages = if (selectedProjectType == null) normalChatMessages else messages

    LaunchedEffect(displayedMessages.size, isNormalChatTyping) {
        if (displayedMessages.isNotEmpty()) {
            listState.animateScrollToItem(displayedMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl)
            .imePadding()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (displayedMessages.isEmpty()) {
                item {
                    HeroWelcomeCard(
                        project = activeProject,
                        selectedType = selectedProjectType,
                        providerLabel = providerLabel,
                        onSelectStarter = { onPromptChange(it) }
                    )
                }
            } else {
                items(displayedMessages, key = { it.id }) { msg ->
                    val editedBmp = editedImages[msg.id]
                    ChatBubble(
                        message = msg,
                        editedBitmap = editedBmp,
                        onSaveEditedBitmap = if (editedBmp != null) {
                            {
                                pendingSaveBitmap.value = editedBmp
                                saveImageLauncher.launch("abhi-edited-${msg.createdAt?.toDate()?.time ?: System.currentTimeMillis()}.png")
                            }
                        } else null,
                        showSendToLab = msg.roleEnum == MessageRole.ASSISTANT && selectedProjectType == ProjectType.WEB && hasProjectHtml,
                        onSendToHtmlLab = onSendToHtmlLab,
                        onRetry = if (msg.roleEnum == MessageRole.SYSTEM && selectedProjectType == null && !isNormalChatTyping) onRetryNormalChat else null,
                        onOpenApiSettings = if (msg.roleEnum == MessageRole.SYSTEM && (
                                msg.content.contains("Router", ignoreCase = true) ||
                                msg.content.contains("API", ignoreCase = true) ||
                                msg.content.contains("App Check", ignoreCase = true) ||
                                msg.content.contains("key", ignoreCase = true) ||
                                msg.content.contains("configured", ignoreCase = true)
                            )
                        ) onOpenApiSettings else null
                    )
                }
            }

            if (isNormalChatTyping) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CanvasWhite,
                        modifier = Modifier
                            .border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
                            .testTag("chat_typing_indicator")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = BrandViolet, strokeWidth = 2.dp)
                            Text("ABHI AI is thinking...", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                        }
                    }
                }
            }

            if (isAgentRunning) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = BrandVioletMist,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BrandVioletSoft, RoundedCornerShape(16.dp))
                            .clickable { onOpenTrace() }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = BrandViolet, strokeWidth = 2.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Agent is building your app...", style = MaterialTheme.typography.titleSmall, color = BrandViolet)
                                Text("Tap to view live trace, logs & controls", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            }
                            Text("Trace →", style = MaterialTheme.typography.labelLarge, color = BrandViolet)
                        }
                    }
                }
            }
        }

        // Composer Dock
        Surface(
            color = CanvasWhite,
            shadowElevation = 6.dp,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (attachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        attachments.forEach { att ->
                            AttachmentPreviewChip(att, onRemove = { onRemoveAttachment(att.id) })
                        }
                    }
                }

                // Project Type Selector (Android App vs Website) directly above the AI chat input
                ProjectTypeSelectorRow(
                    selectedType = selectedProjectType,
                    onSelectType = onSelectProjectType,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfacePearl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(20.dp))
                ) {
                    Column {
                        TextField(
                            value = promptDraft,
                            onValueChange = onPromptChange,
                            placeholder = {
                                Text(
                                    when {
                                        attachments.any { it.imageBitmap != null } && selectedProjectType == null ->
                                            "Describe how to edit this image, or ask a question about it..."
                                        selectedProjectType == ProjectType.ANDROID ->
                                            if (messages.isEmpty()) "Describe the Android App (Kotlin + Compose) to build..."
                                            else "Ask for Android Compose edits..."
                                        selectedProjectType == ProjectType.WEB ->
                                            if (messages.isEmpty()) "Describe the Website (HTML/CSS/JS or React) to build..."
                                            else "Ask for website edits (e.g. 'Add a pricing section')..."
                                        else ->
                                            "Ask anything, chat normally, or attach an image to edit..."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkMuted
                                )
                            },
                            minLines = 2,
                            maxLines = 5,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("prompt_input")
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.testTag("attach_image_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.Image,
                                        contentDescription = "Attach image",
                                        tint = BrandViolet,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        filePicker.launch(
                                            arrayOf(
                                                "text/*",
                                                "application/json",
                                                "application/pdf",
                                                "application/zip",
                                                "application/octet-stream"
                                            )
                                        )
                                    },
                                    modifier = Modifier.testTag("attach_file_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.AttachFile,
                                        contentDescription = "Attach file (PDF, TXT, JSON, ZIP, code)",
                                        tint = BrandBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = if (attachments.isEmpty()) "PNG · PDF · Code" else "${attachments.size} attached",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }

                            val canSend = promptDraft.isNotBlank() && !isAgentRunning && !isNormalChatTyping
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (canSend)
                                            Brush.linearGradient(listOf(BrandViolet, BrandBlue))
                                        else
                                            Brush.linearGradient(listOf(BorderHairline, BorderHairline))
                                    )
                                    .clickable(
                                        enabled = canSend,
                                        onClick = onSend
                                    )
                                    .testTag("send_prompt_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isAgentRunning || isNormalChatTyping) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = BrandViolet,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send prompt",
                                        tint = if (canSend) Color.White else InkMuted,
                                        modifier = Modifier.size(20.dp)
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

@Composable
private fun HeroWelcomeCard(
    project: Project?,
    selectedType: ProjectType?,
    providerLabel: String,
    onSelectStarter: (String) -> Unit
) {
    val activeStarters = when (selectedType) {
        ProjectType.ANDROID -> androidStarterPrompts
        ProjectType.WEB -> webStarterPrompts
        null -> normalStarterPrompts
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CanvasWhite,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Image(
                    painter = painterResource(id = R.drawable.abhi_hero_banner_1798181898020),
                    contentDescription = "ABHI AI Builder Studio",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 7.5f)
                        .clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AbhiBrandLogo(size = 38.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                selectedType == null -> "Welcome to ABHI AI"
                                project != null -> "Building: ${project.name}"
                                else -> "Welcome to ABHI AI BUILDER"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = when (selectedType) {
                                null -> "Chat normally, attach an image to edit, or select Android/Web below to build."
                                ProjectType.ANDROID -> "Android Build Mode active — generates Kotlin + Jetpack Compose."
                                ProjectType.WEB -> "Web Build Mode active — generates responsive web files & live preview."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                    if (selectedType != null) {
                        ProjectTypeBadge(type = selectedType)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InfoChip(Icons.Outlined.AutoAwesome, providerLabel)
                    InfoChip(
                        Icons.Outlined.Smartphone,
                        when (selectedType) {
                            ProjectType.ANDROID -> "Kotlin + Compose Output"
                            ProjectType.WEB -> "ABHI Live Browser"
                            null -> "Normal Chat • Image Edit"
                        }
                    )
                }
            }
        }

        Text(
            text = when (selectedType) {
                ProjectType.ANDROID -> "Android App starter prompts"
                ProjectType.WEB -> "Website starter prompts"
                null -> "Try asking or editing an image"
            },
            style = MaterialTheme.typography.titleSmall,
            color = InkMuted,
            modifier = Modifier.padding(start = 4.dp)
        )

        activeStarters.forEach { sample ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CanvasWhite,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
                    .clickable { onSelectStarter(sample) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BrandVioletMist),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = BrandViolet, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = sample,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    editedBitmap: android.graphics.Bitmap? = null,
    onSaveEditedBitmap: (() -> Unit)? = null,
    showSendToLab: Boolean = false,
    onSendToHtmlLab: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
    onOpenApiSettings: (() -> Unit)? = null
) {
    val isUser = message.roleEnum == MessageRole.USER
    val isSystem = message.roleEnum == MessageRole.SYSTEM

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = when {
                isUser -> BrandViolet
                isSystem -> RoseSoft
                else -> CanvasWhite
            },
            modifier = Modifier
                .widthIn(max = 340.dp)
                .then(
                    if (!isUser && !isSystem) Modifier.border(
                        1.dp, BorderHairline,
                        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
                    ) else Modifier
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                if (!isUser && !isSystem) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        AbhiBrandLogo(size = 18.dp)
                        Text(
                            "ABHI AI",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandViolet
                        )
                    }
                }
                if (editedBitmap != null) {
                    Image(
                        bitmap = editedBitmap.asImageBitmap(),
                        contentDescription = "Edited image result",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                            .testTag("chat_edited_image_preview")
                    )
                    Spacer(Modifier.height(8.dp))
                    if (onSaveEditedBitmap != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BrandVioletMist,
                            modifier = Modifier
                                .border(1.dp, BrandVioletSoft, RoundedCornerShape(10.dp))
                                .clickable(onClick = onSaveEditedBitmap)
                                .testTag("chat_save_edited_image_button")
                        ) {
                            Text(
                                text = "Save Image (PNG)",
                                style = MaterialTheme.typography.labelMedium,
                                color = BrandViolet,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                if (message.content.isNotBlank()) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (message.attachmentNames.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Attached: ${message.attachmentNames.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isUser) Color.White.copy(alpha = 0.85f) else InkMuted
                    )
                }
                if (!message.agentSummary.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BrandBlueSoft
                    ) {
                        Text(
                            text = message.agentSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (showSendToLab) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BrandVioletMist,
                        modifier = Modifier
                            .border(1.dp, BrandVioletSoft, RoundedCornerShape(8.dp))
                            .clickable { onSendToHtmlLab() }
                            .testTag("chat_send_to_html_lab_button")
                    ) {
                        Text(
                            text = "Open in HTML Code Lab →",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandViolet,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (onRetry != null || onOpenApiSettings != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onRetry != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CanvasWhite,
                                modifier = Modifier
                                    .border(1.dp, BorderHairline, RoundedCornerShape(10.dp))
                                    .clickable(onClick = onRetry)
                                    .testTag("chat_retry_button")
                            ) {
                                Text(
                                    text = "Retry",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BrandViolet,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (onOpenApiSettings != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CanvasWhite,
                                modifier = Modifier
                                    .border(1.dp, BorderHairline, RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenApiSettings)
                                    .testTag("chat_open_api_settings_button")
                            ) {
                                Text(
                                    text = "API Settings",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BrandBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentPreviewChip(item: AttachmentItem, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BrandVioletMist,
        modifier = Modifier.border(1.dp, BrandVioletSoft, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.imageBitmap != null) {
                Image(
                    bitmap = item.imageBitmap.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BrandBlueSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Description, null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp)
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Close, contentDescription = "Remove ${item.name}", modifier = Modifier.size(16.dp))
            }
        }
    }
}
