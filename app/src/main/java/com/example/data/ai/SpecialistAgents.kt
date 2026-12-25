package com.example.data.ai

import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ValidationIssue
import com.example.util.CodeValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class ResearchReport(
    val summary: String,
    val queries: List<String>,
    val citations: List<GroundedCitation>,
    val groundingUsed: Boolean,
    val groundingNote: String,
    val providerLabel: String,
    val timestampMs: Long
)

data class DesignReport(
    val summary: String,
    val providerLabel: String,
    val latencyMs: Long
)

data class ModelComparisonEntry(
    val modelId: String,
    val modelLabel: String,
    val proposal: String,
    val latencyMs: Long,
    val succeeded: Boolean,
    val error: String? = null
)

data class MultiModelComparisonReport(
    val taskScope: String,
    val entries: List<ModelComparisonEntry>,
    val winnerModelId: String,
    val winnerReason: String,
    val reviewNotes: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ReviewReport(
    val staticIssues: List<ValidationIssue>,
    val aiReviewSummary: String,
    val providerLabel: String,
    val latencyMs: Long
)

data class FinalApprovalReport(
    val approvedPlanSummary: String,
    val conflictResolutionNotes: String,
    val providerLabel: String,
    val latencyMs: Long
)

/**
 * Encodes structured multi-agent metadata into AgentTraceStep.detail so existing
 * deployed Firestore rules (detail <= 4000 chars, fixed keys) stay 100% compatible.
 */
object TraceMetaCodec {
    private const val PREFIX = "[[ABHI_META "
    private const val SUFFIX = "]]"

    data class ParsedTraceMeta(
        val agentName: String? = null,
        val modelLabel: String? = null,
        val retryAttempt: Int = 0,
        val body: String = ""
    )

    fun format(
        agentName: String,
        modelLabel: String,
        retryAttempt: Int = 0,
        body: String
    ): String {
        val safeAgent = agentName.replace("|", " ").replace("]]", "").take(40)
        val safeModel = modelLabel.replace("|", " ").replace("]]", "").take(60)
        val header = "${PREFIX}agent=$safeAgent|model=$safeModel|retry=$retryAttempt$SUFFIX\n"
        val maxBody = (3900 - header.length).coerceAtLeast(100)
        return header + body.take(maxBody)
    }

    fun parse(rawDetail: String): ParsedTraceMeta {
        if (!rawDetail.startsWith(PREFIX)) return ParsedTraceMeta(body = rawDetail)
        val endIdx = rawDetail.indexOf(SUFFIX)
        if (endIdx < 0) return ParsedTraceMeta(body = rawDetail)
        val metaPart = rawDetail.substring(PREFIX.length, endIdx)
        val bodyPart = rawDetail.substring(endIdx + SUFFIX.length).trimStart('\n', ' ')
        var agent: String? = null
        var model: String? = null
        var retry = 0
        metaPart.split("|").forEach { token ->
            val idx = token.indexOf('=')
            if (idx > 0) {
                val k = token.substring(0, idx).trim()
                val v = token.substring(idx + 1).trim()
                when (k) {
                    "agent" -> agent = v.takeIf { it.isNotBlank() }
                    "model" -> model = v.takeIf { it.isNotBlank() }
                    "retry" -> retry = v.toIntOrNull() ?: 0
                }
            }
        }
        return ParsedTraceMeta(agentName = agent, modelLabel = model, retryAttempt = retry, body = bodyPart)
    }
}

class ResearchAgent {
    suspend fun research(
        userPrompt: String,
        frameworkHint: ProjectFramework?,
        enableGoogleSearch: Boolean,
        provider: AiProvider
    ): ResearchReport {
        val now = System.currentTimeMillis()
        val systemPrompt = """
            You are the RESEARCH AGENT inside ABHI AI BUILDER.
            Analyze technical requirements, official documentation considerations, architecture trade-offs, security best practices, and dependency choices for the requested app.
            Rules:
            - Be concise and practical (under 220 words).
            - Never invent URLs or fake documentation links.
            - Highlight any external API keys or SDK setup requirements honestly.
        """.trimIndent()
        val scopedPrompt = buildString {
            appendLine("App Request: $userPrompt")
            if (frameworkHint != null) appendLine("Preferred Stack: ${frameworkHint.label}")
            appendLine("Provide: (1) Recommended approach, (2) Key technical/security considerations, (3) Suggested libraries/APIs.")
        }

        val grounded = if (enableGoogleSearch) {
            provider.generateGroundedResearch(systemPrompt, scopedPrompt, maxTokens = 1200)
        } else {
            val res = provider.generateTextStream(systemPrompt, scopedPrompt, maxOutputTokens = 1200, onChunk = {})
            GroundedAiResult(
                text = res.text,
                providerLabel = res.providerLabel,
                latencyMs = res.latencyMs,
                groundingUsed = false,
                groundingNote = "Google Search grounding disabled in settings; used model technical knowledge."
            )
        }

        return ResearchReport(
            summary = grounded.text.trim().take(2400),
            queries = grounded.webSearchQueries,
            citations = grounded.citations,
            groundingUsed = grounded.groundingUsed,
            groundingNote = grounded.groundingNote,
            providerLabel = grounded.providerLabel,
            timestampMs = now
        )
    }
}

class DesignAgent {
    suspend fun createDesignSpec(
        userPrompt: String,
        researchSummary: String?,
        provider: AiProvider
    ): DesignReport {
        val systemPrompt = """
            You are the UI/UX DESIGN AGENT inside ABHI AI BUILDER.
            Design a clean, modern LIGHT MODE mobile-first interface (white canvas, soft pearl secondary surfaces, purple #6D28D9 and blue #2563EB accents, rounded 16-24px cards, accessible 48px touch targets, smooth micro-interactions).
            Output a crisp spec (under 180 words) covering:
            - Screens & primary navigation
            - Component layout & responsive 9:16 mobile + desktop breakpoints
            - Typography, colors & interaction/animation details
        """.trimIndent()
        val user = buildString {
            appendLine("Project Request: $userPrompt")
            if (!researchSummary.isNullOrBlank()) {
                appendLine("Research Insights:\n${researchSummary.take(900)}")
            }
        }
        val res = provider.generateTextStream(systemPrompt, user, maxOutputTokens = 1024, onChunk = {})
        return DesignReport(
            summary = res.text.trim().take(1800),
            providerLabel = res.providerLabel,
            latencyMs = res.latencyMs
        )
    }
}

class ReviewAndTestAgent {
    suspend fun reviewProject(
        userPrompt: String,
        files: List<ProjectFile>,
        framework: ProjectFramework,
        provider: AiProvider
    ): ReviewReport {
        val staticIssues = CodeValidator.validateProjectFiles(files, framework)
        val fileDigest = files.take(8).joinToString("\n\n") { f ->
            "FILE: ${f.path} (${f.language}, ${f.content.lines().size} lines)\n${f.content.take(1800)}"
        }
        val issueText = if (staticIssues.isEmpty()) "Static validator: 0 issues." else {
            staticIssues.joinToString("\n") { "- [${it.severity}] ${it.filePath}: ${it.message}" }
        }
        val res = provider.generateTextStream(
            systemPrompt = """
                You are the REVIEW & TEST AGENT inside ABHI AI BUILDER.
                Perform a concise code review (under 160 words): verify correctness, missing edge cases, security/secret leaks, broken relative paths, and compatibility.
                Report real findings only — never pretend tests ran if they did not.
            """.trimIndent(),
            userPrompt = "Goal: $userPrompt\nFramework: ${framework.label}\n\nStatic Validation:\n$issueText\n\nCode Excerpts:\n$fileDigest",
            maxOutputTokens = 900,
            onChunk = {}
        )
        return ReviewReport(
            staticIssues = staticIssues,
            aiReviewSummary = res.text.trim().take(1800),
            providerLabel = res.providerLabel,
            latencyMs = res.latencyMs
        )
    }

    suspend fun evaluateComparison(
        taskScope: String,
        entries: List<ModelComparisonEntry>,
        reviewerProvider: AiProvider
    ): Triple<String, String, String> {
        val successful = entries.filter { it.succeeded }
        if (successful.isEmpty()) return Triple("", "All comparison models failed.", "")
        if (successful.size == 1) {
            val only = successful.first()
            return Triple(only.modelId, "Only ${only.modelLabel} returned a valid response.", "")
        }

        val proposalsText = successful.joinToString("\n\n") { entry ->
            "MODEL_ID: ${entry.modelId}\nLABEL: ${entry.modelLabel}\nPROPOSAL:\n${entry.proposal.take(1100)}"
        }
        val res = reviewerProvider.generateTextStream(
            systemPrompt = """
                You are the REVIEW & TEST AGENT evaluating competing architecture proposals from multiple AI models.
                Compare correctness, security, compatibility, and maintainability.
                Do NOT blindly merge conflicting approaches — pick ONE clear winner.
                Format your reply exactly as:
                WINNER: <exact MODEL_ID>
                REASON: <1-2 sentences why it wins>
                CONFLICTS: <key disagreements noted>
            """.trimIndent(),
            userPrompt = "Task Scope: $taskScope\n\n$proposalsText",
            maxOutputTokens = 600,
            onChunk = {}
        )
        val raw = res.text.trim()
        val winnerLine = raw.lines().firstOrNull { it.startsWith("WINNER:", ignoreCase = true) }
            ?.substringAfter(":")?.trim().orEmpty()
        val matched = successful.firstOrNull {
            winnerLine.contains(it.modelId, ignoreCase = true) || winnerLine.contains(it.modelLabel, ignoreCase = true)
        } ?: successful.first()
        val reason = raw.lines().firstOrNull { it.startsWith("REASON:", ignoreCase = true) }
            ?.substringAfter(":")?.trim().orEmpty()
            .ifBlank { "Selected ${matched.modelLabel} for strongest clarity and maintainability." }
        val conflicts = raw.lines().firstOrNull { it.startsWith("CONFLICTS:", ignoreCase = true) }
            ?.substringAfter(":")?.trim().orEmpty()
        return Triple(matched.modelId, reason, conflicts)
    }
}

class MultiModelComparator(
    private val reviewAgent: ReviewAndTestAgent = ReviewAndTestAgent()
) {
    /**
     * Sends a strictly SCOPED architecture prompt (NEVER full project source files or
     * private attachment contents) to multiple authorized models in parallel, then asks
     * the Review Agent to pick a single winning direction rather than blindly merging.
     */
    suspend fun compare(
        userPrompt: String,
        researchHint: String?,
        modelTargets: List<Pair<String, AiProvider>>,
        reviewerProvider: AiProvider
    ): MultiModelComparisonReport = coroutineScope {
        val taskScope = "Propose the cleanest architecture, data model, and security checklist for: ${userPrompt.take(400)}"
        val scopedPrompt = buildString {
            appendLine(taskScope)
            if (!researchHint.isNullOrBlank()) {
                appendLine("Key context: ${researchHint.take(400)}")
            }
            appendLine("Keep your proposal under 180 words. Do NOT write full source code.")
        }
        val sys = "You are an independent senior software architect giving a concise second opinion."

        val entries = modelTargets.map { (modelId, provider) ->
            async {
                val start = System.currentTimeMillis()
                try {
                    val res = provider.generateTextStream(sys, scopedPrompt, maxOutputTokens = 700, onChunk = {})
                    ModelComparisonEntry(
                        modelId = modelId,
                        modelLabel = res.providerLabel,
                        proposal = res.text.trim().take(1600),
                        latencyMs = System.currentTimeMillis() - start,
                        succeeded = res.text.isNotBlank()
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ModelComparisonEntry(
                        modelId = modelId,
                        modelLabel = provider.label,
                        proposal = "",
                        latencyMs = System.currentTimeMillis() - start,
                        succeeded = false,
                        error = e.localizedMessage?.take(180) ?: "Request failed"
                    )
                }
            }
        }.awaitAll()

        val (winnerId, winnerReason, conflicts) = reviewAgent.evaluateComparison(
            taskScope = taskScope,
            entries = entries,
            reviewerProvider = reviewerProvider
        )
        MultiModelComparisonReport(
            taskScope = taskScope,
            entries = entries,
            winnerModelId = winnerId,
            winnerReason = winnerReason,
            reviewNotes = conflicts
        )
    }
}

class MasterFinalAgent {
    suspend fun synthesizeApproval(
        userPrompt: String,
        research: ResearchReport?,
        design: DesignReport?,
        comparison: MultiModelComparisonReport?,
        review: ReviewReport?,
        provider: AiProvider
    ): FinalApprovalReport {
        val input = buildString {
            appendLine("User Goal: ${userPrompt.take(400)}")
            research?.let { appendLine("Research Findings: ${it.summary.take(500)}") }
            design?.let { appendLine("UI/UX Design Plan: ${it.summary.take(500)}") }
            comparison?.let {
                appendLine("Multi-Model Winner: ${it.winnerModelId} — ${it.winnerReason}")
                if (it.reviewNotes.isNotBlank()) appendLine("Conflicts noted: ${it.reviewNotes}")
            }
            review?.let {
                appendLine("Review Static Issues: ${it.staticIssues.size} (${it.staticIssues.count { s -> s.severity == "ERROR" }} errors)")
                appendLine("Review Summary: ${it.aiReviewSummary.take(450)}")
            }
        }
        val res = provider.generateTextStream(
            systemPrompt = """
                You are the MASTER FINAL AGENT inside ABHI AI BUILDER.
                Synthesize specialist reports, explicitly resolve any conflicts (never blindly merge incompatible choices), and issue a crisp 3-line final approval summary.
            """.trimIndent(),
            userPrompt = input,
            maxOutputTokens = 500,
            onChunk = {}
        )
        return FinalApprovalReport(
            approvedPlanSummary = res.text.trim().take(1200),
            conflictResolutionNotes = comparison?.reviewNotes.orEmpty(),
            providerLabel = res.providerLabel,
            latencyMs = res.latencyMs
        )
    }
}
