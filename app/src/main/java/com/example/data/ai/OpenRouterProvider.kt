package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.ai.type.Schema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.pow

/**
 * Thrown when an AI provider fails due to invalid credentials, billing/payment issues,
 * or missing configuration. Must NOT be retried endlessly.
 */
class AiConfigurationException(
    message: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

/**
 * Thrown when an AI provider fails due to a transient rate limit, quota exhaustion,
 * timeout, server error (500/502/503/504), or outage. Eligible for automatic fallback.
 */
class AiTransientProviderException(
    message: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

/**
 * Reads OpenRouter configuration safely from BuildConfig (populated from AI Studio Secrets / .env).
 * Treats empty or placeholder values as unconfigured and never hardcodes credentials.
 */
object OpenRouterEnvConfig {
    const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"
    const val DEFAULT_MODEL = "meta-llama/llama-3.3-70b-instruct"

    private fun cleanValue(raw: String?): String = raw.orEmpty().trim()

    fun isPlaceholder(value: String): Boolean {
        val v = value.trim()
        return v.isEmpty() ||
            v.startsWith("YOUR_", ignoreCase = true) ||
            v.equals("MY_OPENROUTER_API_KEY", ignoreCase = true) ||
            v.equals("REPLACE_ME", ignoreCase = true)
    }

    /**
     * Rejects blank values, template placeholders, whitespace, and accidentally pasted URLs
     * (e.g. `https://openrouter.ai/api/v1`) from being sent as an OpenRouter model identifier.
     */
    fun isInvalidModelId(value: String): Boolean {
        val v = value.trim()
        return isPlaceholder(v) ||
            v.contains("://") ||
            v.startsWith("http:", ignoreCase = true) ||
            v.startsWith("https:", ignoreCase = true) ||
            v.any { it.isWhitespace() }
    }

    val envApiKey: String
        get() = try {
            val v = cleanValue(BuildConfig.OPENROUTER_API_KEY)
            if (isPlaceholder(v)) "" else v
        } catch (_: Throwable) {
            ""
        }

    val rawEnvModel: String
        get() = try {
            cleanValue(BuildConfig.OPENROUTER_MODEL)
        } catch (_: Throwable) {
            ""
        }

    val hasInvalidEnvModel: Boolean
        get() = rawEnvModel.isNotEmpty() && !isPlaceholder(rawEnvModel) && isInvalidModelId(rawEnvModel)

    val envModel: String
        get() {
            val v = rawEnvModel
            return if (isInvalidModelId(v)) DEFAULT_MODEL else v
        }

    val envBaseUrl: String
        get() = try {
            val v = cleanValue(BuildConfig.OPENROUTER_BASE_URL)
            if (isPlaceholder(v) || !v.contains("://")) DEFAULT_BASE_URL else v
        } catch (_: Throwable) {
            DEFAULT_BASE_URL
        }

    fun resolveChatCompletionsEndpoint(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_BASE_URL }
        return when {
            clean.endsWith("/chat/completions", ignoreCase = true) -> clean
            clean.endsWith("/api/v1", ignoreCase = true) -> "$clean/chat/completions"
            clean.endsWith("/v1", ignoreCase = true) -> "$clean/chat/completions"
            else -> "$clean/api/v1/chat/completions"
        }
    }
}

/**
 * Official OpenRouter Chat Completions streaming adapter (`POST /api/v1/chat/completions`).
 * Supports real SSE streaming (`stream: true`), exponential backoff for transient errors,
 * and immediate fail-fast handling for HTTP 401, 402, and 403.
 */
class OpenRouterProvider(
    private val apiKey: String?,
    private val modelName: String,
    private val baseUrl: String = OpenRouterEnvConfig.DEFAULT_BASE_URL,
    private val timeoutSeconds: Int = 60,
    private val maxRetries: Int = 2,
    private val httpClientOverride: OkHttpClient? = null,
    private val skipHostDnsValidation: Boolean = false
) : AiProvider {

    override val label: String
        get() = "OpenRouter • ${modelName.ifBlank { OpenRouterEnvConfig.DEFAULT_MODEL }}"

    private val client: OkHttpClient by lazy {
        httpClientOverride ?: run {
            val timeout = timeoutSeconds.coerceIn(15, 120).toLong()
            OkHttpClient.Builder()
                .connectTimeout(timeout, TimeUnit.SECONDS)
                .readTimeout(timeout, TimeUnit.SECONDS)
                .writeTimeout(timeout, TimeUnit.SECONDS)
                .build()
        }
    }

    private fun validateEndpoint(rawUrl: String): String {
        val endpoint = OpenRouterEnvConfig.resolveChatCompletionsEndpoint(rawUrl)
        val uri = URI(endpoint)
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (!skipHostDnsValidation) {
            require(scheme == "https") {
                "OpenRouter Base URL must use HTTPS for security."
            }
            val host = uri.host?.lowercase()
                ?: throw AiConfigurationException("Invalid OpenRouter Base URL: missing host.")
            if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "169.254.169.254") {
                throw AiConfigurationException("Private or loopback addresses are not allowed for OpenRouter.")
            }
            try {
                InetAddress.getAllByName(host).forEach { addr ->
                    if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress) {
                        throw AiConfigurationException("Private network host addresses are blocked for OpenRouter.")
                    }
                }
            } catch (e: AiConfigurationException) {
                throw e
            } catch (_: Exception) {
                // DNS issues surface during request execution as transient network errors
            }
        }
        return endpoint
    }

    override suspend fun generateTextStream(
        systemPrompt: String,
        userPrompt: String,
        images: List<Bitmap>,
        maxOutputTokens: Int,
        onResetStream: () -> Unit,
        onChunk: (String) -> Unit
    ): AiStreamResult = executeRequest(
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
        maxOutputTokens = maxOutputTokens,
        stream = true,
        onResetStream = onResetStream,
        onChunk = onChunk
    )

    override suspend fun generateStructuredJson(
        systemPrompt: String,
        userPrompt: String,
        schema: Schema,
        images: List<Bitmap>,
        maxOutputTokens: Int
    ): AiStreamResult {
        val strictPrompt = "$userPrompt\n\nReturn ONLY raw valid JSON matching the requested schema with no markdown code fences or commentary."
        return executeRequest(
            systemPrompt = systemPrompt,
            userPrompt = strictPrompt,
            maxOutputTokens = maxOutputTokens,
            stream = true,
            onResetStream = {},
            onChunk = {}
        )
    }

    private suspend fun executeRequest(
        systemPrompt: String,
        userPrompt: String,
        maxOutputTokens: Int,
        stream: Boolean,
        onResetStream: () -> Unit = {},
        onChunk: (String) -> Unit
    ): AiStreamResult = withContext(Dispatchers.IO) {
        val key = apiKey.orEmpty().trim()
        if (OpenRouterEnvConfig.isPlaceholder(key)) {
            throw AiConfigurationException(
                "OPENROUTER_API_KEY is not configured. Add it in AI Studio Secrets or the Backup Provider settings."
            )
        }
        val resolvedModel = modelName.trim().ifBlank { OpenRouterEnvConfig.DEFAULT_MODEL }
        val endpoint = validateEndpoint(baseUrl)

        val messagesArray = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        val payload = JSONObject().apply {
            put("model", resolvedModel)
            put("messages", messagesArray)
            put("max_tokens", maxOutputTokens.coerceIn(128, 16384))
            put("stream", stream)
        }

        val request = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .header("Accept", if (stream) "text/event-stream, application/json" else "application/json")
            .header("HTTP-Referer", "https://abhi-ai-builder.app")
            .header("X-Title", "ABHI AI BUILDER")
            .build()

        val retries = maxRetries.coerceIn(0, 3)
        var lastError: Exception? = null
        val startMs = System.currentTimeMillis()

        for (attempt in 0..retries) {
            currentCoroutineContext().ensureActive()
            if (attempt > 0) onResetStream()
            try {
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    val contentType = response.header("Content-Type").orEmpty().lowercase()

                    if (!response.isSuccessful) {
                        val rawError = response.body?.string().orEmpty()
                        val detail = extractErrorMessage(rawError).ifBlank { response.message }
                        when (code) {
                            401 -> throw AiConfigurationException(
                                "OpenRouter HTTP 401 (Unauthorized): Invalid OPENROUTER_API_KEY. $detail",
                                httpStatus = 401
                            )
                            402 -> throw AiConfigurationException(
                                "OpenRouter HTTP 402 (Payment Required): Insufficient OpenRouter credits. $detail",
                                httpStatus = 402
                            )
                            403 -> throw AiConfigurationException(
                                "OpenRouter HTTP 403 (Forbidden): Access denied for model '$resolvedModel'. $detail",
                                httpStatus = 403
                            )
                            429, 500, 502, 503, 504 -> {
                                val err = AiTransientProviderException(
                                    "OpenRouter HTTP $code: $detail",
                                    httpStatus = code
                                )
                                if (attempt < retries) {
                                    lastError = err
                                    val backoffMs = (600L * 2.0.pow(attempt.toDouble())).toLong().coerceAtMost(4000L)
                                    Log.w(TAG, "OpenRouter transient HTTP $code; retry ${attempt + 1}/$retries in ${backoffMs}ms")
                                    delay(backoffMs)
                                    return@use
                                }
                                throw err
                            }
                            else -> throw IllegalStateException("OpenRouter HTTP $code: $detail")
                        }
                    }

                    val body = response.body
                        ?: throw AiTransientProviderException("OpenRouter returned an empty HTTP body.")

                    val collected = StringBuilder()
                    if (contentType.contains("text/event-stream") || stream) {
                        val rawFirstBuffer = StringBuilder()
                        var sawSseLine = false
                        BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null) {
                                currentCoroutineContext().ensureActive()
                                val trimmed = line.trim()
                                if (trimmed.startsWith("data:")) {
                                    sawSseLine = true
                                    val dataPayload = trimmed.removePrefix("data:").trim()
                                    if (dataPayload == "[DONE]") {
                                        break
                                    }
                                    if (dataPayload.isNotEmpty()) {
                                        val delta = extractSseDelta(dataPayload)
                                        if (delta.isNotEmpty()) {
                                            collected.append(delta)
                                            onChunk(delta)
                                        }
                                    }
                                } else if (!trimmed.startsWith(":") && trimmed.isNotEmpty() && !sawSseLine) {
                                    rawFirstBuffer.appendLine(trimmed)
                                }
                                line = reader.readLine()
                            }
                        }
                        if (!sawSseLine && rawFirstBuffer.isNotBlank()) {
                            val fallbackText = extractJsonContent(rawFirstBuffer.toString())
                            if (fallbackText.isNotBlank()) {
                                collected.append(fallbackText)
                                onChunk(fallbackText)
                            }
                        }
                    } else {
                        val text = extractJsonContent(body.string())
                        if (text.isNotBlank()) {
                            collected.append(text)
                            onChunk(text)
                        }
                    }

                    val finalText = collected.toString()
                    if (finalText.isBlank()) {
                        throw AiTransientProviderException("OpenRouter returned no assistant content for model '$resolvedModel'.")
                    }

                    return@withContext AiStreamResult(
                        text = finalText,
                        providerLabel = label,
                        latencyMs = System.currentTimeMillis() - startMs
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiConfigurationException) {
                throw e
            } catch (e: AiTransientProviderException) {
                lastError = e
                if (attempt >= retries) throw e
            } catch (e: IOException) {
                val transient = AiTransientProviderException(
                    "OpenRouter network error: ${e.localizedMessage ?: "connection failed"}",
                    cause = e
                )
                lastError = transient
                if (attempt < retries) {
                    val backoffMs = (600L * 2.0.pow(attempt.toDouble())).toLong().coerceAtMost(4000L)
                    Log.w(TAG, "OpenRouter IO error; retry ${attempt + 1}/$retries in ${backoffMs}ms", e)
                    delay(backoffMs)
                } else {
                    throw transient
                }
            }
        }
        throw lastError ?: AiTransientProviderException("OpenRouter request failed after retries.")
    }

    private fun extractSseDelta(dataJson: String): String {
        return try {
            val json = JSONObject(dataJson)
            val errObj = json.optJSONObject("error")
            if (errObj != null) {
                val msg = errObj.optString("message", "OpenRouter stream error")
                val code = errObj.optInt("code", 0)
                if (code in listOf(401, 402, 403)) {
                    throw AiConfigurationException("OpenRouter HTTP $code: $msg", httpStatus = code)
                }
                throw AiTransientProviderException("OpenRouter stream error: $msg", httpStatus = code.takeIf { it > 0 })
            }
            val choices = json.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val first = choices.getJSONObject(0)
            val deltaObj = first.optJSONObject("delta")
            when {
                deltaObj != null && deltaObj.has("content") && !deltaObj.isNull("content") ->
                    deltaObj.optString("content")
                first.has("text") && !first.isNull("text") ->
                    first.optString("text")
                else -> first.optJSONObject("message")?.optString("content").orEmpty()
            }
        } catch (e: AiConfigurationException) {
            throw e
        } catch (e: AiTransientProviderException) {
            throw e
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractJsonContent(bodyText: String): String {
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
            ""
        }
    }

    private fun extractErrorMessage(bodyText: String): String {
        return try {
            val json = JSONObject(bodyText)
            val err = json.optJSONObject("error")
            err?.optString("message").orEmpty().ifBlank { bodyText.take(240) }
        } catch (_: Exception) {
            bodyText.take(240)
        }
    }

    companion object {
        private const val TAG = "OpenRouterProvider"
    }
}
