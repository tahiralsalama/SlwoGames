package com.slwogames.mobile.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

data class DualOcrOutput(
    val mainDialogue: String?,
    val secondaryQuestOrMenu: String?
)

/**
 * 100% On-device Dual-Zone OCR (game images never leave the phone).
 * Zone 1: Main bottom dialogue subtitles.
 * Zone 2: Secondary top quest / mission / menu box (like SARD 2.0).
 */
class DualZoneOcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun extract(
        frame: Bitmap,
        mainTop: Float,
        mainBottom: Float,
        scanSecondary: Boolean,
        secTop: Float,
        secBottom: Float
    ): DualOcrOutput {
        val mainText = ocrRegion(frame, 0.06f, mainTop, 0.94f, mainBottom)
        val secText = if (scanSecondary) ocrRegion(frame, 0.04f, secTop, 0.65f, secBottom) else null
        return DualOcrOutput(mainText, secText)
    }

    private suspend fun ocrRegion(src: Bitmap, leftP: Float, topP: Float, rightP: Float, bottomP: Float): String? {
        val w = src.width
        val h = src.height
        val l = (w * leftP).roundToInt().coerceIn(0, w - 1)
        val t = (h * topP).roundToInt().coerceIn(0, h - 1)
        val r = (w * rightP).roundToInt().coerceIn(l + 1, w)
        val b = (h * bottomP).roundToInt().coerceIn(t + 1, h)
        val crop = Bitmap.createBitmap(src, l, t, r - l, b - t)
        return try {
            val res = recognizer.process(InputImage.fromBitmap(crop, 0)).await()
            val lines = res.textBlocks
                .flatMap { it.lines }
                .sortedBy { it.boundingBox?.top ?: 0 }
                .map { it.text.trim() }
                .filter { it.length >= 3 }
            if (lines.isEmpty()) null else lines.joinToString("\n")
        } catch (_: Exception) {
            null
        } finally {
            if (crop !== src) crop.recycle()
        }
    }

    fun close() { runCatching { recognizer.close() } }
}
