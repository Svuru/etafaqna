package com.example.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentImageProcessorTest {

    @Test
    fun detectDocumentBounds_detectsContractSheetInsideDarkBackground() {
        val width = 400
        val height = 500
        val pixels = IntArray(width * height) { Color.rgb(28, 30, 32) }

        // White contract sheet in center [80..320, 75..425] with simulated text lines
        for (y in 75 until 425) {
            val isTextRow = (y in 120..380) && (y % 40 in 0..4)
            for (x in 80 until 320) {
                val isTextCol = isTextRow && (x in 110..290)
                pixels[y * width + x] = if (isTextCol) {
                    Color.rgb(35, 35, 35)
                } else {
                    Color.rgb(245, 245, 240)
                }
            }
        }
        val bmp = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

        val detection = DocumentImageProcessor.detectDocumentBounds(bmp, targetAspectHint = 0.72f)
        assertTrue(
            "Expected edge detection to identify sheet, got $detection",
            detection.detectedByEdges
        )
        assertTrue("Expected left margin cropped (> 0.10f), was ${detection.cropRect.left}", detection.cropRect.left > 0.10f)
        assertTrue("Expected right margin cropped (< 0.90f), was ${detection.cropRect.right}", detection.cropRect.right < 0.90f)
        assertTrue("Expected top margin cropped (> 0.08f), was ${detection.cropRect.top}", detection.cropRect.top > 0.08f)
        assertTrue("Expected bottom margin cropped (< 0.92f), was ${detection.cropRect.bottom}", detection.cropRect.bottom < 0.92f)

        val cropped = DocumentImageProcessor.cropBitmap(bmp, detection.cropRect)
        assertTrue(cropped.width in 200..300)
        assertTrue(cropped.height in 300..420)
    }

    @Test
    fun applyDocumentEnhancement_normalizesUnevenShadowsForReadability() {
        val width = 160
        val height = 160
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // Uneven dim paper on left half (135) vs bright right half (235) with dark text stripe
        for (y in 0 until height) {
            for (x in 0 until width) {
                val base = if (x < width / 2) 135 else 235
                val isText = y in 70..78 && x in 20..140
                val v = if (isText) 30 else base
                bmp.setPixel(x, y, Color.rgb(v, v, v))
            }
        }

        val enhanced = DocumentImageProcessor.applyDocumentEnhancement(
            source = bmp,
            filter = DocumentEnhancementFilter.ENHANCED
        )
        assertEquals(width, enhanced.width)
        assertEquals(height, enhanced.height)

        val leftPaperLuma = Color.red(enhanced.getPixel(30, 30))
        val textLuma = Color.red(enhanced.getPixel(40, 74))
        assertTrue("Shadowed paper should be lifted above 185, got $leftPaperLuma", leftPaperLuma > 185)
        assertTrue("Ink text should stay dark relative to paper ($textLuma vs $leftPaperLuma)", leftPaperLuma - textLuma > 110)

        val bw = DocumentImageProcessor.applyDocumentEnhancement(
            source = bmp,
            filter = DocumentEnhancementFilter.SCAN_BW
        )
        val bwPixel = bw.getPixel(30, 30)
        assertEquals(Color.red(bwPixel), Color.green(bwPixel))
        assertEquals(Color.green(bwPixel), Color.blue(bwPixel))
    }

    @Test
    fun isDocumentFramedInLumaPlane_distinguishesFramedDocumentFromBlankWall() {
        val w = 128
        val h = 128
        val blankPlane = ByteArray(w * h) { 100.toByte() }
        assertFalse(DocumentImageProcessor.isDocumentFramedInLumaPlane(blankPlane, w, h, w))

        val framedPlane = ByteArray(w * h) { 30.toByte() }
        for (y in 24 until 104) {
            for (x in 24 until 104) {
                framedPlane[y * w + x] = 225.toByte()
            }
        }
        assertTrue(DocumentImageProcessor.isDocumentFramedInLumaPlane(framedPlane, w, h, w))
    }
}
