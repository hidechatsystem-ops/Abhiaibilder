package com.example

import com.example.data.ai.DirectCodingEngine
import com.example.data.ai.DirectStreamEvent
import com.example.data.ai.DirectStreamParser
import com.example.data.ai.ModelRegistry
import com.example.data.model.AppTab
import com.example.data.model.ProjectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DirectCodingEngineTest {

    @Test
    fun streamParser_handlesSplitChunksAndMultipleFiles() {
        val parser = DirectStreamParser(ProjectType.WEB)
        val raw = """
            <<<FI
            LE path="index.html" lang="html">>>
            <!DOCTYPE html><html><body><h1>Chat</h1></body></html>
            <<<END_FI
            LE>>>
            <<<FILE path="styles.css" lang="css">>>
            body { margin: 0; background: #fff; }
            <<<END_FILE>>>
            <<<FILE path="app.js" lang="javascript">>>
            console.log("ready");
            <<<END_FILE>>>
            <<<PROJECT_META name="Modern Chat" framework="HTML_JS" summary="Live chatting app">>>
        """.trimIndent().replace("\nLE path", "LE path").replace("\nLE>>>", "LE>>>")

        val events = mutableListOf<DirectStreamEvent>()
        // Feed in tiny 7-char chunks to simulate real network fragmentation
        var i = 0
        while (i < raw.length) {
            val end = (i + 7).coerceAtMost(raw.length)
            events += parser.feed(raw.substring(i, end))
            i = end
        }
        val (trailing, files) = parser.finish()
        events += trailing

        assertEquals(3, files.size)
        assertEquals("index.html", files[0].path)
        assertEquals("html", files[0].language)
        assertTrue(files[0].content.contains("<h1>Chat</h1>"))
        assertEquals("styles.css", files[1].path)
        assertEquals("app.js", files[2].path)

        assertEquals("Modern Chat", parser.projectMeta.name)
        assertEquals("HTML_JS", parser.projectMeta.framework)
        assertTrue(events.any { it is DirectStreamEvent.FileStarted && it.path == "index.html" })
        assertTrue(events.any { it is DirectStreamEvent.FileCompleted && it.file.path == "app.js" })
        assertFalse(events.filterIsInstance<DirectStreamEvent.CodeChunk>().any { it.delta.contains("<<<END_FILE>>>") })
    }

    @Test
    fun streamParser_rejectsPathTraversalAndStripsFences() {
        val parser = DirectStreamParser(ProjectType.WEB)
        parser.feed(
            """
            <<<FILE path="../../etc/passwd" lang="text">>>
            root:x:0:0
            <<<END_FILE>>>
            <<<FILE path="index.html" lang="html">>>
            ```html
            <!DOCTYPE html><html><body>Safe</body></html>
            ```
            <<<END_FILE>>>
            """.trimIndent()
        )
        val (_, files) = parser.finish()
        assertEquals(1, files.size)
        assertEquals("index.html", files[0].path)
        assertFalse(files[0].content.contains("```"))
        assertTrue(files[0].content.contains("Safe"))
    }

    @Test
    fun streamParser_flushesUnclosedLastFileAndSupportsPlainHtmlFallback() {
        val unclosed = DirectStreamParser(ProjectType.ANDROID)
        unclosed.feed(
            """
            <<<FILE path="app/src/main/java/com/abhi/generated/MainActivity.kt" lang="kotlin">>>
            package com.abhi.generated
            fun main() {}
            """.trimIndent()
        )
        val (_, ktFiles) = unclosed.finish()
        assertEquals(1, ktFiles.size)
        assertEquals("kotlin", ktFiles[0].language)

        val plainHtml = DirectStreamParser(ProjectType.WEB)
        plainHtml.feed("```html\n<!DOCTYPE html><html><body>Fallback</body></html>\n```")
        val (_, htmlFiles) = plainHtml.finish()
        assertEquals(1, htmlFiles.size)
        assertEquals("index.html", htmlFiles[0].path)
    }

    @Test
    fun directSystemPrompts_enforceSelectedPlatformAndNoAnalysis() {
        val webPrompt = DirectCodingEngine.buildDirectSystemPrompt(ProjectType.WEB)
        assertTrue(webPrompt.contains("NEVER generate Android/Kotlin files"))
        assertTrue(webPrompt.contains("DO NOT write analysis"))

        val androidPrompt = DirectCodingEngine.buildDirectSystemPrompt(ProjectType.ANDROID)
        assertTrue(androidPrompt.contains("NEVER generate HTML/CSS/JS websites"))
        assertTrue(androidPrompt.contains("Jetpack Compose"))
    }

    @Test
    fun navigationAndReadyCopy_matchDirectCodingExperience() {
        assertTrue(AppTab.entries.any { it == AppTab.CODING && it.label == "Coding" })
        assertFalse(AppTab.entries.any { it.label.equals("Trace", ignoreCase = true) })
        assertTrue(DirectCodingEngine.READY_CHAT_MESSAGE.startsWith("Your app is ready!"))
        assertFalse(ModelRegistry.builtInModels.any { it.id.contains("openai", ignoreCase = true) })
    }
}
