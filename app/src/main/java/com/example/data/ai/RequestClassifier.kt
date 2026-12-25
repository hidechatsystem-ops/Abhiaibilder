package com.example.data.ai

import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectType

enum class RequestComplexity(val label: String, val badge: String, val summary: String) {
    SIMPLE("Simple", "SIMPLE", "1 model + fast validation"),
    MEDIUM("Medium", "MEDIUM", "Research + Design + Coding + Review"),
    ADVANCED("Advanced", "ADVANCED", "Full multi-agent + grounded research")
}

data class ClassificationResult(
    val complexity: RequestComplexity,
    val reason: String,
    val needsExternalResearch: Boolean,
    val recommendedAgents: List<SpecialistRole>,
    val estimatedAiCalls: Int,
    val usesPaidThirdPartyModels: Boolean,
    val requiresConfirmation: Boolean,
    val confirmationReasons: List<String>,
    val targetFrameworkHint: ProjectFramework? = null
)

object RequestClassifier {
    private val simpleKeywords = listOf(
        "calculator", "clock", "timer", "stopwatch", "counter", "notes", "note app",
        "todo", "to-do", "checklist", "flashcard", "unit converter", "tip calculator",
        "simple ui", "landing page", "portfolio", "greeting", "button", "color change",
        "change color", "rename", "font size", "quote generator", "dice roller", "weather card"
    )

    private val advancedKeywords = listOf(
        "firebase", "authentication", "oauth", "google sign", "multi-module",
        "microservices", "payment", "stripe", "razorpay", "checkout", "real-time database",
        "firestore", "supabase", "graphql", "websocket", "webrtc", "encryption",
        "role-based", "admin panel", "rbac", "ai agent", "llm", "machine learning",
        "full-stack", "fullstack", "backend api", "ci/cd", "docker", "kubernetes",
        "postgres", "mongodb", "multi-user", "multiplayer", "sync across devices"
    )

    private val mediumKeywords = listOf(
        "chat", "whatsapp", "messaging", "dashboard", "analytics", "tracker", "expense",
        "e-commerce", "ecommerce", "store", "shop", "cart", "kanban", "crm", "blog",
        "social", "feed", "profile", "settings", "responsive", "calendar", "booking",
        "music player", "video player", "fitness", "workout", "recipe", "habit",
        "notifications", "search filter", "dark mode", "charts", "graph"
    )

    private val currentInfoKeywords = listOf(
        "latest", "current", "2025", "2026", "modern", "best practice", "official doc",
        "documentation", "firebase", "api", "sdk", "library", "version", "oauth",
        "flutter", "react", "next.js", "tailwind", "stripe", "razorpay", "supabase",
        "real-time", "realtime", "websocket"
    )

    fun classify(
        prompt: String,
        settings: MultiAgentSettings = MultiAgentSettings(),
        hasAttachments: Boolean = false,
        hasExistingFiles: Boolean = false,
        hasConfiguredOpenRouterKey: Boolean = false,
        selectedProjectType: ProjectType? = null
    ): ClassificationResult {
        val lower = prompt.lowercase().trim()

        val frameworkHint = when (selectedProjectType) {
            ProjectType.ANDROID -> ProjectFramework.ANDROID_COMPOSE
            ProjectType.WEB -> if ("react" in lower || "jsx" in lower || "tsx" in lower || "vite" in lower) {
                ProjectFramework.REACT_WEB
            } else {
                ProjectFramework.HTML_JS
            }
            null -> when {
                "kotlin" in lower || "jetpack compose" in lower || "android app" in lower -> ProjectFramework.ANDROID_COMPOSE
                "flutter" in lower || "dart" in lower -> ProjectFramework.FLUTTER_DART
                "react" in lower || "jsx" in lower || "tsx" in lower || "vite" in lower -> ProjectFramework.REACT_WEB
                "python" in lower || "fastapi" in lower || "flask" in lower || "django" in lower -> ProjectFramework.PYTHON_APP
                ("node" in lower || "express" in lower) && ("api" in lower || "server" in lower || "backend" in lower) -> ProjectFramework.NODE_API
                else -> null
            }
        }

        val advancedHits = advancedKeywords.filter { it in lower }
        val mediumHits = mediumKeywords.filter { it in lower }
        val simpleHits = simpleKeywords.filter { it in lower }
        val researchHits = currentInfoKeywords.filter { it in lower }

        val wordCount = lower.split(Regex("\\s+")).filter { it.isNotBlank() }.size

        val (complexity, reason) = when {
            advancedHits.isNotEmpty() || (mediumHits.size >= 3 && wordCount >= 18) -> {
                val top = (advancedHits + mediumHits).distinct().take(3).joinToString(", ")
                RequestComplexity.ADVANCED to "Detected advanced architecture requirements ($top)."
            }
            mediumHits.isNotEmpty() || (wordCount >= 22 && simpleHits.isEmpty()) -> {
                val top = mediumHits.distinct().take(3).joinToString(", ")
                val note = if (top.isNotBlank()) "Detected multi-feature app scope ($top)."
                else "Prompt describes a multi-screen or interactive workflow."
                RequestComplexity.MEDIUM to note
            }
            else -> {
                val top = simpleHits.firstOrNull() ?: "focused task"
                RequestComplexity.SIMPLE to "Lightweight request ($top) — using fast single-model flow."
            }
        }

        val needsResearch = when (complexity) {
            RequestComplexity.SIMPLE -> false
            RequestComplexity.MEDIUM -> settings.enableGoogleSearchGrounding && (researchHits.isNotEmpty() || !hasExistingFiles)
            RequestComplexity.ADVANCED -> true
        }

        val recommendedAgents = when (complexity) {
            RequestComplexity.SIMPLE -> listOf(
                SpecialistRole.MASTER,
                SpecialistRole.CODING,
                SpecialistRole.REVIEW
            )
            RequestComplexity.MEDIUM -> listOf(
                SpecialistRole.MASTER,
                SpecialistRole.RESEARCH,
                SpecialistRole.DESIGN,
                SpecialistRole.CODING,
                SpecialistRole.REVIEW,
                SpecialistRole.FINAL
            )
            RequestComplexity.ADVANCED -> listOf(
                SpecialistRole.MASTER,
                SpecialistRole.RESEARCH,
                SpecialistRole.DESIGN,
                SpecialistRole.CODING,
                SpecialistRole.REVIEW,
                SpecialistRole.FINAL
            )
        }

        val activeCompareModels = if (settings.enableMultiModelCompare && complexity != RequestComplexity.SIMPLE) {
            settings.compareModelIds.distinct().filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        val willCompare = activeCompareModels.size >= 2

        val estimatedFileCalls = when (complexity) {
            RequestComplexity.SIMPLE -> 3
            RequestComplexity.MEDIUM -> 4
            RequestComplexity.ADVANCED -> 5
        }
        val baseCalls = 1 /* plan */ + estimatedFileCalls + when (complexity) {
            RequestComplexity.SIMPLE -> 0
            RequestComplexity.MEDIUM -> 3 /* research + design + review */
            RequestComplexity.ADVANCED -> 4 /* research + design + review + final */
        } + (if (willCompare) activeCompareModels.size else 0)

        val usesPaidThirdParty = hasConfiguredOpenRouterKey && (
            activeCompareModels.any { ModelRegistry.classifyProviderKind(it) != ModelProviderKind.GOOGLE_GEMINI } ||
                settings.roleModelOverrides.values.any { ModelRegistry.classifyProviderKind(it) != ModelProviderKind.GOOGLE_GEMINI }
            )

        val confirmationReasons = mutableListOf<String>()
        if (willCompare) {
            confirmationReasons.add(
                "Multi-model comparison will query ${activeCompareModels.size} models in parallel (${activeCompareModels.joinToString(", ") { it.substringAfterLast('/') }})."
            )
        }
        if (baseCalls > settings.maxRequestsPerRun) {
            confirmationReasons.add(
                "Estimated AI requests ($baseCalls) exceed your per-run budget cap (${settings.maxRequestsPerRun})."
            )
        }
        if (usesPaidThirdParty) {
            confirmationReasons.add(
                "One or more assigned models route through a paid external API (OpenRouter)."
            )
        }
        if (hasAttachments && hasConfiguredOpenRouterKey && !settings.allowSendingFilesToBackupProviders) {
            confirmationReasons.add(
                "Private attachments are attached. By default, file contents are kept on Primary Gemini only and NOT sent to backup/external providers unless you allow it."
            )
        }

        return ClassificationResult(
            complexity = complexity,
            reason = reason,
            needsExternalResearch = needsResearch,
            recommendedAgents = recommendedAgents,
            estimatedAiCalls = baseCalls,
            usesPaidThirdPartyModels = usesPaidThirdParty,
            requiresConfirmation = willCompare || baseCalls > settings.maxRequestsPerRun || usesPaidThirdParty,
            confirmationReasons = confirmationReasons,
            targetFrameworkHint = frameworkHint
        )
    }
}
