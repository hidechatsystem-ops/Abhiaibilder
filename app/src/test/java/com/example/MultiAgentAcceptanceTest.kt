package com.example

import android.graphics.Bitmap
import com.example.data.ai.AgentOrchestrator
import com.example.data.ai.AiProvider
import com.example.data.ai.AiStreamResult
import com.example.data.ai.FallbackAiProvider
import com.example.data.ai.ModelCapability
import com.example.data.ai.ModelCostTier
import com.example.data.ai.ModelProviderKind
import com.example.data.ai.ModelRegistry
import com.example.data.ai.MultiAgentSettings
import com.example.data.ai.MultiModelComparator
import com.example.data.ai.OpenRouterModelDiscovery
import com.example.data.ai.RequestClassifier
import com.example.data.ai.RequestComplexity
import com.example.data.ai.SpecialistRole
import com.example.data.ai.TraceMetaCodec
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.util.CodeValidator
import com.google.firebase.ai.type.Schema
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiAgentAcceptanceTest {

    private class FakeProvider(
        override val label: String,
        private val responder: (systemPrompt: String, userPrompt: String) -> String
    ) : AiProvider {
        val capturedPrompts = mutableListOf<String>()
        override suspend fun generateTextStream(
            systemPrompt: String,
            userPrompt: String,
            images: List<Bitmap>,
            maxOutputTokens: Int,
            onResetStream: () -> Unit,
            onChunk: (String) -> Unit
        ): AiStreamResult {
            capturedPrompts.add(userPrompt)
            val text = responder(systemPrompt, userPrompt)
            onChunk(text)
            return AiStreamResult(text = text, providerLabel = label, latencyMs = 12L)
        }

        override suspend fun generateStructuredJson(
            systemPrompt: String,
            userPrompt: String,
            schema: Schema,
            images: List<Bitmap>,
            maxOutputTokens: Int
        ): AiStreamResult = generateTextStream(systemPrompt, userPrompt, images, maxOutputTokens) {}
    }

    @Test
    fun test1_calculatorPromptClassifiedSimple() {
        val cls = RequestClassifier.classify("Create a modern calculator application.")
        assertEquals(RequestComplexity.SIMPLE, cls.complexity)
        assertFalse(cls.needsExternalResearch)
        assertFalse(SpecialistRole.RESEARCH in cls.recommendedAgents)
    }

    @Test
    fun test2_notesPromptClassifiedSimple() {
        val cls = RequestClassifier.classify("Create a complete notes application.")
        assertEquals(RequestComplexity.SIMPLE, cls.complexity)
        assertFalse(cls.needsExternalResearch)
    }

    @Test
    fun test3_realtimeChatClassifiedMediumWithResearchAndSpecialists() {
        val cls = RequestClassifier.classify("Create a real-time chat application.")
        assertEquals(RequestComplexity.MEDIUM, cls.complexity)
        assertTrue(cls.needsExternalResearch)
        assertTrue(SpecialistRole.RESEARCH in cls.recommendedAgents)
        assertTrue(SpecialistRole.DESIGN in cls.recommendedAgents)
        assertTrue(SpecialistRole.CODING in cls.recommendedAgents)
        assertTrue(SpecialistRole.REVIEW in cls.recommendedAgents)
        assertTrue(SpecialistRole.FINAL in cls.recommendedAgents)
    }

    @Test
    fun test4_responsiveDashboardClassifiedMedium() {
        val cls = RequestClassifier.classify("Create a responsive dashboard.")
        assertEquals(RequestComplexity.MEDIUM, cls.complexity)
        assertTrue(SpecialistRole.DESIGN in cls.recommendedAgents)
        assertTrue(SpecialistRole.REVIEW in cls.recommendedAgents)
    }

    @Test
    fun test5_firebaseAuthClassifiedAdvanced() {
        val cls = RequestClassifier.classify("Add Firebase authentication.")
        assertEquals(RequestComplexity.ADVANCED, cls.complexity)
        assertTrue(cls.needsExternalResearch)
        assertTrue(SpecialistRole.RESEARCH in cls.recommendedAgents)
        assertTrue(SpecialistRole.FINAL in cls.recommendedAgents)
    }

    @Test
    fun test6_multiModelCompareRequiresUserConfirmationAndScopedPrompt() = runTest {
        val settings = MultiAgentSettings(
            enableMultiModelCompare = true,
            compareModelIds = listOf("gemini-4-hydrogen", "openai/gpt-4o-mini")
        )
        val cls = RequestClassifier.classify(
            prompt = "Create a real-time chat application.",
            settings = settings,
            hasConfiguredOpenRouterKey = true
        )
        assertTrue(cls.requiresConfirmation)
        assertTrue(cls.confirmationReasons.any { it.contains("parallel", ignoreCase = true) })

        val modelA = FakeProvider("Gemini • gemini-4-hydrogen") { _, _ ->
            "Use clean modular HTML/JS with WebSocket adapter and strict XSS escaping."
        }
        val modelB = FakeProvider("OpenRouter • openai/gpt-4o-mini") { _, _ ->
            "Use client-side state with polling and minimal security validation."
        }
        val reviewer = FakeProvider("Gemini • review") { _, _ ->
            "WINNER: gemini-4-hydrogen\nREASON: Includes explicit XSS escaping and cleaner modular separation.\nCONFLICTS: Polling vs WebSocket and security rigor."
        }

        val comparator = MultiModelComparator()
        val report = comparator.compare(
            userPrompt = "Create a real-time chat application.",
            researchHint = "Sanitize all rendered message strings.",
            modelTargets = listOf(
                "gemini-4-hydrogen" to modelA,
                "openai/gpt-4o-mini" to modelB
            ),
            reviewerProvider = reviewer
        )

        assertEquals("gemini-4-hydrogen", report.winnerModelId)
        assertTrue(report.reviewNotes.contains("WebSocket", ignoreCase = true))
        assertFalse(modelA.capturedPrompts.first().contains("<<<PRIVATE_ATTACHMENTS_START>>>"))
        assertFalse(modelB.capturedPrompts.first().contains("<<<PRIVATE_ATTACHMENTS_START>>>"))
    }

    @Test
    fun test7_smartErrorDetectionDetectsBrokenBraceAndMaxRetriesBounded() {
        val brokenFiles = listOf(
            ProjectFile(path = "index.html", language = "html", content = "<!doctype html><html><body><script src=\"app.js\"></script></body></html>"),
            ProjectFile(path = "app.js", language = "javascript", content = "function broken() { console.log('oops');")
        )
        val issues = CodeValidator.validateProjectFiles(brokenFiles, ProjectFramework.HTML_JS)
        assertTrue(issues.any { it.severity == "ERROR" && it.filePath == "app.js" && it.message.contains("brace", ignoreCase = true) })
        assertTrue(AgentOrchestrator.MAX_RECOVERY_ATTEMPTS in 1..3)
    }

    @Test
    fun test8_privateAttachmentsStrippedFromBackupProviderByDefault() {
        val primary = FakeProvider("Gemini Primary") { _, _ -> "ok" }
        val backup = FakeProvider("OpenRouter Backup") { _, _ -> "ok" }
        val promptWithPrivate = """
            Build a dashboard.
            ${FallbackAiProvider.PRIVATE_ATTACHMENTS_START}
            - secret_spec.pdf: confidential revenue Q4
            ${FallbackAiProvider.PRIVATE_ATTACHMENTS_END}
            Use light mode.
        """.trimIndent()

        val blocked = FallbackAiProvider(primary, backup, allowSendingAttachmentsToBackup = false)
        val sanitized = blocked.sanitizePromptForBackup(promptWithPrivate)
        assertFalse(sanitized.contains("confidential revenue Q4"))
        assertTrue(sanitized.contains("withheld from backup provider"))
        assertTrue(sanitized.contains("Use light mode."))

        val allowed = FallbackAiProvider(primary, backup, allowSendingAttachmentsToBackup = true)
        assertTrue(allowed.sanitizePromptForBackup(promptWithPrivate).contains("confidential revenue Q4"))
    }

    @Test
    fun test9_openRouterModelDiscoveryParsesCapabilitiesAndCostTiers() = runTest {
        val jsonCatalog = """
            {
              "data": [
                {
                  "id": "openai/gpt-4o-mini",
                  "name": "GPT-4o mini",
                  "context_length": 128000,
                  "architecture": { "modality": "text+image->text" },
                  "supported_parameters": ["response_format"],
                  "pricing": { "prompt": "0.00000015" }
                },
                {
                  "id": "meta-llama/llama-3.3-70b-instruct",
                  "name": "Llama 3.3 70B",
                  "context_length": 131072,
                  "architecture": { "modality": "text->text" },
                  "supported_parameters": [],
                  "pricing": { "prompt": "0" }
                },
                {
                  "id": "anthropic/claude-3.5-sonnet",
                  "name": "Claude 3.5 Sonnet",
                  "context_length": 200000,
                  "architecture": { "modality": "text+image->text" },
                  "supported_parameters": [],
                  "pricing": { "prompt": "0.000003" }
                }
              ]
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonCatalog.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val discovery = OpenRouterModelDiscovery(httpClientOverride = client, skipHttpsValidation = true)
        val result = discovery.fetchModels(baseUrl = "https://openrouter.ai/api/v1", apiKey = "sk-or-test-key")
        assertTrue(result.isSuccess)
        val models = result.getOrThrow()
        assertEquals(3, models.size)

        val gpt = models.first { it.id == "openai/gpt-4o-mini" }
        assertEquals(ModelProviderKind.OPENAI, gpt.providerKind)
        assertTrue(ModelCapability.VISION in gpt.capabilities)
        assertTrue(ModelCapability.JSON_SCHEMA in gpt.capabilities)
        assertFalse(ModelCapability.WEB_SEARCH in gpt.capabilities)
        assertEquals(ModelCostTier.LOW, gpt.costTier)

        val llama = models.first { it.id == "meta-llama/llama-3.3-70b-instruct" }
        assertEquals(ModelProviderKind.META, llama.providerKind)
        assertFalse(ModelCapability.VISION in llama.capabilities)
        assertEquals(ModelCostTier.INCLUDED, llama.costTier)

        val merged = ModelRegistry.mergeWithDiscovered(models, openRouterConfigured = true)
        assertTrue(merged.any { it.id == "gemini-4-hydrogen" && it.supportsWebSearch })
    }

    @Test
    fun test10_traceMetaCodecRoundTripAndFirestoreSizeBound() {
        val longBody = "x".repeat(5000)
        val encoded = TraceMetaCodec.format(
            agentName = "Coding Agent",
            modelLabel = "Gemini • gemini-4-hydrogen",
            retryAttempt = 2,
            body = longBody
        )
        assertTrue(encoded.length <= 4000)
        val parsed = TraceMetaCodec.parse(encoded)
        assertEquals("Coding Agent", parsed.agentName)
        assertEquals("Gemini • gemini-4-hydrogen", parsed.modelLabel)
        assertEquals(2, parsed.retryAttempt)
        assertTrue(parsed.body.length > 3500)
    }
}
