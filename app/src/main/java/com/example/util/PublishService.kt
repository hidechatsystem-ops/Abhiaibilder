package com.example.util

import com.example.data.model.EnvKeyMetadata
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectType
import com.example.data.model.ValidationIssue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

enum class PublishStatus {
    IDLE,
    DEPLOYING,
    DEPLOYED,
    ERROR
}

data class PublishState(
    val status: PublishStatus = PublishStatus.IDLE,
    val deployedUrl: String? = null,
    val message: String = "",
    val statusCode: Int? = null,
    val deployedAtMs: Long = 0L
)

/**
 * Handles real, honest publishing & export workflows:
 * - Self-contained standalone HTML bundling for Web projects.
 * - Real HTTPS webhook deployment POST with secret redaction.
 * - Never fabricates a deployment URL or reports fake success.
 */
object PublishService {

    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Builds a self-contained standalone HTML document by inlining CSS/JS assets.
     * Returns null when the project has no HTML entry point.
     */
    fun buildStandaloneHtmlBundle(files: List<ProjectFile>): String? {
        if (files.none { it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".htm", ignoreCase = true) }) {
            return null
        }
        return CodeValidator.buildPreviewHtml(files)
    }

    /**
     * Validates a user-provided deployment webhook endpoint.
     * Requires an absolute HTTPS URL with a non-empty host.
     */
    fun validateWebhookUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter an HTTPS deployment endpoint URL to publish online, or use ZIP / Standalone HTML export."))
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL format. Use https://your-host.example/deploy."))
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Deployment endpoint must use HTTPS for security."))
        }
        if (uri.host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Deployment endpoint is missing a valid domain host."))
        }
        return Result.success(trimmed)
    }

    fun buildShareSummary(
        project: Project?,
        files: List<ProjectFile>,
        issues: List<ValidationIssue>,
        deployedUrl: String?
    ): String = buildString {
        val name = project?.name?.ifBlank { "ABHI Project" } ?: "ABHI Project"
        appendLine("$name — built with ABHI AI BUILDER")
        project?.let {
            appendLine("Type: ${it.projectTypeEnum.label} (${it.frameworkEnum.label}) • v${it.versionNumber}")
        }
        appendLine("Files: ${files.size}")
        val errorCount = issues.count { it.severity == "ERROR" }
        val warningCount = issues.count { it.severity == "WARNING" }
        appendLine("Validation: $errorCount error(s), $warningCount warning(s)")
        if (!deployedUrl.isNullOrBlank()) {
            appendLine("Live URL: $deployedUrl")
        } else {
            appendLine("Deployment: Not deployed online (ready for ZIP or HTML export)")
        }
    }.trim()

    fun isAndroidGradleReady(files: List<ProjectFile>): Boolean {
        val paths = files.mapNotNull { CodeValidator.sanitizeRelativePath(it.path) }
        val hasManifest = paths.any { it.endsWith("AndroidManifest.xml", ignoreCase = true) }
        val hasKotlin = paths.any { it.endsWith(".kt", ignoreCase = true) }
        return hasManifest && hasKotlin
    }

    /**
     * Posts a secret-redacted project bundle JSON to the user's configured HTTPS deploy endpoint.
     * Reports DEPLOYED only when the server responds with HTTP 2xx AND returns a valid HTTPS/HTTP URL.
     */
    suspend fun deployToWebhook(
        endpointUrl: String,
        project: Project,
        files: List<ProjectFile>,
        envKeys: List<EnvKeyMetadata>,
        secretValuesToRedact: List<String>,
        client: OkHttpClient = defaultClient
    ): Result<PublishState> = withContext(Dispatchers.IO) {
        val validUrl = validateWebhookUrl(endpointUrl).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        if (files.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Generate project files before publishing."))
        }

        val excludedNames = setOf(".env", ".env.local", ".env.production", "debug.keystore", "credentials.json")
        val filesJson = JSONArray()
        files.forEach { file ->
            val cleanPath = CodeValidator.sanitizeRelativePath(file.path) ?: return@forEach
            val fileName = cleanPath.substringAfterLast('/').lowercase()
            if (fileName in excludedNames) return@forEach
            filesJson.put(
                JSONObject()
                    .put("path", cleanPath)
                    .put("language", file.language)
                    .put("content", redactSecrets(file.content, secretValuesToRedact))
            )
        }

        val envNamesJson = JSONArray()
        envKeys.forEach { envNamesJson.put(it.keyName) }

        val payload = JSONObject()
            .put("projectId", project.id)
            .put("projectName", project.name)
            .put("projectType", project.projectTypeEnum.wireValue)
            .put("framework", project.frameworkEnum.name)
            .put("versionNumber", project.versionNumber)
            .put("envKeysRequired", envNamesJson)
            .put("files", filesJson)

        val request = Request.Builder()
            .url(validUrl)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverMsg = parseErrorMessage(bodyText).ifBlank { response.message.ifBlank { "HTTP ${response.code}" } }
                    return@withContext Result.success(
                        PublishState(
                            status = PublishStatus.ERROR,
                            deployedUrl = null,
                            statusCode = response.code,
                            message = "Deploy endpoint returned HTTP ${response.code}: $serverMsg"
                        )
                    )
                }

                val returnedUrl = parseDeployedUrl(bodyText)
                if (returnedUrl != null) {
                    Result.success(
                        PublishState(
                            status = PublishStatus.DEPLOYED,
                            deployedUrl = returnedUrl,
                            statusCode = response.code,
                            message = "Published via configured endpoint (HTTP ${response.code}).",
                            deployedAtMs = System.currentTimeMillis()
                        )
                    )
                } else {
                    Result.success(
                        PublishState(
                            status = PublishStatus.ERROR,
                            deployedUrl = null,
                            statusCode = response.code,
                            message = "Endpoint accepted upload (HTTP ${response.code}) but did not return a live URL."
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseDeployedUrl(responseBody: String): String? {
        if (responseBody.isBlank()) return null
        return try {
            val json = JSONObject(responseBody)
            val candidates = listOf("url", "deployUrl", "deploymentUrl", "previewUrl", "liveUrl")
            candidates.firstNotNullOfOrNull { key ->
                json.optString(key).takeIf { isValidHttpUrl(it) }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseErrorMessage(responseBody: String): String {
        if (responseBody.isBlank()) return ""
        return try {
            val json = JSONObject(responseBody)
            json.optString("error").ifBlank { json.optString("message") }.take(140)
        } catch (_: Exception) {
            responseBody.trim().take(140)
        }
    }

    private fun isValidHttpUrl(raw: String): Boolean {
        return try {
            val uri = URI(raw.trim())
            (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private fun redactSecrets(content: String, secretValues: List<String>): String {
        var sanitized = content
        val allSecrets = buildList {
            addAll(secretValues)
            val envOrKey = com.example.data.ai.OpenRouterEnvConfig.envApiKey
            if (envOrKey.length >= 8) add(envOrKey)
        }
        allSecrets.forEach { secret ->
            if (secret.length >= 8 && sanitized.contains(secret)) {
                sanitized = sanitized.replace(secret, "REDACTED_SECRET_USE_ENV")
            }
        }
        return sanitized
    }

    fun recommendedExportLabel(project: Project?): String {
        return if (project?.projectTypeEnum == ProjectType.ANDROID) {
            "Export Android Project (.zip)"
        } else {
            "Download Website ZIP"
        }
    }
}
