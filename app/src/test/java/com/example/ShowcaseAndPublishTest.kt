package com.example

import com.example.data.model.AppTab
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectType
import com.example.data.model.ValidationIssue
import com.example.util.PublishService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ShowcaseAndPublishTest {

    @Test
    fun showcaseVideoRawResourceExistsAndIsNonEmpty() {
        val context = RuntimeEnvironment.getApplication()
        val resId = context.resources.getIdentifier("abhi_showcase", "raw", context.packageName)
        assertTrue("Expected res/raw/abhi_showcase.mp4 to exist", resId != 0)
        context.resources.openRawResource(resId).use { stream ->
            val bytes = stream.readBytes()
            assertTrue("Expected showcase MP4 to be non-empty (>50KB)", bytes.size > 50_000)
        }
    }

    @Test
    fun appTabEntriesMatchFiveTabStudioNavigation() {
        assertEquals(
            listOf(AppTab.CHAT, AppTab.CODING, AppTab.CODE, AppTab.PREVIEW, AppTab.PUBLISH),
            AppTab.entries.toList()
        )
        assertEquals("Publish", AppTab.PUBLISH.label)
    }

    @Test
    fun buildStandaloneHtmlBundleInlinesAssetsAndReturnsNullWithoutHtml() {
        val webFiles = listOf(
            ProjectFile(
                path = "index.html",
                language = "html",
                content = "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"styles.css\"></head><body><h1>Hello</h1><script src=\"app.js\"></script></body></html>"
            ),
            ProjectFile(
                path = "styles.css",
                language = "css",
                content = "h1 { color: #6D28D9; }"
            ),
            ProjectFile(
                path = "app.js",
                language = "javascript",
                content = "console.log('ready');"
            )
        )
        val bundled = PublishService.buildStandaloneHtmlBundle(webFiles)
        assertNotNull(bundled)
        assertTrue(bundled!!.contains("h1 { color: #6D28D9; }"))
        assertTrue(bundled.contains("console.log('ready');"))

        val androidOnly = listOf(
            ProjectFile(path = "MainActivity.kt", language = "kotlin", content = "class MainActivity")
        )
        assertNull(PublishService.buildStandaloneHtmlBundle(androidOnly))
    }

    @Test
    fun validateWebhookUrlEnforcesHttpsAndRejectsInvalidInputs() {
        assertTrue(PublishService.validateWebhookUrl("").isFailure)
        assertTrue(PublishService.validateWebhookUrl("http://example.com/deploy").isFailure)
        assertTrue(PublishService.validateWebhookUrl("not-a-url").isFailure)
        assertTrue(PublishService.validateWebhookUrl("https://").isFailure)

        val valid = PublishService.validateWebhookUrl("  https://deploy.example.com/hook  ")
        assertTrue(valid.isSuccess)
        assertEquals("https://deploy.example.com/hook", valid.getOrNull())
    }

    @Test
    fun parseDeployedUrlNeverFabricatesMissingUrls() {
        assertNull(PublishService.parseDeployedUrl(""))
        assertNull(PublishService.parseDeployedUrl("""{"status":"ok"}"""))
        assertNull(PublishService.parseDeployedUrl("""{"url":"javascript:alert(1)"}"""))
        assertEquals(
            "https://my-app.example.com",
            PublishService.parseDeployedUrl("""{"deploymentUrl":"https://my-app.example.com"}""")
        )
    }

    @Test
    fun shareSummaryIsHonestWhenNotDeployed() {
        val project = Project(
            name = "Demo Web",
            projectType = ProjectType.WEB.wireValue,
            framework = ProjectFramework.HTML_JS.name,
            versionNumber = 2L
        )
        val files = listOf(ProjectFile(path = "index.html", language = "html", content = "<html></html>"))
        val issues = listOf(ValidationIssue("index.html", "WARNING", "Sample warning"))

        val localSummary = PublishService.buildShareSummary(project, files, issues, deployedUrl = null)
        assertTrue(localSummary.contains("Not deployed online"))

        val liveSummary = PublishService.buildShareSummary(project, files, issues, deployedUrl = "https://demo.example.com")
        assertTrue(liveSummary.contains("https://demo.example.com"))
    }

    @Test
    fun androidGradleReadyChecksManifestAndKotlin() {
        assertFalse(PublishService.isAndroidGradleReady(emptyList()))
        assertFalse(
            PublishService.isAndroidGradleReady(
                listOf(ProjectFile(path = "index.html", language = "html", content = "<html/>"))
            )
        )
        assertTrue(
            PublishService.isAndroidGradleReady(
                listOf(
                    ProjectFile(path = "app/src/main/AndroidManifest.xml", language = "xml", content = "<manifest></manifest>"),
                    ProjectFile(path = "app/src/main/java/MainActivity.kt", language = "kotlin", content = "class MainActivity")
                )
            )
        )
    }
}
