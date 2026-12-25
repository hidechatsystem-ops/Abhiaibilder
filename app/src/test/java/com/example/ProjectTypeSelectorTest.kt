package com.example

import com.example.data.ai.AgentOrchestrator
import com.example.data.ai.RequestClassifier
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
    fun requestClassifier_strictlyRespectsSelectedProjectType() {
        val androidClass = RequestClassifier.classify(
            prompt = "Build a React landing page website with Tailwind CSS",
            selectedProjectType = ProjectType.ANDROID
        )
        assertEquals(ProjectFramework.ANDROID_COMPOSE, androidClass.targetFrameworkHint)

        val webClass = RequestClassifier.classify(
            prompt = "Build a Kotlin Jetpack Compose Android app with Material 3",
            selectedProjectType = ProjectType.WEB
        )
        assertEquals(ProjectFramework.HTML_JS, webClass.targetFrameworkHint)

        val webReactClass = RequestClassifier.classify(
            prompt = "Create a React dashboard website",
            selectedProjectType = ProjectType.WEB
        )
        assertEquals(ProjectFramework.REACT_WEB, webReactClass.targetFrameworkHint)
    }

    @Test
    fun parseAgentPlan_androidModeDropsWebFilesAndEnsuresGradleManifestAndKotlin() {
        val project = Project(id = "p1", name = "ExpenseTracker", projectType = "android", framework = "ANDROID_COMPOSE")
        // Simulate an LLM mistakenly returning web files inside an Android project
        val mixedJson = """
            {
              "projectName": "ExpenseTracker",
              "description": "Native expense tracker",
              "framework": "HTML_JS",
              "files": [
                {"path": "index.html", "language": "html", "purpose": "stray web file"},
                {"path": "styles.css", "language": "css", "purpose": "stray css file"},
                {"path": "app/src/main/java/com/abhi/generated/MainActivity.kt", "language": "kotlin", "purpose": "Main screen"}
              ],
              "envKeys": []
            }
        """.trimIndent()

        val plan = AgentOrchestrator.parseAgentPlan(mixedJson, project, "Expense tracker", ProjectType.ANDROID)
        assertEquals(ProjectFramework.ANDROID_COMPOSE, plan.framework)
        val paths = plan.files.map { it.path }
        assertFalse(paths.any { it.endsWith(".html") || it.endsWith(".css") })
        assertTrue(paths.any { it.endsWith("settings.gradle.kts") })
        assertTrue(paths.any { it.endsWith("app/build.gradle.kts") })
        assertTrue(paths.any { it.endsWith("AndroidManifest.xml") })
        assertTrue(paths.any { it.endsWith("MainActivity.kt") })
        assertTrue(paths.any { it.endsWith("strings.xml") })
    }

    @Test
    fun parseAgentPlan_webModeDropsAndroidFilesAndEnsuresIndexHtml() {
        val project = Project(id = "p2", name = "PortfolioSite", projectType = "web", framework = "HTML_JS")
        // Simulate an LLM mistakenly returning Kotlin/Gradle files inside a Website project
        val mixedJson = """
            {
              "projectName": "PortfolioSite",
              "description": "Modern web portfolio",
              "framework": "ANDROID_COMPOSE",
              "files": [
                {"path": "settings.gradle.kts", "language": "kotlin", "purpose": "stray gradle"},
                {"path": "app/src/main/AndroidManifest.xml", "language": "xml", "purpose": "stray manifest"},
                {"path": "app/src/main/java/com/abhi/generated/MainActivity.kt", "language": "kotlin", "purpose": "stray kt"},
                {"path": "styles.css", "language": "css", "purpose": "site styles"}
              ],
              "envKeys": []
            }
        """.trimIndent()

        val plan = AgentOrchestrator.parseAgentPlan(mixedJson, project, "Portfolio website", ProjectType.WEB)
        assertEquals(ProjectFramework.HTML_JS, plan.framework)
        val paths = plan.files.map { it.path }
        assertFalse(paths.any { it.endsWith(".kt") || it.endsWith(".kts") || it.endsWith("AndroidManifest.xml") })
        assertTrue(paths.any { it == "index.html" })
        assertTrue(paths.any { it == "styles.css" })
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
