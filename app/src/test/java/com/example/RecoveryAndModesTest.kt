package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.ImageEditorService
import com.example.data.ai.ModelRegistry
import com.example.data.ai.OpenRouterEnvConfig
import com.example.data.model.ProjectFile
import com.example.data.preview.HtmlLabStore
import com.example.data.preview.LocalPreviewServer
import com.example.util.CodeValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RecoveryAndModesTest {

    @Test
    fun previewBridge_injectsStoragePolyfillForNullLocalAndSessionStorage() {
        val rawHtml = "<!doctype html><html><head><title>Lab</title></head><body><script>localStorage.getItem('x');</script></body></html>"
        val bridged = LocalPreviewServer.injectRuntimeBridge(rawHtml)

        assertTrue(bridged.contains("createMemoryStorage"))
        assertTrue(bridged.contains("getItem"))
        assertTrue(bridged.contains("ensureStorage"))
        assertTrue(bridged.contains("localStorage"))
        assertTrue(bridged.contains("sessionStorage"))
    }

    @Test
    fun codeValidator_buildPreviewHtmlIncludesStoragePolyfill() {
        val html = CodeValidator.buildPreviewHtml(
            files = listOf(
                ProjectFile(
                    path = "index.html",
                    language = "html",
                    content = "<html><body><h1>Hi</h1></body></html>"
                )
            )
        )
        assertNotNull(html)
        assertTrue(html!!.contains("createMemoryStorage"))
        assertTrue(html.contains("ensureStorage"))
    }

    @Test
    fun htmlLabStore_savesAndLoadsDraftAndVersionsSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = HtmlLabStore(context)
        val sampleHtml = "<!doctype html><html><body><p>Saved Draft</p></body></html>"

        store.saveCurrentHtml(sampleHtml)
        assertEquals(sampleHtml, store.loadCurrentHtml())

        val versions = store.pushVersion("Test Snapshot", sampleHtml)
        assertTrue(versions.any { it.label == "Test Snapshot" && it.content == sampleHtml })
    }

    @Test
    fun imageEditorIntent_distinguishesEditPromptsFromNormalChat() {
        assertTrue(ImageEditorService.isImageEditIntent("Change the background to a sunset beach", hasImageAttachment = true))
        assertTrue(ImageEditorService.isImageEditIntent("Remove the person on the left", hasImageAttachment = true))
        assertTrue(ImageEditorService.isImageEditIntent("Enhance lighting and color", hasImageAttachment = true))
        assertFalse(ImageEditorService.isImageEditIntent("Hi, how are you?", hasImageAttachment = false))
        assertFalse(ImageEditorService.isImageEditIntent("Change the background to blue", hasImageAttachment = false))
        assertFalse(ImageEditorService.isImageEditIntent("What is in this photo?", hasImageAttachment = true))
    }

    @Test
    fun modelRegistryAndOpenRouterConfig_containZeroOpenAiReferences() {
        assertFalse(ModelRegistry.builtInModels.any { it.id.contains("openai", ignoreCase = true) })
        assertFalse(ModelRegistry.builtInModels.any { it.displayName.contains("openai", ignoreCase = true) })
        assertFalse(ModelRegistry.builtInModels.any { it.displayName.contains("gpt-", ignoreCase = true) })
        assertFalse(OpenRouterEnvConfig.DEFAULT_MODEL.contains("openai", ignoreCase = true))
        assertFalse(OpenRouterEnvConfig.DEFAULT_MODEL.contains("gpt-", ignoreCase = true))
    }

    @Test
    fun appCheckStatus_diagnosticSummaryReportsWithoutThrowing() {
        val summary = AppCheckStatus.diagnosticSummary()
        assertTrue(summary.isNotBlank())
    }
}
