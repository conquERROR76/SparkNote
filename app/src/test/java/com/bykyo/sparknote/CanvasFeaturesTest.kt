package com.bykyo.sparknote

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class CanvasFeaturesTest {

    @Test
    fun inkBoundsAndFingerprint() {
        val s1 = Stroke(listOf(Dot(10f, 20f), Dot(50f, 80f)), 0, 2.5f, uid = 101L)
        val s2 = Stroke(listOf(Dot(-15f, 5f), Dot(30f, 120f)), 1, 2.5f, uid = 202L)
        val bounds = listOf(s1, s2).contentBounds()
        assertNotNull(bounds)
        assertEquals(-15f, bounds!!.minX, 0.01f)
        assertEquals(5f, bounds.minY, 0.01f)
        assertEquals(50f, bounds.maxX, 0.01f)
        assertEquals(120f, bounds.maxY, 0.01f)

        val fp1 = listOf(s1, s2).fingerprint()
        val fp2 = listOf(s1, s2).fingerprint()
        val fp3 = listOf(s1).fingerprint()
        assertEquals(fp1, fp2)
        assertNotEquals(fp1, fp3)
    }

    @Test
    fun viewportWorldScreenRoundTripAndPinchAnchor() {
        val density = 2.5f
        val scale = 1.8f
        val ox = -120f
        val oy = 45f
        val world = Offset(82.4f, 140.2f)
        val screen = CanvasViewportMath.worldDpToScreenPx(world, ox, oy, scale, density)
        val back = CanvasViewportMath.screenToWorldDp(screen, ox, oy, scale, density)
        assertEquals(world.x, back.x, 0.01f)
        assertEquals(world.y, back.y, 0.01f)

        // Zoom anchored at centroid must keep the world point under the centroid fixed
        val centroid = Offset(300f, 400f)
        val worldBefore = CanvasViewportMath.screenToWorldDp(centroid, ox, oy, scale, density)
        val (ns, nox, noy) = CanvasViewportMath.applyTransform(
            scale = scale,
            offsetX = ox,
            offsetY = oy,
            centroidPx = centroid,
            panPx = Offset.Zero,
            zoomFactor = 1.5f
        )
        val worldAfter = CanvasViewportMath.screenToWorldDp(centroid, nox, noy, ns, density)
        assertEquals(worldBefore.x, worldAfter.x, 0.01f)
        assertEquals(worldBefore.y, worldAfter.y, 0.01f)
    }

    @Test
    fun smartShapeRecognizesLineCircleRectangleTriangleAndArrow() {
        // 1. Nearly horizontal line
        val linePts = List(20) { i -> Dot(10f + i * 8f, 50f + (if (i % 2 == 0) 1.5f else -1.5f)) }
        val line = SmartShapeRecognizer.recognize(linePts)
        assertNotNull(line)
        assertEquals(SmartShapeKind.LINE, line!!.kind)

        // 2. Circle
        val circlePts = List(48) { i ->
            val a = 2.0 * PI * i / 47.0
            Dot(150f + (60f * cos(a)).toFloat(), 150f + (60f * sin(a)).toFloat())
        }
        val circle = SmartShapeRecognizer.recognize(circlePts)
        assertNotNull(circle)
        assertEquals(SmartShapeKind.CIRCLE, circle!!.kind)

        // 3. Rectangle
        val rectPts = buildList {
            for (i in 0..10) add(Dot(20f + i * 16f, 20f))
            for (i in 1..10) add(Dot(180f, 20f + i * 10f))
            for (i in 1..10) add(Dot(180f - i * 16f, 120f))
            for (i in 1..10) add(Dot(20f, 120f - i * 10f))
        }
        val rect = SmartShapeRecognizer.recognize(rectPts)
        assertNotNull(rect)
        assertEquals(SmartShapeKind.RECTANGLE, rect!!.kind)

        // 4. Triangle
        val triPts = buildList {
            for (i in 0..10) add(Dot(100f + i * 8f, 20f + i * 12f))
            for (i in 1..10) add(Dot(180f - i * 16f, 140f))
            for (i in 1..10) add(Dot(20f + i * 8f, 140f - i * 12f))
        }
        val tri = SmartShapeRecognizer.recognize(triPts)
        assertNotNull(tri)
        assertEquals(SmartShapeKind.TRIANGLE, tri!!.kind)

        // 5. Arrow (shaft right + barb back-up-left)
        val arrowPts = buildList {
            for (i in 0..14) add(Dot(20f + i * 10f, 80f))
            for (i in 1..5) add(Dot(160f - i * 6f, 80f - i * 5f))
        }
        val arrow = SmartShapeRecognizer.recognize(arrowPts)
        assertNotNull(arrow)
        assertEquals(SmartShapeKind.ARROW, arrow!!.kind)
    }

    @Test
    fun smartShapeIgnoresTinyHandwritingCharacters() {
        val tinyO = List(16) { i ->
            val a = 2.0 * PI * i / 15.0
            Dot(40f + (6f * cos(a)).toFloat(), 40f + (6f * sin(a)).toFloat())
        }
        assertNull(SmartShapeRecognizer.recognize(tinyO))
    }

    @Test
    fun pdfMultiPageLayoutAndVisibility() {
        val pages = List(5) { idx -> PdfPageSpec(idx, 595, 842) }
        val rects = PdfNotebookLayout.compute(pages, extraBlankPages = 2, logicalWidthDp = 500f, gapDp = 20f)
        assertEquals(7, rects.size)
        assertFalse(rects[4].blank)
        assertTrue(rects[5].blank)
        assertTrue(rects[6].blank)
        assertEquals(0f, rects[0].topDp, 0.01f)
        assertTrue(rects[1].topDp > rects[0].bottomDp)

        val midPage2 = (rects[2].topDp + rects[2].bottomDp) * 0.5f
        assertEquals(2, PdfNotebookLayout.pageAtY(rects, midPage2))

        val vis = PdfNotebookLayout.visiblePageIndices(rects, rects[2].topDp, rects[2].bottomDp, bufferPages = 1)
        assertEquals(1..3, vis)
    }

    @Test
    fun handwritingMatcherHandlesTurkishFoldingAndPhrases() {
        val words = listOf(
            HandwritingWord("Fizik", 10f, 10f, 60f, 30f, 0),
            HandwritingWord("calisma", 65f, 10f, 140f, 30f, 0),
            HandwritingWord("notlari", 145f, 10f, 220f, 30f, 0),
            HandwritingWord("Denklem", 10f, 50f, 90f, 70f, 1)
        )
        // Turkish diacritics match ASCII-folded OCR output
        val trHits = HandwritingMatcher.findMatches(words, "çalışma")
        assertEquals(1, trHits.size)
        assertEquals("calisma", trHits.first().word.text)

        // Multi-word phrase search
        val phraseHits = HandwritingMatcher.findMatches(words, "fizik çalışma")
        assertEquals(2, phraseHits.size)

        // Small OCR typo tolerance (Levenshtein <= 1)
        val fuzzyHits = HandwritingMatcher.findMatches(words, "Denklcm")
        assertEquals(1, fuzzyHits.size)
        assertEquals("Denklem", fuzzyHits.first().word.text)
    }
}
