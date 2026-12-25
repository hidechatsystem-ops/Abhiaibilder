package com.example.data.preview

import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.data.model.ProjectFile
import com.example.util.CodeValidator
import java.io.ByteArrayInputStream
import java.util.UUID

/**
 * Isolated per-project virtual preview server backing ABHI Live Browser.
 * - Generates a unique HTTPS origin per project session (`https://<slug>-<token>.abhi-preview.local/`)
 *   so projects cannot share cookies, localStorage, or origins with the main app or other users.
 * - Serves actual generated project files with proper MIME types and strict CSP headers.
 * - Explicitly blocks `.env*` files, path traversal, and redacts any known secret values.
 */
data class PreviewSession(
    val projectId: String,
    val host: String,
    val token: String,
    val entryPath: String = "index.html",
    val active: Boolean = true,
    val startedAtMs: Long = System.currentTimeMillis(),
    val customServerUrl: String? = null
) {
    val origin: String get() = "https://$host"
    val homeUrl: String get() = customServerUrl?.takeIf { it.isNotBlank() } ?: "$origin/$entryPath"
}

object LocalPreviewServer {
    const val PREVIEW_DOMAIN_SUFFIX = ".abhi-preview.local"
    const val HTML_LAB_HOST = "htmllab-sandbox.invalid"
    const val HTML_LAB_ORIGIN = "https://$HTML_LAB_HOST/"

    fun createSession(projectId: String, projectName: String, customServerUrl: String? = null): PreviewSession {
        val slug = projectName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(18)
            .ifBlank { "app" }
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        return PreviewSession(
            projectId = projectId,
            host = "$slug-$token$PREVIEW_DOMAIN_SUFFIX",
            token = token,
            customServerUrl = customServerUrl?.takeIf { isSafeRemotePreviewUrl(it) }
        )
    }

    fun isSafeRemotePreviewUrl(rawUrl: String): Boolean {
        return runCatching {
            val uri = java.net.URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase().orEmpty()
            scheme == "https" && host.isNotBlank() && host != "169.254.169.254"
        }.getOrDefault(false)
    }

    fun resolveMimeType(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs", "cjs" -> "application/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "txt", "md" -> "text/plain"
        "xml" -> "application/xml"
        else -> "text/plain"
    }

    fun injectRuntimeBridge(html: String): String {
        val bridge = """
            <script>
            (function(){
              if (window.__abhiBridgeReady) return;
              window.__abhiBridgeReady = true;
              function createMemoryStorage() {
                var store = Object.create(null);
                return {
                  get length() { return Object.keys(store).length; },
                  key: function(i) {
                    var keys = Object.keys(store);
                    return (i >= 0 && i < keys.length) ? keys[i] : null;
                  },
                  getItem: function(k) {
                    var key = String(k);
                    return Object.prototype.hasOwnProperty.call(store, key) ? store[key] : null;
                  },
                  setItem: function(k, v) { store[String(k)] = String(v); },
                  removeItem: function(k) { delete store[String(k)]; },
                  clear: function() { store = Object.create(null); }
                };
              }
              function ensureStorage(name) {
                var usable = false;
                try {
                  var s = window[name];
                  if (s && typeof s.getItem === 'function' && typeof s.setItem === 'function') {
                    var probe = '__abhi_probe__';
                    s.setItem(probe, '1');
                    s.removeItem(probe);
                    usable = true;
                  }
                } catch (_err) {
                  usable = false;
                }
                if (!usable) {
                  try {
                    Object.defineProperty(window, name, {
                      configurable: true,
                      enumerable: true,
                      value: createMemoryStorage()
                    });
                  } catch (_defErr) {
                    try { window[name] = createMemoryStorage(); } catch (_assignErr) {}
                  }
                }
              }
              ensureStorage('localStorage');
              ensureStorage('sessionStorage');
              window.addEventListener('error', function(e){
                console.error((e.message || 'Runtime script error') + (e.lineno ? ' (line ' + e.lineno + ')' : ''));
              });
              window.addEventListener('unhandledrejection', function(e){
                var msg = e.reason && e.reason.message ? e.reason.message : String(e.reason);
                console.error('Unhandled Promise Rejection: ' + msg);
              });
            })();
            </script>
        """.trimIndent()
        val headIdx = html.indexOf("<head>", ignoreCase = true)
        return if (headIdx >= 0) {
            html.substring(0, headIdx + 6) + "\n$bridge\n" + html.substring(headIdx + 6)
        } else {
            val headOpen = html.indexOf("<head", ignoreCase = true)
            if (headOpen >= 0) {
                val closeBracket = html.indexOf('>', headOpen)
                if (closeBracket >= 0) {
                    html.substring(0, closeBracket + 1) + "\n$bridge\n" + html.substring(closeBracket + 1)
                } else "$bridge\n$html"
            } else "$bridge\n$html"
        }
    }

    fun isBlockedSecretPath(normalizedPath: String): Boolean {
        val lower = normalizedPath.lowercase()
        val name = lower.substringAfterLast('/')
        return name.startsWith(".env") ||
            name.endsWith(".pem") ||
            name.endsWith(".key") ||
            name.endsWith(".keystore") ||
            lower.contains("google-services.json")
    }

    fun resolveProjectFile(
        files: List<ProjectFile>,
        requestedPath: String
    ): ProjectFile? {
        val clean = CodeValidator.sanitizeRelativePath(
            requestedPath.substringBefore('?').substringBefore('#').ifBlank { "index.html" }
        ) ?: "index.html"
        if (isBlockedSecretPath(clean)) return null
        return files.firstOrNull { CodeValidator.sanitizeRelativePath(it.path).equals(clean, ignoreCase = true) }
            ?: if (clean == "index.html" || !clean.contains('.')) {
                files.firstOrNull { it.path.equals("index.html", ignoreCase = true) }
                    ?: files.firstOrNull { it.path.endsWith(".html", ignoreCase = true) }
            } else null
    }

    fun interceptRequest(
        session: PreviewSession,
        files: List<ProjectFile>,
        uri: Uri,
        secretsToRedact: List<String> = emptyList()
    ): WebResourceResponse? {
        if (!session.active) return textResponse(503, "Service Unavailable", "Preview session stopped.", "text/plain")
        val host = uri.host?.lowercase().orEmpty()
        if (host != session.host.lowercase()) {
            // Allow only HTTPS resources requested within CSP when needed; block cross-preview hops
            if (host.endsWith(PREVIEW_DOMAIN_SUFFIX) || host == HTML_LAB_HOST) {
                return textResponse(403, "Forbidden", "Cross-session preview access blocked.", "text/plain")
            }
            return null
        }

        val reqPath = uri.encodedPath.orEmpty().trimStart('/').ifBlank { session.entryPath }
        val sanitized = CodeValidator.sanitizeRelativePath(reqPath)
            ?: return textResponse(400, "Bad Request", "Invalid preview path.", "text/plain")
        if (isBlockedSecretPath(sanitized)) {
            return textResponse(403, "Forbidden", "Environment and credential files are blocked in preview.", "text/plain")
        }

        val targetFile = resolveProjectFile(files, sanitized)
            ?: return textResponse(
                404,
                "Not Found",
                "<!doctype html><html><body style='font-family:sans-serif;padding:24px;color:#334155'><h3>404 — File not found</h3><p><code>$sanitized</code> does not exist in this project.</p></body></html>",
                "text/html"
            )

        var body = targetFile.content
        secretsToRedact.filter { it.length >= 8 }.forEach { secret ->
            if (body.contains(secret)) body = body.replace(secret, "[REDACTED]")
        }
        val mime = resolveMimeType(targetFile.path)
        if (mime == "text/html") {
            body = injectRuntimeBridge(body)
        }
        return textResponse(200, "OK", body, mime)
    }

    private fun textResponse(status: Int, reason: String, body: String, mimeType: String): WebResourceResponse {
        val headers = mapOf(
            "Cache-Control" to "no-store, no-cache, must-revalidate",
            "X-Content-Type-Options" to "nosniff",
            "Referrer-Policy" to "no-referrer",
            "Content-Security-Policy" to "default-src 'self' https: data: blob: 'unsafe-inline' 'unsafe-eval'; frame-ancestors 'none'; object-src 'none';"
        )
        return WebResourceResponse(
            mimeType,
            "UTF-8",
            status,
            reason,
            headers,
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        )
    }
}
