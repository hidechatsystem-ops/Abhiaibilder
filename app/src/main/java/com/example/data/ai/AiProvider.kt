package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiProviderType
import com.example.data.model.CustomRouterConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import com.google.firebase.ai.type.Tool
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

data class GroundedCitation(
    val title: String,
    val url: String,
    val domain: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class GroundedAiResult(
    val text: String,
    val providerLabel: String,
    val latencyMs: Long,
    val citations: List<GroundedCitation> = emptyList(),
    val webSearchQueries: List<String> = emptyList(),
    val groundingUsed: Boolean = false,
    val groundingNote: String = ""
)

data class AiStreamResult(
    val text: String,
    val providerLabel: String,
    val latencyMs: Long,
    val usedFallback: Boolean = false,
    val fallbackReason: String? = null
)

interface AiProvider {
    val label: String
    suspend fun generateTextStream(
        systemPrompt: String,
        userPrompt: String,
        images: List<Bitmap> = emptyList(),
        maxOutputTokens: Int = 8192,
        onResetStream: () -> Unit = {},
        onChunk: (String) -> Unit
    ): AiStreamResult

    suspend fun generateStructuredJson(
        systemPrompt: String,
        userPrompt: String,
        schema: Schema,
        images: List<Bitmap> = emptyList(),
        maxOutputTokens: Int = 8192
    ): AiStreamResult

    suspend fun generateGroundedResearch(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048
    ): GroundedAiResult {
        val res = generateTextStream(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxOutputTokens = maxTokens,
            onResetStream = {},
            onChunk = {}
        )
        return GroundedAiResult(
            text = res.text,
            providerLabel = res.providerLabel,
            latencyMs = res.latencyMs,
            groundingUsed = false,
            groundingNote = "Web search grounding is not supported by ${res.providerLabel}; returned model analysis without external citations."
        )
    }
}

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|402|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests",
    "deadline exceeded", "timeout", "timed out", "bad gateway", "service unavailable",
    "internal server error", "provider outage"
)

internal fun isFallbackEligibleError(error: Throwable): Boolean {
    if (error is AiConfigurationException) return false
    if (error is AiTransientProviderException) return true
    if (error is RequestTimeoutException || error is QuotaExceededException || error is TimeoutCancellationException) {
        return true
    }
    if (error is java.io.IOException) return true
    val msg = error.message.orEmpty().lowercase()
    if ("app check" in msg || "invalid api key" in msg || "unauthorized" in msg || "forbidden" in msg || "payment required" in msg) {
        return false
    }
    if (NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) && !TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
        return false
    }
    return error is ServerException && (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }) ||
        TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
        TRANSIENT_PHRASES.any { it in msg }
}

/**
 * Default Firebase AI Logic provider using gemini-4-hydrogen (LOW) with automatic
 * split-timeout failover to gemini-3.5-flash-lite (MINIMAL). No API key required.
 */
class FirebaseGeminiProvider(
    private val preferredModelId: String = "gemini-4-hydrogen"
) : AiProvider {
    override val label: String = "Gemini • $preferredModelId"

    private fun thinkingLevelFor(modelId: String): ThinkingLevel =
        if (modelId == "gemini-3.5-flash-lite") ThinkingLevel.MINIMAL else ThinkingLevel.LOW

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
        schema: Schema? = null,
        maxTokens: Int = 8192
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = content { text(systemPrompt) },
        generationConfig = generationConfig {
            maxOutputTokens = maxTokens
            if (schema != null) {
                responseMimeType = "application/json"
                responseSchema = schema
            }
            thinkingConfig = thinkingConfig { thinkingLevel = level }
        }
    )

    private suspend fun <T> runWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        val useSingleModel = preferredModelId == "gemini-3.5-flash-lite"
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, preferredModelId) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (useSingleModel) throw AiTransientProviderException("Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms", cause = e)
            Log.w(TAG, "Primary Gemini model ($preferredModelId) timed out; trying flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                val msg = e.message.orEmpty()
                if (msg.contains("app check", ignoreCase = true) || msg.contains("403")) {
                    throw AiConfigurationException(
                        "Firebase App Check verification failed (separate from Google Sign-In). " +
                            "${com.example.AppCheckStatus.diagnosticSummary()} Detail: ${msg.take(200)}",
                        httpStatus = 403,
                        cause = e
                    )
                }
                if (NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                    throw AiConfigurationException("Gemini configuration/authentication error: $msg", cause = e)
                }
                throw e
            }
            if (useSingleModel) throw AiTransientProviderException("Gemini rate limit/server error: ${e.message}", cause = e)
            Log.w(TAG, "Primary Gemini model hit transient failure; trying flash-lite", e)
        }
        try {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "gemini-3.5-flash-lite") }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw AiTransientProviderException("Gemini models timed out.", cause = e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isTransientFailure(e)) {
                throw AiTransientProviderException("Gemini quota/outage: ${e.message}", cause = e)
            }
            throw e
        }
    }

    override suspend fun generateTextStream(
        systemPrompt: String,
        userPrompt: String,
        images: List<Bitmap>,
        maxOutputTokens: Int,
        onResetStream: () -> Unit,
        onChunk: (String) -> Unit
    ): AiStreamResult {
        val start = System.currentTimeMillis()
        val promptContent = content {
            images.take(3).forEach { image(it) }
            text(userPrompt)
        }
        val primary = buildModel(preferredModelId, thinkingLevelFor(preferredModelId), systemPrompt, null, maxOutputTokens)
        val fallback = buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemPrompt, null, maxOutputTokens)

        return runWithFailover(primary, fallback) { model, usedModel ->
            if (usedModel != preferredModelId) onResetStream()
            val sb = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onChunk(delta)
                }
            }
            AiStreamResult(
                text = sb.toString(),
                providerLabel = "Gemini • $usedModel",
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    override suspend fun generateStructuredJson(
        systemPrompt: String,
        userPrompt: String,
        schema: Schema,
        images: List<Bitmap>,
        maxOutputTokens: Int
    ): AiStreamResult {
        val start = System.currentTimeMillis()
        val promptContent = content {
            images.take(3).forEach { image(it) }
            text(userPrompt)
        }
        val primary = buildModel(preferredModelId, thinkingLevelFor(preferredModelId), systemPrompt, schema, maxOutputTokens)
        val fallback = buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemPrompt, schema, maxOutputTokens)

        return runWithFailover(primary, fallback) { model, usedModel ->
            val sb = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                }
            }
            AiStreamResult(
                text = sb.toString(),
                providerLabel = "Gemini • $usedModel",
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    override suspend fun generateGroundedResearch(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): GroundedAiResult {
        val start = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        return try {
            val groundedModel = Firebase.ai.generativeModel(
                modelName = preferredModelId,
                systemInstruction = content { text(systemPrompt) },
                tools = listOf(Tool.googleSearch()),
                generationConfig = generationConfig {
                    maxOutputTokens = maxTokens
                    thinkingConfig = thinkingConfig { thinkingLevel = thinkingLevelFor(preferredModelId) }
                }
            )
            val response = withTimeout(PRIMARY_TIMEOUT_MS) {
                groundedModel.generateContent(userPrompt)
            }
            val candidate = response.candidates.firstOrNull()
            val grounding = candidate?.groundingMetadata
            val webChunks = grounding?.groundingChunks
                ?.mapNotNull { it.web }
                ?.filter { !it.uri.isNullOrBlank() }
                .orEmpty()
                .distinctBy { it.uri }
                .map { web ->
                    val uri = web.uri.orEmpty()
                    GroundedCitation(
                        title = web.title?.takeIf { it.isNotBlank() } ?: web.domain?.takeIf { it.isNotBlank() } ?: uri,
                        url = uri,
                        domain = web.domain?.takeIf { it.isNotBlank() } ?: runCatching { URI(uri).host.orEmpty() }.getOrDefault(""),
                        timestampMs = now
                    )
                }
            val queries = grounding?.webSearchQueries.orEmpty().filter { it.isNotBlank() }
            val text = response.text.orEmpty()
            GroundedAiResult(
                text = text,
                providerLabel = "Gemini • $preferredModelId (Google Search)",
                latencyMs = System.currentTimeMillis() - start,
                citations = webChunks,
                webSearchQueries = queries,
                groundingUsed = webChunks.isNotEmpty() || queries.isNotEmpty(),
                groundingNote = if (webChunks.isNotEmpty()) {
                    "Grounded with ${webChunks.size} verified web source(s) via Google Search."
                } else {
                    "Google Search tool invoked; no external web citations were returned for this query."
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Google Search grounding unavailable; falling back to standard model research", e)
            val fallback = generateTextStream(
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxOutputTokens = maxTokens,
                onResetStream = {},
                onChunk = {}
            )
            GroundedAiResult(
                text = fallback.text,
                providerLabel = fallback.providerLabel,
                latencyMs = fallback.latencyMs,
                citations = emptyList(),
                webSearchQueries = emptyList(),
                groundingUsed = false,
                groundingNote = "Live Google Search grounding unavailable (${e.localizedMessage?.take(120) ?: "unsupported"}); returned model analysis without fabricated citations."
            )
        }
    }

    companion object {
        private const val TAG = "FirebaseGeminiProvider"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
    }
}

/**
 * Pluggable Custom API Router adapter supporting user-supplied HTTPS chat completion endpoints.
 * Endpoint URL, header name, auth scheme, model name, timeout, and retries are never hardcoded.
 */
class CustomRouterProvider(
    private val config: CustomRouterConfig,
    private val apiKey: String?
) : AiProvider {
    override val label: String
        get() = "Router • ${config.modelName.ifBlank { "default" }}"

    private val client by lazy {
        val timeout = config.timeoutSeconds.coerceIn(10, 120).toLong()
        OkHttpClient.Builder()
            .connectTimeout(timeout, TimeUnit.SECONDS)
            .readTimeout(timeout, TimeUnit.SECONDS)
            .writeTimeout(timeout, TimeUnit.SECONDS)
            .build()
    }

    private fun validateEndpointUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotBlank()) { "Custom API Router Base URL is not configured. Open API Settings to set it." }
        val uri = URI(trimmed)
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Custom API Router URL must use HTTPS for security."
        }
        val host = uri.host?.lowercase()
            ?: throw IllegalArgumentException("Invalid Custom API Router URL: missing host.")
        require(host != "localhost" && host != "127.0.0.1" && host != "::1" && host != "169.254.169.254") {
            "Private or loopback addresses are not allowed for the Custom API Router URL."
        }
        try {
            val addresses = InetAddress.getAllByName(host)
            addresses.forEach { addr ->
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress) {
                    throw IllegalArgumentException("Private or local network host addresses are blocked.")
                }
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            // DNS failures will surface cleanly on the HTTP call itself
        }
        return trimmed
    }

    override suspend fun generateTextStream(
        systemPrompt: String,
        userPrompt: String,
        images: List<Bitmap>,
        maxOutputTokens: Int,
        onResetStream: () -> Unit,
        onChunk: (String) -> Unit
    ): AiStreamResult = executeChatRequest(systemPrompt, userPrompt, maxOutputTokens, onChunk)

    override suspend fun generateStructuredJson(
        systemPrompt: String,
        userPrompt: String,
        schema: Schema,
        images: List<Bitmap>,
        maxOutputTokens: Int
    ): AiStreamResult {
        val strictPrompt = "$userPrompt\n\nReturn ONLY raw valid JSON with no markdown code fences or prose."
        return executeChatRequest(systemPrompt, strictPrompt, maxOutputTokens) {}
    }

    private suspend fun executeChatRequest(
        systemPrompt: String,
        userPrompt: String,
        maxOutputTokens: Int,
        onChunk: (String) -> Unit
    ): AiStreamResult = withContext(Dispatchers.IO) {
        val endpoint = validateEndpointUrl(config.baseUrl)
        val model = config.modelName.trim().ifBlank {
            throw IllegalArgumentException("Model name is required in Custom API Router settings.")
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("max_tokens", maxOutputTokens.coerceIn(256, 16384))
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userPrompt))
                }
            )
            put("stream", false)
        }

        val requestBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")

        val headerName = config.authHeaderName.trim().ifBlank { "Authorization" }
        val scheme = config.authScheme.trim()
        if (!apiKey.isNullOrBlank()) {
            val headerVal = if (scheme.isNotBlank()) "$scheme $apiKey" else apiKey
            requestBuilder.header(headerName, headerVal)
        }

        val request = requestBuilder.build()
        val retries = config.maxRetries.coerceIn(0, 3)
        var lastException: Exception? = null
        val start = System.currentTimeMillis()

        for (attempt in 0..retries) {
            currentCoroutineContext().ensureActive()
            try {
                client.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val safeErr = bodyText.take(280).ifBlank { response.message }
                        val err = IllegalStateException("Router HTTP ${response.code}: $safeErr")
                        if (response.code in listOf(429, 502, 503, 504) && attempt < retries) {
                            lastException = err
                            delay(600L * (attempt + 1))
                            return@use
                        }
                        throw err
                    }
                    val extracted = extractAssistantText(bodyText)
                    if (extracted.isBlank()) {
                        throw IllegalStateException("Custom API Router returned an empty response body.")
                    }
                    onChunk(extracted)
                    return@withContext AiStreamResult(
                        text = extracted,
                        providerLabel = label,
                        latencyMs = System.currentTimeMillis() - start
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastException = e
                if (attempt >= retries) throw e
                delay(600L * (attempt + 1))
            }
        }
        throw lastException ?: IllegalStateException("Custom API Router request failed.")
    }

    private fun extractAssistantText(bodyText: String): String {
        return try {
            val json = JSONObject(bodyText)
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val first = choices.getJSONObject(0)
                first.optJSONObject("message")?.optString("content")
                    ?: first.optString("text")
            } else {
                json.optString("text")
                    .ifBlank { json.optString("output_text") }
                    .ifBlank { json.optString("content") }
            }
        } catch (_: Exception) {
            bodyText
        }
    }
}

/**
 * Orchestrates PRIMARY (Gemini) -> SECONDARY (OpenRouter) automatic fallback.
 * - Detects genuine quota exhaustion, rate limits (429), timeouts, HTTP 500/502/503/504, and outages.
 * - Never endlessly retries authentication/billing/configuration errors (401/402/403).
 * - Preserves full prompt, system instruction, and context on switch.
 * - Resets partial streamed output before OpenRouter streams to prevent duplicate text.
 */
class FallbackAiProvider(
    private val primary: AiProvider,
    private val backup: AiProvider?,
    private val allowSendingAttachmentsToBackup: Boolean = false,
    private val onFallbackTriggered: (fromLabel: String, toLabel: String, reason: String) -> Unit = { _, _, _ -> }
) : AiProvider {

    override val label: String
        get() = if (backup != null) "${primary.label} (Backup: ${backup.label})" else primary.label

    internal fun sanitizePromptForBackup(userPrompt: String): String {
        if (allowSendingAttachmentsToBackup) return userPrompt
        val startIdx = userPrompt.indexOf(PRIVATE_ATTACHMENTS_START)
        if (startIdx < 0) return userPrompt
        val endIdx = userPrompt.indexOf(PRIVATE_ATTACHMENTS_END, startIdx)
        val sanitizedNote = "\n[Private user attachments withheld from backup provider by privacy settings.]\n"
        return if (endIdx >= 0) {
            userPrompt.substring(0, startIdx) + sanitizedNote + userPrompt.substring(endIdx + PRIVATE_ATTACHMENTS_END.length)
        } else {
            userPrompt.substring(0, startIdx) + sanitizedNote
        }
    }

    override suspend fun generateTextStream(
        systemPrompt: String,
        userPrompt: String,
        images: List<Bitmap>,
        maxOutputTokens: Int,
        onResetStream: () -> Unit,
        onChunk: (String) -> Unit
    ): AiStreamResult {
        var primaryEmittedChunks = false
        val primaryError: Throwable = try {
            return primary.generateTextStream(
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                images = images,
                maxOutputTokens = maxOutputTokens,
                onResetStream = {
                    primaryEmittedChunks = false
                    onResetStream()
                },
                onChunk = { delta ->
                    primaryEmittedChunks = true
                    onChunk(delta)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }

        val secondary = backup ?: throw primaryError
        if (!isFallbackEligibleError(primaryError)) {
            throw primaryError
        }

        val reason = primaryError.localizedMessage?.take(180) ?: "Primary provider unavailable"
        Log.w(TAG, "Primary failed ($reason). Switching cleanly to backup ${secondary.label}.")
        if (primaryEmittedChunks) {
            // Clear partial primary stream so backup never produces duplicated content
            onResetStream()
        }
        onFallbackTriggered(primary.label, secondary.label, reason)

        val backupResult = secondary.generateTextStream(
            systemPrompt = systemPrompt,
            userPrompt = sanitizePromptForBackup(userPrompt),
            images = if (allowSendingAttachmentsToBackup) images else emptyList(),
            maxOutputTokens = maxOutputTokens,
            onResetStream = onResetStream,
            onChunk = onChunk
        )
        return backupResult.copy(usedFallback = true, fallbackReason = reason)
    }

    override suspend fun generateStructuredJson(
        systemPrompt: String,
        userPrompt: String,
        schema: Schema,
        images: List<Bitmap>,
        maxOutputTokens: Int
    ): AiStreamResult {
        val primaryError: Throwable = try {
            return primary.generateStructuredJson(
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                schema = schema,
                images = images,
                maxOutputTokens = maxOutputTokens
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }

        val secondary = backup ?: throw primaryError
        if (!isFallbackEligibleError(primaryError)) {
            throw primaryError
        }

        val reason = primaryError.localizedMessage?.take(180) ?: "Primary provider unavailable"
        Log.w(TAG, "Primary JSON plan failed ($reason). Switching cleanly to backup ${secondary.label}.")
        onFallbackTriggered(primary.label, secondary.label, reason)

        val backupResult = secondary.generateStructuredJson(
            systemPrompt = systemPrompt,
            userPrompt = sanitizePromptForBackup(userPrompt),
            schema = schema,
            images = if (allowSendingAttachmentsToBackup) images else emptyList(),
            maxOutputTokens = maxOutputTokens
        )
        return backupResult.copy(usedFallback = true, fallbackReason = reason)
    }

    override suspend fun generateGroundedResearch(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): GroundedAiResult {
        return try {
            primary.generateGroundedResearch(systemPrompt, userPrompt, maxTokens)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val secondary = backup ?: throw e
            if (!isFallbackEligibleError(e)) throw e
            val reason = e.localizedMessage?.take(180) ?: "Primary provider unavailable"
            onFallbackTriggered(primary.label, secondary.label, reason)
            val res = secondary.generateGroundedResearch(systemPrompt, sanitizePromptForBackup(userPrompt), maxTokens)
            res.copy(groundingNote = "Fallback to ${secondary.label} ($reason). ${res.groundingNote}")
        }
    }

    companion object {
        private const val TAG = "FallbackAiProvider"
        const val PRIVATE_ATTACHMENTS_START = "<<<PRIVATE_ATTACHMENTS_START>>>"
        const val PRIVATE_ATTACHMENTS_END = "<<<PRIVATE_ATTACHMENTS_END>>>"
    }
}

object AiProviderFactory {
    fun resolveOpenRouterApiKey(vaultKey: String?): String? {
        val fromEnv = OpenRouterEnvConfig.envApiKey
        if (fromEnv.isNotBlank()) return fromEnv
        val fromVault = vaultKey.orEmpty().trim()
        return fromVault.takeIf { !OpenRouterEnvConfig.isPlaceholder(it) }
    }

    fun resolveOpenRouterModel(config: CustomRouterConfig): String {
        val candidate = config.openRouterModelName.trim()
        return if (OpenRouterEnvConfig.isInvalidModelId(candidate)) {
            OpenRouterEnvConfig.envModel
        } else {
            candidate
        }
    }

    fun resolveOpenRouterBaseUrl(config: CustomRouterConfig): String {
        val candidate = config.openRouterBaseUrl.trim()
        return if (candidate.isBlank() || !candidate.contains("://")) {
            OpenRouterEnvConfig.envBaseUrl
        } else {
            candidate
        }
    }

    /**
     * Never routes chat or code generation into an unconfigured Custom API Router (empty Base URL).
     * Automatically resolves back to the configured Gemini Primary (+ OpenRouter backup) provider.
     */
    fun resolveEffectiveProviderType(config: CustomRouterConfig): AiProviderType {
        return if (config.providerType == AiProviderType.CUSTOM_ROUTER && config.baseUrl.isBlank()) {
            AiProviderType.FIREBASE_GEMINI
        } else {
            config.providerType
        }
    }

    fun createGeminiOnly(modelId: String): AiProvider =
        FirebaseGeminiProvider(preferredModelId = modelId.ifBlank { "gemini-4-hydrogen" })

    fun createOpenRouterOnly(config: CustomRouterConfig, vaultOpenRouterKey: String?): AiProvider =
        OpenRouterProvider(
            apiKey = resolveOpenRouterApiKey(vaultOpenRouterKey),
            modelName = resolveOpenRouterModel(config),
            baseUrl = resolveOpenRouterBaseUrl(config),
            timeoutSeconds = config.timeoutSeconds.coerceIn(20, 120),
            maxRetries = config.maxRetries.coerceIn(0, 2)
        )

    fun createCustomRouterOnly(config: CustomRouterConfig, routerApiKey: String?): AiProvider =
        CustomRouterProvider(config, routerApiKey)

    fun createForModelId(
        modelId: String,
        config: CustomRouterConfig,
        vaultOpenRouterKey: String?,
        allowSendingAttachmentsToBackup: Boolean = false,
        onFallbackTriggered: (String, String, String) -> Unit = { _, _, _ -> }
    ): AiProvider {
        val clean = modelId.trim()
        val kind = ModelRegistry.classifyProviderKind(clean)
        return if (kind == ModelProviderKind.GOOGLE_GEMINI && !clean.startsWith("google/")) {
            val primary = createGeminiOnly(clean)
            val orKey = resolveOpenRouterApiKey(vaultOpenRouterKey)
            val backup = if (!orKey.isNullOrBlank()) createOpenRouterOnly(config, vaultOpenRouterKey) else null
            FallbackAiProvider(
                primary = primary,
                backup = backup,
                allowSendingAttachmentsToBackup = allowSendingAttachmentsToBackup,
                onFallbackTriggered = onFallbackTriggered
            )
        } else {
            OpenRouterProvider(
                apiKey = resolveOpenRouterApiKey(vaultOpenRouterKey),
                modelName = if (OpenRouterEnvConfig.isInvalidModelId(clean)) resolveOpenRouterModel(config) else clean,
                baseUrl = resolveOpenRouterBaseUrl(config),
                timeoutSeconds = config.timeoutSeconds.coerceIn(20, 120),
                maxRetries = config.maxRetries.coerceIn(0, 2)
            )
        }
    }

    fun create(
        config: CustomRouterConfig,
        routerApiKey: String?,
        vaultOpenRouterKey: String? = null,
        allowSendingAttachmentsToBackup: Boolean = false,
        onFallbackTriggered: (String, String, String) -> Unit = { _, _, _ -> }
    ): AiProvider {
        return when (resolveEffectiveProviderType(config)) {
            AiProviderType.FIREBASE_GEMINI -> {
                val primary = createGeminiOnly(config.geminiModelName)
                val openRouterKey = resolveOpenRouterApiKey(vaultOpenRouterKey)
                val backup = if (!openRouterKey.isNullOrBlank()) {
                    createOpenRouterOnly(config, vaultOpenRouterKey)
                } else null
                FallbackAiProvider(
                    primary = primary,
                    backup = backup,
                    allowSendingAttachmentsToBackup = allowSendingAttachmentsToBackup,
                    onFallbackTriggered = onFallbackTriggered
                )
            }
            AiProviderType.OPENROUTER -> createOpenRouterOnly(config, vaultOpenRouterKey)
            AiProviderType.CUSTOM_ROUTER -> CustomRouterProvider(config, routerApiKey)
        }
    }
}
