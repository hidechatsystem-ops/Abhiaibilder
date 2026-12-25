package com.example.data.ai

import com.example.data.model.AgentPlan
import com.example.data.model.AttachmentItem
import com.example.data.model.ChatMessage
import com.example.data.model.PlannedEnvSpec
import com.example.data.model.PlannedFileSpec
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectStatus
import com.example.data.model.ProjectType
import com.example.data.model.TraceStatus
import com.example.data.remote.ProjectRepository
import com.example.data.security.SecretVault
import com.example.util.CodeValidator
import com.google.firebase.ai.type.Schema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AgentRunResult(
    val summary: String,
    val generatedFilesCount: Int,
    val missingEnvKeys: List<String>,
    val validationIssueCount: Int,
    val providerLabel: String,
    val latencyMs: Long,
    val charsReceived: Long,
    val fallbackCount: Int = 0,
    val complexity: RequestComplexity = RequestComplexity.SIMPLE,
    val researchReport: ResearchReport? = null,
    val comparisonReport: MultiModelComparisonReport? = null,
    val recoveryAttempts: Int = 0,
    val activeAgents: List<SpecialistRole> = listOf(SpecialistRole.MASTER, SpecialistRole.CODING)
)

class AgentOrchestrator(
    private val repository: ProjectRepository,
    private val secretVault: SecretVault,
    private val researchAgent: ResearchAgent = ResearchAgent(),
    private val designAgent: DesignAgent = DesignAgent(),
    private val reviewAgent: ReviewAndTestAgent = ReviewAndTestAgent(),
    private val masterFinalAgent: MasterFinalAgent = MasterFinalAgent(),
    private val comparator: MultiModelComparator = MultiModelComparator(reviewAgent)
) {
    private fun buildPlanSchema(projectType: ProjectType) = Schema.obj(
        properties = mapOf(
            "projectName" to Schema.string("Short crisp name for the app"),
            "description" to Schema.string("1-2 sentence description"),
            "framework" to Schema.enumeration(
                when (projectType) {
                    ProjectType.ANDROID -> listOf(ProjectFramework.ANDROID_COMPOSE.name)
                    ProjectType.WEB -> listOf(ProjectFramework.HTML_JS.name, ProjectFramework.REACT_WEB.name)
                },
                when (projectType) {
                    ProjectType.ANDROID -> "Must be ANDROID_COMPOSE (native Kotlin + Jetpack Compose). Never generate a website."
                    ProjectType.WEB -> "Must be HTML_JS or REACT_WEB. Never generate an Android/Kotlin project."
                }
            ),
            "architectureSummary" to Schema.string("Concise technical plan"),
            "setupGuide" to Schema.string("Markdown instructions to configure and run the project"),
            "files" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "path" to Schema.string(
                            when (projectType) {
                                ProjectType.ANDROID -> "Android path like settings.gradle.kts, build.gradle.kts, app/build.gradle.kts, app/src/main/AndroidManifest.xml, app/src/main/java/com/abhi/generated/MainActivity.kt, app/src/main/res/values/strings.xml"
                                ProjectType.WEB -> "Web path like index.html, styles.css, app.js, package.json, src/App.jsx"
                            }
                        ),
                        "language" to Schema.string(
                            when (projectType) {
                                ProjectType.ANDROID -> "kotlin, xml, markdown"
                                ProjectType.WEB -> "html, css, javascript, jsx, tsx, json, markdown"
                            }
                        ),
                        "purpose" to Schema.string("What this file implements"),
                        "action" to Schema.enumeration(listOf("CREATE", "UPDATE"))
                    )
                ),
                description = when (projectType) {
                    ProjectType.ANDROID -> "Focused set of 6 to 8 complete native Android Kotlin + Jetpack Compose & Gradle files."
                    ProjectType.WEB -> "Focused set of 3 to 6 complete website files including index.html."
                }
            ),
            "envKeys" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "keyName" to Schema.string("UPPER_SNAKE_CASE environment variable name"),
                        "description" to Schema.string("Why this key is needed"),
                        "placeholder" to Schema.string("Placeholder example, never a real key"),
                        "required" to Schema.boolean()
                    )
                ),
                description = "External API credentials required by the generated project (empty if none)."
            )
        )
    )

    private suspend fun awaitIfPaused(isPaused: MutableStateFlow<Boolean>) {
        while (isPaused.value) {
            currentCoroutineContext().ensureActive()
            delay(200L)
        }
    }

    suspend fun runAgentWorkflow(
        project: Project,
        userPrompt: String,
        attachments: List<AttachmentItem>,
        existingFiles: List<ProjectFile>,
        history: List<ChatMessage>,
        provider: AiProvider,
        isPaused: MutableStateFlow<Boolean>,
        multiAgentSettings: MultiAgentSettings = MultiAgentSettings(),
        roleProviderResolver: (SpecialistRole) -> AiProvider = { provider },
        compareModelTargets: List<Pair<String, AiProvider>> = emptyList(),
        hasOpenRouterKey: Boolean = false,
        onClassificationReady: (ClassificationResult) -> Unit = {},
        onResearchReady: (ResearchReport) -> Unit = {},
        onComparisonReady: (MultiModelComparisonReport) -> Unit = {},
        onStreamingLog: (String) -> Unit,
        onStatusBanner: (String) -> Unit,
        projectType: ProjectType = project.projectTypeEnum
    ): AgentRunResult {
        val runId = "run_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val startMs = System.currentTimeMillis()
        var totalChars = 0L
        var fallbackCount = 0
        var lastProvider = provider.label
        var recoveryAttempts = 0
        val projectId = project.id

        val classification = RequestClassifier.classify(
            prompt = userPrompt,
            settings = multiAgentSettings,
            hasAttachments = attachments.isNotEmpty(),
            hasExistingFiles = existingFiles.isNotEmpty(),
            hasConfiguredOpenRouterKey = hasOpenRouterKey,
            selectedProjectType = projectType
        )
        onClassificationReady(classification)

        val steps = listOf(
            "MASTER" to "Master Agent & Prompt Analysis",
            "RESEARCH" to "Research & Grounding",
            "DESIGN" to "UI/UX Design Planning",
            "COMPARE" to "Multi-Model Comparison",
            "PLAN" to "Architecture & Project Structure",
            "CODEGEN" to "Coding & File Generation",
            "REVIEW" to "Code Review & Static Testing",
            "FIX" to "Smart Error Recovery",
            "PREVIEW" to "Building Live Preview",
            "COMPLETE" to "Master Final Approval & Snapshot"
        )
        val stepStarts = LongArray(steps.size)

        suspend fun markStep(
            index: Int,
            agent: SpecialistRole,
            modelLabel: String,
            status: TraceStatus,
            body: String,
            retryAttempt: Int = 0
        ) {
            val now = System.currentTimeMillis()
            if (status == TraceStatus.RUNNING && stepStarts[index] == 0L) stepStarts[index] = now
            val started = if (stepStarts[index] == 0L) now else stepStarts[index]
            val finished = if (status in setOf(TraceStatus.COMPLETED, TraceStatus.FAILED, TraceStatus.CANCELLED)) now else 0L
            repository.upsertTraceStep(
                projectId = projectId,
                runId = runId,
                stepIndex = index,
                phase = steps[index].first,
                title = steps[index].second,
                status = status,
                detail = TraceMetaCodec.format(
                    agentName = agent.label,
                    modelLabel = modelLabel,
                    retryAttempt = retryAttempt,
                    body = body
                ),
                startedAtMs = started,
                finishedAtMs = finished
            )
        }

        try {
            repository.clearOldTraces(projectId)
            steps.indices.forEach { idx ->
                val defaultRole = when (idx) {
                    1 -> SpecialistRole.RESEARCH
                    2 -> SpecialistRole.DESIGN
                    3, 9 -> SpecialistRole.FINAL
                    5 -> SpecialistRole.CODING
                    6, 7 -> SpecialistRole.REVIEW
                    else -> SpecialistRole.MASTER
                }
                markStep(idx, defaultRole, provider.label, TraceStatus.PENDING, "Queued")
            }
            repository.updateProjectMeta(projectId = projectId, status = ProjectStatus.BUILDING)

            val bitmaps = attachments.mapNotNull { it.imageBitmap }
            val attachmentContext = buildWrappedAttachmentSummary(attachments)
            val historyContext = history.takeLast(8).joinToString("\n") { "${it.roleEnum.name}: ${it.content.take(450)}" }
            val existingFileList = if (existingFiles.isEmpty()) "None yet (new project)." else {
                existingFiles.joinToString("\n") { "- ${it.path} (${it.language}, ${it.content.length} chars)" }
            }

            // STEP 0: Master Agent Started & Prompt Analyzed
            awaitIfPaused(isPaused)
            val masterProvider = roleProviderResolver(SpecialistRole.MASTER)
            onStatusBanner("Master Agent analyzing request (${classification.complexity.badge})...")
            markStep(
                0,
                SpecialistRole.MASTER,
                masterProvider.label,
                TraceStatus.COMPLETED,
                "Project Type: ${projectType.label} (${projectType.wireValue})\n" +
                    "Complexity: ${classification.complexity.badge} (${classification.complexity.summary})\n" +
                    "Reason: ${classification.reason}\n" +
                    "Agents assigned: ${classification.recommendedAgents.joinToString { it.badge }}\n" +
                    "Attachments: ${attachments.size} • Existing files: ${existingFiles.size} • Privacy backup attachment sharing: " +
                    if (multiAgentSettings.allowSendingFilesToBackupProviders) "ALLOWED" else "BLOCKED (Gemini only)"
            )
            onStreamingLog("[Master Agent] Target: ${projectType.label} | ${classification.complexity.badge}: ${classification.reason}\n")

            // STEP 1: Research Agent (real Google Search grounding on MEDIUM/ADVANCED)
            var researchReport: ResearchReport? = null
            if (classification.complexity != RequestComplexity.SIMPLE && SpecialistRole.RESEARCH in classification.recommendedAgents) {
                awaitIfPaused(isPaused)
                val rProvider = roleProviderResolver(SpecialistRole.RESEARCH)
                onStatusBanner("Research Agent gathering docs & best practices...")
                markStep(
                    1, SpecialistRole.RESEARCH, rProvider.label, TraceStatus.RUNNING,
                    if (classification.needsExternalResearch && multiAgentSettings.enableGoogleSearchGrounding)
                        "Invoking Google Search grounding for current technical references..."
                    else "Analyzing technical approach & security trade-offs..."
                )
                val report = researchAgent.research(
                    userPrompt = userPrompt,
                    frameworkHint = classification.targetFrameworkHint,
                    enableGoogleSearch = classification.needsExternalResearch && multiAgentSettings.enableGoogleSearchGrounding,
                    provider = rProvider
                )
                researchReport = report
                totalChars += report.summary.length
                lastProvider = report.providerLabel
                onResearchReady(report)
                val citationText = if (report.citations.isNotEmpty()) {
                    "\nVerified Sources:\n" + report.citations.joinToString("\n") { "• ${it.title}: ${it.url}" }
                } else ""
                markStep(
                    1, SpecialistRole.RESEARCH, report.providerLabel, TraceStatus.COMPLETED,
                    "${report.groundingNote}\n\n${report.summary.take(1500)}$citationText"
                )
                onStreamingLog("[Research Agent] Done (${report.citations.size} verified citation(s)).\n")
            } else {
                markStep(
                    1, SpecialistRole.RESEARCH, "Skipped", TraceStatus.COMPLETED,
                    "Skipped external research for SIMPLE request to keep build fast and low-cost."
                )
            }

            // STEP 2: UI/UX Design Agent
            var designReport: DesignReport? = null
            if (classification.complexity != RequestComplexity.SIMPLE && SpecialistRole.DESIGN in classification.recommendedAgents) {
                awaitIfPaused(isPaused)
                val dProvider = roleProviderResolver(SpecialistRole.DESIGN)
                onStatusBanner("UI/UX Design Agent planning screens & layout...")
                markStep(2, SpecialistRole.DESIGN, dProvider.label, TraceStatus.RUNNING, "Designing light-mode screens, spacing, navigation & motion...")
                val report = designAgent.createDesignSpec(userPrompt, researchReport?.summary, dProvider)
                designReport = report
                totalChars += report.summary.length
                lastProvider = report.providerLabel
                markStep(2, SpecialistRole.DESIGN, report.providerLabel, TraceStatus.COMPLETED, report.summary)
                onStreamingLog("[Design Agent] UI/UX spec ready.\n")
            } else {
                markStep(
                    2, SpecialistRole.DESIGN, "Master inline", TraceStatus.COMPLETED,
                    "Using built-in clean light-mode design system for SIMPLE request."
                )
            }

            // STEP 3: Optional Multi-Model Comparison (strictly scoped prompt — no full repo or private files)
            var comparisonReport: MultiModelComparisonReport? = null
            if (multiAgentSettings.enableMultiModelCompare &&
                classification.complexity != RequestComplexity.SIMPLE &&
                compareModelTargets.size >= 2
            ) {
                awaitIfPaused(isPaused)
                val reviewer = roleProviderResolver(SpecialistRole.REVIEW)
                onStatusBanner("Comparing ${compareModelTargets.size} models in parallel...")
                markStep(
                    3, SpecialistRole.FINAL, compareModelTargets.joinToString(" vs ") { it.first.substringAfterLast('/') },
                    TraceStatus.RUNNING,
                    "Sending scoped architecture prompt (excluding private attachments) to ${compareModelTargets.size} authorized models..."
                )
                val report = comparator.compare(
                    userPrompt = userPrompt,
                    researchHint = researchReport?.summary,
                    modelTargets = compareModelTargets,
                    reviewerProvider = reviewer
                )
                comparisonReport = report
                onComparisonReady(report)
                val details = buildString {
                    appendLine("Winner: ${report.winnerModelId.ifBlank { "None" }}")
                    appendLine("Reason: ${report.winnerReason}")
                    if (report.reviewNotes.isNotBlank()) appendLine("Conflicts: ${report.reviewNotes}")
                    report.entries.forEach { e ->
                        appendLine("• ${e.modelLabel}: ${if (e.succeeded) "OK (${e.latencyMs}ms)" else "ERR (${e.error})"}")
                    }
                }
                markStep(3, SpecialistRole.FINAL, "Review + Master", TraceStatus.COMPLETED, details)
                onStreamingLog("[Multi-Model] Winner chosen: ${report.winnerModelId}\n")
            } else {
                markStep(
                    3, SpecialistRole.FINAL, "Single-model mode", TraceStatus.COMPLETED,
                    if (multiAgentSettings.enableMultiModelCompare)
                        "Skipped comparison (needs MEDIUM/ADVANCED complexity and >=2 configured models)."
                    else "Multi-model comparison is OFF (enable in AI Providers Dashboard)."
                )
            }

            // STEP 4: Architecture & Structure Plan
            awaitIfPaused(isPaused)
            onStatusBanner("Master Agent finalizing architecture & files...")
            markStep(4, SpecialistRole.MASTER, masterProvider.label, TraceStatus.RUNNING, "Generating structured file plan & environment templates...")

            val planSystemPrompt = when (projectType) {
                ProjectType.ANDROID -> """
                    You are ABHI MASTER AGENT, senior native Android architect of ABHI AI BUILDER.
                    STRICT PROJECT TYPE LOCK: projectType = "android" (ANDROID_COMPOSE).
                    You MUST plan a real native Android project using Kotlin and Jetpack Compose (Material 3).
                    NEVER generate HTML, CSS, JavaScript, React, or website files!
                    Required Android project structure (6 to 8 files max):
                    - settings.gradle.kts
                    - build.gradle.kts
                    - app/build.gradle.kts
                    - app/src/main/AndroidManifest.xml (include required <uses-permission> tags)
                    - app/src/main/java/com/abhi/generated/MainActivity.kt (Activity + setContent + Navigation)
                    - app/src/main/java/com/abhi/generated/ui/AppScreens.kt (interactive Compose screens & state)
                    - app/src/main/res/values/strings.xml
                    - README.md (Android Studio & Gradle build instructions)
                    If updating an existing project, preserve unrelated working files!
                """.trimIndent()
                ProjectType.WEB -> """
                    You are ABHI MASTER AGENT, senior web architect of ABHI AI BUILDER.
                    STRICT PROJECT TYPE LOCK: projectType = "web" (HTML_JS or REACT_WEB).
                    You MUST plan a real responsive website using HTML/CSS/JS (index.html, styles.css, app.js, README.md) or React when explicitly requested.
                    NEVER generate Kotlin, Gradle, AndroidManifest.xml, or native Android files!
                    Always include index.html so ABHI Live Browser and HTML Code Lab can preview it.
                    If updating an existing project, ONLY include files that need CREATE or UPDATE; preserve unrelated working files!
                    Keep file count concise (3 to 6 files max) so every file is generated cleanly without truncation.
                """.trimIndent()
            }

            val planUserPrompt = buildString {
                appendLine("LOCKED PROJECT TYPE: ${projectType.label} (projectType = \"${projectType.wireValue}\")")
                appendLine("User Request:\n$userPrompt")
                appendLine("\nExisting Project: ${project.name} (${project.framework})")
                appendLine("Existing Files:\n$existingFileList")
                researchReport?.let { appendLine("\nResearch Insights:\n${it.summary.take(900)}") }
                designReport?.let { appendLine("\nUI/UX Design Plan:\n${it.summary.take(800)}") }
                comparisonReport?.takeIf { it.winnerModelId.isNotBlank() }?.let {
                    appendLine("\nApproved Winning Architecture (${it.winnerModelId}): ${it.winnerReason}")
                }
                appendLine("\nRecent Conversation:\n${historyContext.ifBlank { "First message." }}")
                if (attachmentContext.isNotBlank()) appendLine("\nAttachments:\n$attachmentContext")
                appendLine("\nGenerate the structured JSON plan strictly for projectType=\"${projectType.wireValue}\" now.")
            }

            val planResult = masterProvider.generateStructuredJson(
                systemPrompt = planSystemPrompt,
                userPrompt = planUserPrompt,
                schema = buildPlanSchema(projectType),
                images = bitmaps,
                maxOutputTokens = 4096
            )
            totalChars += planResult.text.length
            lastProvider = planResult.providerLabel
            if (planResult.usedFallback) fallbackCount++

            val plan = parseAgentPlan(planResult.text, project, userPrompt, projectType)
            val configuredKeys = secretVault.getConfiguredKeyNames(projectId)
            val missingEnvKeys = mutableListOf<String>()
            plan.envKeys.forEach { spec ->
                val cleanName = spec.keyName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                val isConf = configuredKeys.contains(cleanName)
                if (spec.required && !isConf) missingEnvKeys.add(cleanName)
                repository.upsertEnvKeyMetadata(
                    projectId = projectId,
                    keyName = cleanName,
                    description = spec.description,
                    placeholder = spec.placeholder,
                    required = spec.required,
                    configured = isConf
                )
            }
            val nextVersion = (project.versionNumber + if (existingFiles.isEmpty()) 0L else 1L).coerceAtLeast(1L)
            repository.updateProjectMeta(
                projectId = projectId,
                name = if (existingFiles.isEmpty()) plan.projectName else project.name,
                description = plan.description.ifBlank { project.description },
                framework = plan.framework,
                projectType = projectType,
                requiredEnvKeys = plan.envKeys.map { it.keyName.uppercase() }.distinct().take(25),
                setupGuide = plan.setupGuide
            )
            markStep(
                4, SpecialistRole.MASTER, planResult.providerLabel, TraceStatus.COMPLETED,
                "Project Type: ${projectType.label} • Framework: ${plan.framework.label}\n${plan.architectureSummary}\nFiles: ${plan.files.joinToString { "${it.action} ${it.path}" }}\nEnv keys: ${plan.envKeys.size} (${missingEnvKeys.size} missing)"
            )

            // STEP 5: Coding Agent (File Generation — preserves unrelated existing files!)
            awaitIfPaused(isPaused)
            val codingProvider = roleProviderResolver(SpecialistRole.CODING)
            val workingFiles = existingFiles.associateBy { it.path }.toMutableMap()
            val generatedDetails = mutableListOf<String>()

            val maxFiles = if (projectType == ProjectType.ANDROID) 8 else 6
            val plannedFiles = plan.files.take(maxFiles)
            plannedFiles.forEachIndexed { fIdx, spec ->
                awaitIfPaused(isPaused)
                val safePath = CodeValidator.sanitizeRelativePath(spec.path) ?: return@forEachIndexed
                onStatusBanner("Coding Agent writing $safePath (${fIdx + 1}/${plannedFiles.size})...")
                markStep(
                    5, SpecialistRole.CODING, codingProvider.label, TraceStatus.RUNNING,
                    "Streaming $safePath (${fIdx + 1}/${plannedFiles.size})..."
                )
                onStreamingLog("\n--- [Coding Agent] $safePath ---\n")

                val existingContent = workingFiles[safePath]?.content
                val siblingSummary = (workingFiles.keys + plannedFiles.map { it.path }).distinct().joinToString(", ")
                val codeSystemPrompt = when (projectType) {
                    ProjectType.ANDROID -> """
                        You are the NATIVE ANDROID CODING AGENT inside ABHI AI BUILDER.
                        Output ONLY raw complete source code for the requested Android file — NO markdown fences, NO surrounding prose.
                        Rules:
                        - STRICTLY Kotlin + Jetpack Compose (Material 3), Gradle Kotlin DSL (.gradle.kts), and Android XML resources.
                        - NEVER output HTML, CSS, JavaScript, or React code.
                        - Use clean LIGHT MODE Material 3 theme (white background, soft grey surfaces, purple #6D28D9 and blue #2563EB accents, rounded corners, accessible 48.dp touch targets).
                        - Implement real interactive state, navigation, and any required AndroidManifest.xml permissions.
                        - Keep package names consistent across MainActivity.kt, screens, and app/build.gradle.kts (namespace = "com.abhi.generated").
                        - Preserve unrelated working features when updating an existing file.
                        - NEVER hardcode real API keys or secrets.
                    """.trimIndent()
                    ProjectType.WEB -> """
                        You are the WEB CODING AGENT inside ABHI AI BUILDER.
                        Output ONLY raw complete source code for the requested website file — NO markdown fences, NO surrounding prose.
                        Rules:
                        - STRICTLY HTML, CSS, JavaScript (or React if framework is REACT_WEB). NEVER output Kotlin or Android Gradle files.
                        - Clean LIGHT MODE UI (white canvas, pearl grey cards, purple #6D28D9 and blue #2563EB accents, rounded corners, smooth CSS transitions, responsive 9:16 mobile + desktop layouts).
                        - Every button, tab, search bar, filter, modal, or form must work interactively using real state.
                        - Preserve unrelated working features when updating an existing file.
                        - NEVER hardcode real API keys or secrets. Reference env vars safely.
                        - Ensure HTML references exact sibling filenames (styles.css, app.js).
                    """.trimIndent()
                }

                val codeUserPrompt = buildString {
                    appendLine("LOCKED PROJECT TYPE: ${projectType.label} (${projectType.wireValue})")
                    appendLine("Project: ${plan.projectName} (${plan.framework.label})")
                    appendLine("Goal: $userPrompt")
                    appendLine("Architecture: ${plan.architectureSummary}")
                    designReport?.let { appendLine("Design Spec:\n${it.summary.take(700)}") }
                    appendLine("Target File: $safePath (${spec.language}, ${spec.action}) — ${spec.purpose}")
                    appendLine("Project Files: $siblingSummary")
                    if (plan.envKeys.isNotEmpty()) appendLine("Env vars: ${plan.envKeys.joinToString { it.keyName }}")
                    if (!existingContent.isNullOrBlank()) {
                        appendLine("\nExisting $safePath (preserve unrelated features):\n${existingContent.take(18_000)}")
                    }
                    if (attachmentContext.isNotBlank()) appendLine("\nAttachments:\n$attachmentContext")
                    appendLine("\nReturn ONLY the complete raw contents of $safePath.")
                }

                val fileRes = codingProvider.generateTextStream(
                    systemPrompt = codeSystemPrompt,
                    userPrompt = codeUserPrompt,
                    images = if (fIdx == 0) bitmaps else emptyList(),
                    maxOutputTokens = 8192,
                    onResetStream = { onStreamingLog("\n[Fallback] Restarting $safePath cleanly...\n") },
                    onChunk = { delta -> onStreamingLog(delta) }
                )
                if (fileRes.usedFallback) fallbackCount++
                totalChars += fileRes.text.length
                lastProvider = fileRes.providerLabel
                val cleanedCode = stripOuterCodeFence(fileRes.text)
                val lang = spec.language.ifBlank { CodeValidator.inferLanguage(safePath) }
                repository.upsertProjectFile(projectId, safePath, lang, cleanedCode, nextVersion)
                workingFiles[safePath] = ProjectFile(
                    userId = project.userId,
                    projectId = projectId,
                    path = safePath,
                    language = lang,
                    content = cleanedCode,
                    version = nextVersion
                )
                generatedDetails.add("$safePath (${cleanedCode.lines().size} lines)")
            }

            // Guarantee .env.example template exists (placeholders only)
            if (!workingFiles.containsKey(".env.example")) {
                val envContent = buildString {
                    appendLine("# ${plan.projectName} Environment Template")
                    appendLine("# Copy to .env locally. Never commit real secret values.")
                    plan.envKeys.forEach { k ->
                        appendLine("# ${k.description}")
                        appendLine("${k.keyName.uppercase()}=${k.placeholder.ifBlank { "YOUR_${k.keyName.uppercase()}_HERE" }}")
                    }
                }
                repository.upsertProjectFile(projectId, ".env.example", "env", envContent, nextVersion)
                workingFiles[".env.example"] = ProjectFile(
                    userId = project.userId, projectId = projectId, path = ".env.example",
                    language = "env", content = envContent, version = nextVersion
                )
                generatedDetails.add(".env.example")
            }

            markStep(
                5, SpecialistRole.CODING, lastProvider, TraceStatus.COMPLETED,
                "Generated/updated ${generatedDetails.size} file(s) (unrelated files preserved):\n" +
                    generatedDetails.joinToString("\n") { "• $it" }
            )

            // STEP 6: Review & Test Agent
            awaitIfPaused(isPaused)
            val revProvider = roleProviderResolver(SpecialistRole.REVIEW)
            onStatusBanner("Review & Test Agent auditing code & security...")
            markStep(6, SpecialistRole.REVIEW, revProvider.label, TraceStatus.RUNNING, "Running structural, balance, secret-leak checks & AI review...")
            val reviewReport = reviewAgent.reviewProject(
                userPrompt = userPrompt,
                files = workingFiles.values.toList(),
                framework = plan.framework,
                provider = revProvider
            )
            totalChars += reviewReport.aiReviewSummary.length
            lastProvider = reviewReport.providerLabel
            var issues = reviewReport.staticIssues
            var errors = issues.filter { it.severity == "ERROR" }
            markStep(
                6, SpecialistRole.REVIEW, reviewReport.providerLabel, TraceStatus.COMPLETED,
                "Static checks: ${errors.size} error(s), ${issues.size - errors.size} warning(s)\n" +
                    (if (issues.isNotEmpty()) issues.take(6).joinToString("\n") { "• [${it.severity}] ${it.filePath}: ${it.message}" } + "\n\n" else "") +
                    reviewReport.aiReviewSummary
            )

            // STEP 7: Smart Error Recovery Loop (bounded to MAX_RECOVERY_ATTEMPTS = 2)
            awaitIfPaused(isPaused)
            var currentVersion = nextVersion
            if (errors.isNotEmpty()) {
                val recoveryLog = mutableListOf<String>()
                while (errors.isNotEmpty() && recoveryAttempts < MAX_RECOVERY_ATTEMPTS) {
                    awaitIfPaused(isPaused)
                    recoveryAttempts++
                    val affectedPaths = errors.map { it.filePath }.distinct().take(3)
                    onStatusBanner("Smart Error Recovery pass $recoveryAttempts/$MAX_RECOVERY_ATTEMPTS...")
                    markStep(
                        7, SpecialistRole.CODING, codingProvider.label, TraceStatus.RUNNING,
                        "Attempt $recoveryAttempts/$MAX_RECOVERY_ATTEMPTS repairing: ${affectedPaths.joinToString(", ")}",
                        retryAttempt = recoveryAttempts
                    )
                    affectedPaths.forEach { badPath ->
                        val badFile = workingFiles[badPath] ?: return@forEach
                        val fileErrs = errors.filter { it.filePath == badPath }.joinToString("\n") { "- ${it.message}" }
                        val fixRes = codingProvider.generateTextStream(
                            systemPrompt = "You are the CODING AGENT fixing real reported errors. Output ONLY the complete corrected raw file with no markdown fences.",
                            userPrompt = "File: $badPath\nErrors:\n$fileErrs\n\nCurrent Code:\n${badFile.content.take(18_000)}",
                            maxOutputTokens = 8192,
                            onChunk = {}
                        )
                        if (fixRes.usedFallback) fallbackCount++
                        totalChars += fixRes.text.length
                        lastProvider = fixRes.providerLabel
                        val fixed = stripOuterCodeFence(fixRes.text)
                        if (fixed.isNotBlank()) {
                            workingFiles[badPath] = badFile.copy(content = fixed, version = currentVersion + 1L)
                            repository.upsertProjectFile(projectId, badPath, badFile.language, fixed, currentVersion + 1L)
                        }
                    }
                    currentVersion++
                    issues = CodeValidator.validateProjectFiles(workingFiles.values.toList(), plan.framework)
                    errors = issues.filter { it.severity == "ERROR" }
                    recoveryLog.add("Pass $recoveryAttempts: fixed ${affectedPaths.size} file(s), remaining errors=${errors.size}")
                    repository.saveVersionSnapshot(
                        projectId = projectId,
                        versionNumber = currentVersion,
                        summary = "Smart Error Recovery pass $recoveryAttempts (remaining errors: ${errors.size})",
                        files = workingFiles.values.toList()
                    )
                }
                markStep(
                    7, SpecialistRole.CODING, lastProvider,
                    if (errors.isEmpty()) TraceStatus.COMPLETED else TraceStatus.FAILED,
                    recoveryLog.joinToString("\n") + "\nFinal error count: ${errors.size} (max retries: $MAX_RECOVERY_ATTEMPTS)",
                    retryAttempt = recoveryAttempts
                )
            } else {
                markStep(7, SpecialistRole.CODING, "Not needed", TraceStatus.COMPLETED, "0 static errors detected — no recovery pass needed.")
            }

            // STEP 8: Build Preview Check
            awaitIfPaused(isPaused)
            onStatusBanner("Preparing live preview...")
            val previewDetail = if (projectType == ProjectType.ANDROID) {
                val manifestPresent = workingFiles.keys.any { it.endsWith("AndroidManifest.xml", true) }
                val ktCount = workingFiles.keys.count { it.endsWith(".kt", true) }
                "Native Android Kotlin + Compose project generated ($ktCount Kotlin file(s), manifest=${if (manifestPresent) "OK" else "MISSING"}). " +
                    "Open Browser tab to inspect real build status, connect an HTTPS Android build/emulator server, or export the Android Studio ZIP (no fake emulator)."
            } else if (plan.framework.supportsWebPreview) {
                val html = CodeValidator.buildPreviewHtml(workingFiles.values.toList())
                if (html != null) "ABHI Live Browser preview ready (${html.length} chars, CSS/JS served on isolated virtual host)."
                else "Missing index.html — inspect Code tab to add an entry point."
            } else {
                "${plan.framework.label} runs via external runtime. Files ready in Code & ZIP export (no fake preview)."
            }
            markStep(8, SpecialistRole.MASTER, "Preview Engine", TraceStatus.COMPLETED, previewDetail)

            // STEP 9: Master Final Agent Approval & Snapshot
            awaitIfPaused(isPaused)
            val finalProvider = roleProviderResolver(SpecialistRole.FINAL)
            onStatusBanner("Master Final Agent approving v$currentVersion...")
            markStep(9, SpecialistRole.FINAL, finalProvider.label, TraceStatus.RUNNING, "Synthesizing specialist reports and saving snapshot v$currentVersion...")
            val approval = masterFinalAgent.synthesizeApproval(
                userPrompt = userPrompt,
                research = researchReport,
                design = designReport,
                comparison = comparisonReport,
                review = reviewReport,
                provider = finalProvider
            )
            totalChars += approval.approvedPlanSummary.length
            lastProvider = approval.providerLabel

            val finalStatus = when {
                errors.isNotEmpty() -> ProjectStatus.ERROR
                missingEnvKeys.isNotEmpty() -> ProjectStatus.NEEDS_KEYS
                else -> ProjectStatus.READY
            }
            val summaryText = buildString {
                append("[${classification.complexity.badge}] ")
                append(approval.approvedPlanSummary.ifBlank { plan.architectureSummary })
                append(" (${generatedDetails.size} files, v$currentVersion")
                if (recoveryAttempts > 0) append(", $recoveryAttempts recovery pass(es)")
                append(")")
                if (missingEnvKeys.isNotEmpty()) append(" Configure ${missingEnvKeys.joinToString(", ")} in ENV.")
            }.take(1900)

            repository.saveVersionSnapshot(
                projectId = projectId,
                versionNumber = currentVersion,
                summary = summaryText.take(480),
                files = workingFiles.values.toList()
            )
            repository.updateProjectMeta(
                projectId = projectId,
                status = finalStatus,
                versionNumber = currentVersion,
                fileCount = workingFiles.size.toLong(),
                lastSummary = summaryText
            )
            markStep(
                9, SpecialistRole.FINAL, approval.providerLabel, TraceStatus.COMPLETED,
                "Snapshot v$currentVersion saved • Status: ${finalStatus.label}\n${approval.approvedPlanSummary}"
            )
            onStatusBanner("Project completed!")

            return AgentRunResult(
                summary = summaryText,
                generatedFilesCount = generatedDetails.size,
                missingEnvKeys = missingEnvKeys,
                validationIssueCount = issues.size,
                providerLabel = lastProvider,
                latencyMs = System.currentTimeMillis() - startMs,
                charsReceived = totalChars,
                fallbackCount = fallbackCount,
                complexity = classification.complexity,
                researchReport = researchReport,
                comparisonReport = comparisonReport,
                recoveryAttempts = recoveryAttempts,
                activeAgents = classification.recommendedAgents
            )
        } catch (e: CancellationException) {
            steps.indices.forEach { idx ->
                if (stepStarts[idx] > 0L) {
                    repository.upsertTraceStep(
                        projectId, runId, idx, steps[idx].first, steps[idx].second,
                        TraceStatus.CANCELLED,
                        TraceMetaCodec.format(SpecialistRole.MASTER.label, provider.label, recoveryAttempts, "Cancelled by user."),
                        stepStarts[idx], System.currentTimeMillis()
                    )
                }
            }
            repository.updateProjectMeta(
                projectId = projectId,
                status = if (existingFiles.isNotEmpty()) ProjectStatus.READY else ProjectStatus.DRAFT
            )
            throw e
        } catch (e: Exception) {
            val activeIdx = stepStarts.indexOfLast { it > 0L }.coerceAtLeast(0)
            markStep(
                activeIdx, SpecialistRole.MASTER, lastProvider, TraceStatus.FAILED,
                e.localizedMessage ?: "Agent operation failed.",
                retryAttempt = recoveryAttempts
            )
            repository.updateProjectMeta(
                projectId = projectId,
                status = ProjectStatus.ERROR,
                lastSummary = e.localizedMessage ?: "Build failed"
            )
            throw e
        }
    }

    private fun buildWrappedAttachmentSummary(attachments: List<AttachmentItem>): String {
        if (attachments.isEmpty()) return ""
        val inner = attachments.joinToString("\n") { att ->
            val snippet = att.textContent?.take(2500)?.let { "\nContent snippet:\n$it" } ?: ""
            "- ${att.name} (${att.mimeType}, ${att.sizeBytes} bytes)$snippet"
        }
        return "${FallbackAiProvider.PRIVATE_ATTACHMENTS_START}\n$inner\n${FallbackAiProvider.PRIVATE_ATTACHMENTS_END}"
    }

    companion object {
        const val MAX_RECOVERY_ATTEMPTS = 2

        internal fun parseAgentPlan(
            rawJson: String,
            project: Project,
            prompt: String,
            projectType: ProjectType = project.projectTypeEnum
        ): AgentPlan {
            val cleaned = stripOuterCodeFence(rawJson).trim()
            return try {
                val json = JSONObject(cleaned)
                val parsedFw = ProjectFramework.fromRaw(json.optString("framework"))
                val fw = when (projectType) {
                    ProjectType.ANDROID -> ProjectFramework.ANDROID_COMPOSE
                    ProjectType.WEB -> if (parsedFw == ProjectFramework.REACT_WEB) ProjectFramework.REACT_WEB else ProjectFramework.HTML_JS
                }
                val filesArr = json.optJSONArray("files") ?: JSONArray()
                val files = mutableListOf<PlannedFileSpec>()
                for (i in 0 until filesArr.length()) {
                    val obj = filesArr.getJSONObject(i)
                    val path = CodeValidator.sanitizeRelativePath(obj.optString("path")) ?: continue
                    if (!isPathAllowedForProjectType(path, projectType)) continue
                    files.add(
                        PlannedFileSpec(
                            path = path,
                            language = obj.optString("language").ifBlank { CodeValidator.inferLanguage(path) },
                            purpose = obj.optString("purpose", "Project source file"),
                            action = obj.optString("action", "CREATE")
                        )
                    )
                }
                val enforcedFiles = ensureRequiredFilesForType(files, projectType, fw)
                val envArr = json.optJSONArray("envKeys") ?: JSONArray()
                val envKeys = mutableListOf<PlannedEnvSpec>()
                for (i in 0 until envArr.length()) {
                    val obj = envArr.getJSONObject(i)
                    val key = obj.optString("keyName").trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                    if (key.isNotBlank()) {
                        envKeys.add(
                            PlannedEnvSpec(
                                keyName = key,
                                description = obj.optString("description", "API credential"),
                                placeholder = obj.optString("placeholder", "YOUR_${key}_HERE"),
                                required = obj.optBoolean("required", true)
                            )
                        )
                    }
                }
                AgentPlan(
                    projectName = json.optString("projectName").ifBlank { project.name.ifBlank { prompt.take(28) } }.take(80),
                    description = json.optString("description", prompt.take(180)),
                    framework = fw,
                    architectureSummary = json.optString("architectureSummary", "Modular ${projectType.label} architecture."),
                    setupGuide = json.optString(
                        "setupGuide",
                        if (projectType == ProjectType.ANDROID)
                            "Open the exported Android folder in Android Studio or run `./gradlew assembleDebug`."
                        else
                            "Open index.html in ABHI Live Browser or export the ZIP package."
                    ),
                    files = enforcedFiles,
                    envKeys = envKeys
                )
            } catch (_: Exception) {
                val fw = when (projectType) {
                    ProjectType.ANDROID -> ProjectFramework.ANDROID_COMPOSE
                    ProjectType.WEB -> if (prompt.contains("react", ignoreCase = true)) ProjectFramework.REACT_WEB else ProjectFramework.HTML_JS
                }
                AgentPlan(
                    projectName = project.name.ifBlank { prompt.take(28).trim() },
                    description = prompt.take(180),
                    framework = fw,
                    architectureSummary = "Structured ${fw.label} ${projectType.label} created from prompt.",
                    setupGuide = if (projectType == ProjectType.ANDROID)
                        "Open the exported Android folder in Android Studio or run `./gradlew assembleDebug`."
                    else
                        "Run ABHI Live Browser for web preview or download the ZIP bundle.",
                    files = defaultFilesFor(fw),
                    envKeys = emptyList()
                )
            }
        }

        private fun isPathAllowedForProjectType(path: String, type: ProjectType): Boolean {
            val lower = path.lowercase()
            return when (type) {
                ProjectType.ANDROID ->
                    !lower.endsWith(".html") && !lower.endsWith(".htm") &&
                        !lower.endsWith(".css") && !lower.endsWith(".scss") &&
                        !lower.endsWith(".jsx") && !lower.endsWith(".tsx") &&
                        !lower.endsWith("vite.config.js") && !lower.endsWith("vite.config.ts")
                ProjectType.WEB ->
                    !lower.endsWith(".kt") && !lower.endsWith(".kts") &&
                        !lower.endsWith("androidmanifest.xml") && !lower.endsWith(".gradle") &&
                        !lower.startsWith("gradle/")
            }
        }

        private fun ensureRequiredFilesForType(
            files: List<PlannedFileSpec>,
            type: ProjectType,
            fw: ProjectFramework
        ): List<PlannedFileSpec> {
            if (files.isEmpty()) return defaultFilesFor(fw)
            val out = files.toMutableList()
            val existingLower = out.map { it.path.lowercase() }.toMutableSet()
            fun addIfMissing(spec: PlannedFileSpec) {
                val key = spec.path.lowercase()
                if (existingLower.none { it == key || it.endsWith("/$key") }) {
                    out.add(spec)
                    existingLower.add(key)
                }
            }
            when (type) {
                ProjectType.ANDROID -> {
                    addIfMissing(PlannedFileSpec("settings.gradle.kts", "kotlin", "Gradle root project configuration"))
                    addIfMissing(PlannedFileSpec("app/build.gradle.kts", "kotlin", "Android Compose module configuration"))
                    addIfMissing(PlannedFileSpec("app/src/main/AndroidManifest.xml", "xml", "Android manifest & permissions"))
                    if (out.none { it.path.endsWith(".kt", true) }) {
                        addIfMissing(PlannedFileSpec("app/src/main/java/com/abhi/generated/MainActivity.kt", "kotlin", "Main Compose Activity"))
                    }
                    addIfMissing(PlannedFileSpec("app/src/main/res/values/strings.xml", "xml", "Android app string resources"))
                }
                ProjectType.WEB -> {
                    if (out.none { it.path.endsWith(".html", true) }) {
                        out.add(0, PlannedFileSpec("index.html", "html", "Website entry point"))
                    }
                }
            }
            return out
        }

        private fun defaultFilesFor(fw: ProjectFramework): List<PlannedFileSpec> = when (fw) {
            ProjectFramework.ANDROID_COMPOSE -> listOf(
                PlannedFileSpec("settings.gradle.kts", "kotlin", "Gradle root settings"),
                PlannedFileSpec("build.gradle.kts", "kotlin", "Top-level Gradle plugins"),
                PlannedFileSpec("app/build.gradle.kts", "kotlin", "Android app module & Compose dependencies"),
                PlannedFileSpec("app/src/main/AndroidManifest.xml", "xml", "Android manifest, launcher activity & permissions"),
                PlannedFileSpec("app/src/main/java/com/abhi/generated/MainActivity.kt", "kotlin", "Main Activity & Compose navigation host"),
                PlannedFileSpec("app/src/main/java/com/abhi/generated/ui/AppScreens.kt", "kotlin", "Material 3 Compose UI screens & state"),
                PlannedFileSpec("app/src/main/res/values/strings.xml", "xml", "App string resources"),
                PlannedFileSpec("README.md", "markdown", "Android Studio & Gradle build guide")
            )
            ProjectFramework.REACT_WEB -> listOf(
                PlannedFileSpec("package.json", "json", "React & Vite dependencies"),
                PlannedFileSpec("index.html", "html", "HTML entry point"),
                PlannedFileSpec("src/App.jsx", "jsx", "Main React application component"),
                PlannedFileSpec("src/main.jsx", "jsx", "React DOM root mount"),
                PlannedFileSpec("src/styles.css", "css", "Modern light-mode stylesheet"),
                PlannedFileSpec("README.md", "markdown", "Setup and Vite run instructions")
            )
            ProjectFramework.FLUTTER_DART -> listOf(
                PlannedFileSpec("pubspec.yaml", "yaml", "Flutter dependencies & config"),
                PlannedFileSpec("lib/main.dart", "dart", "Main Flutter app entry and screens"),
                PlannedFileSpec("README.md", "markdown", "Setup instructions")
            )
            ProjectFramework.PYTHON_APP -> listOf(
                PlannedFileSpec("main.py", "python", "Application entry point"),
                PlannedFileSpec("requirements.txt", "text", "Python dependencies"),
                PlannedFileSpec("README.md", "markdown", "Run instructions")
            )
            ProjectFramework.NODE_API -> listOf(
                PlannedFileSpec("package.json", "json", "Node.js scripts and dependencies"),
                PlannedFileSpec("src/server.js", "javascript", "API routes and server"),
                PlannedFileSpec("README.md", "markdown", "Run instructions")
            )
            else -> listOf(
                PlannedFileSpec("index.html", "html", "Mobile-first website structure"),
                PlannedFileSpec("styles.css", "css", "Modern light-mode design system"),
                PlannedFileSpec("app.js", "javascript", "Interactive logic and state management"),
                PlannedFileSpec("README.md", "markdown", "Setup instructions")
            )
        }

        fun stripOuterCodeFence(raw: String): String {
            var text = raw.trim()
            if (text.startsWith("```")) {
                val firstNewline = text.indexOf('\n')
                if (firstNewline >= 0) {
                    text = text.substring(firstNewline + 1)
                }
            }
            if (text.endsWith("```")) {
                text = text.substringBeforeLast("```")
            }
            return text.trim()
        }
    }
}
