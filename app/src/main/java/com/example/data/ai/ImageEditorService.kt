package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.AppCheckStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

data class ImageEditResult(
    val bitmap: Bitmap,
    val modelName: String,
    val latencyMs: Long,
    val caption: String = ""
)

/**
 * Real AI image editing powered exclusively by Firebase AI Logic (`gemini-nano-banana-2.1`).
 * Never simulates or fakes image edits with canvas filters or text-only fallbacks.
 *
 * Note: Image-generating Gemini models require the Firebase project to be on the Blaze plan.
 */
object ImageEditorService {
    private const val TAG = "ImageEditorService"
    const val IMAGE_EDIT_MODEL = "gemini-nano-banana-2.1"
    private const val IMAGE_EDIT_TIMEOUT_MS = 60_000L

    private val editIntentKeywords = listOf(
        "remove background", "change background", "replace background",
        "edit image", "edit this", "edit photo", "remove text", "remove object",
        "make it", "turn into", "convert to", "recolor", "colorize", "upscale",
        "enhance photo", "enhance image", "brighten", "sharpen", "blur background",
        "add text", "add shadow", "cartoon", "anime", "watercolor", "sketch",
        "black and white", "grayscale", "vintage", "professional headshot",
        "crop", "style transfer", "retouch", "fix lighting", "change color",
        "change shirt", "change sky", "erase", "remove watermark"
    )

    fun isImageEditIntent(prompt: String, hasImageAttachment: Boolean): Boolean {
        if (!hasImageAttachment) return false
        val lower = prompt.lowercase()
        return editIntentKeywords.any { it in lower } ||
            Regex("\\b(edit|remove|replace|recolor|enhance|retouch|blur|brighten|darken|background|lighting|filter|style|resize|upscale)\\b")
                .containsMatchIn(lower)
    }

    suspend fun editImage(
        inputBitmap: Bitmap,
        instruction: String
    ): Result<ImageEditResult> = withContext(Dispatchers.IO) {
        val cleanInstruction = instruction.trim()
        if (cleanInstruction.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please describe how you want to edit the image."))
        }
        val startMs = System.currentTimeMillis()
        try {
            val model = Firebase.ai.generativeModel(
                modelName = IMAGE_EDIT_MODEL,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.IMAGE)
                }
            )
            val promptContent = content {
                image(inputBitmap)
                text(cleanInstruction)
            }
            val response = withTimeout(IMAGE_EDIT_TIMEOUT_MS) {
                model.generateContent(promptContent)
            }
            val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
            val editedBitmap = parts.filterIsInstance<ImagePart>().firstOrNull()?.image
            val caption = response.text.orEmpty().trim()
            if (editedBitmap == null) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "The image editing model did not return an image. " +
                            (caption.takeIf { it.isNotBlank() }?.let { "Model reply: $it" }
                                ?: "Try a clearer visual editing instruction.")
                    )
                )
            }
            Result.success(
                ImageEditResult(
                    bitmap = editedBitmap,
                    modelName = IMAGE_EDIT_MODEL,
                    latencyMs = System.currentTimeMillis() - startMs,
                    caption = caption
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Result.failure(
                IllegalStateException("Image editing timed out after ${IMAGE_EDIT_TIMEOUT_MS / 1000}s. Please try again.")
            )
        } catch (e: Exception) {
            val rawMsg = e.localizedMessage ?: e.javaClass.simpleName
            val lower = rawMsg.lowercase()
            Log.e(TAG, "Real image edit failed via $IMAGE_EDIT_MODEL", e)
            val friendly = when {
                "app check" in lower || "403" in lower ->
                    "Image editing blocked by Firebase App Check (separate from sign-in). ${AppCheckStatus.diagnosticSummary()}"
                "billing" in lower || "blaze" in lower || "quota" in lower || "402" in lower || "resource_exhausted" in lower ->
                    "Image editing with $IMAGE_EDIT_MODEL requires an active Firebase Blaze billing plan / available quota. Detail: ${rawMsg.take(180)}"
                "not found" in lower || "404" in lower || "unsupported" in lower ->
                    "Model $IMAGE_EDIT_MODEL is not currently enabled for this Firebase project. Detail: ${rawMsg.take(180)}"
                else -> "Image editing failed: ${rawMsg.take(220)}"
            }
            Result.failure(IllegalStateException(friendly, e))
        }
    }

    fun cacheBitmap(context: Context, key: String, bitmap: Bitmap): File? = runCatching {
        val dir = File(context.cacheDir, "edited_images").apply { mkdirs() }
        val safeKey = key.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "$safeKey.png")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        file
    }.getOrNull()

    fun saveBitmapToStream(bitmap: Bitmap, outputStream: OutputStream): Boolean = runCatching {
        outputStream.use { os ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)
        }
    }.getOrDefault(false)
}
