package com.example

import com.example.data.ai.DirectCodingEngine
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectType
import com.example.util.CodeValidator
import com.example.util.ZipExporter
import kotlinx.coroutines.runBlocking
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
class ProjectTypeSelectorTest {

    @Test
    fun projectTypeEnum_resolvesExplicitAndLegacyProjectsSafely() {
        assertEquals(ProjectType.ANDROID, Project(projectType = "android").projectTypeEnum)
        assertEquals(ProjectType.WEB, Project(projectType = "web").projectTypeEnum)
        // Legacy projects without projectType field fall back cleanly from framework
        assertEquals(ProjectType.WEB, Project(projectType = "", framework = ProjectFramework.HTML_JS.name).projectTypeEnum)
        assertEquals(ProjectType.ANDROID, Project(projectType = "", framework = ProjectFramework.ANDROID_COMPOSE.name).projectTypeEnum)
    }

    @Test
    fun directCodingEngine_strictlyIsolatesAndroidAndWebSystemPrompts() {
        val androidPrompt = DirectCodingEngine.buildDirectSystemPrompt(ProjectType.ANDROID)
        assertTrue(androidPrompt.contains("ANDROID_COMPOSE"))
        assertTrue(androidPrompt.contains("NEVER generate HTML/CSS/JS websites"))
        assertTrue(androidPrompt.contains("settings.gradle.kts"))
        assertTrue(androidPrompt.contains("MainActivity.kt"))

        val webPrompt = DirectCodingEngine.buildDirectSystemPrompt(ProjectType.WEB)
        assertTrue(webPrompt.contains("index.html"))
        assertTrue(webPrompt.contains("NEVER generate Android/Kotlin files"))
        assertTrue(webPrompt.contains("HTML_JS"))
    }

    @Test
    fun codeValidator_detectsAndroidStructureErrorsAndCrossTypeContamination() {
        val validAndroid = listOf(
            ProjectFile(path = "settings.gradle.kts", language = "kotlin", content = "rootProject.name = \"Demo\"\ninclude(\":app\")"),
            ProjectFile(path = "app/build.gradle.kts", language = "kotlin", content = "plugins { id(\"com.android.application\") }"),
            ProjectFile(path = "app/src/main/AndroidManifest.xml", language = "xml", content = "<manifest><application/></manifest>"),
            ProjectFile(path = "app/src/main/java/com/abhi/generated/MainActivity.kt", language = "kotlin", content = "class MainActivity { fun hi() {} }"),
            ProjectFile(path = "app/src/main/res/values/strings.xml", language = "xml", content = "<resources><string name=\"app_name\">Demo</string></resources>")
        )
        val cleanIssues = CodeValidator.validateProjectFiles(validAndroid, ProjectFramework.ANDROID_COMPOSE)
        assertTrue(cleanIssues.none { it.severity == "ERROR" })

        val pollutedAndroid = validAndroid + ProjectFile(path = "index.html", language = "html", content = "<html></html>")
        val pollutedIssues = CodeValidator.validateProjectFiles(pollutedAndroid, ProjectFramework.ANDROID_COMPOSE)
        assertTrue(pollutedIssues.any { it.severity == "ERROR" && it.filePath == "index.html" })

        val pollutedWeb = listOf(
            ProjectFile(path = "index.html", language = "html", content = "<!doctype html><html><body>Hi</body></html>"),
            ProjectFile(path = "MainActivity.kt", language = "kotlin", content = "class MainActivity {}")
        )
        val webIssues = CodeValidator.validateProjectFiles(pollutedWeb, ProjectFramework.HTML_JS)
        assertTrue(webIssues.any { it.severity == "ERROR" && it.filePath == "MainActivity.kt" })
    }

    @Test
    fun zipExporter_usesSeparateRootFoldersForAndroidAndWeb() = runBlocking {
        val androidOut = ByteArrayOutputStream()
        val androidProj = Project(id = "a1", name = "Habit Tracker", projectType = "android", framework = "ANDROID_COMPOSE")
        ZipExporter.exportProjectZip(
            outputStream = androidOut,
            project = androidProj,
            files = listOf(ProjectFile(path = "app/src/main/java/com/abhi/generated/MainActivity.kt", language = "kotlin", content = "class MainActivity {}")),
            envKeys = emptyList(),
            secretValuesToRedact = emptyList(),
            onProgress = { _, _ -> }
        )
        val androidEntries = readZipEntries(androidOut.toByteArray())
        assertTrue(androidEntries.all { it.startsWith("habit-tracker-android/") })
        assertTrue(androidEntries.any { it.endsWith("settings.gradle.kts") })
        assertTrue(androidEntries.any { it.endsWith("app/src/main/res/values/strings.xml") })

        val webOut = ByteArrayOutputStream()
        val webProj = Project(id = "w1", name = "Habit Tracker", projectType = "web", framework = "HTML_JS")
        ZipExporter.exportProjectZip(
            outputStream = webOut,
            project = webProj,
            files = listOf(ProjectFile(path = "index.html", language = "html", content = "<!doctype html><html></html>")),
            envKeys = emptyList(),
            secretValuesToRedact = emptyList(),
            onProgress = { _, _ -> }
        )
        val webEntries = readZipEntries(webOut.toByteArray())
        assertTrue(webEntries.all { it.startsWith("habit-tracker-web/") })
        assertTrue(webEntries.any { it.endsWith("index.html") })
    }

    private fun readZipEntries(bytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                names.add(entry.name)
                entry = zis.nextEntry
            }
        }
        return names
    }
}
