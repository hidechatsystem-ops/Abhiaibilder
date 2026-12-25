package com.example

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ProjectFile
import com.example.data.preview.HtmlLabStore
import com.example.data.preview.LocalPreviewServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HtmlLabAndLiveBrowserTest {

    private fun sampleFiles(): List<ProjectFile> = listOf(
        ProjectFile(
            id = "f1",
            path = "index.html",
            language = "html",
            content = "<!doctype html><html><head><title>Demo</title></head><body><h1>Hi</h1><script src=\"app.js\"></script></body></html>"
        ),
        ProjectFile(
            id = "f2",
            path = "app.js",
            language = "javascript",
            content = "console.log('ready'); const k = 'sk-secret-value-123456';"
        ),
        ProjectFile(
            id = "f3",
            path = ".env.local",
            language = "env",
            content = "API_KEY=sk-secret-value-123456"
        ),
        ProjectFile(
            id = "f4",
            path = "google-services.json",
            language = "json",
            content = "{\"project_info\":{}}"
        )
    )

    @Test
    fun createSession_generatesUniqueIsolatedOrigins() {
        val s1 = LocalPreviewServer.createSession("p1", "My Cool App")
        val s2 = LocalPreviewServer.createSession("p1", "My Cool App")
        val s3 = LocalPreviewServer.createSession("p2", "Other Project")

        assertTrue(s1.host.endsWith(LocalPreviewServer.PREVIEW_DOMAIN_SUFFIX))
        assertTrue(s1.origin.startsWith("https://"))
        assertNotEquals(s1.host, s2.host)
        assertNotEquals(s1.host, s3.host)
    }

    @Test
    fun interceptRequest_servesHtmlWithBridgeAndSecurityHeaders() {
        val session = LocalPreviewServer.createSession("p1", "Shop Demo")
        val uri = Uri.parse("${session.origin}/index.html")
        val res = LocalPreviewServer.interceptRequest(session, sampleFiles(), uri)

        assertNotNull(res)
        assertEquals(200, res!!.statusCode)
        assertEquals("text/html", res.mimeType)
        assertEquals("nosniff", res.responseHeaders["X-Content-Type-Options"])
        assertEquals("no-referrer", res.responseHeaders["Referrer-Policy"])
        assertTrue(res.responseHeaders["Content-Security-Policy"].orEmpty().contains("frame-ancestors 'none'"))
        val body = res.data.bufferedReader().use { it.readText() }
        assertTrue(body.contains("__abhiBridgeReady"))
        assertTrue(body.contains("<h1>Hi</h1>"))
    }

    @Test
    fun interceptRequest_servesJsAndRedactsSecrets() {
        val session = LocalPreviewServer.createSession("p1", "Shop Demo")
        val uri = Uri.parse("${session.origin}/app.js")
        val res = LocalPreviewServer.interceptRequest(
            session = session,
            files = sampleFiles(),
            uri = uri,
            secretsToRedact = listOf("sk-secret-value-123456")
        )

        assertNotNull(res)
        assertEquals(200, res!!.statusCode)
        assertEquals("application/javascript", res.mimeType)
        val body = res.data.bufferedReader().use { it.readText() }
        assertFalse(body.contains("sk-secret-value-123456"))
        assertTrue(body.contains("[REDACTED]"))
    }

    @Test
    fun interceptRequest_blocksEnvAndCredentialsAndCrossSessionAndStoppedSession() {
        val session = LocalPreviewServer.createSession("p1", "Shop Demo")
        val other = LocalPreviewServer.createSession("p2", "Other Demo")

        val envRes = LocalPreviewServer.interceptRequest(session, sampleFiles(), Uri.parse("${session.origin}/.env.local"))
        assertEquals(403, envRes?.statusCode)

        val gsRes = LocalPreviewServer.interceptRequest(session, sampleFiles(), Uri.parse("${session.origin}/google-services.json"))
        assertEquals(403, gsRes?.statusCode)

        val crossRes = LocalPreviewServer.interceptRequest(session, sampleFiles(), Uri.parse("${other.origin}/index.html"))
        assertEquals(403, crossRes?.statusCode)

        val labCrossRes = LocalPreviewServer.interceptRequest(session, sampleFiles(), Uri.parse("${LocalPreviewServer.HTML_LAB_ORIGIN}index.html"))
        assertEquals(403, labCrossRes?.statusCode)

        val missingRes = LocalPreviewServer.interceptRequest(session, sampleFiles(), Uri.parse("${session.origin}/nope.js"))
        assertEquals(404, missingRes?.statusCode)

        val stoppedRes = LocalPreviewServer.interceptRequest(session.copy(active = false), sampleFiles(), Uri.parse("${session.origin}/index.html"))
        assertEquals(503, stoppedRes?.statusCode)
    }

    @Test
    fun isSafeRemotePreviewUrl_validatesHttpsOnlyAndBlocksMetadataIp() {
        assertTrue(LocalPreviewServer.isSafeRemotePreviewUrl("https://preview.example.com/app"))
        assertFalse(LocalPreviewServer.isSafeRemotePreviewUrl("http://insecure.example.com"))
        assertFalse(LocalPreviewServer.isSafeRemotePreviewUrl("file:///etc/passwd"))
        assertFalse(LocalPreviewServer.isSafeRemotePreviewUrl("https://169.254.169.254/latest/meta-data"))
    }

    @Test
    fun htmlLabStore_autoSavesDeduplicatesAndCapsAt15Versions() {
        val store = HtmlLabStore(ApplicationProvider.getApplicationContext())
        val savedAt = store.saveCurrentHtml("<h1>Hello Lab</h1>")
        assertTrue(savedAt > 0L)
        assertEquals("<h1>Hello Lab</h1>", store.loadCurrentHtml())
        assertEquals(savedAt, store.loadLastSavedAtMs())

        // Duplicate content should not push a second version
        val v1 = store.pushVersion("Initial", "<html>v1</html>")
        val v1Dup = store.pushVersion("Duplicate", "<html>v1</html>")
        assertEquals(1, v1.size)
        assertEquals(1, v1Dup.size)

        // Pushing 20 distinct versions caps history at 15, newest first, with unique IDs
        var latest = v1Dup
        for (i in 2..20) {
            latest = store.pushVersion("Step $i", "<html>version $i</html>")
        }
        assertEquals(15, latest.size)
        assertEquals("Step 20", latest.first().label)
        assertEquals("<html>version 20</html>", latest.first().content)
        assertEquals(15, latest.map { it.id }.toSet().size)
    }
}
