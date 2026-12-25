package com.example

import com.example.data.ai.AiProviderFactory
import com.example.data.ai.FallbackAiProvider
import com.example.data.ai.OpenRouterEnvConfig
import com.example.data.model.AiProviderType
import com.example.data.model.CustomRouterConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RouterAutoHealTest {

    @Test
    fun isInvalidModelId_rejectsBlankPlaceholderUrlsAndWhitespace() {
        assertTrue(OpenRouterEnvConfig.isInvalidModelId(""))
        assertTrue(OpenRouterEnvConfig.isInvalidModelId("   "))
        assertTrue(OpenRouterEnvConfig.isInvalidModelId("YOUR_MODEL"))
        assertTrue(OpenRouterEnvConfig.isInvalidModelId("REPLACE_ME"))
        assertTrue(OpenRouterEnvConfig.isInvalidModelId("https://openrouter.ai/api/v1"))
        assertTrue(OpenRouterEnvConfig.isInvalidModelId("http://example.com/model"))
        assertTrue(OpenRouterEnvConfig.isInvalidModelId("bad model id"))

        assertFalse(OpenRouterEnvConfig.isInvalidModelId("meta-llama/llama-3.3-70b-instruct"))
        assertFalse(OpenRouterEnvConfig.isInvalidModelId("anthropic/claude-3.5-sonnet"))
        assertFalse(OpenRouterEnvConfig.isInvalidModelId("google/gemini-2.5-flash"))
    }

    @Test
    fun resolveOpenRouterModel_neverReturnsUrlOrBlank() {
        val pastedUrlConfig = CustomRouterConfig(
            openRouterModelName = "https://openrouter.ai/api/v1"
        )
        val resolved = AiProviderFactory.resolveOpenRouterModel(pastedUrlConfig)
        assertFalse("Resolved model must never be a URL: $resolved", resolved.contains("://"))
        assertFalse("Resolved model must not be blank", resolved.isBlank())
        assertEquals(OpenRouterEnvConfig.envModel, resolved)
        assertFalse(OpenRouterEnvConfig.isInvalidModelId(OpenRouterEnvConfig.envModel))

        val validConfig = CustomRouterConfig(
            openRouterModelName = "anthropic/claude-3.5-sonnet"
        )
        assertEquals(
            "anthropic/claude-3.5-sonnet",
            AiProviderFactory.resolveOpenRouterModel(validConfig)
        )
    }

    @Test
    fun resolveEffectiveProviderType_autoHealsUnconfiguredCustomRouter() {
        val blankCustom = CustomRouterConfig(
            providerType = AiProviderType.CUSTOM_ROUTER,
            baseUrl = "   "
        )
        assertEquals(
            AiProviderType.FIREBASE_GEMINI,
            AiProviderFactory.resolveEffectiveProviderType(blankCustom)
        )

        val configuredCustom = CustomRouterConfig(
            providerType = AiProviderType.CUSTOM_ROUTER,
            baseUrl = "https://api.example.com/v1"
        )
        assertEquals(
            AiProviderType.CUSTOM_ROUTER,
            AiProviderFactory.resolveEffectiveProviderType(configuredCustom)
        )

        val openRouter = CustomRouterConfig(
            providerType = AiProviderType.OPENROUTER,
            baseUrl = ""
        )
        assertEquals(
            AiProviderType.OPENROUTER,
            AiProviderFactory.resolveEffectiveProviderType(openRouter)
        )
    }

    @Test
    fun create_withUnconfiguredCustomRouter_returnsFallbackProvider() {
        val config = CustomRouterConfig(
            providerType = AiProviderType.CUSTOM_ROUTER,
            baseUrl = "",
            modelName = "",
            openRouterModelName = "https://openrouter.ai/api/v1"
        )
        val provider = AiProviderFactory.create(
            config = config,
            routerApiKey = null,
            vaultOpenRouterKey = null
        )
        assertTrue(
            "Expected unconfigured CUSTOM_ROUTER to heal to FallbackAiProvider, got ${provider::class.java.simpleName}",
            provider is FallbackAiProvider
        )
    }

    @Test
    fun createCustomRouterOnly_withBlankBaseUrl_failsExplicitly() = runBlocking {
        val config = CustomRouterConfig(
            providerType = AiProviderType.CUSTOM_ROUTER,
            baseUrl = "",
            modelName = "custom-model"
        )
        val provider = AiProviderFactory.createCustomRouterOnly(config, routerApiKey = null)
        val failure = runCatching {
            provider.generateTextStream(
                systemPrompt = "You are a helpful assistant.",
                userPrompt = "Hi",
                onChunk = {}
            )
        }.exceptionOrNull()

        assertTrue("Expected an explicit failure for blank Custom Router Base URL", failure != null)
        assertTrue(
            "Unexpected error message: ${failure?.message}",
            failure?.message.orEmpty().contains("Custom API Router Base URL is not configured")
        )
    }
}
