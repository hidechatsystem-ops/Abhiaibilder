package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AgentOrchestrator
import com.example.data.ai.AiProviderFactory
import com.example.data.ai.ClassificationResult
import com.example.data.ai.ModelRegistry
import com.example.data.ai.MultiAgentSettings
import com.example.data.ai.MultiModelComparisonReport
import com.example.data.ai.OpenRouterModelDiscovery
import com.example.data.ai.RegisteredModel
import com.example.data.ai.RequestClassifier
import com.example.data.ai.ResearchReport
import com.example.data.ai.SpecialistRole
import com.example.data.model.AgentTraceStep
import com.example.data.model.AppTab
import com.example.data.model.AttachmentItem
import com.example.data.model.ChatMessage
import com.example.data.model.ConsoleLogEntry
import com.example.data.model.CustomRouterConfig
import com.example.data.model.EnvKeyMetadata
import com.example.data.model.MessageRole
import com.example.data.model.PreviewWidthMode
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectStatus
import com.example.data.model.ProjectType
import com.example.data.model.ProjectVersion
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.ProviderUsageStats
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.ValidationIssue
import com.example.data.model.ZipExportState
import com.example.data.preview.HtmlLabStore
import com.example.data.preview.HtmlLabVersion
import com.example.data.remote.ProjectRepository
import com.example.data.security.MultiAgentConfigStore
import com.example.data.security.RouterConfigStore
import com.example.data.security.SecretVault
import com.example.ui.auth.mapAuthErrorMessage
import com.example.util.AttachmentReader
import com.example.util.CodeValidator
import com.example.util.ZipExporter
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.OutputStream

data class PendingRunConfirmation(
    val prompt: String,
    val classification: ClassificationResult,
    val attachmentCount: Int
)

data class PendingProjectTypeSwitch(
    val currentType: ProjectType,
    val targetType: ProjectType,
    val existingFileCount: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
class BuilderViewModel(
    private val repository: ProjectRepository,
    private val secretVault: SecretVault,
    private val routerConfigStore: RouterConfigStore,
    private val currentUserId: String,
    private val multiAgentConfigStore: MultiAgentConfigStore? = null,
    private val htmlLabStore: HtmlLabStore? = null
) : ViewModel() {

    private val orchestrator = AgentOrchestrator(repository, secretVault)
    private val modelDiscovery = OpenRouterModelDiscovery()

    private val _activeTab = MutableStateFlow(AppTab.CHAT)
    val activeTab: StateFlow<AppTab> = _activeTab.asStateFlow()

    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    private val _promptDraft = MutableStateFlow("")
    val promptDraft: StateFlow<String> = _promptDraft.asStateFlow()

    private val _attachments = MutableStateFlow<List<AttachmentItem>>(emptyList())
    val attachments: StateFlow<List<AttachmentItem>> = _attachments.asStateFlow()

    private val _isAgentRunning = MutableStateFlow(false)
    val isAgentRunning: StateFlow<Boolean> = _isAgentRunning.asStateFlow()

    private val _isAgentPaused = MutableStateFlow(false)
    val isAgentPaused: StateFlow<Boolean> = _isAgentPaused.asStateFlow()

    private val _agentBanner = MutableStateFlow("Idle")
    val agentBanner: StateFlow<String> = _agentBanner.asStateFlow()

    private val _streamingLog = MutableStateFlow("")
    val streamingLog: StateFlow<String> = _streamingLog.asStateFlow()

    private val _lastPromptSent = MutableStateFlow<String?>(null)
    private val _agentError = MutableStateFlow<String?>(null)
    val agentError: StateFlow<String?> = _agentError.asStateFlow()

    private val _selectedFilePath = MutableStateFlow<String?>(null)
    val selectedFilePath: StateFlow<String?> = _selectedFilePath.asStateFlow()

    private val _previewWidthMode = MutableStateFlow(PreviewWidthMode.MOBILE)
    val previewWidthMode: StateFlow<PreviewWidthMode> = _previewWidthMode.asStateFlow()

    private val _previewRefreshKey = MutableStateFlow(0)
    val previewRefreshKey: StateFlow<Int> = _previewRefreshKey.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<ConsoleLogEntry>>(emptyList())
    val consoleLogs: StateFlow<List<ConsoleLogEntry>> = _consoleLogs.asStateFlow()

    private val _aiActionOutput = MutableStateFlow<UiState<String>?>(null)
    val aiActionOutput: StateFlow<UiState<String>?> = _aiActionOutput.asStateFlow()

    private val _usageStats = MutableStateFlow(ProviderUsageStats())
    val usageStats: StateFlow<ProviderUsageStats> = _usageStats.asStateFlow()

    private val _zipExportState = MutableStateFlow(ZipExportState())
    val zipExportState: StateFlow<ZipExportState> = _zipExportState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _routerTestState = MutableStateFlow<UiState<String>?>(null)
    val routerTestState: StateFlow<UiState<String>?> = _routerTestState.asStateFlow()

    private val _isDeletingAccount = MutableStateFlow(false)
    val isDeletingAccount: StateFlow<Boolean> = _isDeletingAccount.asStateFlow()

    private val _deleteAccountError = MutableStateFlow<String?>(null)
    val deleteAccountError: StateFlow<String?> = _deleteAccountError.asStateFlow()

    private val _discoveredModels = MutableStateFlow<List<RegisteredModel>>(emptyList())
    private val _isRefreshingModels = MutableStateFlow(false)
    val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()
    private val _modelDiscoveryMessage = MutableStateFlow<String?>(null)
    val modelDiscoveryMessage: StateFlow<String?> = _modelDiscoveryMessage.asStateFlow()

    private val _lastClassification = MutableStateFlow<ClassificationResult?>(null)
    val lastClassification: StateFlow<ClassificationResult?> = _lastClassification.asStateFlow()

    private val _lastResearchReport = MutableStateFlow<ResearchReport?>(null)
    val lastResearchReport: StateFlow<ResearchReport?> = _lastResearchReport.asStateFlow()

    private val _lastComparisonReport = MutableStateFlow<MultiModelComparisonReport?>(null)
    val lastComparisonReport: StateFlow<MultiModelComparisonReport?> = _lastComparisonReport.asStateFlow()

    private val _pendingRunConfirmation = MutableStateFlow<PendingRunConfirmation?>(null)
    val pendingRunConfirmation: StateFlow<PendingRunConfirmation?> = _pendingRunConfirmation.asStateFlow()

    private val _fallbackMultiAgentSettings = MutableStateFlow(MultiAgentSettings())

    private val _isHtmlLabOpen = MutableStateFlow(false)
    val isHtmlLabOpen: StateFlow<Boolean> = _isHtmlLabOpen.asStateFlow()

    private val _htmlLabCode = MutableStateFlow(htmlLabStore?.loadCurrentHtml() ?: HtmlLabStore.DEFAULT_HTML_TEMPLATE)
    val htmlLabCode: StateFlow<String> = _htmlLabCode.asStateFlow()

    private val _htmlLabLastSavedMs = MutableStateFlow(htmlLabStore?.loadLastSavedAtMs() ?: 0L)
    val htmlLabLastSavedMs: StateFlow<Long> = _htmlLabLastSavedMs.asStateFlow()

    private val _htmlLabVersions = MutableStateFlow(htmlLabStore?.loadVersions().orEmpty())
    val htmlLabVersions: StateFlow<List<HtmlLabVersion>> = _htmlLabVersions.asStateFlow()

    private val _htmlLabAiProposal = MutableStateFlow<UiState<String>?>(null)
    val htmlLabAiProposal: StateFlow<UiState<String>?> = _htmlLabAiProposal.asStateFlow()

    private val _selectedProjectType = MutableStateFlow(ProjectType.WEB)
    val selectedProjectType: StateFlow<ProjectType> = _selectedProjectType.asStateFlow()

    private val _pendingProjectTypeSwitch = MutableStateFlow<PendingProjectTypeSwitch?>(null)
    val pendingProjectTypeSwitch: StateFlow<PendingProjectTypeSwitch?> = _pendingProjectTypeSwitch.asStateFlow()

    private var agentJob: Job? = null

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { err ->
            unwrapAndLog("observeUserProfile", err)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val routerConfig: StateFlow<CustomRouterConfig> = routerConfigStore.configFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CustomRouterConfig())

    val multiAgentSettings: StateFlow<MultiAgentSettings> = (multiAgentConfigStore?.settingsFlow ?: _fallbackMultiAgentSettings)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MultiAgentSettings())

    val availableModels: StateFlow<List<RegisteredModel>> = kotlinx.coroutines.flow.combine(
        _discoveredModels,
        routerConfig
    ) { discovered, cfg ->
        val orKey = AiProviderFactory.resolveOpenRouterApiKey(routerConfigStore.getOpenRouterKey())
        ModelRegistry.mergeWithDiscovered(
            discovered = discovered,
            openRouterConfigured = !orKey.isNullOrBlank(),
            customModelId = cfg.openRouterModelName
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ModelRegistry.builtInModels)

    val projectsState: StateFlow<UiState<List<Project>>> = repository.observeProjects(currentUserId)
        .map<List<Project>, UiState<List<Project>>> { list ->
            if (_activeProjectId.value == null && list.isNotEmpty()) {
                val first = list.first()
                _activeProjectId.value = first.id
                _selectedProjectType.value = first.projectTypeEnum
            } else if (_activeProjectId.value != null && list.none { it.id == _activeProjectId.value }) {
                val fallback = list.firstOrNull()
                _activeProjectId.value = fallback?.id
                if (fallback != null) _selectedProjectType.value = fallback.projectTypeEnum
            } else {
                list.firstOrNull { it.id == _activeProjectId.value }?.let { active ->
                    _selectedProjectType.value = active.projectTypeEnum
                }
            }
            UiState.Success(list)
        }
        .catch { err -> emitError("observeProjects", err) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val files: StateFlow<List<ProjectFile>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeFiles(currentUserId, pid).catch { err ->
                unwrapAndLog("observeFiles", err)
                emit(emptyList())
            }
        }
        .map { list ->
            if (_selectedFilePath.value == null || list.none { it.path == _selectedFilePath.value }) {
                _selectedFilePath.value = list.firstOrNull { it.path.equals("index.html", true) }?.path
                    ?: list.firstOrNull { it.path.endsWith("MainActivity.kt", true) }?.path
                    ?: list.firstOrNull { it.path.endsWith(".kt", true) }?.path
                    ?: list.firstOrNull()?.path
            }
            list
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val messages: StateFlow<List<ChatMessage>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeMessages(currentUserId, pid).catch { err ->
                unwrapAndLog("observeMessages", err)
                emit(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val versions: StateFlow<List<ProjectVersion>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeVersions(currentUserId, pid).catch { err ->
                unwrapAndLog("observeVersions", err)
                emit(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val envKeys: StateFlow<List<EnvKeyMetadata>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeEnvKeys(currentUserId, pid).catch { err ->
                unwrapAndLog("observeEnvKeys", err)
                emit(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val traceSteps: StateFlow<List<AgentTraceStep>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeTraces(currentUserId, pid).catch { err ->
                unwrapAndLog("observeTraces", err)
                emit(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val validationIssues: StateFlow<List<ValidationIssue>> = files
        .map { list ->
            val project = activeProjectOrNull()
            if (list.isEmpty()) emptyList()
            else CodeValidator.validateProjectFiles(list, project?.frameworkEnum ?: ProjectFramework.HTML_JS)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private fun activeProjectOrNull(): Project? {
        val id = _activeProjectId.value ?: return null
        return (projectsState.value as? UiState.Success)?.data?.firstOrNull { it.id == id }
    }

    private fun unwrapAndLog(source: String, error: Throwable): Throwable {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        Log.w(TAG, "$source error", root)
        return root
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<UiState<List<Project>>>.emitError(
        source: String,
        error: Throwable
    ) {
        val root = unwrapAndLog(source, error)
        emit(UiState.Error(root.message ?: "Failed to load projects."))
    }

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
    }

    fun selectProject(projectId: String) {
        _activeProjectId.value = projectId
        val selected = (projectsState.value as? UiState.Success)?.data?.firstOrNull { it.id == projectId }
        if (selected != null) {
            _selectedProjectType.value = selected.projectTypeEnum
        }
        _selectedFilePath.value = null
        _consoleLogs.value = emptyList()
        _agentError.value = null
        _streamingLog.value = ""
    }

    fun requestProjectTypeChange(targetType: ProjectType) {
        val currentType = _selectedProjectType.value
        if (targetType == currentType) return
        val existingCount = files.value.size
        val activeProj = activeProjectOrNull()
        if (activeProj != null && existingCount > 0) {
            _pendingProjectTypeSwitch.value = PendingProjectTypeSwitch(
                currentType = currentType,
                targetType = targetType,
                existingFileCount = existingCount
            )
            return
        }
        _selectedProjectType.value = targetType
        if (activeProj != null) {
            viewModelScope.launch {
                repository.updateProjectMeta(
                    projectId = activeProj.id,
                    projectType = targetType,
                    framework = targetType.defaultFramework
                )
            }
        }
    }

    fun dismissProjectTypeSwitch() {
        _pendingProjectTypeSwitch.value = null
    }

    fun confirmSwitchProjectTypeOnCurrent(targetType: ProjectType) {
        _pendingProjectTypeSwitch.value = null
        _selectedProjectType.value = targetType
        val activeProj = activeProjectOrNull() ?: return
        viewModelScope.launch {
            repository.updateProjectMeta(
                projectId = activeProj.id,
                projectType = targetType,
                framework = targetType.defaultFramework
            ).onSuccess {
                _snackbarMessage.value = "Switched active project to ${targetType.label}. Existing files were preserved."
            }
        }
    }

    fun updatePromptDraft(text: String) {
        _promptDraft.value = text
    }

    fun addAttachment(context: Context, uri: Uri) {
        viewModelScope.launch {
            val item = AttachmentReader.readAttachment(context, uri)
            if (item != null) {
                _attachments.value = (_attachments.value + item).take(8)
            } else {
                _snackbarMessage.value = "Could not read selected attachment."
            }
        }
    }

    fun removeAttachment(id: String) {
        _attachments.value = _attachments.value.filterNot { it.id == id }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun clearDeleteAccountError() {
        _deleteAccountError.value = null
    }

    fun syncUserProfile(user: FirebaseUser) {
        viewModelScope.launch {
            repository.syncUserProfile(user).onFailure { err ->
                Log.w(TAG, "Profile sync warning", err)
            }
        }
    }

    fun deleteAccount(user: FirebaseUser, onSuccess: () -> Unit) {
        if (_isDeletingAccount.value) return
        _isDeletingAccount.value = true
        _deleteAccountError.value = null
        viewModelScope.launch {
            try {
                // Attempt Firebase Auth deletion first when session is stale so we do not orphan/wipe data
                // before re-authentication. If it succeeds or user is already gone, clean up local/cloud state.
                val projectIds = (projectsState.value as? UiState.Success)?.data?.map { it.id }.orEmpty()
                // Cloud rules require active auth to delete Firestore data, so delete Firestore docs first
                // only after verifying token freshness via reload().
                user.reload().await()
                repository.deleteAllUserData(user.uid).getOrThrow()
                user.delete().await()
                projectIds.forEach { secretVault.removeAllForScope(it) }
                routerConfigStore.clearRouterKey()
                _isDeletingAccount.value = false
                onSuccess()
            } catch (e: CancellationException) {
                _isDeletingAccount.value = false
                throw e
            } catch (e: Exception) {
                _isDeletingAccount.value = false
                _deleteAccountError.value = mapAuthErrorMessage(e)
            }
        }
    }

    fun createNewProject(
        name: String = if (_selectedProjectType.value == ProjectType.ANDROID) "New Android App" else "New Website",
        switchToChat: Boolean = true,
        projectType: ProjectType = _selectedProjectType.value
    ) {
        _pendingProjectTypeSwitch.value = null
        _selectedProjectType.value = projectType
        viewModelScope.launch {
            repository.createProject(
                name = name,
                framework = projectType.defaultFramework,
                projectType = projectType
            ).onSuccess { newId ->
                _activeProjectId.value = newId
                _selectedFilePath.value = null
                _streamingLog.value = ""
                _consoleLogs.value = emptyList()
                _agentError.value = null
                if (switchToChat) _activeTab.value = AppTab.CHAT
                _snackbarMessage.value = "Created new ${projectType.label} project."
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to create project."
            }
        }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            repository.updateProjectMeta(projectId = projectId, name = newName)
                .onSuccess { _snackbarMessage.value = "Renamed project." }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Rename failed." }
        }
    }

    fun duplicateProject(project: Project) {
        viewModelScope.launch {
            repository.duplicateProject(project)
                .onSuccess { newId ->
                    _activeProjectId.value = newId
                    _snackbarMessage.value = "Duplicated '${project.name}'."
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Duplicate failed." }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            secretVault.removeAllForScope(projectId)
            repository.deleteProject(projectId)
                .onSuccess {
                    if (_activeProjectId.value == projectId) _activeProjectId.value = null
                    _snackbarMessage.value = "Project deleted."
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun restoreVersion(version: ProjectVersion) {
        val pid = _activeProjectId.value ?: return
        viewModelScope.launch {
            repository.restoreVersion(pid, version)
                .onSuccess { count ->
                    _agentError.value = null
                    _previewRefreshKey.value++
                    _snackbarMessage.value = "Restored v${version.versionNumber} ($count files)."
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Restore failed." }
        }
    }

    fun recoverLatestVersion() {
        val latest = versions.value.maxByOrNull { it.versionNumber }
        if (latest != null) {
            restoreVersion(latest)
        } else {
            val pid = _activeProjectId.value ?: return
            viewModelScope.launch {
                val targetStatus = if (files.value.isNotEmpty()) ProjectStatus.READY else ProjectStatus.DRAFT
                repository.updateProjectMeta(projectId = pid, status = targetStatus)
                    .onSuccess {
                        _agentError.value = null
                        _snackbarMessage.value = "Recovered project state."
                    }
                    .onFailure {
                        _snackbarMessage.value = it.localizedMessage ?: "Recovery failed."
                    }
            }
        }
    }

    fun submitPrompt(rawPrompt: String = _promptDraft.value, bypassConfirmation: Boolean = false) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank() || _isAgentRunning.value) return

        val cfg = routerConfig.value
        val maSettings = multiAgentSettings.value
        val hasOrKey = !AiProviderFactory.resolveOpenRouterApiKey(routerConfigStore.getOpenRouterKey()).isNullOrBlank()
        val activeType = activeProjectOrNull()?.projectTypeEnum ?: _selectedProjectType.value
        val classification = RequestClassifier.classify(
            prompt = prompt,
            settings = maSettings,
            hasAttachments = _attachments.value.isNotEmpty(),
            hasExistingFiles = files.value.isNotEmpty(),
            hasConfiguredOpenRouterKey = hasOrKey,
            selectedProjectType = activeType
        )
        if (!bypassConfirmation && classification.requiresConfirmation) {
            _pendingRunConfirmation.value = PendingRunConfirmation(
                prompt = prompt,
                classification = classification,
                attachmentCount = _attachments.value.size
            )
            return
        }

        _pendingRunConfirmation.value = null
        _lastClassification.value = classification
        _lastResearchReport.value = null
        _lastComparisonReport.value = null
        _lastPromptSent.value = prompt
        _promptDraft.value = ""
        val currentAttachments = _attachments.value
        _attachments.value = emptyList()
        _agentError.value = null
        _streamingLog.value = ""
        _isAgentPaused.value = false
        _isAgentRunning.value = true
        _agentBanner.value = "ABHI Master Agent (${activeType.shortLabel} • ${classification.complexity.badge}) starting..."
        _activeTab.value = AppTab.TRACE

        agentJob = viewModelScope.launch {
            var project = activeProjectOrNull()
            try {
                if (project == null) {
                    val createdId = repository.createProject(
                        name = prompt.take(30).trim(),
                        description = prompt.take(180),
                        framework = activeType.defaultFramework,
                        projectType = activeType
                    ).getOrThrow()
                    _activeProjectId.value = createdId
                    project = Project(
                        id = createdId,
                        userId = currentUserId,
                        name = prompt.take(30).trim(),
                        description = prompt.take(180),
                        projectType = activeType.wireValue,
                        framework = activeType.defaultFramework.name
                    )
                }

                repository.addMessage(
                    projectId = project.id,
                    role = MessageRole.USER,
                    content = prompt,
                    attachmentNames = currentAttachments.map { it.name }
                )

                val provider = buildActiveProvider(cfg)
                val vaultOrKey = routerConfigStore.getOpenRouterKey()
                val roleResolver: (SpecialistRole) -> com.example.data.ai.AiProvider = { role ->
                    val modelId = ModelRegistry.resolveRoleModelId(role, maSettings, cfg.geminiModelName)
                    val isOpenRouterTarget = ModelRegistry.classifyProviderKind(modelId) != com.example.data.ai.ModelProviderKind.GOOGLE_GEMINI || modelId.startsWith("google/")
                    if (isOpenRouterTarget && !hasOrKey) {
                        provider
                    } else if (role == SpecialistRole.MASTER && cfg.providerType != com.example.data.model.AiProviderType.FIREBASE_GEMINI) {
                        provider
                    } else {
                        AiProviderFactory.createForModelId(
                            modelId = modelId,
                            config = cfg,
                            vaultOpenRouterKey = vaultOrKey,
                            allowSendingAttachmentsToBackup = maSettings.allowSendingFilesToBackupProviders,
                            onFallbackTriggered = ::handleFallbackEvent
                        )
                    }
                }
                val compareTargets = if (maSettings.enableMultiModelCompare) {
                    maSettings.compareModelIds.distinct().mapNotNull { mid ->
                        val needsOr = ModelRegistry.classifyProviderKind(mid) != com.example.data.ai.ModelProviderKind.GOOGLE_GEMINI || mid.startsWith("google/")
                        if (needsOr && !hasOrKey) null
                        else mid to AiProviderFactory.createForModelId(
                            modelId = mid,
                            config = cfg,
                            vaultOpenRouterKey = vaultOrKey,
                            allowSendingAttachmentsToBackup = false,
                            onFallbackTriggered = ::handleFallbackEvent
                        )
                    }
                } else emptyList()

                val startTime = System.currentTimeMillis()
                val result = orchestrator.runAgentWorkflow(
                    project = project,
                    userPrompt = prompt,
                    attachments = currentAttachments,
                    existingFiles = files.value,
                    history = messages.value,
                    provider = provider,
                    isPaused = _isAgentPaused,
                    multiAgentSettings = maSettings,
                    roleProviderResolver = roleResolver,
                    compareModelTargets = compareTargets,
                    hasOpenRouterKey = hasOrKey,
                    onClassificationReady = { _lastClassification.value = it },
                    onResearchReady = { _lastResearchReport.value = it },
                    onComparisonReady = { _lastComparisonReport.value = it },
                    onStreamingLog = { delta ->
                        val next = _streamingLog.value + delta
                        _streamingLog.value = if (next.length > 14_000) next.takeLast(14_000) else next
                    },
                    onStatusBanner = { banner ->
                        _agentBanner.value = banner
                    },
                    projectType = activeType
                )

                repository.addMessage(
                    projectId = project.id,
                    role = MessageRole.ASSISTANT,
                    content = result.summary,
                    agentSummary = "${result.complexity.badge} • ${result.generatedFilesCount} files • ${result.providerLabel}"
                )

                val usedOpenRouter = result.providerLabel.startsWith("OpenRouter", ignoreCase = true)
                _usageStats.value = _usageStats.value.copy(
                    requestCount = _usageStats.value.requestCount + 1,
                    fallbackCount = _usageStats.value.fallbackCount + result.fallbackCount,
                    totalCharsReceived = _usageStats.value.totalCharsReceived + result.charsReceived,
                    lastLatencyMs = System.currentTimeMillis() - startTime,
                    lastProviderLabel = result.providerLabel,
                    activeProviderLabel = if (usedOpenRouter) "OpenRouter (Backup)" else result.providerLabel.substringBefore(" • "),
                    selectedModelLabel = result.providerLabel.substringAfter(" • ", cfg.geminiModelName),
                    geminiStatus = if (usedOpenRouter && result.fallbackCount > 0) ProviderConnectionStatus.ERROR else ProviderConnectionStatus.CONNECTED,
                    openRouterStatus = if (usedOpenRouter) ProviderConnectionStatus.CONNECTED else _usageStats.value.openRouterStatus,
                    lastError = if (result.fallbackCount > 0) _usageStats.value.lastError else null
                )
                _previewRefreshKey.value++
                _snackbarMessage.value = when {
                    result.missingEnvKeys.isNotEmpty() -> "Build finished! Configure ${result.missingEnvKeys.size} API key(s) in ENV."
                    result.fallbackCount > 0 -> "Completed via OpenRouter backup after primary limit/error."
                    else -> "Project ready — open Preview or Code!"
                }
            } catch (e: CancellationException) {
                _agentBanner.value = "Generation cancelled"
                _snackbarMessage.value = "Agent generation cancelled."
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent run failed", e)
                val msg = e.localizedMessage ?: "Agent build failed."
                _agentError.value = msg
                _agentBanner.value = "Failed"
                _usageStats.value = _usageStats.value.copy(
                    errorCount = _usageStats.value.errorCount + 1,
                    lastError = msg
                )
                project?.let {
                    repository.addMessage(
                        projectId = it.id,
                        role = MessageRole.SYSTEM,
                        content = "Agent failed: $msg"
                    )
                }
            } finally {
                _isAgentRunning.value = false
                _isAgentPaused.value = false
            }
        }
    }

    fun togglePauseAgent() {
        if (!_isAgentRunning.value) return
        val next = !_isAgentPaused.value
        _isAgentPaused.value = next
        _agentBanner.value = if (next) "Paused by user" else "Resuming..."
    }

    fun cancelAgent() {
        agentJob?.cancel()
        agentJob = null
        _isAgentRunning.value = false
        _isAgentPaused.value = false
    }

    fun retryLastPrompt() {
        val last = _lastPromptSent.value ?: return
        submitPrompt(last)
    }

    fun selectFile(path: String) {
        _selectedFilePath.value = path
    }

    fun saveEditedFile(file: ProjectFile, newContent: String, silent: Boolean = false) {
        val pid = _activeProjectId.value ?: return
        viewModelScope.launch {
            repository.upsertProjectFile(
                projectId = pid,
                path = file.path,
                language = file.language,
                content = newContent,
                version = file.version + 1L
            ).onSuccess {
                _previewRefreshKey.value++
                if (!silent) {
                    _snackbarMessage.value = "Saved ${file.path}"
                }
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Save failed."
            }
        }
    }

    fun confirmPendingRun() {
        val pending = _pendingRunConfirmation.value ?: return
        _pendingRunConfirmation.value = null
        submitPrompt(pending.prompt, bypassConfirmation = true)
    }

    fun dismissPendingRun() {
        _pendingRunConfirmation.value = null
    }

    fun saveMultiAgentSettings(settings: MultiAgentSettings) {
        viewModelScope.launch {
            _fallbackMultiAgentSettings.value = settings
            multiAgentConfigStore?.saveSettings(settings)
            _snackbarMessage.value = "Saved Multi-Agent settings."
        }
    }

    fun refreshOpenRouterModels(baseUrlOverride: String? = null, keyDraft: String? = null) {
        if (_isRefreshingModels.value) return
        _isRefreshingModels.value = true
        _modelDiscoveryMessage.value = "Querying OpenRouter /models..."
        viewModelScope.launch {
            val baseUrl = baseUrlOverride?.trim()?.ifBlank { null }
                ?: AiProviderFactory.resolveOpenRouterBaseUrl(routerConfig.value)
            val key = keyDraft?.trim()?.ifBlank { null }
                ?: AiProviderFactory.resolveOpenRouterApiKey(routerConfigStore.getOpenRouterKey())
            modelDiscovery.fetchModels(baseUrl = baseUrl, apiKey = key)
                .onSuccess { models ->
                    _discoveredModels.value = models
                    _modelDiscoveryMessage.value = "Loaded ${models.size} authorized model(s) from OpenRouter."
                }
                .onFailure { err ->
                    _modelDiscoveryMessage.value = err.localizedMessage ?: "Failed to fetch models."
                }
            _isRefreshingModels.value = false
        }
    }

    private fun handleFallbackEvent(fromLabel: String, toLabel: String, reason: String) {
        _agentBanner.value = "Switching to $toLabel..."
        _usageStats.value = _usageStats.value.copy(
            fallbackCount = _usageStats.value.fallbackCount + 1,
            activeProviderLabel = "OpenRouter (Backup)",
            selectedModelLabel = toLabel.substringAfter(" • ", toLabel),
            geminiStatus = ProviderConnectionStatus.ERROR,
            openRouterStatus = ProviderConnectionStatus.FALLBACK_ACTIVE,
            lastError = reason
        )
    }

    private fun buildActiveProvider(cfg: CustomRouterConfig): com.example.data.ai.AiProvider {
        return AiProviderFactory.create(
            config = cfg,
            routerApiKey = routerConfigStore.getRouterKey(),
            vaultOpenRouterKey = routerConfigStore.getOpenRouterKey(),
            allowSendingAttachmentsToBackup = multiAgentSettings.value.allowSendingFilesToBackupProviders,
            onFallbackTriggered = ::handleFallbackEvent
        )
    }

    fun explainCodeWithAi(file: ProjectFile, snippet: String) {
        _aiActionOutput.value = UiState.Loading
        viewModelScope.launch {
            try {
                val cfg = routerConfig.value
                val provider = buildActiveProvider(cfg)
                val sb = StringBuilder()
                val res = provider.generateTextStream(
                    systemPrompt = "You are a concise senior engineer explaining code clearly to a mobile developer. Keep explanations structured and practical.",
                    userPrompt = "Explain this ${file.language} code from `${file.path}`:\n\n${snippet.take(10_000)}",
                    maxOutputTokens = 2048,
                    onResetStream = {
                        sb.clear()
                        _aiActionOutput.value = UiState.Loading
                    },
                    onChunk = { delta ->
                        sb.append(delta)
                        _aiActionOutput.value = UiState.Success(sb.toString())
                    }
                )
                _aiActionOutput.value = UiState.Success(res.text)
                _usageStats.value = _usageStats.value.copy(
                    requestCount = _usageStats.value.requestCount + 1,
                    totalCharsReceived = _usageStats.value.totalCharsReceived + res.text.length,
                    lastLatencyMs = res.latencyMs,
                    lastProviderLabel = res.providerLabel,
                    activeProviderLabel = res.providerLabel.substringBefore(" • "),
                    selectedModelLabel = res.providerLabel.substringAfter(" • ", cfg.geminiModelName)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _usageStats.value = _usageStats.value.copy(
                    errorCount = _usageStats.value.errorCount + 1,
                    lastError = e.localizedMessage ?: "Explain failed."
                )
                _aiActionOutput.value = UiState.Error(e.localizedMessage ?: "Explain failed.")
            }
        }
    }

    fun editCodeWithAi(file: ProjectFile, instruction: String, onEdited: (String) -> Unit) {
        val pid = _activeProjectId.value ?: return
        _aiActionOutput.value = UiState.Loading
        viewModelScope.launch {
            try {
                val cfg = routerConfig.value
                val provider = buildActiveProvider(cfg)
                val res = provider.generateTextStream(
                    systemPrompt = "Return ONLY the complete updated raw file content with no markdown fences and no explanation.",
                    userPrompt = "File: ${file.path}\nInstruction: $instruction\n\nCurrent content:\n${file.content.take(16_000)}",
                    maxOutputTokens = 8192,
                    onResetStream = {},
                    onChunk = {}
                )
                val updated = AgentOrchestrator.stripOuterCodeFence(res.text)
                if (updated.isNotBlank()) {
                    repository.upsertProjectFile(pid, file.path, file.language, updated, file.version + 1L)
                    onEdited(updated)
                    _previewRefreshKey.value++
                    _usageStats.value = _usageStats.value.copy(
                        requestCount = _usageStats.value.requestCount + 1,
                        totalCharsReceived = _usageStats.value.totalCharsReceived + res.text.length,
                        lastLatencyMs = res.latencyMs,
                        lastProviderLabel = res.providerLabel,
                        activeProviderLabel = res.providerLabel.substringBefore(" • "),
                        selectedModelLabel = res.providerLabel.substringAfter(" • ", cfg.geminiModelName)
                    )
                    _aiActionOutput.value = UiState.Success("Applied AI edit to ${file.path} via ${res.providerLabel}.")
                } else {
                    _aiActionOutput.value = UiState.Error("Model returned empty code.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _usageStats.value = _usageStats.value.copy(
                    errorCount = _usageStats.value.errorCount + 1,
                    lastError = e.localizedMessage ?: "AI edit failed."
                )
                _aiActionOutput.value = UiState.Error(e.localizedMessage ?: "AI edit failed.")
            }
        }
    }

    fun debugCodeWithAi(file: ProjectFile, snippet: String) {
        _aiActionOutput.value = UiState.Loading
        viewModelScope.launch {
            try {
                val staticIssues = CodeValidator.validateProjectFiles(
                    listOf(file.copy(content = snippet)),
                    activeProjectOrNull()?.frameworkEnum ?: ProjectFramework.HTML_JS
                )
                val staticSummary = if (staticIssues.isEmpty()) {
                    "Static checks: no structural issues detected."
                } else {
                    "Static checks found ${staticIssues.size} issue(s):\n" +
                        staticIssues.joinToString("\n") { "- [${it.severity}] ${it.message}" }
                }
                val cfg = routerConfig.value
                val provider = buildActiveProvider(cfg)
                val sb = StringBuilder()
                val res = provider.generateTextStream(
                    systemPrompt = "You are a senior debugging engineer. Identify bugs, runtime errors, edge cases, and security issues clearly. Provide concise, actionable fixes.",
                    userPrompt = "Debug this ${file.language} file `${file.path}`.\n\n$staticSummary\n\nCode:\n${snippet.take(12_000)}",
                    maxOutputTokens = 2048,
                    onResetStream = {
                        sb.clear()
                        _aiActionOutput.value = UiState.Loading
                    },
                    onChunk = { delta ->
                        sb.append(delta)
                        _aiActionOutput.value = UiState.Success(sb.toString())
                    }
                )
                _aiActionOutput.value = UiState.Success("$staticSummary\n\n${res.text}")
                _usageStats.value = _usageStats.value.copy(
                    requestCount = _usageStats.value.requestCount + 1,
                    totalCharsReceived = _usageStats.value.totalCharsReceived + res.text.length,
                    lastLatencyMs = res.latencyMs,
                    lastProviderLabel = res.providerLabel,
                    activeProviderLabel = res.providerLabel.substringBefore(" • "),
                    selectedModelLabel = res.providerLabel.substringAfter(" • ", cfg.geminiModelName),
                    lastError = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _usageStats.value = _usageStats.value.copy(
                    errorCount = _usageStats.value.errorCount + 1,
                    lastError = e.localizedMessage ?: "Debug failed."
                )
                _aiActionOutput.value = UiState.Error(e.localizedMessage ?: "AI debug failed.")
            }
        }
    }

    fun dismissAiActionOutput() {
        _aiActionOutput.value = null
    }

    fun setPreviewWidthMode(mode: PreviewWidthMode) {
        _previewWidthMode.value = mode
    }

    fun refreshPreview() {
        _consoleLogs.value = emptyList()
        _previewRefreshKey.value++
    }

    fun appendConsoleLog(entry: ConsoleLogEntry) {
        val current = _consoleLogs.value
        _consoleLogs.value = (current + entry).takeLast(120)
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    fun saveEnvSecret(keyMeta: EnvKeyMetadata, secretValue: String) {
        val pid = _activeProjectId.value ?: return
        val ok = secretVault.saveSecret(pid, keyMeta.keyName, secretValue)
        if (!ok) {
            _snackbarMessage.value = "Failed to encrypt and save secret."
            return
        }
        viewModelScope.launch {
            repository.upsertEnvKeyMetadata(
                projectId = pid,
                keyName = keyMeta.keyName,
                description = keyMeta.description,
                placeholder = keyMeta.placeholder,
                required = keyMeta.required,
                configured = true
            ).onSuccess {
                val stillMissing = envKeys.value.any { it.required && it.keyName != keyMeta.keyName && !it.configured }
                if (!stillMissing) {
                    repository.updateProjectMeta(projectId = pid, status = ProjectStatus.READY)
                }
                _snackbarMessage.value = "Encrypted ${keyMeta.keyName} on-device."
            }
        }
    }

    fun addCustomEnvKey(keyName: String, description: String, placeholder: String, secretValue: String) {
        val pid = _activeProjectId.value ?: return
        val clean = keyName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
        if (clean.isBlank()) {
            _snackbarMessage.value = "Enter a valid variable name."
            return
        }
        val configured = if (secretValue.isNotBlank()) secretVault.saveSecret(pid, clean, secretValue) else false
        viewModelScope.launch {
            repository.upsertEnvKeyMetadata(
                projectId = pid,
                keyName = clean,
                description = description.ifBlank { "Custom environment variable" },
                placeholder = placeholder.ifBlank { "YOUR_${clean}_HERE" },
                required = true,
                configured = configured
            ).onSuccess {
                _snackbarMessage.value = if (configured) "Saved $clean securely." else "Added $clean template."
            }
        }
    }

    fun removeEnvSecret(keyMeta: EnvKeyMetadata) {
        val pid = _activeProjectId.value ?: return
        secretVault.removeSecret(pid, keyMeta.keyName)
        viewModelScope.launch {
            repository.upsertEnvKeyMetadata(
                projectId = pid,
                keyName = keyMeta.keyName,
                description = keyMeta.description,
                placeholder = keyMeta.placeholder,
                required = keyMeta.required,
                configured = false
            ).onSuccess {
                _snackbarMessage.value = "Removed stored secret for ${keyMeta.keyName}."
            }
        }
    }

    fun deleteEnvKeyEntry(keyMeta: EnvKeyMetadata) {
        val pid = _activeProjectId.value ?: return
        secretVault.removeSecret(pid, keyMeta.keyName)
        viewModelScope.launch {
            repository.deleteEnvKeyMetadata(pid, keyMeta.id)
                .onSuccess { _snackbarMessage.value = "Deleted ${keyMeta.keyName}." }
        }
    }

    fun saveRouterConfig(
        config: CustomRouterConfig,
        newApiKey: String?,
        newOpenRouterKey: String? = null
    ) {
        viewModelScope.launch {
            routerConfigStore.saveConfig(config, newApiKey, newOpenRouterKey)
            _usageStats.value = _usageStats.value.copy(
                selectedModelLabel = when (config.providerType) {
                    com.example.data.model.AiProviderType.FIREBASE_GEMINI -> config.geminiModelName
                    com.example.data.model.AiProviderType.OPENROUTER -> AiProviderFactory.resolveOpenRouterModel(config)
                    com.example.data.model.AiProviderType.CUSTOM_ROUTER -> config.modelName
                }
            )
            _snackbarMessage.value = "Saved AI provider settings."
        }
    }

    fun clearRouterApiKey() {
        routerConfigStore.clearRouterKey()
        viewModelScope.launch {
            routerConfigStore.saveConfig(routerConfig.value.copy(hasRouterKey = false), null)
            _snackbarMessage.value = "Cleared Custom Router API key."
        }
    }

    fun clearOpenRouterApiKey() {
        routerConfigStore.clearOpenRouterKey()
        viewModelScope.launch {
            val envPresent = com.example.data.ai.OpenRouterEnvConfig.envApiKey.isNotBlank()
            routerConfigStore.saveConfig(routerConfig.value.copy(hasOpenRouterKey = envPresent), null)
            _snackbarMessage.value = "Cleared stored OpenRouter key."
        }
    }

    fun testGeminiConnection(config: CustomRouterConfig) {
        _routerTestState.value = UiState.Loading
        _usageStats.value = _usageStats.value.copy(geminiStatus = ProviderConnectionStatus.TESTING)
        viewModelScope.launch {
            try {
                val provider = AiProviderFactory.createGeminiOnly(config.geminiModelName)
                val res = provider.generateTextStream(
                    systemPrompt = "Reply with a single short sentence confirming connectivity.",
                    userPrompt = "Ping",
                    maxOutputTokens = 64,
                    onChunk = {}
                )
                _usageStats.value = _usageStats.value.copy(
                    geminiStatus = ProviderConnectionStatus.CONNECTED,
                    activeProviderLabel = "Gemini (Primary)",
                    selectedModelLabel = config.geminiModelName,
                    lastLatencyMs = res.latencyMs,
                    lastProviderLabel = res.providerLabel,
                    lastError = null
                )
                _routerTestState.value = UiState.Success("Gemini connected: ${res.providerLabel} (${res.latencyMs}ms)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Gemini connection test failed."
                _usageStats.value = _usageStats.value.copy(
                    geminiStatus = ProviderConnectionStatus.ERROR,
                    lastError = msg
                )
                _routerTestState.value = UiState.Error(msg)
            }
        }
    }

    fun testOpenRouterConnection(config: CustomRouterConfig, draftOpenRouterKey: String?) {
        _routerTestState.value = UiState.Loading
        _usageStats.value = _usageStats.value.copy(openRouterStatus = ProviderConnectionStatus.TESTING)
        viewModelScope.launch {
            try {
                val effectiveVaultKey = if (!draftOpenRouterKey.isNullOrBlank()) draftOpenRouterKey else routerConfigStore.getOpenRouterKey()
                val resolvedKey = AiProviderFactory.resolveOpenRouterApiKey(effectiveVaultKey)
                if (resolvedKey.isNullOrBlank()) {
                    _usageStats.value = _usageStats.value.copy(
                        openRouterStatus = ProviderConnectionStatus.NOT_CONFIGURED,
                        lastError = "OPENROUTER_API_KEY is not configured."
                    )
                    _routerTestState.value = UiState.Error("OPENROUTER_API_KEY is not configured. Add it in AI Studio Secrets or enter it in the OpenRouter section.")
                    return@launch
                }
                val provider = AiProviderFactory.createOpenRouterOnly(config, effectiveVaultKey)
                val res = provider.generateTextStream(
                    systemPrompt = "Reply with a single short sentence confirming connectivity.",
                    userPrompt = "Ping",
                    maxOutputTokens = 64,
                    onChunk = {}
                )
                _usageStats.value = _usageStats.value.copy(
                    openRouterStatus = ProviderConnectionStatus.CONNECTED,
                    lastLatencyMs = res.latencyMs,
                    lastProviderLabel = res.providerLabel,
                    lastError = null
                )
                _routerTestState.value = UiState.Success("OpenRouter connected: ${res.providerLabel} (${res.latencyMs}ms)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "OpenRouter connection test failed."
                _usageStats.value = _usageStats.value.copy(
                    openRouterStatus = ProviderConnectionStatus.ERROR,
                    lastError = msg
                )
                _routerTestState.value = UiState.Error(msg)
            }
        }
    }

    fun testProviderConnection(config: CustomRouterConfig, draftApiKey: String?) {
        _routerTestState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val key = if (!draftApiKey.isNullOrBlank()) draftApiKey else routerConfigStore.getRouterKey()
                val provider = AiProviderFactory.create(config, key, routerConfigStore.getOpenRouterKey())
                val res = provider.generateTextStream(
                    systemPrompt = "Reply with a single short sentence confirming connectivity.",
                    userPrompt = "Ping",
                    maxOutputTokens = 64,
                    onChunk = {}
                )
                _routerTestState.value = UiState.Success("Connected via ${res.providerLabel} (${res.latencyMs}ms)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _routerTestState.value = UiState.Error(e.localizedMessage ?: "Connection test failed.")
            }
        }
    }

    fun clearRouterTestState() {
        _routerTestState.value = null
    }

    fun exportProjectZip(outputStream: OutputStream) {
        val project = activeProjectOrNull()
        val projectFiles = files.value
        if (project == null || projectFiles.isEmpty()) {
            _snackbarMessage.value = "Generate project files before exporting a ZIP."
            return
        }
        viewModelScope.launch {
            _zipExportState.value = ZipExportState(active = true, progress = 0.05f, statusText = "Preparing archive...")
            val redactionValues = buildList {
                addAll(secretVault.getValuesForRedaction(project.id))
                routerConfigStore.getOpenRouterKey()?.let { add(it) }
                routerConfigStore.getRouterKey()?.let { add(it) }
            }
            val result = ZipExporter.exportProjectZip(
                outputStream = outputStream,
                project = project,
                files = projectFiles,
                envKeys = envKeys.value,
                secretValuesToRedact = redactionValues,
                onProgress = { progress, text ->
                    _zipExportState.value = ZipExportState(active = true, progress = progress, statusText = text)
                }
            )
            result.onSuccess { count ->
                _zipExportState.value = ZipExportState(active = false, progress = 1f, statusText = "Exported $count files")
                _snackbarMessage.value = "ZIP exported ($count files, secrets excluded)."
            }.onFailure { err ->
                _zipExportState.value = ZipExportState(active = false, error = err.localizedMessage ?: "ZIP export failed.")
                _snackbarMessage.value = err.localizedMessage ?: "ZIP export failed."
            }
        }
    }

    fun saveSingleFile(outputStream: OutputStream, file: ProjectFile) {
        viewModelScope.launch {
            try {
                outputStream.use { os ->
                    os.write(file.content.toByteArray(Charsets.UTF_8))
                }
                _snackbarMessage.value = "Downloaded ${file.path}"
            } catch (e: Exception) {
                _snackbarMessage.value = e.localizedMessage ?: "Download failed."
            }
        }
    }

    fun openHtmlLab() {
        _isHtmlLabOpen.value = true
    }

    fun closeHtmlLab() {
        _isHtmlLabOpen.value = false
    }

    fun saveHtmlLabCode(code: String) {
        _htmlLabCode.value = code
        _htmlLabLastSavedMs.value = htmlLabStore?.saveCurrentHtml(code) ?: System.currentTimeMillis()
    }

    fun createHtmlLabVersion(label: String, code: String) {
        val store = htmlLabStore
        if (store != null) {
            _htmlLabVersions.value = store.pushVersion(label, code)
        } else {
            val current = _htmlLabVersions.value
            if (current.firstOrNull()?.content != code) {
                val entry = HtmlLabVersion("v_${System.currentTimeMillis()}", label, code, System.currentTimeMillis())
                _htmlLabVersions.value = (listOf(entry) + current).take(15)
            }
        }
    }

    fun restoreHtmlLabVersion(version: HtmlLabVersion) {
        createHtmlLabVersion("Before restore", _htmlLabCode.value)
        saveHtmlLabCode(version.content)
        _snackbarMessage.value = "Restored HTML Lab version: ${version.label}"
    }

    fun sendHtmlToLab(htmlContent: String) {
        if (htmlContent.isBlank() && _selectedProjectType.value == ProjectType.ANDROID) {
            _snackbarMessage.value = "HTML Code Lab is for Website (index.html) projects. Use Code tab for Kotlin/Compose files."
            return
        }
        val clean = htmlContent.ifBlank {
            files.value.firstOrNull { it.path.equals("index.html", true) }?.content
                ?: files.value.firstOrNull { it.path.endsWith(".html", true) }?.content
                ?: com.example.util.CodeValidator.buildPreviewHtml(files.value).orEmpty()
        }
        if (clean.isBlank()) {
            _snackbarMessage.value = "No HTML content available in this project yet."
            return
        }
        createHtmlLabVersion("Before import", _htmlLabCode.value)
        val inlined = if (htmlContent.isBlank()) {
            com.example.util.CodeValidator.buildPreviewHtml(files.value) ?: clean
        } else clean
        saveHtmlLabCode(inlined)
        _isHtmlLabOpen.value = true
        _snackbarMessage.value = "Sent HTML to HTML Code Lab."
    }

    fun syncHtmlLabToProject(html: String) {
        val pid = _activeProjectId.value ?: return
        val existing = files.value.firstOrNull { it.path.equals("index.html", true) }
        val nextVer = (existing?.version ?: 0L) + 1L
        viewModelScope.launch {
            repository.upsertProjectFile(
                projectId = pid,
                path = "index.html",
                language = "html",
                content = html,
                version = nextVer
            ).onSuccess {
                _previewRefreshKey.value++
                _snackbarMessage.value = "Updated project index.html (v$nextVer)."
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Failed to update project index.html."
            }
        }
    }

    fun requestHtmlLabAiUpdate(currentHtml: String, instruction: String) {
        _htmlLabAiProposal.value = UiState.Loading
        viewModelScope.launch {
            try {
                val cfg = routerConfig.value
                val provider = buildActiveProvider(cfg)
                val res = provider.generateTextStream(
                    systemPrompt = "You are an expert HTML/CSS/JS developer. Return ONLY the complete updated raw index.html document with inline CSS and JavaScript, NO markdown fences, NO explanations. Keep UI light mode, modern, responsive, and mobile-first.",
                    userPrompt = "Instruction: $instruction\n\nCurrent index.html:\n${currentHtml.take(18_000)}",
                    maxOutputTokens = 8192,
                    onResetStream = {},
                    onChunk = {}
                )
                val proposed = AgentOrchestrator.stripOuterCodeFence(res.text)
                if (proposed.isBlank()) {
                    _htmlLabAiProposal.value = UiState.Error("AI returned empty HTML.")
                } else {
                    _htmlLabAiProposal.value = UiState.Success(proposed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _htmlLabAiProposal.value = UiState.Error(e.localizedMessage ?: "AI update failed.")
            }
        }
    }

    fun approveHtmlLabAiUpdate(approvedHtml: String) {
        _htmlLabAiProposal.value = null
        saveHtmlLabCode(approvedHtml)
        _snackbarMessage.value = "Applied approved AI update to index.html."
    }

    fun dismissHtmlLabAiUpdate() {
        _htmlLabAiProposal.value = null
    }

    fun saveHtmlLabFile(outputStream: OutputStream, html: String) {
        viewModelScope.launch {
            try {
                outputStream.use { it.write(html.toByteArray(Charsets.UTF_8)) }
                _snackbarMessage.value = "Downloaded index.html"
            } catch (e: Exception) {
                _snackbarMessage.value = e.localizedMessage ?: "Download failed."
            }
        }
    }

    fun getPreviewSecretsToRedact(): List<String> {
        val pid = _activeProjectId.value
        return buildList {
            if (!pid.isNullOrBlank()) addAll(secretVault.getValuesForRedaction(pid))
            routerConfigStore.getOpenRouterKey()?.let { add(it) }
            routerConfigStore.getRouterKey()?.let { add(it) }
        }
    }

    fun exportEnvExample(outputStream: OutputStream) {
        viewModelScope.launch {
            try {
                val content = ZipExporter.buildEnvExample(envKeys.value)
                outputStream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                _snackbarMessage.value = "Saved .env.example (placeholders only)."
            } catch (e: Exception) {
                _snackbarMessage.value = e.localizedMessage ?: "Export failed."
            }
        }
    }

    companion object {
        private const val TAG = "BuilderVM"
    }
}
