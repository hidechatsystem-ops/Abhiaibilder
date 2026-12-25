package com.example.util

import com.example.data.model.EnvKeyMetadata
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ZipExporter {

    private val excludedNames = setOf(".env", ".env.local", ".env.production", "debug.keystore", "credentials.json")

    fun buildEnvExample(envKeys: List<EnvKeyMetadata>): String {
        if (envKeys.isEmpty()) {
            return "# No external API keys required for this project.\n# Add your own keys here if you extend the app.\n"
        }
        return buildString {
            appendLine("# Environment Variables Template")
            appendLine("# Copy this file to .env and fill in your real values locally.")
            appendLine("# NEVER commit or share real secret values.")
            appendLine()
            envKeys.forEach { key ->
                if (key.description.isNotBlank()) {
                    appendLine("# ${key.description.replace('\n', ' ')}")
                }
                val safePlaceholder = key.placeholder.ifBlank { "YOUR_${key.keyName}_HERE" }
                appendLine("${key.keyName}=$safePlaceholder")
                appendLine()
            }
        }
    }

    suspend fun exportProjectZip(
        outputStream: OutputStream,
        project: Project,
        files: List<ProjectFile>,
        envKeys: List<EnvKeyMetadata>,
        secretValuesToRedact: List<String>,
        onProgress: (Float, String) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val entries = linkedMapOf<String, String>()

            files.forEach { file ->
                val cleanPath = CodeValidator.sanitizeRelativePath(file.path) ?: return@forEach
                val fileName = cleanPath.substringAfterLast('/').lowercase()
                if (fileName in excludedNames || cleanPath.contains("node_modules/")) {
                    return@forEach
                }
                entries[cleanPath] = redactSecrets(file.content, secretValuesToRedact)
            }

            // Ensure required templates/docs are always included cleanly
            if (!entries.containsKey(".env.example")) {
                entries[".env.example"] = buildEnvExample(envKeys)
            }
            if (!entries.containsKey("README.md")) {
                entries["README.md"] = buildDefaultReadme(project, envKeys)
            }
            if (!entries.containsKey("ENV_SETUP_GUIDE.md")) {
                entries["ENV_SETUP_GUIDE.md"] = buildEnvSetupGuide(project, envKeys)
            }
            if (project.frameworkEnum == ProjectFramework.FLUTTER_DART && !entries.containsKey("pubspec.yaml")) {
                entries["pubspec.yaml"] = buildFallbackPubspec(project.name)
            }
            if ((project.frameworkEnum == ProjectFramework.REACT_WEB || project.frameworkEnum == ProjectFramework.NODE_API) &&
                !entries.containsKey("package.json")
            ) {
                entries["package.json"] = buildFallbackPackageJson(project.name)
            }

            if (project.projectTypeEnum == ProjectType.ANDROID) {
                if (!entries.containsKey("settings.gradle.kts")) {
                    entries["settings.gradle.kts"] = buildFallbackSettingsGradle(project.name)
                }
                if (!entries.containsKey("app/src/main/res/values/strings.xml")) {
                    entries["app/src/main/res/values/strings.xml"] = buildFallbackStringsXml(project.name)
                }
            }

            val folderSlug = project.name.lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .take(28)
                .ifBlank { "abhi-project" }
            val rootFolder = when {
                project.projectType.equals(ProjectType.ANDROID.wireValue, ignoreCase = true) -> "$folderSlug-android"
                project.projectType.equals(ProjectType.WEB.wireValue, ignoreCase = true) -> "$folderSlug-web"
                else -> ""
            }

            val total = entries.size.coerceAtLeast(1)
            var written = 0
            ZipOutputStream(outputStream).use { zos ->
                entries.forEach { (path, content) ->
                    val zipPath = if (rootFolder.isNotEmpty()) "$rootFolder/$path" else path
                    onProgress(written.toFloat() / total.toFloat(), "Packing $zipPath")
                    val entry = ZipEntry(zipPath)
                    zos.putNextEntry(entry)
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    written++
                }
                zos.finish()
            }
            onProgress(1f, "Exported $written files securely")
            Result.success(written)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun redactSecrets(content: String, secretValues: List<String>): String {
        var sanitized = content
        val allSecrets = buildList {
            addAll(secretValues)
            val envOrKey = com.example.data.ai.OpenRouterEnvConfig.envApiKey
            if (envOrKey.length >= 8) add(envOrKey)
        }
        allSecrets.forEach { secret ->
            if (secret.length >= 8 && sanitized.contains(secret)) {
                sanitized = sanitized.replace(secret, "REDACTED_SECRET_USE_ENV")
            }
        }
        return sanitized
    }

    private fun buildDefaultReadme(project: Project, envKeys: List<EnvKeyMetadata>): String = buildString {
        appendLine("# ${project.name}")
        appendLine()
        appendLine(project.description.ifBlank { "Generated with ABHI AI Builder." })
        appendLine()
        appendLine("## Project Type")
        appendLine("- Type: ${project.projectTypeEnum.label} (`${project.projectTypeEnum.wireValue}`)")
        appendLine("- Framework: ${project.frameworkEnum.label}")
        appendLine("- Version: v${project.versionNumber}")
        appendLine()
        if (project.projectTypeEnum == ProjectType.ANDROID) {
            appendLine("## Build & Run (Android Studio / Gradle)")
            appendLine("1. Open this folder in Android Studio (or run `./gradlew assembleDebug` for APK / `./gradlew bundleRelease` for AAB).")
            appendLine("2. Run on an Android Emulator or physical Android device.")
            appendLine()
        }
        if (project.setupGuide.isNotBlank()) {
            appendLine("## Setup Instructions")
            appendLine(project.setupGuide)
            appendLine()
        }
        if (envKeys.isNotEmpty()) {
            appendLine("## Environment Variables")
            appendLine("See `ENV_SETUP_GUIDE.md` and copy `.env.example` to `.env`.")
            appendLine("Real API credentials were excluded from this export.")
        }
    }

    private fun buildEnvSetupGuide(project: Project, envKeys: List<EnvKeyMetadata>): String = buildString {
        appendLine("# Environment Variables Setup Guide — ${project.name}")
        appendLine()
        appendLine("Real API keys and secrets are **never** included in exported ZIP archives.")
        appendLine("1. Copy `.env.example` to `.env` in your project root.")
        appendLine("2. Fill in the values below in your local or server-side environment.")
        appendLine("3. Never commit `.env` to Git.")
        appendLine()
        if (envKeys.isEmpty()) {
            appendLine("No external API keys are currently required by this project.")
        } else {
            appendLine("| Variable | Required | Description |")
            appendLine("| --- | --- | --- |")
            envKeys.forEach { key ->
                appendLine("| `${key.keyName}` | ${if (key.required) "Yes" else "Optional"} | ${key.description.replace('|', '/')} |")
            }
        }
    }

    private fun buildFallbackPackageJson(name: String): String {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "abhi-app" }
        return """
            {
              "name": "$slug",
              "private": true,
              "version": "1.0.0",
              "scripts": {
                "dev": "vite",
                "build": "vite build"
              }
            }
        """.trimIndent()
    }

    private fun buildFallbackPubspec(name: String): String {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "abhi_flutter_app" }
        return """
            name: $slug
            description: Generated with ABHI AI Builder
            version: 1.0.0+1
            environment:
              sdk: ">=3.0.0 <4.0.0"
            dependencies:
              flutter:
                sdk: flutter
        """.trimIndent()
    }

    private fun buildFallbackSettingsGradle(name: String): String {
        val safeName = name.replace("\"", "").trim().ifBlank { "AbhiAndroidApp" }
        return """
            rootProject.name = "$safeName"
            include(":app")
        """.trimIndent()
    }

    private fun buildFallbackStringsXml(name: String): String {
        val safeName = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").trim().ifBlank { "ABHI App" }
        return """
            <resources>
                <string name="app_name">$safeName</string>
            </resources>
        """.trimIndent()
    }
}
