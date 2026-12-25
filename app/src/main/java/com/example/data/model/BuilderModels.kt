package com.example.data.model

import android.graphics.Bitmap
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ProjectType(
    val wireValue: String,
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val defaultFramework: ProjectFramework
) {
    ANDROID(
        wireValue = "android",
        label = "Android App",
        shortLabel = "Android",
        subtitle = "Kotlin • Jetpack Compose",
        defaultFramework = ProjectFramework.ANDROID_COMPOSE
    ),
    WEB(
        wireValue = "web",
        label = "Website",
        shortLabel = "Web",
        subtitle = "HTML • CSS • JS / React",
        defaultFramework = ProjectFramework.HTML_JS
    );

    companion object {
        fun fromRaw(raw: String?): ProjectType =
            entries.firstOrNull {
                it.wireValue.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: WEB
    }
}

enum class ProjectFramework(val label: String, val badge: String, val supportsWebPreview: Boolean) {
    HTML_JS("HTML / CSS / JS", "WEB", true),
    REACT_WEB("React + Tailwind", "REACT", true),
    ANDROID_COMPOSE("Kotlin + Jetpack Compose", "ANDROID", false),
    FLUTTER_DART("Flutter / Dart", "FLUTTER", false),
    NODE_API("Node.js API", "NODE", false),
    PYTHON_APP("Python App", "PYTHON", false);

    val projectType: ProjectType
        get() = when (this) {
            ANDROID_COMPOSE -> ProjectType.ANDROID
            else -> ProjectType.WEB
        }

    companion object {
        fun fromRaw(raw: String?): ProjectFramework =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HTML_JS
    }
}

enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    BUILDING("Building"),
    READY("Ready"),
    NEEDS_KEYS("Needs Keys"),
    ERROR("Needs Fix");

    companion object {
        fun fromRaw(raw: String?): ProjectStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: USER
    }
}

enum class TraceStatus {
    PENDING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED;

    companion object {
        fun fromRaw(raw: String?): TraceStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class AiProviderType(val label: String) {
    FIREBASE_GEMINI("Gemini Primary (+ OpenRouter Backup)"),
    OPENROUTER("OpenRouter API"),
    CUSTOM_ROUTER("Custom API Router")
}

enum class ProviderConnectionStatus(val label: String) {
    IDLE("Ready"),
    TESTING("Testing..."),
    CONNECTED("Connected"),
    FALLBACK_ACTIVE("Fallback Active"),
    ERROR("Error"),
    NOT_CONFIGURED("Not Configured")
}

enum class AppTab(val label: String) {
    CHAT("Chat"),
    CODING("Coding"),
    CODE("Code"),
    PREVIEW("Browser"),
    PUBLISH("Publish")
}

enum class GeminiModelOption(val modelId: String, val label: String, val hint: String) {
    HYDROGEN("gemini-4-hydrogen", "Gemini 4 Hydrogen", "Balanced default • LOW thinking"),
    FLASH_LITE("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "Ultra fast • MINIMAL thinking"),
    FLASH_38("gemini-3.8-flash", "Gemini 3.8 Flash", "Strong code quality • LOW thinking");

    companion object {
        fun fromModelId(raw: String?): GeminiModelOption =
            entries.firstOrNull { it.modelId == raw } ?: HYDROGEN
    }
}

enum class PreviewWidthMode(val label: String, val maxWidthDp: Int?) {
    COMPACT("360", 360),
    MOBILE("9:16", 390),
    TABLET("Tab", 720),
    DESKTOP("Desk", 1024),
    FULL("Full", null)
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoURL: String = "",
    val accountStatus: String = "ACTIVE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Project(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val projectType: String = "",
    val framework: String = ProjectFramework.HTML_JS.name,
    val status: String = ProjectStatus.DRAFT.name,
    val versionNumber: Long = 1L,
    val fileCount: Long = 0L,
    val requiredEnvKeys: List<String> = emptyList(),
    val setupGuide: String = "",
    val lastSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val frameworkEnum: ProjectFramework get() = ProjectFramework.fromRaw(framework)
    val projectTypeEnum: ProjectType
        get() = if (projectType.isNotBlank()) ProjectType.fromRaw(projectType) else frameworkEnum.projectType
    val statusEnum: ProjectStatus get() = ProjectStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class ProjectFile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val path: String = "",
    val language: String = "text",
    val content: String = "",
    val version: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val role: String = MessageRole.USER.name,
    val content: String = "",
    val attachmentNames: List<String> = emptyList(),
    val agentSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val roleEnum: MessageRole get() = MessageRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class ProjectVersion(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val versionNumber: Long = 1L,
    val summary: String = "",
    val filePaths: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EnvKeyMetadata(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val keyName: String = "",
    val description: String = "",
    val placeholder: String = "",
    val required: Boolean = true,
    val configured: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentTraceStep(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val runId: String = "",
    val stepIndex: Long = 0L,
    val phase: String = "",
    val title: String = "",
    val status: String = TraceStatus.PENDING.name,
    val detail: String = "",
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: TraceStatus get() = TraceStatus.fromRaw(status)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class AttachmentItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isImage: Boolean,
    val imageBitmap: Bitmap? = null,
    val textContent: String? = null
)

data class ConsoleLogEntry(
    val level: String,
    val message: String,
    val source: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class CustomRouterConfig(
    val providerType: AiProviderType = AiProviderType.FIREBASE_GEMINI,
    val geminiModelName: String = GeminiModelOption.HYDROGEN.modelId,
    val openRouterModelName: String = "",
    val openRouterBaseUrl: String = "",
    val baseUrl: String = "",
    val authHeaderName: String = "Authorization",
    val authScheme: String = "Bearer",
    val modelName: String = "",
    val timeoutSeconds: Int = 45,
    val maxRetries: Int = 1,
    val hasRouterKey: Boolean = false,
    val hasOpenRouterKey: Boolean = false
)

data class ProviderUsageStats(
    val requestCount: Int = 0,
    val errorCount: Int = 0,
    val fallbackCount: Int = 0,
    val totalCharsReceived: Long = 0L,
    val lastLatencyMs: Long = 0L,
    val lastProviderLabel: String = "Gemini • gemini-4-hydrogen",
    val activeProviderLabel: String = "Gemini (Primary)",
    val selectedModelLabel: String = GeminiModelOption.HYDROGEN.modelId,
    val geminiStatus: ProviderConnectionStatus = ProviderConnectionStatus.IDLE,
    val openRouterStatus: ProviderConnectionStatus = ProviderConnectionStatus.IDLE,
    val lastError: String? = null
)

data class PlannedFileSpec(
    val path: String,
    val language: String,
    val purpose: String,
    val action: String = "CREATE"
)

data class PlannedEnvSpec(
    val keyName: String,
    val description: String,
    val placeholder: String,
    val required: Boolean = true
)

data class AgentPlan(
    val projectName: String,
    val description: String,
    val framework: ProjectFramework,
    val architectureSummary: String,
    val setupGuide: String,
    val files: List<PlannedFileSpec>,
    val envKeys: List<PlannedEnvSpec>
)

data class ValidationIssue(
    val filePath: String,
    val severity: String,
    val message: String
)

data class ZipExportState(
    val active: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val error: String? = null
)
