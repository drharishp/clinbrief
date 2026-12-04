package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.ScanSourceType
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class OcrExtractionResult(
    val documentTitle: String,
    val sourceType: ScanSourceType,
    val extractedText: String,
    val pageCount: Long
)

object DocumentOcrEngine {

    private const val MAX_PDF_PAGES = 12

    suspend fun extractFromUri(
        context: Context,
        uri: Uri,
        forcedSourceType: ScanSourceType? = null
    ): Result<OcrExtractionResult> = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val mimeType = context.contentResolver.getType(uri).orEmpty()
            val displayName = resolveDisplayName(context, uri)
            val isPdf = mimeType.equals("application/pdf", ignoreCase = true) ||
                displayName.endsWith(".pdf", ignoreCase = true)

            if (isPdf) {
                extractFromPdf(context, uri, displayName, recognizer)
            } else {
                val inputImage = InputImage.fromFilePath(context, uri)
                val visionText = recognizer.process(inputImage).await()
                val formatted = formatBlocks(visionText.textBlocks.map { it.text })
                Result.success(
                    OcrExtractionResult(
                        documentTitle = cleanTitle(displayName, "Scanned Document"),
                        sourceType = forcedSourceType ?: ScanSourceType.IMAGE_SCAN,
                        extractedText = formatted.ifBlank {
                            "No legible text was detected in this image. You can edit or enter clinical notes manually."
                        },
                        pageCount = 1L
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            recognizer.close()
        }
    }

    private suspend fun extractFromPdf(
        context: Context,
        uri: Uri,
        displayName: String,
        recognizer: com.google.mlkit.vision.text.TextRecognizer
    ): Result<OcrExtractionResult> {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: return Result.failure(IllegalArgumentException("Unable to open PDF document."))

        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val totalPages = renderer.pageCount.coerceAtLeast(1)
                val pagesToProcess = totalPages.coerceAtMost(MAX_PDF_PAGES)
                val outputBuilder = StringBuilder()

                for (index in 0 until pagesToProcess) {
                    renderer.openPage(index).use { page ->
                        val width = (page.width * 2).coerceIn(600, 2200)
                        val height = (page.height * 2).coerceIn(800, 3000)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            val inputImage = InputImage.fromBitmap(bitmap, 0)
                            val result = recognizer.process(inputImage).await()
                            val pageText = formatBlocks(result.textBlocks.map { it.text })
                            if (pagesToProcess > 1) {
                                if (outputBuilder.isNotEmpty()) outputBuilder.append("\n\n")
                                outputBuilder.append("--- Page ${index + 1} of $totalPages ---\n")
                            }
                            outputBuilder.append(pageText.ifBlank { "[No text detected on page ${index + 1}]" })
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }

                if (totalPages > MAX_PDF_PAGES) {
                    outputBuilder.append("\n\n[Note: Processed first $MAX_PDF_PAGES of $totalPages pages.]")
                }

                Result.success(
                    OcrExtractionResult(
                        documentTitle = cleanTitle(displayName, "Uploaded PDF Report"),
                        sourceType = ScanSourceType.PDF_DOCUMENT,
                        extractedText = outputBuilder.toString().trim(),
                        pageCount = totalPages.toLong()
                    )
                )
            }
        }
    }

    private fun formatBlocks(blocks: List<String>): String =
        blocks.map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(separator = "\n\n")

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: ""
    }

    private fun cleanTitle(rawName: String, fallback: String): String {
        val stripped = rawName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
        return if (stripped.isNotBlank()) stripped.take(120) else fallback
    }
}
