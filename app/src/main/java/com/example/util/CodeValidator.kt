package com.example.util

import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ValidationIssue
import org.json.JSONArray
import org.json.JSONObject

object CodeValidator {

    private val secretPatterns = listOf(
        Regex("AIza[0-9A-Za-z_\\-]{30,}") to "Possible hardcoded Google API key",
        Regex("sk-[A-Za-z0-9_\\-]{24,}") to "Possible hardcoded OpenAI/API secret",
        Regex("ghp_[A-Za-z0-9]{24,}") to "Possible hardcoded GitHub token",
        Regex("-----BEGIN (RSA |EC )?PRIVATE KEY-----") to "Hardcoded private key block"
    )

    fun inferLanguage(path: String): String {
        val ext = path.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> "html"
            "css", "scss" -> "css"
            "js", "mjs", "cjs" -> "javascript"
            "jsx" -> "jsx"
            "ts" -> "typescript"
            "tsx" -> "tsx"
            "dart" -> "dart"
            "json" -> "json"
            "yaml", "yml" -> "yaml"
            "py" -> "python"
            "kt", "kts" -> "kotlin"
            "md" -> "markdown"
            "xml" -> "xml"
            "env", "example" -> "env"
            else -> "text"
        }
    }

    fun sanitizeRelativePath(rawPath: String): String? {
        val normalized = rawPath.trim()
            .replace('\\', '/')
            .trimStart('/')
            .split('/')
            .filter { it.isNotBlank() && it != "." }
        if (normalized.isEmpty()) return null
        if (normalized.any { it == ".." || it.contains('\u0000') }) return null
        return normalized.joinToString("/")
    }

    fun validateProjectFiles(
        files: List<ProjectFile>,
        framework: ProjectFramework
    ): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val filePaths = files.mapNotNull { sanitizeRelativePath(it.path) }.toSet()

        if (files.isEmpty()) {
            issues.add(ValidationIssue("(project)", "ERROR", "No source files were generated."))
            return issues
        }

        if (framework == ProjectFramework.HTML_JS || framework == ProjectFramework.REACT_WEB) {
            val hasHtml = filePaths.any { it.endsWith(".html", ignoreCase = true) }
            if (!hasHtml) {
                issues.add(ValidationIssue("index.html", "ERROR", "Missing index.html entry point for web preview."))
            }
            val strayAndroid = filePaths.filter {
                it.endsWith(".kt", true) || it.endsWith(".kts", true) || it.endsWith("AndroidManifest.xml", true)
            }
            strayAndroid.forEach { bad ->
                issues.add(ValidationIssue(bad, "ERROR", "Android file found inside a Website project."))
            }
        }
        if (framework == ProjectFramework.ANDROID_COMPOSE) {
            if (!filePaths.any { it.endsWith("AndroidManifest.xml", ignoreCase = true) }) {
                issues.add(ValidationIssue("app/src/main/AndroidManifest.xml", "ERROR", "Missing AndroidManifest.xml."))
            }
            if (!filePaths.any { it.endsWith("build.gradle.kts", true) || it.endsWith("build.gradle", true) }) {
                issues.add(ValidationIssue("app/build.gradle.kts", "WARNING", "Missing Gradle build configuration (app/build.gradle.kts)."))
            }
            if (!filePaths.any { it.endsWith("settings.gradle.kts", true) || it.endsWith("settings.gradle", true) }) {
                issues.add(ValidationIssue("settings.gradle.kts", "WARNING", "Missing settings.gradle.kts."))
            }
            val ktFiles = files.filter { it.path.endsWith(".kt", ignoreCase = true) }
            if (ktFiles.isEmpty()) {
                issues.add(ValidationIssue("app/src/main/java/com/abhi/generated/MainActivity.kt", "ERROR", "Missing Kotlin Jetpack Compose source files."))
            } else if (ktFiles.none { it.content.contains("MainActivity") || it.content.contains("@Composable") }) {
                issues.add(ValidationIssue(ktFiles.first().path, "WARNING", "No MainActivity or @Composable screen detected."))
            }
            val strayWeb = filePaths.filter {
                it.endsWith(".html", true) || it.endsWith(".htm", true) || it.endsWith(".css", true) ||
                    it.endsWith(".jsx", true) || it.endsWith(".tsx", true)
            }
            strayWeb.forEach { bad ->
                issues.add(ValidationIssue(bad, "ERROR", "Web file found inside a native Android project."))
            }
        }
        if (framework == ProjectFramework.FLUTTER_DART) {
            if (!filePaths.any { it.endsWith("pubspec.yaml") }) {
                issues.add(ValidationIssue("pubspec.yaml", "WARNING", "Missing pubspec.yaml for Flutter project."))
            }
            if (!filePaths.any { it.endsWith("main.dart") }) {
                issues.add(ValidationIssue("lib/main.dart", "ERROR", "Missing lib/main.dart entry point."))
            }
        }

        files.forEach { file ->
            val path = file.path
            val content = file.content
            if (content.isBlank() && !path.endsWith(".gitkeep")) {
                issues.add(ValidationIssue(path, "WARNING", "File is empty."))
                return@forEach
            }

            // Secret leak check
            secretPatterns.forEach { (regex, label) ->
                if (regex.containsMatchIn(content) && !path.endsWith(".env.example")) {
                    issues.add(ValidationIssue(path, "ERROR", "$label detected — replace with environment variable reference."))
                }
            }

            when (file.language.lowercase()) {
                "json" -> {
                    val trimmed = content.trim()
                    try {
                        if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                    } catch (e: Exception) {
                        issues.add(ValidationIssue(path, "ERROR", "Invalid JSON: ${e.message?.take(120)}"))
                    }
                }
                "html" -> {
                    if (!content.contains("<html", ignoreCase = true) && !content.contains("<!doctype", ignoreCase = true)) {
                        issues.add(ValidationIssue(path, "WARNING", "Missing <!DOCTYPE html> or <html> root tag."))
                    }
                    if (content.contains("<script", ignoreCase = true) && !content.contains("</script>", ignoreCase = true)) {
                        issues.add(ValidationIssue(path, "ERROR", "Unclosed <script> tag."))
                    }
                    if (content.contains("<style", ignoreCase = true) && !content.contains("</style>", ignoreCase = true)) {
                        issues.add(ValidationIssue(path, "ERROR", "Unclosed <style> tag."))
                    }
                }
                "css" -> {
                    val openBraces = content.count { it == '{' }
                    val closeBraces = content.count { it == '}' }
                    if (openBraces != closeBraces) {
                        issues.add(ValidationIssue(path, "ERROR", "Unbalanced CSS braces: $openBraces '{' vs $closeBraces '}'."))
                    }
                }
                "javascript", "jsx", "typescript", "tsx", "dart", "kotlin" -> {
                    val deltaBraces = countBracesIgnoringStrings(content)
                    if (deltaBraces != 0) {
                        issues.add(ValidationIssue(path, "ERROR", "Unbalanced curly braces (diff=$deltaBraces)."))
                    }
                }
                "xml" -> {
                    if (path.endsWith("AndroidManifest.xml", true) &&
                        (!content.contains("<manifest", true) || !content.contains("</manifest>", true))
                    ) {
                        issues.add(ValidationIssue(path, "ERROR", "AndroidManifest.xml is missing <manifest> root tags."))
                    }
                    if (path.endsWith("strings.xml", true) &&
                        (!content.contains("<resources", true) || !content.contains("</resources>", true))
                    ) {
                        issues.add(ValidationIssue(path, "ERROR", "strings.xml is missing <resources> root tags."))
                    }
                }
            }
        }
        return issues
    }

    private fun countBracesIgnoringStrings(code: String): Int {
        var balance = 0
        var inSingle = false
        var inDouble = false
        var inTemplate = false
        var escaped = false
        var i = 0
        while (i < code.length) {
            val c = code[i]
            val next = if (i + 1 < code.length) code[i + 1] else '\u0000'
            if (!inSingle && !inDouble && !inTemplate) {
                if (c == '/' && next == '/') {
                    while (i < code.length && code[i] != '\n') i++
                    continue
                }
                if (c == '/' && next == '*') {
                    i += 2
                    while (i + 1 < code.length && !(code[i] == '*' && code[i + 1] == '/')) i++
                    i += 2
                    continue
                }
            }
            if (escaped) {
                escaped = false
                i++
                continue
            }
            if (c == '\\' && (inSingle || inDouble || inTemplate)) {
                escaped = true
                i++
                continue
            }
            when {
                c == '\'' && !inDouble && !inTemplate -> inSingle = !inSingle
                c == '"' && !inSingle && !inTemplate -> inDouble = !inDouble
                c == '`' && !inSingle && !inDouble -> inTemplate = !inTemplate
                !inSingle && !inDouble && !inTemplate -> {
                    if (c == '{') balance++
                    else if (c == '}') balance--
                }
            }
            i++
        }
        return balance
    }

    /**
     * Assembles a self-contained HTML preview document by safely inlining local CSS and JS files.
     */
    fun buildPreviewHtml(files: List<ProjectFile>): String? {
        val htmlFile = files.firstOrNull { it.path.equals("index.html", ignoreCase = true) }
            ?: files.firstOrNull { it.path.endsWith(".html", ignoreCase = true) }
            ?: return null

        var html = htmlFile.content

        val cssFiles = files.filter { it.path.endsWith(".css", ignoreCase = true) }
        val jsFiles = files.filter { it.path.endsWith(".js", ignoreCase = true) || it.path.endsWith(".mjs", ignoreCase = true) }

        // Inline referenced local stylesheets
        cssFiles.forEach { css ->
            val name = css.path.substringAfterLast('/')
            val linkRegex = Regex(
                """<link[^>]+href=["'](?:\./)?(?:[^"']*?/)?${Regex.escape(name)}["'][^>]*>""",
                RegexOption.IGNORE_CASE
            )
            if (linkRegex.containsMatchIn(html)) {
                html = linkRegex.replace(html) { "<style>\n${css.content}\n</style>" }
            } else if (!html.contains(css.content.take(40))) {
                html = injectBeforeTag(html, "</head>", "<style>\n${css.content}\n</style>")
            }
        }

        // Inline referenced local scripts
        jsFiles.forEach { js ->
            val name = js.path.substringAfterLast('/')
            val scriptRegex = Regex(
                """<script[^>]+src=["'](?:\./)?(?:[^"']*?/)?${Regex.escape(name)}["'][^>]*>\s*</script>""",
                RegexOption.IGNORE_CASE
            )
            if (scriptRegex.containsMatchIn(html)) {
                html = scriptRegex.replace(html) { "<script>\n${js.content}\n</script>" }
            } else if (!html.contains(js.content.take(40))) {
                html = injectBeforeTag(html, "</body>", "<script>\n${js.content}\n</script>")
            }
        }

        // Inject lightweight error & console bridge safely for Android WebView console panel
        val bridgeScript = """
            <script>
            (function(){
              window.addEventListener('error', function(e){
                console.error((e.message || 'Script error') + (e.lineno ? ' (line ' + e.lineno + ')' : ''));
              });
              window.addEventListener('unhandledrejection', function(e){
                console.error('Unhandled Promise: ' + (e.reason && e.reason.message ? e.reason.message : String(e.reason)));
              });
            })();
            </script>
        """.trimIndent()
        html = injectAfterTag(html, "<head>", bridgeScript)
        return html
    }

    private fun injectBeforeTag(html: String, closingTag: String, snippet: String): String {
        val idx = html.indexOf(closingTag, ignoreCase = true)
        return if (idx >= 0) html.substring(0, idx) + "\n$snippet\n" + html.substring(idx) else "$html\n$snippet"
    }

    private fun injectAfterTag(html: String, openingTag: String, snippet: String): String {
        val idx = html.indexOf(openingTag, ignoreCase = true)
        return if (idx >= 0) {
            val end = idx + openingTag.length
            html.substring(0, end) + "\n$snippet\n" + html.substring(end)
        } else {
            "$snippet\n$html"
        }
    }
}
