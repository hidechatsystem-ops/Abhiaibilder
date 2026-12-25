package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.AppTab
import com.example.data.model.ProjectStatus
import com.example.data.model.UiState
import com.example.data.preview.HtmlLabStore
import com.example.data.remote.ProjectRepository
import com.example.data.security.RouterConfigStore
import com.example.data.security.SecretVault
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.AbhiBrandLogo
import com.example.ui.components.AccountSettingsDialog
import com.example.ui.components.ApiRouterDialog
import com.example.ui.components.ConfirmProjectTypeSwitchDialog
import com.example.ui.components.GlowingHtmlLabIcon
import com.example.ui.components.ProjectHistorySheet
import com.example.ui.components.ReadyAppBottomSheet
import com.example.ui.components.SideNavDrawerContent
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CodeEditorScreen
import com.example.ui.screens.EnvKeysScreen
import com.example.ui.screens.HtmlCodeLabScreen
import com.example.ui.screens.LiveCodingScreen
import com.example.ui.screens.PreviewScreen
import com.example.ui.screens.PublishScreen
import com.example.ui.theme.AbhiAiBuilderTheme
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseError
import com.example.ui.theme.SurfacePearl
import com.example.ui.viewmodel.BuilderViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModel, or Firebase calls
        configureAppCheck(this, intent)

        // Crisp light-mode edge-to-edge bars
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        setContent {
            AbhiAiBuilderTheme {
                AbhiAppRoot()
            }
        }
    }
}

@Composable
private fun AbhiAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            val viewModel: BuilderViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        val vault = SecretVault(app)
                        val routerStore = RouterConfigStore(app, vault)
                        val htmlLabStore = HtmlLabStore(app)
                        BuilderViewModel(
                            repository = ProjectRepository(db),
                            secretVault = vault,
                            routerConfigStore = routerStore,
                            currentUserId = user.uid,
                            htmlLabStore = htmlLabStore
                        )
                    }
                }
            )
            LaunchedEffect(user.uid) {
                viewModel.syncUserProfile(user)
            }
            BuilderWorkspace(
                viewModel = viewModel,
                firebaseUser = user
            )
        }
    }
}

@Composable
private fun BuilderWorkspace(
    viewModel: BuilderViewModel,
    firebaseUser: FirebaseUser
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val versions by viewModel.versions.collectAsStateWithLifecycle()
    val envKeys by viewModel.envKeys.collectAsStateWithLifecycle()
    val promptDraft by viewModel.promptDraft.collectAsStateWithLifecycle()
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()
    val isAgentRunning by viewModel.isAgentRunning.collectAsStateWithLifecycle()
    val selectedFilePath by viewModel.selectedFilePath.collectAsStateWithLifecycle()
    val previewWidthMode by viewModel.previewWidthMode.collectAsStateWithLifecycle()
    val previewRefreshKey by viewModel.previewRefreshKey.collectAsStateWithLifecycle()
    val consoleLogs by viewModel.consoleLogs.collectAsStateWithLifecycle()
    val aiActionOutput by viewModel.aiActionOutput.collectAsStateWithLifecycle()
    val routerConfig by viewModel.routerConfig.collectAsStateWithLifecycle()
    val usageStats by viewModel.usageStats.collectAsStateWithLifecycle()
    val routerTestState by viewModel.routerTestState.collectAsStateWithLifecycle()
    val zipState by viewModel.zipExportState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val isDeletingAccount by viewModel.isDeletingAccount.collectAsStateWithLifecycle()
    val deleteAccountError by viewModel.deleteAccountError.collectAsStateWithLifecycle()
    val liveCodingState by viewModel.liveCodingState.collectAsStateWithLifecycle()
    val showReadySheet by viewModel.showReadySheet.collectAsStateWithLifecycle()
    val isHtmlLabOpen by viewModel.isHtmlLabOpen.collectAsStateWithLifecycle()
    val isEnvOpen by viewModel.isEnvOpen.collectAsStateWithLifecycle()
    val publishState by viewModel.publishState.collectAsStateWithLifecycle()
    val validationIssues by viewModel.validationIssues.collectAsStateWithLifecycle()
    val htmlLabCode by viewModel.htmlLabCode.collectAsStateWithLifecycle()
    val htmlLabLastSavedMs by viewModel.htmlLabLastSavedMs.collectAsStateWithLifecycle()
    val htmlLabVersions by viewModel.htmlLabVersions.collectAsStateWithLifecycle()
    val htmlLabAiProposal by viewModel.htmlLabAiProposal.collectAsStateWithLifecycle()
    val selectedProjectType by viewModel.selectedProjectType.collectAsStateWithLifecycle()
    val pendingProjectTypeSwitch by viewModel.pendingProjectTypeSwitch.collectAsStateWithLifecycle()
    val normalChatMessages by viewModel.normalChatMessages.collectAsStateWithLifecycle()
    val isNormalChatTyping by viewModel.isNormalChatTyping.collectAsStateWithLifecycle()
    val editedImages by viewModel.editedImages.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val userPhotoUrl = userProfile?.photoURL?.ifBlank { firebaseUser.photoUrl?.toString().orEmpty() }
        ?: firebaseUser.photoUrl?.toString().orEmpty()
    val userName = userProfile?.displayName?.ifBlank { firebaseUser.displayName ?: firebaseUser.email ?: "Builder" }
        ?: firebaseUser.displayName ?: firebaseUser.email ?: "Builder"
    val userEmail = userProfile?.email?.ifBlank { firebaseUser.email.orEmpty() }
        ?: firebaseUser.email.orEmpty()

    var showHistorySheet by remember { mutableStateOf(false) }
    var showRouterDialog by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }

    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val activeProject = projects.firstOrNull { it.id == activeProjectId }
    val missingEnvCount = envKeys.count { it.required && !it.configured }
    val hasProjectHtml = remember(files) { files.any { it.path.endsWith(".html", ignoreCase = true) } }
    val previewSecretsToRedact = remember(activeProjectId, envKeys, routerConfig) {
        viewModel.getPreviewSecretsToRedact()
    }

    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                viewModel.exportProjectZip(os)
            }
        }
    }

    fun launchZipExport() {
        val slug = (activeProject?.name ?: "abhi-project")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "abhi-project" }
        zipLauncher.launch("$slug-v${activeProject?.versionNumber ?: 1}.zip")
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    BackHandler(enabled = drawerState.isOpen || isHtmlLabOpen || isEnvOpen || activeTab != AppTab.CHAT) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            isHtmlLabOpen -> viewModel.closeHtmlLab()
            isEnvOpen -> viewModel.closeEnv()
            else -> viewModel.selectTab(AppTab.CHAT)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isHtmlLabOpen,
        drawerContent = {
            SideNavDrawerContent(
                activeTab = activeTab,
                isHtmlLabOpen = isHtmlLabOpen,
                isEnvOpen = isEnvOpen,
                missingEnvCount = missingEnvCount,
                onSelectTab = { tab ->
                    viewModel.closeHtmlLab()
                    viewModel.closeEnv()
                    viewModel.selectTab(tab)
                },
                onOpenHtmlLab = {
                    viewModel.openHtmlLab()
                },
                onOpenEnv = {
                    viewModel.openEnv()
                },
                onCloseDrawer = {
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = SurfacePearl,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    if (!isHtmlLabOpen) Surface(
                        color = CanvasWhite,
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .border(width = 1.dp, color = BorderHairline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("header_drawer_button")
                            ) {
                                Icon(Icons.Outlined.Menu, contentDescription = "Open navigation menu")
                            }
                            AbhiBrandLogo(size = 32.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { showHistorySheet = true }
                            ) {
                            Text(
                                text = "ABHI AI BUILDER",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrandViolet,
                                maxLines = 1
                            )
                            Text(
                                text = activeProject?.name ?: "Tap to create project",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { viewModel.openHtmlLab() },
                            modifier = Modifier.testTag("header_html_lab_button")
                        ) {
                            GlowingHtmlLabIcon(size = 28.dp)
                        }
                        IconButton(
                            onClick = { viewModel.createNewProject() },
                            modifier = Modifier.testTag("header_new_project_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "New Project", tint = BrandViolet)
                        }
                        IconButton(
                            onClick = { showHistorySheet = true },
                            modifier = Modifier.testTag("header_history_button")
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = "Project History")
                        }
                        IconButton(
                            onClick = { launchZipExport() },
                            enabled = files.isNotEmpty() && !zipState.active,
                            modifier = Modifier.testTag("header_zip_button")
                        ) {
                            Icon(
                                Icons.Outlined.FolderZip,
                                contentDescription = "Download ZIP",
                                tint = if (files.isNotEmpty()) BrandViolet else InkMuted
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.clearRouterTestState()
                                showRouterDialog = true
                            },
                            modifier = Modifier.testTag("header_api_settings_button")
                        ) {
                            Icon(Icons.Outlined.Hub, contentDescription = "API Settings")
                        }
                        IconButton(
                            onClick = {
                                viewModel.clearDeleteAccountError()
                                showProfileDialog = true
                            },
                            modifier = Modifier.testTag("header_profile_button")
                        ) {
                            if (userPhotoUrl.isNotBlank()) {
                                AsyncImage(
                                    model = userPhotoUrl,
                                    contentDescription = "User Profile",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, BrandViolet, CircleShape)
                                )
                            } else {
                                Icon(Icons.Outlined.AccountCircle, contentDescription = "User Profile")
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail && !isHtmlLabOpen) {
                    Surface(
                        color = CanvasWhite,
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NavigationBar(
                            containerColor = CanvasWhite,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = !isEnvOpen && activeTab == tab
                                val icon = tabIcon(tab, selected)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        viewModel.closeEnv()
                                        viewModel.selectTab(tab)
                                    },
                                    icon = {
                                        Box {
                                            Icon(icon, contentDescription = tab.label)
                                            if (tab == AppTab.PUBLISH && missingEnvCount > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(RoseError)
                                                        .align(Alignment.TopEnd)
                                                )
                                            }
                                            if (tab == AppTab.CODING && isAgentRunning) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(BrandViolet)
                                                        .align(Alignment.TopEnd)
                                                )
                                            }
                                        }
                                    },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = CanvasWhite,
                        modifier = Modifier
                            .fillMaxHeight()
                            .border(width = 1.dp, color = BorderHairline)
                    ) {
                        Spacer(Modifier.height(12.dp))
                        AppTab.entries.forEach { tab ->
                            val selected = !isHtmlLabOpen && !isEnvOpen && activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    viewModel.closeHtmlLab()
                                    viewModel.closeEnv()
                                    viewModel.selectTab(tab)
                                },
                                icon = { Icon(tabIcon(tab, selected), contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        NavigationRailItem(
                            selected = isHtmlLabOpen,
                            onClick = { viewModel.openHtmlLab() },
                            icon = { GlowingHtmlLabIcon(size = 28.dp) },
                            label = { Text("HTML Lab", maxLines = 1) },
                            modifier = Modifier.testTag("rail_html_lab_button")
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (zipState.active) {
                        Surface(color = BrandVioletMist, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(zipState.statusText, style = MaterialTheme.typography.bodySmall, color = BrandViolet)
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { zipState.progress },
                                    color = BrandViolet,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                                )
                            }
                        }
                    }

                    if (isHtmlLabOpen) {
                        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
                            HtmlCodeLabScreen(
                                htmlCode = htmlLabCode,
                                versions = htmlLabVersions,
                                lastSavedAtMs = htmlLabLastSavedMs,
                                hasActiveProject = activeProject != null,
                                pendingAiProposedHtml = htmlLabAiProposal,
                                onCodeAutoSave = viewModel::saveHtmlLabCode,
                                onCreateVersionSnapshot = viewModel::createHtmlLabVersion,
                                onRestoreVersion = viewModel::restoreHtmlLabVersion,
                                onSyncToProjectIndexHtml = viewModel::syncHtmlLabToProject,
                                onRequestAiUpdate = viewModel::requestHtmlLabAiUpdate,
                                onApproveAiUpdate = viewModel::approveHtmlLabAiUpdate,
                                onDismissAiUpdate = viewModel::dismissHtmlLabAiUpdate,
                                onDownloadHtml = viewModel::saveHtmlLabFile,
                                onShowMessage = viewModel::showMessage,
                                onBack = viewModel::closeHtmlLab
                            )
                        }
                    } else when (projectsState) {
                        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = BrandViolet)
                        }
                        is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Surface(shape = RoundedCornerShape(16.dp), color = CanvasWhite, modifier = Modifier.border(1.dp, BorderHairline, RoundedCornerShape(16.dp))) {
                                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Cloud Sync Error", style = MaterialTheme.typography.titleMedium, color = RoseError)
                                    Spacer(Modifier.height(6.dp))
                                    Text((projectsState as UiState.Error).message, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                                }
                            }
                        }
                        is UiState.Success -> {
                            if (isEnvOpen) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Surface(
                                        color = CanvasWhite,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, BorderHairline)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = viewModel::closeEnv,
                                                modifier = Modifier.testTag("env_back_button")
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                                    contentDescription = "Back from ENV & API Keys"
                                                )
                                            }
                                            Text(
                                                text = "ENV & API Keys",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        EnvKeysScreen(
                                            project = activeProject,
                                            envKeys = envKeys,
                                            onSaveSecret = viewModel::saveEnvSecret,
                                            onRemoveSecret = viewModel::removeEnvSecret,
                                            onDeleteKey = viewModel::deleteEnvKeyEntry,
                                            onAddCustomKey = viewModel::addCustomEnvKey,
                                            onExportEnvExample = viewModel::exportEnvExample,
                                            onCopiedMessage = viewModel::showMessage
                                        )
                                    }
                                }
                            } else {
                                Crossfade(
                                    targetState = activeTab,
                                    animationSpec = tween(durationMillis = 180),
                                    label = "tab_crossfade"
                                ) { tab ->
                                    when (tab) {
                                        AppTab.CHAT -> ChatScreen(
                                            activeProject = activeProject,
                                            messages = messages,
                                            promptDraft = promptDraft,
                                            attachments = attachments,
                                            isAgentRunning = isAgentRunning,
                                            providerLabel = "${usageStats.activeProviderLabel} • ${usageStats.selectedModelLabel}",
                                            onPromptChange = viewModel::updatePromptDraft,
                                            onSend = { viewModel.submitPrompt() },
                                            onAttachUri = { uri -> viewModel.addAttachment(context, uri) },
                                            onRemoveAttachment = viewModel::removeAttachment,
                                            onOpenTrace = { viewModel.selectTab(AppTab.CODING) },
                                            selectedProjectType = selectedProjectType,
                                            onSelectProjectType = viewModel::requestProjectTypeChange,
                                            hasProjectHtml = hasProjectHtml,
                                            onSendToHtmlLab = { viewModel.sendHtmlToLab("") },
                                            normalChatMessages = normalChatMessages,
                                            isNormalChatTyping = isNormalChatTyping,
                                            editedImages = editedImages,
                                            onSaveEditedImage = viewModel::saveEditedImage,
                                            onRetryNormalChat = viewModel::retryLastNormalChat,
                                            onOpenApiSettings = {
                                                viewModel.clearRouterTestState()
                                                showRouterDialog = true
                                            }
                                        )
                                        AppTab.CODING -> LiveCodingScreen(
                                            state = liveCodingState,
                                            onStop = viewModel::cancelAgent,
                                            onRetry = { viewModel.retryLastPrompt() },
                                            onOpenCode = { viewModel.selectTab(AppTab.CODE) },
                                            onOpenPreview = { viewModel.selectTab(AppTab.PREVIEW) },
                                            onOpenChat = { viewModel.selectTab(AppTab.CHAT) },
                                            onExportZip = { launchZipExport() }
                                        )
                                        AppTab.CODE -> CodeEditorScreen(
                                            files = files,
                                            selectedFilePath = selectedFilePath,
                                            aiActionOutput = aiActionOutput,
                                            onSelectFile = viewModel::selectFile,
                                            onSaveFile = viewModel::saveEditedFile,
                                            onExplainCode = viewModel::explainCodeWithAi,
                                            onDebugCode = viewModel::debugCodeWithAi,
                                            onAiEditCode = viewModel::editCodeWithAi,
                                            onDismissAiOutput = viewModel::dismissAiActionOutput,
                                            onDownloadFile = viewModel::saveSingleFile,
                                            onCopiedMessage = viewModel::showMessage,
                                            onOpenChat = { viewModel.selectTab(AppTab.CHAT) }
                                        )
                                        AppTab.PREVIEW -> PreviewScreen(
                                            project = activeProject,
                                            files = files,
                                            widthMode = previewWidthMode,
                                            refreshKey = previewRefreshKey,
                                            consoleLogs = consoleLogs,
                                            secretValuesToRedact = previewSecretsToRedact,
                                            onWidthModeChange = viewModel::setPreviewWidthMode,
                                            onRefresh = viewModel::refreshPreview,
                                            onConsoleLog = viewModel::appendConsoleLog,
                                            onClearConsole = viewModel::clearConsoleLogs,
                                            onSaveProjectFile = viewModel::saveEditedFile,
                                            onSendHtmlToLab = { html -> viewModel.sendHtmlToLab(html) },
                                            onShowMessage = viewModel::showMessage,
                                            onExportZip = { launchZipExport() },
                                            onOpenCode = { viewModel.selectTab(AppTab.CODE) },
                                            onOpenChat = { viewModel.selectTab(AppTab.CHAT) }
                                        )
                                        AppTab.PUBLISH -> PublishScreen(
                                            project = activeProject,
                                            files = files,
                                            validationIssues = validationIssues,
                                            missingEnvCount = missingEnvCount,
                                            publishState = publishState,
                                            isZipExporting = zipState.active,
                                            onExportZip = { launchZipExport() },
                                            onExportStandaloneHtml = viewModel::exportStandaloneHtml,
                                            onPublishToWebhook = viewModel::publishToWebhook,
                                            onClearPublishState = viewModel::clearPublishState,
                                            onOpenEnvKeys = viewModel::openEnv,
                                            onOpenPreview = { viewModel.selectTab(AppTab.PREVIEW) },
                                            onOpenCode = { viewModel.selectTab(AppTab.CODE) },
                                            onSwitchToAndroidProject = {
                                                viewModel.requestProjectTypeChange(com.example.data.model.ProjectType.ANDROID)
                                                viewModel.selectTab(AppTab.CHAT)
                                            },
                                            onShowMessage = viewModel::showMessage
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

    if (showHistorySheet) {
        ProjectHistorySheet(
            projects = projects,
            activeProjectId = activeProjectId,
            versions = versions,
            onDismiss = { showHistorySheet = false },
            onCreateNew = { name -> viewModel.createNewProject(name) },
            onCreateNewWithType = { type, name -> viewModel.createNewProject(name = name, projectType = type) },
            onSelectProject = { proj -> viewModel.selectProject(proj.id) },
            onRenameProject = viewModel::renameProject,
            onDuplicateProject = viewModel::duplicateProject,
            onDeleteProject = viewModel::deleteProject,
            onRestoreVersion = viewModel::restoreVersion
        )
    }

    if (showRouterDialog) {
        ApiRouterDialog(
            currentConfig = routerConfig,
            usageStats = usageStats,
            testState = routerTestState,
            onDismiss = { showRouterDialog = false },
            onSave = viewModel::saveRouterConfig,
            onClearKey = viewModel::clearRouterApiKey,
            onClearOpenRouterKey = viewModel::clearOpenRouterApiKey,
            onTestGemini = viewModel::testGeminiConnection,
            onTestOpenRouter = viewModel::testOpenRouterConnection,
            onTestConnection = viewModel::testProviderConnection
        )
    }

    if (showReadySheet) {
        ReadyAppBottomSheet(
            appName = liveCodingState.projectName.ifBlank { activeProject?.name.orEmpty() },
            fileCount = liveCodingState.files.size.coerceAtLeast(files.size),
            supportsWebPreview = liveCodingState.supportsWebPreview,
            onOpenPreview = {
                viewModel.dismissReadySheet()
                viewModel.selectTab(AppTab.PREVIEW)
            },
            onViewCode = {
                viewModel.dismissReadySheet()
                viewModel.selectTab(AppTab.CODE)
            },
            onEditApp = {
                viewModel.dismissReadySheet()
                viewModel.selectTab(AppTab.CHAT)
            },
            onDownloadProject = {
                viewModel.dismissReadySheet()
                launchZipExport()
            },
            onDismiss = viewModel::dismissReadySheet
        )
    }

    pendingProjectTypeSwitch?.let { req ->
        ConfirmProjectTypeSwitchDialog(
            currentType = req.currentType,
            targetType = req.targetType,
            existingFileCount = req.existingFileCount,
            onCreateNewProject = {
                viewModel.createNewProject(
                    name = if (req.targetType == com.example.data.model.ProjectType.ANDROID) "New Android App" else "New Website",
                    projectType = req.targetType
                )
            },
            onSwitchCurrent = { viewModel.confirmSwitchProjectTypeOnCurrent(req.targetType) },
            onDismiss = viewModel::dismissProjectTypeSwitch
        )
    }

    if (showProfileDialog) {
        val totalFiles = projects.sumOf { it.fileCount.toInt() }.coerceAtLeast(files.size)
        val totalVersions = projects.sumOf { it.versionNumber.toInt() }.coerceAtLeast(versions.size)
        AccountSettingsDialog(
            uid = firebaseUser.uid,
            displayName = userName,
            email = userEmail,
            photoUrl = userPhotoUrl,
            profile = userProfile,
            projectCount = projects.size,
            totalFilesCount = totalFiles,
            totalVersionsCount = totalVersions,
            usageStats = usageStats,
            isDeletingAccount = isDeletingAccount,
            deleteAccountError = deleteAccountError,
            onDismiss = { showProfileDialog = false },
            onSignOut = {
                showProfileDialog = false
                signOutUser(credentialManager, scope)
            },
            onDeleteAccountConfirmed = {
                viewModel.deleteAccount(firebaseUser) {
                    showProfileDialog = false
                    signOutUser(credentialManager, scope)
                }
            },
            onCopiedUid = { viewModel.showMessage("Copied Firebase UID") }
        )
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.CHAT -> if (selected) Icons.AutoMirrored.Filled.Chat else Icons.AutoMirrored.Outlined.Chat
    AppTab.CODING -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    AppTab.CODE -> if (selected) Icons.Filled.Code else Icons.Outlined.Code
    AppTab.PREVIEW -> if (selected) Icons.Filled.Smartphone else Icons.Outlined.Smartphone
    AppTab.PUBLISH -> if (selected) Icons.Filled.RocketLaunch else Icons.Outlined.RocketLaunch
}
