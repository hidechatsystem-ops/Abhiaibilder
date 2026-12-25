package com.example.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

enum class ModelCapability(val label: String) {
    VISION("Vision"),
    JSON_SCHEMA("JSON"),
    WEB_SEARCH("Search"),
    CODE_EXECUTION("Code"),
    STREAMING("Stream")
}

enum class ModelProviderKind(val label: String) {
    GOOGLE_GEMINI("Google Gemini"),
    OPENAI("OpenAI API"),
    META("Meta (via API)"),
    ANTHROPIC("Anthropic (via API)"),
    OPENROUTER_CUSTOM("OpenRouter")
}

enum class SpecialistRole(val label: String, val badge: String, val shortHint: String) {
    MASTER("ABHI Master Agent", "MASTER", "Central orchestrator & prompt analyzer"),
    RESEARCH("Research Agent", "RESEARCH", "Docs, trade-offs & grounded web search"),
    DESIGN("UI/UX Design Agent", "DESIGN", "Light-mode screens, layout & motion"),
    CODING("Coding Agent", "CODING", "Multi-file source code & targeted fixes"),
    REVIEW("Review & Test Agent", "REVIEW", "Static checks, bugs & security audit"),
    FINAL("Master Final Agent", "FINAL", "Conflict resolution & final approval")
}

enum class ModelCostTier(val label: String, val relativeWeight: Int) {
    INCLUDED("Included (App Check)", 0),
    LOW("Low Cost", 1),
    MEDIUM("Standard Cost", 2),
    HIGH("High Cost", 4)
}

data class RegisteredModel(
    val id: String,
    val displayName: String,
    val providerKind: ModelProviderKind,
    val capabilities: Set<ModelCapability>,
    val costTier: ModelCostTier,
    val contextLength: Int = 128_000,
    val isDiscovered: Boolean = false,
    val available: Boolean = true,
    val note: String = ""
) {
    val supportsVision: Boolean get() = ModelCapability.VISION in capabilities
    val supportsWebSearch: Boolean get() = ModelCapability.WEB_SEARCH in capabilities
    val supportsJson: Boolean get() = ModelCapability.JSON_SCHEMA in capabilities
    val isViaOpenRouter: Boolean get() = providerKind != ModelProviderKind.GOOGLE_GEMINI
}

data class MultiAgentSettings(
    val enableGoogleSearchGrounding: Boolean = true,
    val enableMultiModelCompare: Boolean = false,
    val compareModelIds: List<String> = listOf("gemini-4-hydrogen", "openai/gpt-4o-mini"),
    val roleModelOverrides: Map<SpecialistRole, String> = emptyMap(),
    val maxRequestsPerRun: Int = 12,
    val allowSendingFilesToBackupProviders: Boolean = false
)

object ModelRegistry {
    /**
     * Curated authorized models exposed through official APIs only:
     * - Google Gemini via Firebase AI Logic + App Check (no API key)
     * - OpenAI, Meta, Anthropic, and compatible models via OpenRouter authorized API gateway
     * Never accesses private consumer ChatGPT or Meta AI apps.
     */
    val builtInModels: List<RegisteredModel> = listOf(
        RegisteredModel(
            id = "gemini-4-hydrogen",
            displayName = "Gemini 4 Hydrogen",
            providerKind = ModelProviderKind.GOOGLE_GEMINI,
            capabilities = setOf(
                ModelCapability.VISION,
                ModelCapability.JSON_SCHEMA,
                ModelCapability.WEB_SEARCH,
                ModelCapability.STREAMING
            ),
            costTier = ModelCostTier.INCLUDED,
            contextLength = 1_000_000,
            note = "Primary balanced orchestrator & coder • LOW thinking"
        ),
        RegisteredModel(
            id = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            providerKind = ModelProviderKind.GOOGLE_GEMINI,
            capabilities = setOf(
                ModelCapability.VISION,
                ModelCapability.JSON_SCHEMA,
                ModelCapability.WEB_SEARCH,
                ModelCapability.STREAMING
            ),
            costTier = ModelCostTier.INCLUDED,
            contextLength = 1_000_000,
            note = "Strong code synthesis & architecture • LOW thinking"
        ),
        RegisteredModel(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            providerKind = ModelProviderKind.GOOGLE_GEMINI,
            capabilities = setOf(
                ModelCapability.VISION,
                ModelCapability.JSON_SCHEMA,
                ModelCapability.STREAMING
            ),
            costTier = ModelCostTier.INCLUDED,
            contextLength = 256_000,
            note = "Ultra-fast low-latency failover • MINIMAL thinking"
        ),
        RegisteredModel(
            id = "openai/gpt-4o-mini",
            displayName = "OpenAI GPT-4o mini",
            providerKind = ModelProviderKind.OPENAI,
            capabilities = setOf(
                ModelCapability.VISION,
                ModelCapability.JSON_SCHEMA,
                ModelCapability.STREAMING
            ),
            costTier = ModelCostTier.LOW,
            contextLength = 128_000,
            note = "Authorized via OpenRouter API"
        ),
        RegisteredModel(
            id = "openai/gpt-4.1-mini",
            displayName = "OpenAI GPT-4.1 mini",
            providerKind = ModelProviderKind.OPENAI,
            capabilities = setOf(
                ModelCapability.VISION,
                ModelCapability.JSON_SCHEMA,
                ModelCapability.STREAMING
            ),
            costTier = ModelCostTier.MEDIUM,
            contextLength = 1_000_000,
            note = "Authorized via OpenRouter API"
        ),
        RegisteredModel(
            id = "anthropic/claude-3.5-sonnet",
            displayName = "Claude 3.5 Sonnet",
            providerKind = ModelProviderKind.ANTHROPIC,
            capabilities = setOf(
                ModelCapability.VISION,
                ModelCapability.STREAMING
            ),
            costTier = ModelCostTier.HIGH,
            contextLength = 200_000,
            note = "Authorized via OpenRouter API"
        ),
        RegisteredModel(
            id = "meta-llama/llama-3.3-70b-instruct",
            displayName = "Meta Llama 3.3 70B",
            providerKind = ModelProviderKind.META,
            capabilities = setOf(ModelCapability.STREAMING),
            costTier = ModelCostTier.LOW,
            contextLength = 131_072,
            note = "Authorized via OpenRouter API"
        )
    )

    fun mergeWithDiscovered(
        discovered: List<RegisteredModel>,
        openRouterConfigured: Boolean,
        customModelId: String? = null
    ): List<RegisteredModel> {
        val byId = LinkedHashMap<String, RegisteredModel>()
        builtInModels.forEach { model ->
            byId[model.id] = if (model.isViaOpenRouter) {
                model.copy(available = openRouterConfigured)
            } else {
                model
            }
        }
        discovered.forEach { model ->
            val existing = byId[model.id]
            byId[model.id] = if (existing != null) {
                existing.copy(
                    displayName = model.displayName.ifBlank { existing.displayName },
                    contextLength = model.contextLength.takeIf { it > 0 } ?: existing.contextLength,
                    isDiscovered = true,
                    available = openRouterConfigured
                )
            } else {
                model.copy(isDiscovered = true, available = openRouterConfigured)
            }
        }
        val cleanCustom = customModelId?.trim().orEmpty()
        if (cleanCustom.isNotBlank() && !byId.containsKey(cleanCustom)) {
            byId[cleanCustom] = RegisteredModel(
                id = cleanCustom,
                displayName = cleanCustom.substringAfterLast('/'),
                providerKind = classifyProviderKind(cleanCustom),
                capabilities = setOf(ModelCapability.STREAMING),
                costTier = ModelCostTier.LOW,
                isDiscovered = false,
                available = openRouterConfigured,
                note = "Configured OpenRouter model"
            )
        }
        return byId.values.toList()
    }

    fun resolveRoleModelId(
        role: SpecialistRole,
        settings: MultiAgentSettings,
        primaryGeminiModelId: String
    ): String {
        val override = settings.roleModelOverrides[role]?.trim()
        if (!override.isNullOrBlank()) return override
        return when (role) {
            SpecialistRole.MASTER, SpecialistRole.FINAL -> primaryGeminiModelId.ifBlank { "gemini-4-hydrogen" }
            SpecialistRole.RESEARCH -> if (settings.enableGoogleSearchGrounding) "gemini-4-hydrogen" else primaryGeminiModelId
            SpecialistRole.DESIGN -> primaryGeminiModelId.ifBlank { "gemini-4-hydrogen" }
            SpecialistRole.CODING -> primaryGeminiModelId.ifBlank { "gemini-4-hydrogen" }
            SpecialistRole.REVIEW -> "gemini-4-hydrogen"
        }
    }

    fun classifyProviderKind(modelId: String): ModelProviderKind {
        val lower = modelId.lowercase()
        return when {
            lower.startsWith("gemini-") || lower.startsWith("google/") -> ModelProviderKind.GOOGLE_GEMINI
            lower.startsWith("openai/") -> ModelProviderKind.OPENAI
            lower.startsWith("meta-llama/") || lower.startsWith("meta/") -> ModelProviderKind.META
            lower.startsWith("anthropic/") -> ModelProviderKind.ANTHROPIC
            else -> ModelProviderKind.OPENROUTER_CUSTOM
        }
    }

    fun parseOpenRouterModelsJson(bodyText: String): List<RegisteredModel> {
        val root = JSONObject(bodyText)
        val data = root.optJSONArray("data") ?: return emptyList()
        val parsed = mutableListOf<RegisteredModel>()
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (id.isBlank()) continue
            val name = obj.optString("name").trim().ifBlank { id }
            val contextLen = obj.optInt("context_length", 0)
            val arch = obj.optJSONObject("architecture")
            val modality = arch?.optString("modality").orEmpty().lowercase()
            val inputModalities = arch?.optJSONArray("input_modalities")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it).lowercase() }
            }.orEmpty()
            val caps = mutableSetOf(ModelCapability.STREAMING)
            if ("image" in modality || inputModalities.contains("image")) {
                caps.add(ModelCapability.VISION)
            }
            val supportedParams = obj.optJSONArray("supported_parameters")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it).lowercase() }
            }.orEmpty()
            if ("response_format" in supportedParams || "structured_outputs" in supportedParams) {
                caps.add(ModelCapability.JSON_SCHEMA)
            }

            val pricing = obj.optJSONObject("pricing")
            val promptCost = pricing?.optString("prompt")?.toDoubleOrNull() ?: -1.0
            val costTier = when {
                promptCost == 0.0 -> ModelCostTier.INCLUDED
                promptCost in 0.0..0.0000005 -> ModelCostTier.LOW
                promptCost in 0.0000005..0.000003 -> ModelCostTier.MEDIUM
                promptCost > 0.000003 -> ModelCostTier.HIGH
                else -> ModelCostTier.LOW
            }
            parsed.add(
                RegisteredModel(
                    id = id,
                    displayName = name,
                    providerKind = classifyProviderKind(id),
                    capabilities = caps,
                    costTier = costTier,
                    contextLength = if (contextLen > 0) contextLen else 32_000,
                    isDiscovered = true,
                    available = true,
                    note = "Discovered from OpenRouter catalog"
                )
            )
        }
        return parsed
            .sortedWith(
                compareBy<RegisteredModel>(
                    { it.providerKind.ordinal },
                    { it.costTier.relativeWeight },
                    { it.displayName.lowercase() }
                )
            )
            .take(60)
    }

    fun resolveModelsEndpoint(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/').ifBlank { OpenRouterEnvConfig.DEFAULT_BASE_URL }
        return when {
            clean.endsWith("/models", ignoreCase = true) -> clean
            clean.endsWith("/chat/completions", ignoreCase = true) ->
                clean.removeSuffix("/chat/completions") + "/models"
            clean.endsWith("/api/v1", ignoreCase = true) -> "$clean/models"
            clean.endsWith("/v1", ignoreCase = true) -> "$clean/models"
            else -> "$clean/api/v1/models"
        }
    }
}

class OpenRouterModelDiscovery(
    private val httpClientOverride: OkHttpClient? = null,
    private val skipHttpsValidation: Boolean = false
) {
    private val client: OkHttpClient by lazy {
        httpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchModels(
        baseUrl: String = OpenRouterEnvConfig.DEFAULT_BASE_URL,
        apiKey: String? = null
    ): Result<List<RegisteredModel>> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = ModelRegistry.resolveModelsEndpoint(baseUrl)
            if (!skipHttpsValidation) {
                val uri = URI(endpoint)
                require(uri.scheme.equals("https", ignoreCase = true)) {
                    "Model discovery endpoint must use HTTPS."
                }
            }
            val reqBuilder = Request.Builder()
                .url(endpoint)
                .get()
                .header("Accept", "application/json")
            val cleanKey = apiKey.orEmpty().trim()
            if (!OpenRouterEnvConfig.isPlaceholder(cleanKey)) {
                reqBuilder.header("Authorization", "Bearer $cleanKey")
            }
            client.newCall(reqBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("OpenRouter /models HTTP ${response.code}: ${body.take(180)}")
                }
                val models = ModelRegistry.parseOpenRouterModelsJson(body)
                if (models.isEmpty()) {
                    throw IllegalStateException("OpenRouter returned an empty model catalog.")
                }
                models
            }
        }
    }
}
