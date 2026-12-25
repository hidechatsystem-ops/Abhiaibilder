package com.example

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.data.model.EnvKeyMetadata
import com.example.data.model.GeminiModelOption
import com.example.data.model.PreviewWidthMode
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.UserProfile
import com.example.ui.auth.mapAuthErrorMessage
import com.example.util.CodeValidator
import com.example.util.ZipExporter
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAndBuilderTest {

    @Test
    fun authErrorMapping_handlesCancellation() {
        val msg = mapAuthErrorMessage(GetCredentialCancellationException("User cancelled"))
        assertTrue(msg.contains("cancelled", ignoreCase = true))
    }

    @Test
    fun authErrorMapping_handlesNoCredential() {
        val msg = mapAuthErrorMessage(NoCredentialException("No accounts"))
        assertTrue(msg.contains("No Google account", ignoreCase = true))
    }

    @Test
    fun authErrorMapping_handlesNetworkDisconnected() {
        val msgFb = mapAuthErrorMessage(FirebaseNetworkException("offline"))
        val msgIo = mapAuthErrorMessage(IOException("timeout"))
        val msgGeneric = mapAuthErrorMessage(RuntimeException("network unreachable"))
        assertTrue(msgFb.contains("Network", ignoreCase = true))
        assertTrue(msgIo.contains("Network", ignoreCase = true))
        assertTrue(msgGeneric.contains("Network", ignoreCase = true))
    }

    @Test
    fun authErrorMapping_handlesInvalidCredentialsAndResponse() {
        val msg = mapAuthErrorMessage(
            FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "Malformed token")
        )
        assertTrue(msg.contains("Invalid authentication", ignoreCase = true))
    }

    @Test
    fun authErrorMapping_handlesExpiredSessionAndInvalidUser() {
        val msgUser = mapAuthErrorMessage(
            FirebaseAuthInvalidUserException("ERROR_USER_TOKEN_EXPIRED", "Expired token")
        )
        val msgGeneric = mapAuthErrorMessage(RuntimeException("Session token has expired"))
        assertTrue(msgUser.contains("expired", ignoreCase = true))
        assertTrue(msgGeneric.contains("expired", ignoreCase = true))
    }

    @Test
    fun authErrorMapping_handlesRecentLoginRequired() {
        val msg = mapAuthErrorMessage(
            FirebaseAuthRecentLoginRequiredException("ERROR_REQUIRES_RECENT_LOGIN", "Re-auth needed")
        )
        assertTrue(msg.contains("sign in again", ignoreCase = true))
    }

    @Test
    fun userProfileDefaults_andNoIsPrefixedBooleans() {
        val profile = UserProfile(
            id = "uid_123",
            uid = "uid_123",
            displayName = "Abhi Builder",
            email = "abhi@example.com",
            photoURL = "https://lh3.googleusercontent.com/photo.jpg"
        )
        assertEquals("ACTIVE", profile.accountStatus)
        assertEquals("uid_123", profile.uid)
        val booleanProps = UserProfile::class.java.declaredFields.filter { it.type == Boolean::class.javaPrimitiveType }
        assertTrue(booleanProps.none { it.name.startsWith("is") })
    }

    @Test
    fun geminiModelOption_resolvesAndFallsBackSafely() {
        assertEquals(GeminiModelOption.FLASH_LITE, GeminiModelOption.fromModelId("gemini-3.5-flash-lite"))
        assertEquals(GeminiModelOption.FLASH_38, GeminiModelOption.fromModelId("gemini-3.8-flash"))
        assertEquals(GeminiModelOption.HYDROGEN, GeminiModelOption.fromModelId("unknown-model"))
        assertEquals(1024, PreviewWidthMode.DESKTOP.maxWidthDp)
    }

    @Test
    fun codeValidator_sanitizesPathsAndRejectsTraversal() {
        assertEquals("src/app.js", CodeValidator.sanitizeRelativePath("/src\\app.js"))
        assertNull(CodeValidator.sanitizeRelativePath("../../etc/passwd"))
        assertNull(CodeValidator.sanitizeRelativePath("   "))
    }

    @Test
    fun codeValidator_detectsUnclosedTagsAndHardcodedSecrets() {
        val badFiles = listOf(
            ProjectFile(path = "index.html", language = "html", content = "<html><script>alert(1)"),
            ProjectFile(path = "config.js", language = "javascript", content = "const key = 'sk-1234567890abcdefghijklmnop';"),
            ProjectFile(path = "broken.json", language = "json", content = "{bad json}")
        )
        val issues = CodeValidator.validateProjectFiles(badFiles, ProjectFramework.HTML_JS)
        assertTrue(issues.any { it.message.contains("Unclosed <script>", ignoreCase = true) })
        assertTrue(issues.any { it.message.contains("OpenAI/API secret", ignoreCase = true) })
        assertTrue(issues.any { it.message.contains("Invalid JSON", ignoreCase = true) })
    }

    @Test
    fun zipExporter_excludesEnvAndRedactsSecrets() = runTest {
        val secret = "SUPER_SECRET_TOKEN_987654321"
        val files = listOf(
            ProjectFile(path = ".env", language = "env", content = "API_KEY=$secret"),
            ProjectFile(path = "index.html", language = "html", content = "<html><body>$secret</body></html>")
        )
        val envKeys = listOf(
            EnvKeyMetadata(keyName = "API_KEY", description = "External API", placeholder = "YOUR_API_KEY_HERE")
        )
        val project = Project(id = "p1", name = "Test App", framework = ProjectFramework.HTML_JS.name)
        val out = ByteArrayOutputStream()

        val result = ZipExporter.exportProjectZip(
            outputStream = out,
            project = project,
            files = files,
            envKeys = envKeys,
            secretValuesToRedact = listOf(secret),
            onProgress = { _, _ -> }
        )

        assertTrue(result.isSuccess)
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        assertFalse(entries.containsKey(".env"))
        assertTrue(entries.containsKey(".env.example"))
        assertTrue(entries[".env.example"]?.contains("YOUR_API_KEY_HERE") == true)
        assertFalse(entries["index.html"]?.contains(secret) == true)
        assertTrue(entries["index.html"]?.contains("REDACTED_SECRET_USE_ENV") == true)
    }
}
