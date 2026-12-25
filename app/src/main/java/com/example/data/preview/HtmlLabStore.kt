package com.example.data.preview

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class HtmlLabVersion(
    val id: String,
    val label: String,
    val content: String,
    val savedAtMs: Long
)

/**
 * Local persistent store for the dedicated HTML Code Lab workspace.
 * Auto-saves the active index.html draft and preserves up to 15 previous versions for 1-tap restore.
 */
class HtmlLabStore(context: Context) {
    private val prefs = runCatching {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()

    private var memoryHtml: String? = null
    private var memorySavedAtMs: Long = 0L
    private var memoryVersionsJson: String? = null

    fun isPersistentStorageAvailable(): Boolean = prefs != null

    fun loadCurrentHtml(): String {
        val stored = runCatching { prefs?.getString(KEY_CURRENT_HTML, null) }.getOrNull()
        return stored?.takeIf { it.isNotBlank() }
            ?: memoryHtml?.takeIf { it.isNotBlank() }
            ?: DEFAULT_HTML_TEMPLATE
    }

    fun loadLastSavedAtMs(): Long =
        runCatching { prefs?.getLong(KEY_LAST_SAVED_MS, memorySavedAtMs) ?: memorySavedAtMs }
            .getOrDefault(memorySavedAtMs)

    fun saveCurrentHtml(html: String): Long {
        val now = System.currentTimeMillis()
        memoryHtml = html
        memorySavedAtMs = now
        runCatching {
            prefs?.edit()
                ?.putString(KEY_CURRENT_HTML, html)
                ?.putLong(KEY_LAST_SAVED_MS, now)
                ?.apply()
        }
        return now
    }

    fun loadVersions(): List<HtmlLabVersion> {
        val raw = runCatching { prefs?.getString(KEY_VERSIONS_JSON, null) }.getOrNull()
            ?: memoryVersionsJson
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                HtmlLabVersion(
                    id = obj.optString("id"),
                    label = obj.optString("label", "Snapshot"),
                    content = obj.optString("content"),
                    savedAtMs = obj.optLong("savedAtMs", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun pushVersion(label: String, content: String): List<HtmlLabVersion> {
        val existing = loadVersions()
        if (existing.firstOrNull()?.content == content) return existing
        val entry = HtmlLabVersion(
            id = "v_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            label = label.take(60),
            content = content,
            savedAtMs = System.currentTimeMillis()
        )
        val updated = (listOf(entry) + existing).take(MAX_VERSIONS)
        val arr = JSONArray()
        updated.forEach { v ->
            arr.put(
                JSONObject()
                    .put("id", v.id)
                    .put("label", v.label)
                    .put("content", v.content)
                    .put("savedAtMs", v.savedAtMs)
            )
        }
        val serialized = arr.toString()
        memoryVersionsJson = serialized
        runCatching {
            prefs?.edit()?.putString(KEY_VERSIONS_JSON, serialized)?.apply()
        }
        return updated
    }

    companion object {
        private const val PREFS_NAME = "abhi_html_code_lab"
        private const val KEY_CURRENT_HTML = "current_index_html"
        private const val KEY_LAST_SAVED_MS = "last_saved_ms"
        private const val KEY_VERSIONS_JSON = "versions_json"
        private const val MAX_VERSIONS = 15

        val DEFAULT_HTML_TEMPLATE = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>HTML Code Lab — ABHI AI BUILDER</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: system-ui, -apple-system, sans-serif;
      background: #f8fafc;
      color: #0f172a;
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 20px;
    }
    .card {
      width: 100%;
      max-width: 380px;
      background: #ffffff;
      border: 1px solid #e2e8f0;
      border-radius: 22px;
      padding: 24px;
      box-shadow: 0 12px 30px rgba(109, 40, 217, 0.08);
    }
    .badge {
      display: inline-block;
      background: #ede9fe;
      color: #6d28d9;
      font-size: 12px;
      font-weight: 700;
      padding: 4px 10px;
      border-radius: 999px;
      margin-bottom: 12px;
    }
    h1 { font-size: 22px; margin-bottom: 8px; }
    p { font-size: 14px; color: #64748b; line-height: 1.5; margin-bottom: 18px; }
    button {
      width: 100%;
      border: none;
      border-radius: 14px;
      padding: 13px 16px;
      font-size: 15px;
      font-weight: 600;
      color: #fff;
      background: linear-gradient(135deg, #6d28d9, #2563eb);
      cursor: pointer;
      transition: transform 0.15s ease;
    }
    button:active { transform: scale(0.98); }
    .count {
      margin-top: 14px;
      text-align: center;
      font-size: 13px;
      font-weight: 600;
      color: #2563eb;
    }
  </style>
</head>
<body>
  <div class="card">
    <span class="badge">HTML CODE LAB</span>
    <h1>Live Sandboxed Preview</h1>
    <p>Edit HTML, CSS, or JavaScript and press Run Preview to test changes safely inside an isolated sandbox.</p>
    <button id="tapBtn">Tap to test JS interactivity</button>
    <div class="count" id="countText">Taps: 0</div>
  </div>
  <script>
    let taps = 0;
    document.getElementById('tapBtn').addEventListener('click', () => {
      taps += 1;
      document.getElementById('countText').textContent = 'Taps: ' + taps;
      console.log('Button clicked, taps=' + taps);
    });
  </script>
</body>
</html>
        """.trimIndent()
    }
}
