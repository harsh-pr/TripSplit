package com.tripsplit.app.ocr

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

data class OcrScanResult(
    val fullText: String = "",
    val heroAmountCandidate: String? = null
)

class ReceiptOcrEngine(private val context: Context) {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun scanReceipt(filePath: String): OcrScanResult = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) return@withContext OcrScanResult()

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val imageHeight = bounds.outHeight.coerceAtLeast(1)

        val image = runCatching { InputImage.fromFilePath(context, Uri.fromFile(file)) }.getOrNull()
            ?: return@withContext OcrScanResult()

        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    if (cont.isActive) {
                        val cleanedLinesText = buildTopToBottomText(visionText, imageHeight)
                        val hero = findLargestNumericLine(visionText, imageHeight)
                        cont.resume(
                            OcrScanResult(
                                fullText = cleanedLinesText.ifBlank { visionText.text.orEmpty() },
                                heroAmountCandidate = hero
                            )
                        )
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(OcrScanResult())
                }
        }
    }

    /**
     * Sorts ML Kit lines strictly top-to-bottom while skipping Android status bar artifacts
     * (clock, battery percentage, 5G icon) in the top 5% of screenshots.
     */
    private fun buildTopToBottomText(visionText: Text, imageHeight: Int): String {
        val statusBarCutoffY = (imageHeight * 0.048f).toInt()
        val lines = visionText.textBlocks
            .flatMap { it.lines }
            .filter { line ->
                val box = line.boundingBox
                val text = line.text.trim()
                if (text.isEmpty()) return@filter false
                if (box != null && imageHeight > 400 && box.bottom <= statusBarCutoffY) {
                    return@filter false
                }
                true
            }
            .sortedWith(
                compareBy<Text.Line>(
                    { it.boundingBox?.top ?: 0 },
                    { it.boundingBox?.left ?: 0 }
                )
            )
        return lines.joinToString("\n") { it.text.trim() }
    }

    /**
     * UPI apps render the payment amount in a significantly larger font than metadata lines.
     * Inspecting ML Kit bounding-box height catches the payment amount even when ML Kit
     * drops or misreads the '₹' glyph (which is outside standard Latin ASCII).
     */
    private fun findLargestNumericLine(visionText: Text, imageHeight: Int): String? {
        val statusBarCutoffY = (imageHeight * 0.048f).toInt()
        val standaloneAmountRegex = Regex(
            """^\s*(?:₹|rs\.?|inr|[?FtR=*•·])?\s*([1-9][0-9]{0,2}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[1-9][0-9]{0,5}(?:\.[0-9]{1,2})?)\s*$""",
            RegexOption.IGNORE_CASE
        )

        var bestLine: String? = null
        var bestScore = -1

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox
                if (box != null && imageHeight > 400 && box.bottom <= statusBarCutoffY) continue
                val raw = line.text.trim()
                if (raw.isEmpty()) continue
                val match = standaloneAmountRegex.matchEntire(raw) ?: continue
                val numOnly = match.groupValues[1].replace(",", "")
                val value = numOnly.toDoubleOrNull() ?: continue
                if (value < 1.0 || value > 200_000.0) continue
                if (numOnly.substringBefore('.').length >= 7) continue

                val height = box?.height() ?: 1
                val hasCurrencyHint = raw.contains('₹') || raw.contains("rs", ignoreCase = true)
                val score = height * 10 + if (hasCurrencyHint) 5 else 0
                if (score > bestScore) {
                    bestScore = score
                    bestLine = match.groupValues[1]
                }
            }
        }
        return bestLine
    }
}
