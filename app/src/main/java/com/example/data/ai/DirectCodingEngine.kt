package com.example.data.ai

import com.example.data.model.AttachmentItem
import com.example.data.model.ChatMessage
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectStatus
import com.example.data.model.ProjectType
import com.example.data.model.ValidationIssue
import com.example.data.remote.ProjectRepository
import com.example.util.CodeValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.UUID

enum class LiveCodingPhase {
    IDLE,
    STREAMING,
    VALIDATING,
    READY,
    ERROR
}

enum class LiveFileStatus {
    CREATING,
    SAVED,
    ISSUE
}

data class LiveFileProgress(
    val path: String,
    val language: String,
    val charCount: Int = 0,
    val status: LiveFileStatus = LiveFileStatus.CREATING
)

data class LiveCodingUiState(
    val phase: LiveCodingPhase = LiveCodingPhase.IDLE,
    val prompt: String = "",
    val projectType: ProjectType = ProjectType.WEB,
    val projectName: String = "",
    val activeFilePath: String? = null,
    val activeLanguage: String = "html",
    val liveCodeBuffer: String = "",
    val files: List<LiveFileProgress> = emptyList(),
    val providerLabel: String = "",
    val startedAtMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val totalCharsReceived: Long = 0L,
    val fallbackCount: Int = 0,
    val summaryMessage: String = "",
    val errorMessage: String? = null,
    val validationIssues: List<ValidationIssue> = emptyList(),
    val supportsWebPreview: Boolean = false
)

data class DirectProjectMeta(
    val name: String? = null,
    val framework: String? = null,
    val summary: String? = null
)

data class ParsedDirectFile(
    val path: String,
    val language: String,
    val content: String
)

sealed interface DirectStreamEvent {
    data class FileStarted(val path: String, val language: String) : DirectStreamEvent
    data class CodeChunk(val path: String, val delta: String) : DirectStreamEvent
    data class FileCompleted(val file: ParsedDirectFile) : DirectStreamEvent
    data class MetaParsed(val meta: DirectProjectMeta) : DirectStreamEvent
}

/**
 * Incremental streaming parser for single-pass direct code generation.
 *
 * Protocol:
 *   <<<FILE path="index.html" lang="html">>>
 *   ...real source code...
 *   <<<END_FILE>>>
 *
 *   <<<PROJECT_META name="My App" framework="HTML_JS" summary="Short summary">>>
 *
 * Handles arbitrarily split network chunks without leaking partial marker tags
 * into the live code viewer.
 */
class DirectStreamParser(
    private val defaultProjectType: ProjectType
) {
    private val buffer = StringBuilder()
    private var currentPath: String? = null
    private var currentLang: String = "text"
    private val currentContent = StringBuilder()
    private val allRawOutput = StringBuilder()
    private val completedFiles = mutableListOf<ParsedDirectFile>()
    var projectMeta: DirectProjectMeta = DirectProjectMeta()
        private set

    fun feed(chunk: String): List<DirectStreamEvent> {
        if (chunk.isEmpty()) return emptyList()
        allRawOutput.append(chunk)
        buffer.append(chunk)
        return drain(isFinal = false)
    }

    fun finish(): Pair<List<DirectStreamEvent>, List<ParsedDirectFile>> {
        val events = mutableListOf<DirectStreamEvent>()
        events += drain(isFinal = true)

        // If the stream closed cleanly while inside a file block, finalize it.
        val openPath = currentPath
        if (openPath != null) {
            val cleaned = cleanFileContent(currentContent.toString())
            if (cleaned.isNotBlank()) {
                val safePath = CodeValidator.sanitizeRelativePath(openPath)
                if (safePath != null) {
                    val file = ParsedDirectFile(
                        path = safePath,
                        language = inferLanguage(safePath, currentLang),
                        content = cleaned
                    )
                    upsertCompleted(file)
                    events += DirectStreamEvent.FileCompleted(file)
                }
            }
            currentPath = null
            currentContent.clear()
        }

        // Rare fallback if a provider ignored delimiters and returned plain HTML/fenced code.
        if (completedFiles.isEmpty()) {
            val fallback = extractFallbackFile(allRawOutput.toString(), defaultProjectType)
            if (fallback != null) {
                events += DirectStreamEvent.FileStarted(fallback.path, fallback.language)
                events += DirectStreamEvent.CodeChunk(fallback.path, fallback.content)
                upsertCompleted(fallback)
                events += DirectStreamEvent.FileCompleted(fallback)
            }
        }

        return events to completedFiles.toList()
    }

    fun reset() {
        buffer.clear()
        currentPath = null
        currentLang = "text"
        currentContent.clear()
        allRawOutput.clear()
        completedFiles.clear()
        projectMeta = DirectProjectMeta()
    }

    private fun drain(isFinal: Boolean): List<DirectStreamEvent> {
        val events = mutableListOf<DirectStreamEvent>()
        var progressed = true
        while (progressed && buffer.isNotEmpty()) {
            progressed = false
            val text = buffer.toString()

            if (currentPath == null) {
                val fileStartIdx = text.indexOf(FILE_START_PREFIX)
                val metaStartIdx = text.indexOf(META_START_PREFIX)

                val nextIdx = listOf(fileStartIdx, metaStartIdx)
                    .filter { it >= 0 }
                    .minOrNull()

                if (nextIdx == null) {
                    // Hold back any possible partial prefix at the end.
                    val keepLen = if (isFinal) 0 else trailingPartialPrefixLen(text, listOf(FILE_START_PREFIX, META_START_PREFIX))
                    if (text.length > keepLen) {
                        buffer.delete(0, text.length - keepLen)
                    }
                    break
                }

                if (nextIdx > 0) {
                    buffer.delete(0, nextIdx)
                    progressed = true
                    continue
                }

                val isMeta = metaStartIdx == 0
                val closeIdx = text.indexOf(TAG_CLOSE)
                if (closeIdx < 0) {
                    // Wait for closing >>> unless stream ended.
                    if (isFinal) buffer.clear()
                    break
                }

                val tagBody = text.substring(0, closeIdx + TAG_CLOSE.length)
                buffer.delete(0, closeIdx + TAG_CLOSE.length)
                progressed = true

                if (isMeta) {
                    val parsedMeta = parseMetaTag(tagBody)
                    projectMeta = parsedMeta
                    events += DirectStreamEvent.MetaParsed(parsedMeta)
                } else {
                    val (rawPath, rawLang) = parseFileTag(tagBody)
                    val safePath = rawPath?.let { CodeValidator.sanitizeRelativePath(it) }
                    if (safePath != null) {
                        val lang = inferLanguage(safePath, rawLang)
                        currentPath = safePath
                        currentLang = lang
                        currentContent.clear()
                        events += DirectStreamEvent.FileStarted(safePath, lang)
                    }
                }
            } else {
                val endIdx = text.indexOf(FILE_END_TAG)
                if (endIdx < 0) {
                    // Also handle unclosed previous file if model starts next <<<FILE directly.
                    val nestedStartIdx = text.indexOf(FILE_START_PREFIX)
                    if (nestedStartIdx >= 0) {
                        val before = text.substring(0, nestedStartIdx)
                        emitChunkIfAny(before, events)
                        finalizeOpenFile(events)
                        buffer.delete(0, nestedStartIdx)
                        progressed = true
                        continue
                    }

                    val keepLen = if (isFinal) 0 else trailingPartialPrefixLen(text, listOf(FILE_END_TAG, FILE_START_PREFIX))
                    val safeLen = text.length - keepLen
                    if (safeLen > 0) {
                        val slice = text.substring(0, safeLen)
                        emitChunkIfAny(slice, events)
                        buffer.delete(0, safeLen)
                    }
                    break
                }

                val before = text.substring(0, endIdx)
                emitChunkIfAny(before, events)
                finalizeOpenFile(events)
                buffer.delete(0, endIdx + FILE_END_TAG.length)
                progressed = true
            }
        }
        return events
    }

    private fun emitChunkIfAny(rawDelta: String, events: MutableList<DirectStreamEvent>) {
        val path = currentPath ?: return
        var delta = rawDelta
        // Drop single leading newline right after <<<FILE ...>>>
        if (currentContent.isEmpty()) {
            delta = delta.removePrefix("\r\n").removePrefix("\n")
        }
        if (delta.isEmpty()) return
        currentContent.append(delta)
        events += DirectStreamEvent.CodeChunk(path, delta)
    }

    private fun finalizeOpenFile(events: MutableList<DirectStreamEvent>) {
        val path = currentPath ?: return
        val cleaned = cleanFileContent(currentContent.toString())
        if (cleaned.isNotBlank()) {
            val file = ParsedDirectFile(
                path = path,
                language = inferLanguage(path, currentLang),
                content = cleaned
            )
            upsertCompleted(file)
            events += DirectStreamEvent.FileCompleted(file)
        }
        currentPath = null
        currentContent.clear()
    }

    private fun upsertCompleted(file: ParsedDirectFile) {
        val idx = completedFiles.indexOfFirst { it.path.equals(file.path, ignoreCase = true) }
        if (idx >= 0) completedFiles[idx] = file else completedFiles += file
    }

    companion object {
        const val FILE_START_PREFIX = "<<<FILE "
        const val FILE_END_TAG = "<<<END_FILE>>>"
        const val META_START_PREFIX = "<<<PROJECT_META "
        const val TAG_CLOSE = ">>>"

        private val ATTR_REGEX = Regex("""(\w+)\s*=\s*"([^"]*)"""")

        fun parseFileTag(tag: String): Pair<String?, String?> {
            val attrs = ATTR_REGEX.findAll(tag).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
            return attrs["path"] to attrs["lang"]
        }

        fun parseMetaTag(tag: String): DirectProjectMeta {
            val attrs = ATTR_REGEX.findAll(tag).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
            return DirectProjectMeta(
                name = attrs["name"]?.takeIf { it.isNotBlank() },
                framework = attrs["framework"]?.takeIf { it.isNotBlank() },
                summary = attrs["summary"]?.takeIf { it.isNotBlank() }
            )
        }

        fun cleanFileContent(raw: String): String {
            return stripOuterCodeFence(raw).trimEnd()
        }

        fun stripOuterCodeFence(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return raw.trimStart('\r', '\n')
            val firstNewline = trimmed.indexOf('\n')
            if (firstNewline < 0) return trimmed.removePrefix("```").removeSuffix("```").trim()
            val body = trimmed.substring(firstNewline + 1)
            val lastFence = body.lastIndexOf("```")
            return if (lastFence >= 0 && body.substring(lastFence + 3).isBlank()) {
                body.substring(0, lastFence).trimEnd()
            } else {
                body
            }
        }

        fun inferLanguage(path: String, hinted: String?): String {
            if (!hinted.isNullOrBlank() && hinted != "text") return hinted.lowercase()
            return when (path.substringAfterLast('.', "").lowercase()) {
                "html", "htm" -> "html"
                "css" -> "css"
                "js", "mjs" -> "javascript"
                "jsx" -> "jsx"
                "ts" -> "typescript"
                "tsx" -> "tsx"
                "kt", "kts" -> "kotlin"
                "xml" -> "xml"
                "json" -> "json"
                "md" -> "markdown"
                else -> "text"
            }
        }

        private fun trailingPartialPrefixLen(text: String, markers: List<String>): Int {
            var best = 0
            for (marker in markers) {
                val maxCheck = minOf(marker.length - 1, text.length)
                for (len in maxCheck downTo 1) {
                    if (text.endsWith(marker.substring(0, len))) {
                        if (len > best) best = len
                        break
                    }
                }
            }
            return best
        }

        private fun extractFallbackFile(raw: String, projectType: ProjectType): ParsedDirectFile? {
            if (projectType == ProjectType.WEB) {
                val stripped = stripOuterCodeFence(raw).trim()
                if (stripped.contains("<html", ignoreCase = true) || stripped.contains("<!doctype html", ignoreCase = true)) {
                    return ParsedDirectFile("index.html", "html", stripped)
                }
            }
            return null
        }
    }
}

data class DirectCodingResult(
    val projectName: String,
    val summary: String,
    val framework: ProjectFramework,
    val savedFiles: List<ProjectFile>,
    val validationIssues: List<ValidationIssue>,
    val providerLabel: String,
    val elapsedMs: Long,
    val totalChars: Long,
    val fallbackCount: Int,
    val supportsWebPreview: Boolean
)

/**
 * Single-stream Direct AI Coding Engine.
 * Zero analysis calls, zero research calls, zero planning calls, zero confirmation steps.
 * Sends the user prompt straight to the configured AI provider and streams real project files.
 */
class DirectCodingEngine(
    private val repository: ProjectRepository
) {
    suspend fun generateAndSave(
        project: Project,
        userPrompt: String,
        projectType: ProjectType,
        existingFiles: List<ProjectFile>,
        history: List<ChatMessage>,
        attachments: List<AttachmentItem>,
        provider: AiProvider,
        onResetStream: () -> Unit,
        onStreamEvent: (DirectStreamEvent) -> Unit,
        onProviderUpdated: (String) -> Unit,
        onValidationStarted: () -> Unit
    ): DirectCodingResult {
        val startMs = System.currentTimeMillis()
        val parser = DirectStreamParser(projectType)
        val systemPrompt = buildDirectSystemPrompt(projectType)
        val promptBody = buildDirectUserPrompt(
            userPrompt = userPrompt,
            projectType = projectType,
            existingFiles = existingFiles,
            history = history,
            attachments = attachments
        )
        val images = attachments.mapNotNull { it.imageBitmap }
        val streamChars = longArrayOf(0L)

        currentCoroutineContext().ensureActive()
        repository.updateProjectMeta(projectId = project.id, status = ProjectStatus.BUILDING)

        val streamResult = try {
            provider.generateTextStream(
                systemPrompt = systemPrompt,
                userPrompt = promptBody,
                images = images,
                maxOutputTokens = 16384,
                onResetStream = {
                    parser.reset()
                    streamChars[0] = 0L
                    onResetStream()
                },
                onChunk = { delta ->
                    streamChars[0] += delta.length.toLong()
                    parser.feed(delta).forEach(onStreamEvent)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            repository.updateProjectMeta(projectId = project.id, status = ProjectStatus.ERROR)
            throw e
        }

        onProviderUpdated(streamResult.providerLabel)
        val (trailingEvents, parsedFiles) = parser.finish()
        trailingEvents.forEach(onStreamEvent)

        if (parsedFiles.isEmpty()) {
            repository.updateProjectMeta(projectId = project.id, status = ProjectStatus.ERROR)
            throw IllegalStateException("The AI returned no project files. Please rephrase your prompt and retry.")
        }

        onValidationStarted()
        val targetFramework = resolveFramework(projectType, parser.projectMeta.framework, parsedFiles)
        val mergedMap = linkedMapOf<String, ProjectFile>()
        existingFiles.forEach { mergedMap[it.path] = it }

        val savedFiles = mutableListOf<ProjectFile>()
        val nextFileVersion = (project.versionNumber + 1L).coerceAtLeast(1L)
        for (pf in parsedFiles) {
            currentCoroutineContext().ensureActive()
            val savedId = repository.upsertProjectFile(
                projectId = project.id,
                path = pf.path,
                language = pf.language,
                content = pf.content,
                version = nextFileVersion
            ).getOrThrow()
            val fileModel = ProjectFile(
                id = savedId,
                userId = project.userId,
                projectId = project.id,
                path = pf.path,
                language = pf.language,
                content = pf.content,
                version = nextFileVersion
            )
            mergedMap[pf.path] = fileModel
            savedFiles += fileModel
        }

        val allFiles = mergedMap.values.toList()
        val issues = CodeValidator.validateProjectFiles(allFiles, targetFramework)
        val previewHtml = if (projectType == ProjectType.WEB) {
            CodeValidator.buildPreviewHtml(allFiles)
        } else null
        val supportsWebPreview = projectType == ProjectType.WEB && !previewHtml.isNullOrBlank()

        val hasFatalErrors = issues.any { it.severity == "ERROR" } ||
            (projectType == ProjectType.WEB && !supportsWebPreview)

        val resolvedName = parser.projectMeta.name
            ?.take(42)
            ?.ifBlank { null }
            ?: project.name.ifBlank { userPrompt.take(30).trim() }

        val nextVersion = (project.versionNumber + 1L).coerceAtLeast(1L)
        repository.updateProjectMeta(
            projectId = project.id,
            name = resolvedName,
            description = parser.projectMeta.summary ?: project.description.ifBlank { userPrompt.take(160) },
            framework = targetFramework,
            projectType = projectType,
            status = if (hasFatalErrors) ProjectStatus.ERROR else ProjectStatus.READY,
            fileCount = allFiles.size.toLong(),
            versionNumber = nextVersion
        )
        runCatching {
            repository.saveVersionSnapshot(
                projectId = project.id,
                versionNumber = nextVersion,
                summary = parser.projectMeta.summary ?: "Direct build: ${userPrompt.take(80)}",
                files = allFiles
            )
        }

        val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val readyMessage = if (hasFatalErrors) {
            val detail = issues.firstOrNull { it.severity == "ERROR" }?.message
                ?: "Missing index.html for web preview."
            "Generated ${savedFiles.size} file(s), but validation found an issue: $detail"
        } else {
            READY_CHAT_MESSAGE
        }

        return DirectCodingResult(
            projectName = resolvedName,
            summary = readyMessage,
            framework = targetFramework,
            savedFiles = savedFiles,
            validationIssues = issues,
            providerLabel = streamResult.providerLabel,
            elapsedMs = elapsedMs,
            totalChars = streamChars[0],
            fallbackCount = if (streamResult.usedFallback) 1 else 0,
            supportsWebPreview = supportsWebPreview && !hasFatalErrors
        )
    }

    private fun resolveFramework(
        projectType: ProjectType,
        hinted: String?,
        files: List<ParsedDirectFile>
    ): ProjectFramework = when (projectType) {
        ProjectType.ANDROID -> ProjectFramework.ANDROID_COMPOSE
        ProjectType.WEB -> {
            if (hinted.equals(ProjectFramework.REACT_WEB.name, true) ||
                files.any { it.path.endsWith(".jsx", true) || it.path.endsWith(".tsx", true) }
            ) {
                ProjectFramework.REACT_WEB
            } else {
                ProjectFramework.HTML_JS
            }
        }
    }

    companion object {
        const val READY_CHAT_MESSAGE =
            "Your app is ready! I've created your application. You can now preview it, explore the code, or tell me what changes you'd like."

        fun buildDirectSystemPrompt(projectType: ProjectType): String {
            val stackGuidance = when (projectType) {
                ProjectType.WEB -> """
                    TARGET PLATFORM: Responsive Web Application (HTML, CSS, vanilla JS or lightweight browser-ready code).
                    REQUIRED: Always include a complete, self-contained `index.html` that runs directly in a sandboxed WebView without requiring npm install or a bundler.
                    Include `styles.css` and `app.js` cleanly linked via relative paths (`./styles.css`, `./app.js`), or clean inline CSS/JS when appropriate.
                    Use modern light-mode UI, responsive layouts for both mobile 9:16 and desktop, smooth animations, real client-side interactivity, safe storage fallbacks (try/catch around localStorage), and zero placeholder TODOs.
                    NEVER generate Android/Kotlin files.
                """.trimIndent()

                ProjectType.ANDROID -> """
                    TARGET PLATFORM: Native Android Application (Kotlin + Jetpack Compose + Material Design 3).
                    Include: `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/abhi/generated/MainActivity.kt`, and `app/src/main/res/values/strings.xml` (plus clean UI screen files as needed).
                    Use modern Kotlin, Material 3 Light Mode, edge-to-edge layout, real state management, and proper 48.dp touch targets.
                    NEVER generate HTML/CSS/JS websites.
                """.trimIndent()
            }

            return """
                You are ABHI AI CODING ENGINE — a direct code generator.
                DO NOT write analysis, research, plans, explanations, or conversational preamble.
                IMMEDIATELY start emitting real, complete, production-ready project files using this EXACT delimiter format:

                <<<FILE path="relative/path.ext" lang="language">>>
                <complete file contents with NO markdown code fences>
                <<<END_FILE>>>

                After the last file, emit one metadata line:
                <<<PROJECT_META name="Short App Name" framework="${if (projectType == ProjectType.ANDROID) "ANDROID_COMPOSE" else "HTML_JS"}" summary="One sentence describing the app">>>

                $stackGuidance
                Always write complete working code for every file—never truncate, never leave ellipses or stubs.
            """.trimIndent()
        }

        fun buildDirectUserPrompt(
            userPrompt: String,
            projectType: ProjectType,
            existingFiles: List<ProjectFile>,
            history: List<ChatMessage>,
            attachments: List<AttachmentItem>
        ): String = buildString {
            appendLine("USER REQUEST (${projectType.shortLabel}):")
            appendLine(userPrompt)
            if (attachments.isNotEmpty()) {
                appendLine()
                appendLine("ATTACHMENTS:")
                attachments.forEach { att ->
                    appendLine("- ${att.name} (${att.mimeType})")
                    val excerpt = att.textContent
                    if (!excerpt.isNullOrBlank()) {
                        appendLine(excerpt.take(1500))
                    }
                }
            }
            if (existingFiles.isNotEmpty()) {
                appendLine()
                appendLine("EXISTING PROJECT FILES (update only what is needed, preserve working features):")
                existingFiles.take(8).forEach { file ->
                    appendLine("FILE: ${file.path}")
                    appendLine(file.content.take(2500))
                    appendLine("---")
                }
            }
            val recent = history.takeLast(4)
            if (recent.isNotEmpty()) {
                appendLine()
                appendLine("RECENT CONTEXT:")
                recent.forEach { msg ->
                    appendLine("${msg.roleEnum.name}: ${msg.content.take(300)}")
                }
            }
        }
    }
}
