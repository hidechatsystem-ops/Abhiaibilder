package com.example

import android.graphics.Bitmap
import com.example.data.ai.AiConfigurationException
import com.example.data.ai.AiProvider
import com.example.data.ai.AiStreamResult
import com.example.data.ai.AiTransientProviderException
import com.example.data.ai.FallbackAiProvider
import com.example.data.ai.OpenRouterEnvConfig
import com.example.data.ai.OpenRouterProvider
import com.example.data.ai.isFallbackEligibleError
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.util.ZipExporter
import com.google.firebase.ai.type.Schema
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiOpenRouterFallbackTest {

    @Test
    fun openRouterEndpointResolution_matchesOfficialApiV1Path() {
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenRouterEnvConfig.resolveChatCompletionsEndpoint("https://openrouter.ai/api/v1")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenRouterEnvConfig.resolveChatCompletionsEndpoint("https://openrouter.ai/api/v1/")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenRouterEnvConfig.resolveChatCompletionsEndpoint("https://openrouter.ai/api/v1/chat/completions")
        )
        assertEquals(
            "https://custom.router.test/api/v1/chat/completions",
            OpenRouterEnvConfig.resolveChatCompletionsEndpoint("https://custom.router.test")
        )
    }

    @Test
    fun openRouterPlaceholderDetection_ignoresEmptyAndTemplateValues() {
        assertTrue(OpenRouterEnvConfig.isPlaceholder(""))
        assertTrue(OpenRouterEnvConfig.isPlaceholder("YOUR_OPENROUTER_API_KEY"))
        assertTrue(OpenRouterEnvConfig.isPlaceholder("MY_OPENROUTER_API_KEY"))
        assertFalse(OpenRouterEnvConfig.isPlaceholder("sk-or-v1-realkeyformat"))
    }

    @Test
    fun openRouterProvider_streamsSseAndSendsOfficialRequestFormat() = runTest {
        var capturedUrl = ""
        var capturedAuth = ""
        var capturedContentType = ""
        var capturedBody = ""

        val sseBody = buildString {
            appendLine(": openrouter keepalive")
            appendLine("""data: {"choices":[{"delta":{"content":"Hello "}}]}""")
            appendLine("""data: {"choices":[{"delta":{"content":"from OpenRouter!"}}]}""")
            appendLine("data: [DONE]")
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedAuth = req.header("Authorization").orEmpty()
                capturedContentType = req.header("Content-Type").orEmpty()
                val buf = Buffer()
                req.body?.writeTo(buf)
                capturedBody = buf.readUtf8()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/event-stream")
                    .body(sseBody.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            })
            .build()

        val provider = OpenRouterProvider(
            apiKey = "sk-or-v1-unit-test-key",
            modelName = "meta-llama/llama-3.3-70b-instruct",
            baseUrl = "https://openrouter.ai/api/v1",
            maxRetries = 1,
            httpClientOverride = fakeClient,
            skipHostDnsValidation = true
        )

        val chunks = mutableListOf<String>()
        val result = provider.generateTextStream(
            systemPrompt = "You are a helpful coding agent.",
            userPrompt = "Say hello",
            maxOutputTokens = 256,
            onChunk = { chunks.add(it) }
        )

        assertEquals("https://openrouter.ai/api/v1/chat/completions", capturedUrl)
        assertEquals("Bearer sk-or-v1-unit-test-key", capturedAuth)
        assertTrue(capturedContentType.startsWith("application/json"))
        val json = JSONObject(capturedBody)
        assertEquals("meta-llama/llama-3.3-70b-instruct", json.getString("model"))
        assertTrue(json.getBoolean("stream"))
        assertEquals(2, json.getJSONArray("messages").length())
        assertEquals("Hello from OpenRouter!", result.text)
        assertEquals(listOf("Hello ", "from OpenRouter!"), chunks)
        assertTrue(result.providerLabel.contains("OpenRouter"))
    }

    @Test
    fun openRouterProvider_doesNotRetryAuthOrPaymentErrors401_402_403() = runTest {
        listOf(401, 402, 403).forEach { statusCode ->
            var attempts = 0
            val fakeClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    attempts++
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(statusCode)
                        .message("Error $statusCode")
                        .body("""{"error":{"message":"Status $statusCode error"}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()

            val provider = OpenRouterProvider(
                apiKey = "sk-or-v1-test",
                modelName = "meta-llama/llama-3.3-70b-instruct",
                maxRetries = 3,
                httpClientOverride = fakeClient,
                skipHostDnsValidation = true
            )

            var caught: Throwable? = null
            try {
                provider.generateTextStream("sys", "hi") {}
            } catch (e: Throwable) {
                caught = e
            }
            assertTrue("Expected AiConfigurationException for HTTP $statusCode", caught is AiConfigurationException)
            assertEquals("HTTP $statusCode must NOT be retried", 1, attempts)
            assertEquals(statusCode, (caught as AiConfigurationException).httpStatus)
        }
    }

    @Test
    fun openRouterProvider_retriesTransientErrorsWithBoundedBackoff() = runTest {
        listOf(429, 500, 502, 503).forEach { statusCode ->
            var attempts = 0
            val fakeClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    attempts++
                    if (attempts < 2) {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(statusCode)
                            .message("Transient $statusCode")
                            .body("""{"error":{"message":"Temporary $statusCode"}}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "text/event-stream")
                            .body("""data: {"choices":[{"delta":{"content":"Recovered"}}]}${"\n"}data: [DONE]${"\n"}""".toResponseBody("text/event-stream".toMediaType()))
                            .build()
                    }
                }
                .build()

            val provider = OpenRouterProvider(
                apiKey = "sk-or-v1-test",
                modelName = "meta-llama/llama-3.3-70b-instruct",
                maxRetries = 2,
                httpClientOverride = fakeClient,
                skipHostDnsValidation = true
            )

            val res = provider.generateTextStream("sys", "ping") {}
            assertEquals("Recovered", res.text)
            assertEquals(2, attempts)
        }
    }

    @Test
    fun fallbackProvider_switchesToOpenRouterOnMidStreamOutageWithoutDuplicates() = runTest {
        var receivedBackupSystem = ""
        var receivedBackupPrompt = ""
        var fallbackEvents = 0

        val failingPrimary = object : AiProvider {
            override val label = "Gemini • gemini-4-hydrogen"
            override suspend fun generateTextStream(
                systemPrompt: String,
                userPrompt: String,
                images: List<Bitmap>,
                maxOutputTokens: Int,
                onResetStream: () -> Unit,
                onChunk: (String) -> Unit
            ): AiStreamResult {
                onChunk("PARTIAL_PRIMARY_")
                throw AiTransientProviderException("Gemini HTTP 429 quota exceeded", httpStatus = 429)
            }

            override suspend fun generateStructuredJson(
                systemPrompt: String,
                userPrompt: String,
                schema: Schema,
                images: List<Bitmap>,
                maxOutputTokens: Int
            ): AiStreamResult {
                throw AiTransientProviderException("Gemini quota exhausted", httpStatus = 429)
            }
        }

        val healthyBackup = object : AiProvider {
            override val label = "OpenRouter • meta-llama/llama-3.3-70b-instruct"
            override suspend fun generateTextStream(
                systemPrompt: String,
                userPrompt: String,
                images: List<Bitmap>,
                maxOutputTokens: Int,
                onResetStream: () -> Unit,
                onChunk: (String) -> Unit
            ): AiStreamResult {
                receivedBackupSystem = systemPrompt
                receivedBackupPrompt = userPrompt
                onChunk("CLEAN_")
                onChunk("OPENROUTER_OUTPUT")
                return AiStreamResult(
                    text = "CLEAN_OPENROUTER_OUTPUT",
                    providerLabel = label,
                    latencyMs = 120L
                )
            }

            override suspend fun generateStructuredJson(
                systemPrompt: String,
                userPrompt: String,
                schema: Schema,
                images: List<Bitmap>,
                maxOutputTokens: Int
            ): AiStreamResult {
                return AiStreamResult("""{"projectName":"Demo"}""", label, 90L)
            }
        }

        val streamOutput = StringBuilder()
        var resetCount = 0
        val orchestrator = FallbackAiProvider(
            primary = failingPrimary,
            backup = healthyBackup,
            onFallbackTriggered = { _, _, _ -> fallbackEvents++ }
        )

        val result = orchestrator.generateTextStream(
            systemPrompt = "Preserve system context",
            userPrompt = "Preserve user context",
            onResetStream = {
                resetCount++
                streamOutput.clear()
            },
            onChunk = { streamOutput.append(it) }
        )

        assertTrue(result.usedFallback)
        assertEquals(1, fallbackEvents)
        assertEquals(1, resetCount)
        assertEquals("Preserve system context", receivedBackupSystem)
        assertEquals("Preserve user context", receivedBackupPrompt)
        assertEquals("CLEAN_OPENROUTER_OUTPUT", streamOutput.toString())
        assertEquals("OpenRouter • meta-llama/llama-3.3-70b-instruct", result.providerLabel)
        assertFalse(streamOutput.toString().contains("PARTIAL_PRIMARY_"))
    }

    @Test
    fun fallbackProvider_doesNotMaskConfigurationError401() = runTest {
        var backupCalled = false
        val badAuthPrimary = object : AiProvider {
            override val label = "Gemini • gemini-4-hydrogen"
            override suspend fun generateTextStream(
                systemPrompt: String,
                userPrompt: String,
                images: List<Bitmap>,
                maxOutputTokens: Int,
                onResetStream: () -> Unit,
                onChunk: (String) -> Unit
            ): AiStreamResult {
                throw AiConfigurationException("HTTP 401 Invalid API key", httpStatus = 401)
            }

            override suspend fun generateStructuredJson(
                systemPrompt: String,
                userPrompt: String,
                schema: Schema,
                images: List<Bitmap>,
                maxOutputTokens: Int
            ): AiStreamResult {
                throw AiConfigurationException("HTTP 403 Forbidden", httpStatus = 403)
            }
        }
        val backup = object : AiProvider {
            override val label = "OpenRouter • meta-llama/llama-3.3-70b-instruct"
            override suspend fun generateTextStream(
                systemPrompt: String,
                userPrompt: String,
                images: List<Bitmap>,
                maxOutputTokens: Int,
                onResetStream: () -> Unit,
                onChunk: (String) -> Unit
            ): AiStreamResult {
                backupCalled = true
                return AiStreamResult("should not run", label, 1L)
            }

            override suspend fun generateStructuredJson(
                systemPrompt: String,
                userPrompt: String,
                schema: Schema,
                images: List<Bitmap>,
                maxOutputTokens: Int
            ): AiStreamResult {
                backupCalled = true
                return AiStreamResult("{}", label, 1L)
            }
        }

        val provider = FallbackAiProvider(badAuthPrimary, backup)
        var thrown: Throwable? = null
        try {
            provider.generateTextStream("sys", "hi") {}
        } catch (e: Throwable) {
            thrown = e
        }
        assertTrue(thrown is AiConfigurationException)
        assertFalse(backupCalled)
        assertFalse(isFallbackEligibleError(AiConfigurationException("401", 401)))
    }

    @Test
    fun zipExporter_redactsOpenRouterCredentials() = runTest {
        val secretKey = "sk-or-v1-secret-must-never-export"
        val files = listOf(
            ProjectFile(path = "app.js", language = "javascript", content = "const k = '$secretKey';"),
            ProjectFile(path = ".env", language = "env", content = "OPENROUTER_API_KEY=$secretKey")
        )
        val out = ByteArrayOutputStream()
        val res = ZipExporter.exportProjectZip(
            outputStream = out,
            project = Project(id = "p1", name = "DualAI", framework = ProjectFramework.HTML_JS.name),
            files = files,
            envKeys = emptyList(),
            secretValuesToRedact = listOf(secretKey),
            onProgress = { _, _ -> }
        )
        assertTrue(res.isSuccess)
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = zis.readBytes().toString(Charsets.UTF_8)
                e = zis.nextEntry
            }
        }
        assertFalse(entries.containsKey(".env"))
        assertFalse(entries["app.js"]?.contains(secretKey) == true)
        assertTrue(entries["app.js"]?.contains("REDACTED_SECRET_USE_ENV") == true)
    }
}
