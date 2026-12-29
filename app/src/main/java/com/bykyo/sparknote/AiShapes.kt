package com.bykyo.sparknote

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class AiShapeKind(val tr: String, val en: String) {
    CLOUD("Bulut", "Cloud"),
    HEART("Kalp", "Heart"),
    STAR("Yıldız", "Star"),
    SPEECH_BUBBLE("Konuşma balonu", "Speech bubble"),
    THOUGHT_BUBBLE("Düşünce balonu", "Thought bubble"),
    LIGHTNING("Şimşek", "Lightning"),
    HOUSE("Ev", "House"),
    TREE("Ağaç", "Tree"),
    MOON("Hilal", "Crescent"),
    CHECKMARK("Onay", "Checkmark"),
    WAVE("Dalga", "Wave"),
    BRACE("Süslü parantez", "Brace"),
    CURVED_ARROW("Kıvrımlı ok", "Curved arrow"),
    DOUBLE_ARROW("Çift ok", "Double arrow"),
    PENTAGON("Beşgen", "Pentagon"),
    HEXAGON("Altıgen", "Hexagon"),
    ROUNDED_RECT("Yuvarlatılmış kutu", "Rounded box")
}

internal data class AiRecognizedShape(
    val kind: AiShapeKind?,
    val geometricKind: SmartShapeKind?,
    val labelTr: String,
    val labelEn: String,
    val strokes: List<List<Dot>>,
    val confidence: Float
)

internal object AiShapeRecognizer {
    private const val MIN_SPAN_DP = 28f
    private const val MIN_LENGTH_DP = 32f

    fun recognize(rawPoints: List<Dot>): AiRecognizedShape? {
        if (rawPoints.size < 5) return null

        val bounds = computeBounds(rawPoints)
        val span = max(bounds.width, bounds.height)
        if (span < MIN_SPAN_DP) return null

        val totalLen = polylineLength(rawPoints)
        if (totalLen < MIN_LENGTH_DP) return null

        val pressure = medianPressure(rawPoints)
        val first = rawPoints.first()
        val last = rawPoints.last()
        val endDist = dist(first, last)
        val isClosed = endDist <= max(totalLen * 0.25f, span * 0.40f)

        val geoFallback = SmartShapeRecognizer.recognize(rawPoints)

        // Straight lines should immediately resolve via geometric recognizer without false organic hits.
        if (geoFallback != null && geoFallback.kind == SmartShapeKind.LINE && geoFallback.confidence >= 0.72f) {
            return wrapGeometric(geoFallback)
        }

        // Single-stroke 5-point pentagram star can have slightly open endpoints, so test it before open/closed split.
        tryRecognizePentagramStar(rawPoints, bounds, span, pressure)?.let { return it }

        if (!isClosed) {
            val openCandidates = listOfNotNull(
                tryRecognizeDoubleArrow(rawPoints, pressure),
                tryRecognizeCheckmark(rawPoints, bounds, span, pressure),
                tryRecognizeLightning(rawPoints, bounds, span, pressure),
                tryRecognizeBrace(rawPoints, bounds, span, pressure),
                tryRecognizeWave(rawPoints, bounds, span, pressure),
                tryRecognizeCurvedArrow(rawPoints, span, pressure)
            )
            val bestOpen = openCandidates.maxByOrNull { it.confidence }
            if (bestOpen != null) {
                if (geoFallback == null || bestOpen.confidence >= geoFallback.confidence - 0.05f) {
                    return bestOpen
                }
            }
            return geoFallback?.let { wrapGeometric(it) }
        }

        // Closed contour analysis
        val closedCandidates = ArrayList<AiRecognizedShape>()
        tryRecognizeOutlineStar(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeCloud(rawPoints, bounds, totalLen, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeHeart(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeHouse(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeSpeechBubble(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeMoon(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeTree(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeRegularPentagonOrHexagon(rawPoints, bounds, totalLen, pressure)?.let { closedCandidates.add(it) }
        tryRecognizeRoundedRect(rawPoints, bounds, pressure)?.let { closedCandidates.add(it) }

        val bestAi = closedCandidates.maxByOrNull { it.confidence }
        if (bestAi != null) {
            // Preserve crisp geometric circles, triangles, squares, rectangles, diamonds when they clearly fit better
            val geo = geoFallback
            val preferGeo = geo != null &&
                geo.kind in setOf(
                    SmartShapeKind.CIRCLE,
                    SmartShapeKind.ELLIPSE,
                    SmartShapeKind.TRIANGLE,
                    SmartShapeKind.SQUARE,
                    SmartShapeKind.RECTANGLE,
                    SmartShapeKind.DIAMOND
                ) &&
                geo.confidence >= 0.86f &&
                bestAi.kind in setOf(
                    AiShapeKind.PENTAGON,
                    AiShapeKind.HEXAGON,
                    AiShapeKind.ROUNDED_RECT,
                    AiShapeKind.SPEECH_BUBBLE
                ) &&
                geo.confidence > bestAi.confidence
            if (!preferGeo) return bestAi
        }

        return geoFallback?.let { wrapGeometric(it) }
    }

    private fun wrapGeometric(rec: RecognizedShape): AiRecognizedShape = AiRecognizedShape(
        kind = null,
        geometricKind = rec.kind,
        labelTr = rec.kind.tr,
        labelEn = rec.kind.en,
        strokes = listOf(rec.points),
        confidence = rec.confidence
    )

    private fun aiResult(
        kind: AiShapeKind,
        strokes: List<List<Dot>>,
        confidence: Float
    ): AiRecognizedShape = AiRecognizedShape(
        kind = kind,
        geometricKind = null,
        labelTr = kind.tr,
        labelEn = kind.en,
        strokes = strokes,
        confidence = confidence.coerceIn(0.55f, 0.99f)
    )

    // =========================================================================
    // 1. CLOUD (Scalloped / puffed closed contour — full fluffy OR flat-bottom)
    // =========================================================================

    private fun tryRecognizeCloud(
        points: List<Dot>,
        bounds: InkBounds,
        totalLen: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 16 || bounds.width < 32f || bounds.height < 18f) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.70f || aspect > 4.0f) return null

        val loop = prepareClosedLoop(points, 120)
        val polyArea = abs(polygonSignedArea(loop))
        val hull = convexHull(loop)
        if (hull.size < 3) return null
        val hullArea = abs(polygonSignedArea(hull)).coerceAtLeast(1f)
        val hullPerim = closedPolylineLength(hull).coerceAtLeast(1f)
        val loopPerim = closedPolylineLength(loop)

        val solidity = polyArea / hullArea
        val perimExcess = max(totalLen, loopPerim) / hullPerim
        if (solidity < 0.50f || solidity > 0.97f) return null

        // Light circular smoothing to eliminate micro hand-jitter while preserving puffs and cusps
        val smooth = smoothClosedLoop(loop, passes = 1)
        val n = smooth.size

        // Turning angle along CW-normalized loop: convex puffs have positive turns, inward cusps have negative turns
        val step = 3
        val turns = FloatArray(n)
        for (i in 0 until n) {
            val prev = smooth[(i - step + n) % n]
            val curr = smooth[i]
            val next = smooth[(i + step) % n]
            val ux = curr.x - prev.x
            val uy = curr.y - prev.y
            val vx = next.x - curr.x
            val vy = next.y - curr.y
            turns[i] = atan2((ux * vy - uy * vx).toDouble(), (ux * vx + uy * vy).toDouble()).toFloat()
        }

        // Count distinct inward pinch valleys (contiguous negative-turn regions)
        val cusps = countNegativeTurnValleys(turns, minPeakNeg = -0.18f, minAreaNeg = -0.35f)

        // Compute normalized radial distance relative to bounding-box ellipse
        val cx = bounds.centerX
        val cy = bounds.centerY
        val rx = (bounds.width * 0.5f).coerceAtLeast(1f)
        val ry = (bounds.height * 0.5f).coerceAtLeast(1f)
        val radii = FloatArray(n) { i ->
            hypot((smooth[i].x - cx) / rx, (smooth[i].y - cy) / ry)
        }
        val meanR = radii.average().toFloat().coerceAtLeast(0.01f)
        var errSq = 0.0
        for (r in radii) {
            val d = (r - meanR).toDouble()
            errSq += d * d
        }
        val radialCv = sqrt(errSq / n).toFloat() / meanR

        val (radialPeaks, radialValleys) = findCircularExtrema(radii, minProminence = 0.055f, minGap = n / 14)

        // Reject clean smooth circles/ellipses (no cusps, low radial variance, no perimeter excess)
        val ellipseErr = ellipseFitError(smooth)
        if (ellipseErr < 0.055f && cusps < 3) return null

        // Reject sharp 5-point star outlines (very deep uniform spikes with sharp positive turns)
        val sharpOutwardPeaks = countPositiveTurnPeaks(turns, minPeakPos = 1.25f)
        if (radialPeaks.size == 5 && radialValleys.size == 5 && sharpOutwardPeaks >= 4) {
            val avgPeak = radialPeaks.map { radii[it] }.average().toFloat()
            val avgVal = radialValleys.map { radii[it] }.average().toFloat().coerceAtLeast(0.01f)
            if (avgPeak / avgVal >= 1.38f) return null
        }

        // Check bottom span: clouds are broad along the bottom (never a narrow pointed heart apex)
        val bottomBand = smooth.filter { it.y >= bounds.maxY - bounds.height * 0.16f }
        val bottomSpan = if (bottomBand.size >= 4) {
            bottomBand.maxOf { it.x } - bottomBand.minOf { it.x }
        } else 0f
        if (bottomSpan < bounds.width * 0.30f) return null
        val hasFlatBottom = bottomSpan >= bounds.width * 0.52f
        val upperPeaks = radialPeaks.count { idx -> smooth[idx].y <= bounds.centerY + bounds.height * 0.20f }

        val fullFluffyMatch = cusps >= 3 && radialPeaks.size >= 3 && (perimExcess >= 1.03f || radialCv >= 0.065f)
        val flatBottomCloudMatch = hasFlatBottom && cusps >= 2 && upperPeaks >= 2 &&
            radialPeaks.size >= 3 && perimExcess >= 1.025f && ellipseErr >= 0.075f

        if (!fullFluffyMatch && !flatBottomCloudMatch) return null

        // Make sure a house (only 1 top peak + 2 flat vertical walls) or heart (1 top cleft) never matches
        if (cusps <= 1) return null
        if (cusps == 2 && radialPeaks.size < 3) return null

        val cuspBonus = ((cusps.coerceIn(2, 8) - 2) * 0.035f)
        val lobeBonus = ((radialPeaks.size.coerceIn(3, 8) - 3) * 0.025f)
        val excessBonus = ((perimExcess - 1.03f) * 0.35f).coerceIn(0f, 0.12f)
        val conf = (0.76f + cuspBonus + lobeBonus + excessBonus).coerceIn(0.76f, 0.97f)

        val cloudDots = generateCloud(bounds, pressure)
        return aiResult(AiShapeKind.CLOUD, listOf(cloudDots), conf)
    }

    internal fun generateCloud(bounds: InkBounds, pressure: Float): List<Dot> {
        // Exact outer envelope of 7 overlapping circular puffs in CW order (screen Y-down coords)
        data class Puff(val cx: Float, val cy: Float, val r: Float)
        val puffs = listOf(
            Puff(-0.62f, 0.14f, 0.34f), // left
            Puff(-0.38f, -0.22f, 0.36f), // upper-left
            Puff(0.04f, -0.32f, 0.42f), // tall top-center
            Puff(0.46f, -0.16f, 0.34f), // upper-right
            Puff(0.64f, 0.16f, 0.32f), // right
            Puff(0.24f, 0.26f, 0.36f), // lower-right
            Puff(-0.22f, 0.26f, 0.36f)  // lower-left
        )

        fun outerIntersection(a: Puff, b: Puff): Pair<Float, Float> {
            val dx = b.cx - a.cx
            val dy = b.cy - a.cy
            val d = hypot(dx, dy).coerceAtLeast(1e-4f)
            val distA = (a.r * a.r - b.r * b.r + d * d) / (2f * d)
            val h = sqrt(max(0f, a.r * a.r - distA * distA))
            val mx = a.cx + distA * dx / d
            val my = a.cy + distA * dy / d
            // In Y-down coords, CW traversal's exterior lies on (+dy/d, -dx/d)
            return Pair(mx + h * dy / d, my - h * dx / d)
        }

        val count = puffs.size
        val cusps = List(count) { i -> outerIntersection(puffs[i], puffs[(i + 1) % count]) }
        val unitPts = ArrayList<Pair<Float, Float>>(count * 14)

        for (i in 0 until count) {
            val puff = puffs[i]
            val startPt = cusps[(i - 1 + count) % count]
            val endPt = cusps[i]
            val startAng = atan2((startPt.second - puff.cy).toDouble(), (startPt.first - puff.cx).toDouble())
            val endAng = atan2((endPt.second - puff.cy).toDouble(), (endPt.first - puff.cx).toDouble())
            var sweep = endAng - startAng
            while (sweep <= 0.0) sweep += 2.0 * PI
            val segs = 12
            for (s in 0 until segs) {
                val a = startAng + sweep * s / segs
                unitPts.add(
                    Pair(
                        puff.cx + (puff.r * cos(a)).toFloat(),
                        puff.cy + (puff.r * sin(a)).toFloat()
                    )
                )
            }
        }
        return fitUnitPointsToBounds(unitPts, bounds, pressure, closed = true)
    }

    // =========================================================================
    // 2. STAR (Single-stroke 5-point pentagram OR 10-vertex closed outline)
    // =========================================================================

    private fun tryRecognizePentagramStar(
        points: List<Dot>,
        bounds: InkBounds,
        span: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 12) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.55f || aspect > 1.85f) return null

        val simplified = rdpSimplify(points, span * 0.11f)
        if (simplified.size !in 5..7) return null

        // Count segment-segment self-intersections (pentagram has 4-5 crossings)
        var crossings = 0
        val segCount = simplified.size - 1
        for (i in 0 until segCount) {
            val a1 = simplified[i]
            val a2 = simplified[i + 1]
            for (j in i + 2 until segCount) {
                if (i == 0 && j == segCount - 1) continue
                val b1 = simplified[j]
                val b2 = simplified[j + 1]
                if (segmentsProperlyIntersect(a1, a2, b1, b2)) crossings++
            }
        }
        if (crossings < 3) return null

        // Verify chords are long and turning angles at interior vertices are sharp (pentagram ~36 deg)
        val segLengths = (0 until segCount).map { dist(simplified[it], simplified[it + 1]) }
        val longSegs = segLengths.count { it >= span * 0.48f }
        if (longSegs < 4) return null

        var sharpTurns = 0
        for (i in 1 until simplified.lastIndex) {
            val deg = cornerAngleDeg(simplified[i - 1], simplified[i], simplified[i + 1])
            if (deg in 16f..68f) sharpTurns++
        }
        if (sharpTurns < 3) return null

        val conf = (0.82f + min(crossings, 5) * 0.025f).coerceIn(0.84f, 0.96f)
        return aiResult(AiShapeKind.STAR, listOf(generateStar(bounds, pressure)), conf)
    }

    private fun tryRecognizeOutlineStar(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 18) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.55f || aspect > 1.85f) return null

        val loop = prepareClosedLoop(points, 100)
        val cx = loop.map { it.x }.average().toFloat()
        val cy = loop.map { it.y }.average().toFloat()
        val radii = FloatArray(loop.size) { i -> hypot(loop[i].x - cx, loop[i].y - cy) }
        val meanR = radii.average().toFloat().coerceAtLeast(1f)
        val normRadii = FloatArray(loop.size) { i -> radii[i] / meanR }

        val (peaks, valleys) = findCircularExtrema(normRadii, minProminence = 0.16f, minGap = loop.size / 10)
        if (peaks.size != 5 || valleys.size != 5) return null

        val avgPeak = peaks.map { normRadii[it] }.average().toFloat()
        val avgValley = valleys.map { normRadii[it] }.average().toFloat().coerceAtLeast(0.01f)
        val spikeRatio = avgPeak / avgValley
        if (spikeRatio < 1.38f) return null

        // Ensure the 5 peaks are distributed around the full 360° circle (not clustered)
        val peakAngles = peaks.map { idx ->
            atan2((loop[idx].y - cy).toDouble(), (loop[idx].x - cx).toDouble())
        }.sorted()
        for (i in peakAngles.indices) {
            val next = if (i + 1 < peakAngles.size) peakAngles[i + 1] else peakAngles[0] + 2.0 * PI
            val gapDeg = Math.toDegrees(next - peakAngles[i])
            if (gapDeg < 38.0 || gapDeg > 115.0) return null
        }

        // Compare against canonical 5-point star via Chamfer distance
        val starTemplate = canonicalStarPoints()
        val chamfer = normalizedChamfer(loop, starTemplate)
        if (chamfer > 0.16f) return null

        val conf = (0.96f - chamfer * 0.9f).coerceIn(0.80f, 0.96f)
        return aiResult(AiShapeKind.STAR, listOf(generateStar(bounds, pressure)), conf)
    }

    private fun canonicalStarPoints(): List<Pair<Float, Float>> {
        val verts = ArrayList<Pair<Float, Float>>(10)
        val outerR = 1f
        val innerR = 0.40f
        for (i in 0 until 10) {
            val a = -PI / 2.0 + i * PI / 5.0
            val r = if (i % 2 == 0) outerR else innerR
            verts.add(Pair((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
        }
        return sampleUnitPolygon(verts, segsPerEdge = 6)
    }

    internal fun generateStar(bounds: InkBounds, pressure: Float): List<Dot> {
        val verts = ArrayList<Pair<Float, Float>>(10)
        val outerR = 1f
        val innerR = 0.40f
        for (i in 0 until 10) {
            val a = -PI / 2.0 + i * PI / 5.0
            val r = if (i % 2 == 0) outerR else innerR
            verts.add(Pair((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
        }
        val sampled = sampleUnitPolygon(verts, segsPerEdge = 6)
        return fitUnitPointsToBounds(sampled, bounds, pressure, closed = true)
    }

    // =========================================================================
    // 3. HEART (Top-center cleft + 2 upper lobes + pointed bottom apex)
    // =========================================================================

    private fun tryRecognizeHeart(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 14 || bounds.width < 24f || bounds.height < 24f) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.55f || aspect > 1.75f) return null

        val loop = prepareClosedLoop(points, 96)
        val cx = bounds.centerX
        val w = bounds.width
        val h = bounds.height

        // Left & right upper lobes must reach near the top of the bounding box
        val leftPts = loop.filter { it.x <= cx - w * 0.08f }
        val rightPts = loop.filter { it.x >= cx + w * 0.08f }
        if (leftPts.isEmpty() || rightPts.isEmpty()) return null
        val leftTopY = leftPts.minOf { it.y }
        val rightTopY = rightPts.minOf { it.y }
        if (leftTopY > bounds.minY + h * 0.30f || rightTopY > bounds.minY + h * 0.30f) return null

        // Top-center cleft: among upper-contour points near x = cx, find the deepest dip (largest Y)
        val centerUpper = loop.filter { abs(it.x - cx) <= w * 0.14f && it.y <= bounds.minY + h * 0.55f }
        if (centerUpper.isEmpty()) return null
        val cleftY = centerUpper.maxOf { it.y }
        val dipDepth = cleftY - max(leftTopY, rightTopY)
        if (dipDepth < h * 0.065f) return null

        // Bottom apex must be narrow and roughly centered
        val bottomPts = loop.filter { it.y >= bounds.maxY - h * 0.16f }
        if (bottomPts.isEmpty()) return null
        val bottomMinX = bottomPts.minOf { it.x }
        val bottomMaxX = bottomPts.maxOf { it.x }
        if (bottomMaxX - bottomMinX > w * 0.48f) return null
        if (abs((bottomMinX + bottomMaxX) * 0.5f - cx) > w * 0.24f) return null

        // Upper-mid width should be broad
        val upperMidPts = loop.filter { it.y in (bounds.minY + h * 0.14f)..(bounds.minY + h * 0.56f) }
        if (upperMidPts.size < 4) return null
        val upperMidSpan = upperMidPts.maxOf { it.x } - upperMidPts.minOf { it.x }
        if (upperMidSpan < w * 0.72f) return null

        val chamfer = normalizedChamfer(loop, canonicalHeartPoints())
        if (chamfer > 0.14f) return null

        val conf = (0.97f - chamfer * 1.15f).coerceIn(0.78f, 0.97f)
        return aiResult(AiShapeKind.HEART, listOf(generateHeart(bounds, pressure)), conf)
    }

    private fun canonicalHeartPoints(): List<Pair<Float, Float>> {
        val steps = 72
        return List(steps) { i ->
            val t = 2.0 * PI * i / steps
            val st = sin(t)
            val x = 16.0 * st * st * st
            val y = -(13.0 * cos(t) - 5.0 * cos(2.0 * t) - 2.0 * cos(3.0 * t) - cos(4.0 * t))
            Pair(x.toFloat(), y.toFloat())
        }
    }

    internal fun generateHeart(bounds: InkBounds, pressure: Float): List<Dot> =
        fitUnitPointsToBounds(canonicalHeartPoints(), bounds, pressure, closed = true)

    // =========================================================================
    // 4. HOUSE (Pitched roof peak + vertical walls + flat bottom)
    // =========================================================================

    private fun tryRecognizeHouse(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 14 || bounds.width < 26f || bounds.height < 26f) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.55f || aspect > 1.80f) return null

        val loop = prepareClosedLoop(points, 96)
        val cx = bounds.centerX
        val w = bounds.width
        val h = bounds.height

        // Top 14% must be a narrow centered roof peak
        val topPts = loop.filter { it.y <= bounds.minY + h * 0.14f }
        if (topPts.isEmpty()) return null
        val topMinX = topPts.minOf { it.x }
        val topMaxX = topPts.maxOf { it.x }
        if (topMaxX - topMinX > w * 0.40f) return null
        if (abs((topMinX + topMaxX) * 0.5f - cx) > w * 0.24f) return null

        // Bottom 14% must be wide and flat
        val bottomPts = loop.filter { it.y >= bounds.maxY - h * 0.14f }
        if (bottomPts.size < 4) return null
        val bottomSpan = bottomPts.maxOf { it.x } - bottomPts.minOf { it.x }
        if (bottomSpan < w * 0.65f) return null

        // Vertical walls: width near eaves/mid-height (~55% down) should match bottom width (unlike a triangle or regular pentagon)
        val midPts = loop.filter { it.y in (bounds.minY + h * 0.45f)..(bounds.minY + h * 0.65f) }
        if (midPts.size < 4) return null
        val midSpan = midPts.maxOf { it.x } - midPts.minOf { it.x }
        if (midSpan < w * 0.78f) return null
        if (bottomSpan / midSpan.coerceAtLeast(1f) < 0.80f) return null

        // Exclude pure triangles: in a triangle, width at 38%..52% from top is ~0.45*w, not >= 0.75*w,
        // and the lower walls (y in 55%..95%) must be nearly vertical (slope near infinity).
        val leftLower = loop.filter { it.y >= bounds.minY + h * 0.55f && it.y <= bounds.maxY - h * 0.10f && it.x < cx }
        val rightLower = loop.filter { it.y >= bounds.minY + h * 0.55f && it.y <= bounds.maxY - h * 0.10f && it.x > cx }
        if (leftLower.size < 3 || rightLower.size < 3) return null
        val leftRange = leftLower.maxOf { it.x } - leftLower.minOf { it.x }
        val rightRange = rightLower.maxOf { it.x } - rightLower.minOf { it.x }
        if (leftRange > w * 0.18f || rightRange > w * 0.18f) return null

        // Best Chamfer match across common roof-eave proportions
        val bestChamfer = listOf(0.38f, 0.44f, 0.50f).minOf { eave ->
            normalizedChamfer(loop, canonicalHousePoints(eave))
        }
        if (bestChamfer > 0.105f) return null

        val conf = (0.97f - bestChamfer * 1.1f).coerceIn(0.84f, 0.97f)
        return aiResult(AiShapeKind.HOUSE, listOf(generateHouse(bounds, pressure)), conf)
    }

    private fun canonicalHousePoints(eaveRatio: Float = 0.42f): List<Pair<Float, Float>> {
        val verts = listOf(
            Pair(0.5f, 0f),
            Pair(1f, eaveRatio),
            Pair(1f, 1f),
            Pair(0f, 1f),
            Pair(0f, eaveRatio)
        )
        return sampleUnitPolygon(verts, segsPerEdge = 10)
    }

    internal fun generateHouse(bounds: InkBounds, pressure: Float): List<Dot> =
        fitUnitPointsToBounds(canonicalHousePoints(0.42f), bounds, pressure, closed = true)

    // =========================================================================
    // 5. SPEECH BUBBLE (Rounded oval/box body + 1 distinct protruding tail)
    // =========================================================================

    private fun tryRecognizeSpeechBubble(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 16 || bounds.width < 32f || bounds.height < 26f) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.65f || aspect > 2.6f) return null

        val loop = prepareClosedLoop(points, 96)
        // Must not be a smooth circle/ellipse
        if (ellipseFitError(loop) < 0.085f) return null

        // Try canonical speech bubble templates across the 4 tail corners (bottom-left, bottom-right, top-left, top-right)
        data class TailOption(val bottom: Boolean, val left: Boolean, val chamfer: Float)
        val candidates = listOf(
            TailOption(true, true, normalizedChamfer(loop, canonicalSpeechBubblePoints(bottom = true, left = true))),
            TailOption(true, false, normalizedChamfer(loop, canonicalSpeechBubblePoints(bottom = true, left = false))),
            TailOption(false, true, normalizedChamfer(loop, canonicalSpeechBubblePoints(bottom = false, left = true))),
            TailOption(false, false, normalizedChamfer(loop, canonicalSpeechBubblePoints(bottom = false, left = false)))
        )
        val best = candidates.minByOrNull { it.chamfer } ?: return null
        if (best.chamfer > 0.10f) return null

        // Verify there actually IS a localized tail protruding in the winning corner (not just a rectangle/ellipse)
        val tailZone = loop.filter { p ->
            val yMatch = if (best.bottom) p.y >= bounds.maxY - bounds.height * 0.20f
            else p.y <= bounds.minY + bounds.height * 0.20f
            yMatch
        }
        if (tailZone.isEmpty()) return null
        val tailSpanX = tailZone.maxOf { it.x } - tailZone.minOf { it.x }
        if (tailSpanX > bounds.width * 0.45f) return null

        // Reject heart (centered bottom tip with top cleft)
        val tailCenterX = (tailZone.minOf { it.x } + tailZone.maxOf { it.x }) * 0.5f
        val expectedOnLeft = best.left
        if (expectedOnLeft && tailCenterX > bounds.centerX + bounds.width * 0.05f) return null
        if (!expectedOnLeft && tailCenterX < bounds.centerX - bounds.width * 0.05f) return null

        val conf = (0.95f - best.chamfer * 1.4f).coerceIn(0.78f, 0.95f)
        val dots = generateSpeechBubble(bounds, tailBottom = best.bottom, tailLeft = best.left, pressure = pressure)
        return aiResult(AiShapeKind.SPEECH_BUBBLE, listOf(dots), conf)
    }

    private fun canonicalSpeechBubblePoints(bottom: Boolean, left: Boolean): List<Pair<Float, Float>> {
        // Rounded rect occupying y in [0..0.76] (if tail at bottom), plus triangular tail reaching y = 1.0
        val top = if (bottom) 0f else 0.24f
        val bot = if (bottom) 0.76f else 1f
        val r = 0.16f
        val out = ArrayList<Pair<Float, Float>>(80)

        fun addArc(cx: Float, cy: Float, startDeg: Double, endDeg: Double, segs: Int = 6) {
            for (i in 0..segs) {
                val a = Math.toRadians(startDeg + (endDeg - startDeg) * i / segs)
                out.add(Pair(cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat()))
            }
        }
        fun addLine(x1: Float, y1: Float, x2: Float, y2: Float, segs: Int = 6) {
            for (i in 1..segs) {
                val t = i.toFloat() / segs
                out.add(Pair(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t))
            }
        }

        // Top-left corner -> top edge
        addArc(r, top + r, 180.0, 270.0)
        if (!bottom) {
            val baseA = if (left) 0.22f else 0.58f
            val tipX = if (left) 0.18f else 0.82f
            val baseB = if (left) 0.42f else 0.78f
            addLine(r, top, baseA, top, 4)
            addLine(baseA, top, tipX, 0f, 5)
            addLine(tipX, 0f, baseB, top, 5)
            addLine(baseB, top, 1f - r, top, 4)
        } else {
            addLine(r, top, 1f - r, top, 8)
        }
        // Top-right corner -> right edge -> bottom-right corner
        addArc(1f - r, top + r, 270.0, 360.0)
        addLine(1f, top + r, 1f, bot - r, 6)
        addArc(1f - r, bot - r, 0.0, 90.0)
        // Bottom edge
        if (bottom) {
            val baseRight = if (left) 0.42f else 0.78f
            val tipX = if (left) 0.18f else 0.82f
            val baseLeft = if (left) 0.22f else 0.58f
            addLine(1f - r, bot, baseRight, bot, 4)
            addLine(baseRight, bot, tipX, 1f, 5)
            addLine(tipX, 1f, baseLeft, bot, 5)
            addLine(baseLeft, bot, r, bot, 4)
        } else {
            addLine(1f - r, bot, r, bot, 8)
        }
        // Bottom-left corner -> left edge
        addArc(r, bot - r, 90.0, 180.0)
        addLine(0f, bot - r, 0f, top + r, 6)
        return out
    }

    internal fun generateSpeechBubble(
        bounds: InkBounds,
        tailBottom: Boolean,
        tailLeft: Boolean,
        pressure: Float
    ): List<Dot> = fitUnitPointsToBounds(
        canonicalSpeechBubblePoints(tailBottom, tailLeft),
        bounds,
        pressure,
        closed = true
    )

    // =========================================================================
    // 6. CRESCENT MOON (Concave 2-horn crescent)
    // =========================================================================

    private fun tryRecognizeMoon(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 16 || bounds.width < 24f || bounds.height < 28f) return null
        val aspect = bounds.width / bounds.height.coerceAtLeast(1f)
        if (aspect < 0.35f || aspect > 1.65f) return null

        val loop = prepareClosedLoop(points, 96)
        val polyArea = abs(polygonSignedArea(loop))
        val hull = convexHull(loop)
        if (hull.size < 3) return null
        val hullArea = abs(polygonSignedArea(hull)).coerceAtLeast(1f)
        val solidity = polyArea / hullArea
        // Crescent MUST be distinctly concave
        if (solidity < 0.22f || solidity > 0.74f) return null

        val rightOpen = canonicalMoonPoints(openingRight = true)
        val leftOpen = canonicalMoonPoints(openingRight = false)
        val chRight = normalizedChamfer(loop, rightOpen)
        val chLeft = normalizedChamfer(loop, leftOpen)
        val openingRight = chRight <= chLeft
        val bestChamfer = min(chRight, chLeft)
        if (bestChamfer > 0.125f) return null

        val conf = (0.95f - bestChamfer * 1.25f).coerceIn(0.77f, 0.95f)
        return aiResult(AiShapeKind.MOON, listOf(generateMoon(bounds, openingRight, pressure)), conf)
    }

    private fun canonicalMoonPoints(openingRight: Boolean): List<Pair<Float, Float>> {
        // Outer arc of radius 1 centered at (0, 0), inner cutout circle centered at (+0.48, 0) radius 0.80
        val out = ArrayList<Pair<Float, Float>>(64)
        val outerStart = -1.18
        val outerEnd = 1.18
        val outerSteps = 32
        // Outer arc goes the long way around the left side (from +outerStart through PI to 2*PI + outerStart)
        val startA = outerEnd
        val endA = 2.0 * PI + outerStart
        for (i in 0..outerSteps) {
            val a = startA + (endA - startA) * i / outerSteps
            val x = cos(a).toFloat()
            val y = sin(a).toFloat()
            out.add(Pair(if (openingRight) x else -x, y))
        }
        // Inner concave arc returning from top horn to bottom horn
        val tipTopX = cos(outerStart).toFloat()
        val tipTopY = sin(outerStart).toFloat()
        val tipBotX = cos(outerEnd).toFloat()
        val tipBotY = sin(outerEnd).toFloat()
        val innerCx = 0.72f
        val innerR = hypot(tipTopX - innerCx, tipTopY)
        val inStart = atan2(tipTopY.toDouble(), (tipTopX - innerCx).toDouble())
        val inEnd = atan2(tipBotY.toDouble(), (tipBotX - innerCx).toDouble())
        var inSweep = inEnd - inStart
        while (inSweep > PI) inSweep -= 2.0 * PI
        while (inSweep < -PI) inSweep += 2.0 * PI
        // Travel through the left side of the inner circle (closer to origin)
        if (inSweep > 0) inSweep -= 2.0 * PI
        val innerSteps = 28
        for (i in 1 until innerSteps) {
            val a = inStart + inSweep * i / innerSteps
            val x = innerCx + (innerR * cos(a)).toFloat()
            val y = (innerR * sin(a)).toFloat()
            out.add(Pair(if (openingRight) x else -x, y))
        }
        return out
    }

    internal fun generateMoon(bounds: InkBounds, openingRight: Boolean, pressure: Float): List<Dot> =
        fitUnitPointsToBounds(canonicalMoonPoints(openingRight), bounds, pressure, closed = true)

    // =========================================================================
    // 7. TREE (Wide crown on top + narrow centered trunk on bottom)
    // =========================================================================

    private fun tryRecognizeTree(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 16 || bounds.width < 26f || bounds.height < 36f) return null
        val aspect = bounds.height / bounds.width.coerceAtLeast(1f)
        if (aspect < 1.05f || aspect > 2.6f) return null

        val loop = prepareClosedLoop(points, 96)
        val cx = bounds.centerX
        val w = bounds.width
        val h = bounds.height

        // Narrow bottom trunk
        val trunkPts = loop.filter { it.y >= bounds.maxY - h * 0.22f }
        if (trunkPts.size < 3) return null
        val trunkSpan = trunkPts.maxOf { it.x } - trunkPts.minOf { it.x }
        val trunkMid = (trunkPts.minOf { it.x } + trunkPts.maxOf { it.x }) * 0.5f
        if (trunkSpan > w * 0.36f || abs(trunkMid - cx) > w * 0.20f) return null

        // Broad crown in middle-upper zone
        val crownPts = loop.filter { it.y in (bounds.minY + h * 0.25f)..(bounds.minY + h * 0.72f) }
        if (crownPts.size < 6) return null
        val crownSpan = crownPts.maxOf { it.x } - crownPts.minOf { it.x }
        if (crownSpan < w * 0.78f) return null

        val chamfer = normalizedChamfer(loop, canonicalTreePoints())
        if (chamfer > 0.115f) return null

        val conf = (0.94f - chamfer * 1.3f).coerceIn(0.76f, 0.94f)
        return aiResult(AiShapeKind.TREE, listOf(generateTree(bounds, pressure)), conf)
    }

    private fun canonicalTreePoints(): List<Pair<Float, Float>> {
        val verts = listOf(
            Pair(0.50f, 0.00f),
            Pair(0.84f, 0.36f),
            Pair(0.68f, 0.36f),
            Pair(0.96f, 0.72f),
            Pair(0.60f, 0.72f),
            Pair(0.60f, 1.00f),
            Pair(0.40f, 1.00f),
            Pair(0.40f, 0.72f),
            Pair(0.04f, 0.72f),
            Pair(0.32f, 0.36f),
            Pair(0.16f, 0.36f)
        )
        return sampleUnitPolygon(verts, segsPerEdge = 5)
    }

    internal fun generateTree(bounds: InkBounds, pressure: Float): List<Dot> =
        fitUnitPointsToBounds(canonicalTreePoints(), bounds, pressure, closed = true)

    // =========================================================================
    // 8. PENTAGON, HEXAGON & ROUNDED RECTANGLE
    // =========================================================================

    private fun tryRecognizeRegularPentagonOrHexagon(
        points: List<Dot>,
        bounds: InkBounds,
        totalLen: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 12) return null
        val span = max(bounds.width, bounds.height)
        val closed = ArrayList<Dot>(points.size + 1).apply {
            addAll(points)
            add(points.first())
        }
        val epsilon = max(totalLen * 0.040f, span * 0.072f)
        var verts = rdpSimplify(closed, epsilon)
        if (verts.size >= 2 && dist(verts.first(), verts.last()) < span * 0.22f) {
            verts = verts.dropLast(1)
        }
        verts = mergeNearVertices(verts, span * 0.14f)
        verts = removeCollinearVertices(verts, 0.94f)

        val n = verts.size
        if (n != 5 && n != 6) return null

        // Do not steal smooth circles into hexagons/pentagons
        val resampled = prepareClosedLoop(points, 72)
        if (ellipseFitError(resampled) < 0.045f) return null

        // Convex check + radial regularity
        var pos = 0
        var neg = 0
        for (i in 0 until n) {
            val a = verts[i]
            val b = verts[(i + 1) % n]
            val c = verts[(i + 2) % n]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross > 0f) pos++ else if (cross < 0f) neg++
        }
        if (pos > 0 && neg > 0) return null

        val avgErr = averageDistanceToPolygon(points, verts) / span.coerceAtLeast(1f)
        if (avgErr > 0.078f) return null

        val cx = verts.map { it.x }.average().toFloat()
        val cy = verts.map { it.y }.average().toFloat()
        val radii = verts.map { hypot(it.x - cx, it.y - cy) }
        val minR = radii.minOrNull() ?: return null
        val maxR = radii.maxOrNull() ?: return null
        if (minR < 10f || maxR / minR > 1.38f) return null

        val meanR = radii.average().toFloat()
        // Regular polygons have roughly uniform side lengths (prevents pitched-roof houses from beating HOUSE)
        val sides = List(n) { i -> dist(verts[i], verts[(i + 1) % n]) }
        val minSide = sides.minOrNull() ?: return null
        val maxSide = sides.maxOrNull() ?: return null
        if (minSide < 8f || maxSide / minSide > 1.65f) return null
        val step = 2.0 * PI / n
        val sortedAngles = verts.map { atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }.sorted()
        var sumCos = 0.0
        var sumSin = 0.0
        for (i in 0 until n) {
            val residual = (sortedAngles[i] - i * step) * n
            sumCos += cos(residual)
            sumSin += sin(residual)
        }
        var baseAngle = atan2(sumSin, sumCos) / n
        for (cand in listOf(-PI / 2.0, -PI / 2.0 + step / 2.0, 0.0)) {
            var diff = (baseAngle - cand) % step
            if (diff > step / 2.0) diff -= step
            if (diff < -step / 2.0) diff += step
            if (abs(diff) <= 0.21) {
                baseAngle = cand
                break
            }
        }
        val snappedVerts = List(n) { i ->
            val a = baseAngle + i * step
            Dot(cx + (meanR * cos(a)).toFloat(), cy + (meanR * sin(a)).toFloat(), pressure)
        }
        val kind = if (n == 5) AiShapeKind.PENTAGON else AiShapeKind.HEXAGON
        val conf = (0.94f - avgErr * 2.5f).coerceIn(0.76f, 0.94f)
        return aiResult(kind, listOf(buildClosedPolygonDots(snappedVerts, pressure)), conf)
    }

    private fun tryRecognizeRoundedRect(
        points: List<Dot>,
        bounds: InkBounds,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 16 || bounds.width < 32f || bounds.height < 24f) return null
        val minDim = min(bounds.width, bounds.height)
        val loop = prepareClosedLoop(points, 96)

        // Must have 4 straight-ish mid-sides (unlike an ellipse)
        val midTop = loop.filter { it.x in (bounds.minX + bounds.width * 0.30f)..(bounds.maxX - bounds.width * 0.30f) && it.y < bounds.centerY }
        val midBot = loop.filter { it.x in (bounds.minX + bounds.width * 0.30f)..(bounds.maxX - bounds.width * 0.30f) && it.y > bounds.centerY }
        val midLeft = loop.filter { it.y in (bounds.minY + bounds.height * 0.30f)..(bounds.maxY - bounds.height * 0.30f) && it.x < bounds.centerX }
        val midRight = loop.filter { it.y in (bounds.minY + bounds.height * 0.30f)..(bounds.maxY - bounds.height * 0.30f) && it.x > bounds.centerX }
        if (midTop.size < 3 || midBot.size < 3 || midLeft.size < 3 || midRight.size < 3) return null

        val topDev = midTop.maxOf { abs(it.y - bounds.minY) } / minDim
        val botDev = midBot.maxOf { abs(it.y - bounds.maxY) } / minDim
        val leftDev = midLeft.maxOf { abs(it.x - bounds.minX) } / minDim
        val rightDev = midRight.maxOf { abs(it.x - bounds.maxX) } / minDim
        if (maxOf(topDev, botDev, leftDev, rightDev) > 0.08f) return null

        // Corners must pull distinctly inward from the bounding box corners (distinguishing from sharp rectangle!)
        val boxCorners = listOf(
            Dot(bounds.minX, bounds.minY),
            Dot(bounds.maxX, bounds.minY),
            Dot(bounds.maxX, bounds.maxY),
            Dot(bounds.minX, bounds.maxY)
        )
        val cornerPulls = boxCorners.map { c -> loop.minOf { p -> dist(p, c) } / minDim }
        val minPull = cornerPulls.minOrNull() ?: return null
        val avgPull = cornerPulls.average().toFloat()
        // Sharp rectangle has avgPull ~ 0.0..0.04; rounded rect (r = 0.22*minDim) has pull = r*(sqrt(2)-1) ~ 0.091
        if (minPull < 0.055f || avgPull < 0.075f || avgPull > 0.22f) return null

        // Verify it isn't a plain circle/ellipse
        if (ellipseFitError(loop) < 0.065f) return null

        val radiusRatio = (avgPull / 0.4142f).coerceIn(0.14f, 0.34f)
        val dots = generateRoundedRect(bounds, radiusRatio, pressure)
        val chamfer = normalizedChamfer(loop, dots.map { Pair(it.x, it.y) })
        if (chamfer > 0.085f) return null

        val conf = (0.94f - chamfer * 1.4f).coerceIn(0.78f, 0.94f)
        return aiResult(AiShapeKind.ROUNDED_RECT, listOf(dots), conf)
    }

    internal fun generateRoundedRect(bounds: InkBounds, radiusRatio: Float = 0.22f, pressure: Float): List<Dot> {
        val r = (min(bounds.width, bounds.height) * radiusRatio).coerceAtMost(min(bounds.width, bounds.height) * 0.45f)
        val out = ArrayList<Dot>(64)
        fun addArc(cx: Float, cy: Float, startDeg: Double, endDeg: Double, segs: Int = 7) {
            for (i in 0..segs) {
                val a = Math.toRadians(startDeg + (endDeg - startDeg) * i / segs)
                out.add(Dot(cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat(), pressure))
            }
        }
        fun addLine(a: Dot, b: Dot) {
            out.addAll(sampleSegment(a, b, pressure).drop(1))
        }
        addArc(bounds.minX + r, bounds.minY + r, 180.0, 270.0)
        addLine(Dot(bounds.minX + r, bounds.minY, pressure), Dot(bounds.maxX - r, bounds.minY, pressure))
        addArc(bounds.maxX - r, bounds.minY + r, 270.0, 360.0)
        addLine(Dot(bounds.maxX, bounds.minY + r, pressure), Dot(bounds.maxX, bounds.maxY - r, pressure))
        addArc(bounds.maxX - r, bounds.maxY - r, 0.0, 90.0)
        addLine(Dot(bounds.maxX - r, bounds.maxY, pressure), Dot(bounds.minX + r, bounds.maxY, pressure))
        addArc(bounds.minX + r, bounds.maxY - r, 90.0, 180.0)
        addLine(Dot(bounds.minX, bounds.maxY - r, pressure), Dot(bounds.minX, bounds.minY + r, pressure))
        return out
    }

    // =========================================================================
    // 9. OPEN SHAPES: CHECKMARK, LIGHTNING, WAVE, BRACE, DOUBLE ARROW, CURVED ARROW
    // =========================================================================

    private fun tryRecognizeCheckmark(
        points: List<Dot>,
        bounds: InkBounds,
        span: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 6 || bounds.width < 22f || bounds.height < 18f) return null
        val simplified = rdpSimplify(points, span * 0.11f)
        if (simplified.size != 3) return null

        val a = simplified[0]
        val elbow = simplified[1]
        val b = simplified[2]

        val dx1 = elbow.x - a.x
        val dy1 = elbow.y - a.y
        val dx2 = b.x - elbow.x
        val dy2 = b.y - elbow.y
        val len1 = hypot(dx1, dy1)
        val len2 = hypot(dx2, dy2)
        if (len1 < 10f || len2 < 18f) return null

        // Leg 1 goes down (and slightly right or straight down); Leg 2 goes up-right and is longer
        if (dy1 < len1 * 0.40f || dx1 < -len1 * 0.25f) return null
        if (dy2 > -len2 * 0.35f || dx2 < len2 * 0.25f) return null
        val ratio = len2 / len1
        if (ratio < 1.25f || ratio > 5.5f) return null

        // Elbow must be near the bottom of the bounding box
        if (elbow.y < bounds.maxY - bounds.height * 0.16f) return null

        val deg = cornerAngleDeg(a, elbow, b)
        if (deg < 30f || deg > 135f) return null

        val err = averageDistanceToPolyline(points, simplified) / span.coerceAtLeast(1f)
        if (err > 0.085f) return null

        val out = ArrayList<Dot>()
        val start = Dot(bounds.minX, bounds.minY + bounds.height * 0.56f, pressure)
        val corner = Dot(bounds.minX + bounds.width * 0.34f, bounds.maxY, pressure)
        val end = Dot(bounds.maxX, bounds.minY, pressure)
        out.addAll(sampleSegment(start, corner, pressure))
        out.addAll(sampleSegment(corner, end, pressure).drop(1))

        val conf = (0.96f - err * 1.8f).coerceIn(0.80f, 0.96f)
        return aiResult(AiShapeKind.CHECKMARK, listOf(out), conf)
    }

    private fun tryRecognizeLightning(
        points: List<Dot>,
        bounds: InkBounds,
        span: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 8 || bounds.height < 32f) return null
        // Predominantly downward vertical stroke
        val netDy = points.last().y - points.first().y
        if (netDy < bounds.height * 0.52f) return null
        if (bounds.height < bounds.width * 0.70f) return null

        val simplified = rdpSimplify(points, span * 0.085f)
        if (simplified.size !in 4..5) return null

        val err = averageDistanceToPolyline(points, simplified) / span.coerceAtLeast(1f)
        if (err > 0.095f) return null

        // Verify alternating sharp turns (zig-zag cross products alternate signs)
        val signs = ArrayList<Int>(simplified.size - 2)
        for (i in 1 until simplified.lastIndex) {
            val prev = simplified[i - 1]
            val curr = simplified[i]
            val next = simplified[i + 1]
            val deg = cornerAngleDeg(prev, curr, next)
            if (deg > 125f || deg < 15f) return null
            val cross = (curr.x - prev.x) * (next.y - curr.y) - (curr.y - prev.y) * (next.x - curr.x)
            if (abs(cross) < 1f) return null
            signs.add(if (cross > 0f) 1 else -1)
        }
        if (signs.size < 2) return null
        for (i in 1 until signs.size) {
            if (signs[i] == signs[i - 1]) return null
        }

        // First segment goes diagonally down-left or down-right, middle jags horizontally across
        val seg0Dx = simplified[1].x - simplified[0].x
        val seg1Dx = simplified[2].x - simplified[1].x
        val seg2Dx = simplified[3].x - simplified[2].x
        // Classic lightning: down-left -> right -> down-left (or mirrored down-right -> left -> down-right)
        val classic = seg0Dx < 0f && seg1Dx > 0f && seg2Dx < 0f
        val mirrored = seg0Dx > 0f && seg1Dx < 0f && seg2Dx > 0f
        if (!classic && !mirrored) return null

        val dots = generateLightning(bounds, mirrored = mirrored, pressure = pressure)
        val conf = (0.95f - err * 1.6f).coerceIn(0.80f, 0.95f)
        return aiResult(AiShapeKind.LIGHTNING, listOf(dots), conf)
    }

    internal fun generateLightning(bounds: InkBounds, mirrored: Boolean, pressure: Float): List<Dot> {
        val raw = if (!mirrored) {
            listOf(
                Pair(0.68f, 0.00f),
                Pair(0.08f, 0.50f),
                Pair(0.92f, 0.48f),
                Pair(0.28f, 1.00f)
            )
        } else {
            listOf(
                Pair(0.32f, 0.00f),
                Pair(0.92f, 0.50f),
                Pair(0.08f, 0.48f),
                Pair(0.72f, 1.00f)
            )
        }
        val pts = raw.map { (ux, uy) ->
            Dot(bounds.minX + ux * bounds.width, bounds.minY + uy * bounds.height, pressure)
        }
        val out = ArrayList<Dot>()
        for (i in 0 until pts.lastIndex) {
            val seg = sampleSegment(pts[i], pts[i + 1], pressure)
            if (out.isEmpty()) out.addAll(seg) else out.addAll(seg.drop(1))
        }
        return out
    }

    private fun tryRecognizeWave(
        points: List<Dot>,
        bounds: InkBounds,
        span: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 14 || bounds.width < 44f || bounds.height < 11f) return null
        if (bounds.width < bounds.height * 1.45f) return null
        if (bounds.height / bounds.width < 0.09f) return null

        val netDx = points.last().x - points.first().x
        if (abs(netDx) < bounds.width * 0.68f) return null

        val ordered = if (netDx >= 0f) points else points.reversed()
        val resampled = resampleUniform(ordered, 64)

        // Check horizontal monotonicity
        var forwardSteps = 0
        for (i in 1 until resampled.size) {
            if (resampled[i].x >= resampled[i - 1].x - 1.5f) forwardSteps++
        }
        if (forwardSteps.toFloat() / (resampled.size - 1) < 0.84f) return null

        // Detrend Y against linear start->end baseline
        val y0 = resampled.first().y
        val y1 = resampled.last().y
        val x0 = resampled.first().x
        val xSpan = (resampled.last().x - x0).coerceAtLeast(1f)
        val detrended = FloatArray(resampled.size) { i ->
            val t = ((resampled[i].x - x0) / xSpan).coerceIn(0f, 1f)
            resampled[i].y - (y0 + (y1 - y0) * t)
        }
        val amp = (detrended.maxOrNull()!! - detrended.minOrNull()!!) * 0.5f
        if (amp < max(6f, bounds.height * 0.28f)) return null

        // Find alternating local maxima & minima in detrended Y
        val extrema = ArrayList<Pair<Int, Int>>() // (index, +1 peak or -1 trough)
        val minProm = amp * 0.45f
        for (i in 2 until detrended.size - 2) {
            val v = detrended[i]
            val isPeak = v >= detrended[i - 1] && v >= detrended[i + 1] && v >= detrended[i - 2] && v >= detrended[i + 2] && v >= minProm
            val isTrough = v <= detrended[i - 1] && v <= detrended[i + 1] && v <= detrended[i - 2] && v <= detrended[i + 2] && v <= -minProm
            val sign = when {
                isPeak -> 1
                isTrough -> -1
                else -> 0
            }
            if (sign != 0) {
                if (extrema.isEmpty() || extrema.last().second != sign) {
                    extrema.add(i to sign)
                } else {
                    val prevIdx = extrema.last().first
                    if ((sign > 0 && v > detrended[prevIdx]) || (sign < 0 && v < detrended[prevIdx])) {
                        extrema[extrema.lastIndex] = i to sign
                    }
                }
            }
        }
        if (extrema.size < 2) return null

        // Fit best sine wave frequency (1.0 .. 4.0 cycles in 0.5 steps) and phase (0, PI/2, PI, 3PI/2)
        val meanY = detrended.average().toFloat()
        val centered = FloatArray(detrended.size) { i -> detrended[i] - meanY }
        val energy = centered.sumOf { (it * it).toDouble() }
        if (energy < 1e-3) return null

        var bestCorr = -1.0
        var bestCycles = 1.5
        var bestPhase = 0.0
        for (halfCycles in 2..8) {
            val cycles = halfCycles * 0.5
            for (phaseStep in 0 until 8) {
                val phase = phaseStep * PI / 4.0
                var dot = 0.0
                var refEnergy = 0.0
                for (i in resampled.indices) {
                    val t = ((resampled[i].x - x0) / xSpan).toDouble()
                    val s = sin(2.0 * PI * cycles * t + phase)
                    dot += centered[i] * s
                    refEnergy += s * s
                }
                val corr = dot / sqrt(energy * refEnergy).coerceAtLeast(1e-6)
                if (corr > bestCorr) {
                    bestCorr = corr
                    bestCycles = cycles
                    bestPhase = phase
                }
            }
        }
        if (bestCorr < 0.72) return null

        val dots = generateWave(bounds, bestCycles, bestPhase, pressure)
        val conf = (0.62f + bestCorr.toFloat() * 0.34f).coerceIn(0.78f, 0.96f)
        return aiResult(AiShapeKind.WAVE, listOf(dots), conf)
    }

    internal fun generateWave(bounds: InkBounds, cycles: Double, phase: Double, pressure: Float): List<Dot> {
        val steps = (cycles * 28).roundToInt().coerceIn(32, 120)
        val raw = List(steps + 1) { i ->
            val t = i.toDouble() / steps
            Pair(t.toFloat(), sin(2.0 * PI * cycles * t + phase).toFloat())
        }
        return fitUnitPointsToBounds(raw, bounds, pressure, closed = false)
    }

    private fun tryRecognizeBrace(
        points: List<Dot>,
        bounds: InkBounds,
        span: Float,
        pressure: Float
    ): AiRecognizedShape? {
        if (points.size < 12 || bounds.height < 36f || bounds.width < 10f) return null
        if (bounds.height < bounds.width * 1.45f) return null
        val netDy = points.last().y - points.first().y
        if (abs(netDy) < bounds.height * 0.65f) return null

        val ordered = if (netDy >= 0f) points else points.reversed()
        val resampled = resampleUniform(ordered, 48)

        // Predominantly monotonic downward in Y
        var downSteps = 0
        for (i in 1 until resampled.size) {
            if (resampled[i].y >= resampled[i - 1].y - 1.5f) downSteps++
        }
        if (downSteps.toFloat() / (resampled.size - 1) < 0.80f) return null

        val leftBrace = canonicalBracePoints(left = true)
        val rightBrace = canonicalBracePoints(left = false)
        val chLeft = normalizedChamfer(resampled, leftBrace)
        val chRight = normalizedChamfer(resampled, rightBrace)
        val isLeft = chLeft <= chRight
        val bestChamfer = min(chLeft, chRight)
        if (bestChamfer > 0.12f) return null

        // Verify distinct center horizontal cusp near bounds.centerY
        val midPts = resampled.filter { abs(it.y - bounds.centerY) <= bounds.height * 0.20f }
        if (midPts.isEmpty()) return null
        val cuspOk = if (isLeft) {
            midPts.minOf { it.x } <= bounds.minX + bounds.width * 0.25f &&
                resampled.first().x >= bounds.centerX &&
                resampled.last().x >= bounds.centerX
        } else {
            midPts.maxOf { it.x } >= bounds.maxX - bounds.width * 0.25f &&
                resampled.first().x <= bounds.centerX &&
                resampled.last().x <= bounds.centerX
        }
        if (!cuspOk) return null

        val conf = (0.94f - bestChamfer * 1.4f).coerceIn(0.76f, 0.94f)
        return aiResult(AiShapeKind.BRACE, listOf(generateBrace(bounds, left = isLeft, pressure = pressure)), conf)
    }

    private fun canonicalBracePoints(left: Boolean): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>(49)
        fun cubic(
            p0: Pair<Float, Float>,
            p1: Pair<Float, Float>,
            p2: Pair<Float, Float>,
            p3: Pair<Float, Float>,
            steps: Int,
            includeFirst: Boolean
        ) {
            val start = if (includeFirst) 0 else 1
            for (i in start..steps) {
                val t = i.toFloat() / steps
                val mt = 1f - t
                val x = mt * mt * mt * p0.first + 3 * mt * mt * t * p1.first + 3 * mt * t * t * p2.first + t * t * t * p3.first
                val y = mt * mt * mt * p0.second + 3 * mt * mt * t * p1.second + 3 * mt * t * t * p2.second + t * t * t * p3.second
                out.add(Pair(if (left) x else 1f - x, y))
            }
        }
        // Left brace `{`: starts top-right (1, 0), curves down to cusp at (0, 0.5), curves out to bottom-right (1, 1)
        cubic(1f to 0f, 0.35f to 0f, 0.55f to 0.45f, 0f to 0.50f, 24, true)
        cubic(0f to 0.50f, 0.55f to 0.55f, 0.35f to 1f, 1f to 1f, 24, false)
        return out
    }

    internal fun generateBrace(bounds: InkBounds, left: Boolean, pressure: Float): List<Dot> =
        fitUnitPointsToBounds(canonicalBracePoints(left), bounds, pressure, closed = false)

    private fun tryRecognizeDoubleArrow(points: List<Dot>, pressure: Float): AiRecognizedShape? {
        if (points.size < 14) return null
        var idxA = 0
        var idxB = points.lastIndex
        var maxSpan = 0f
        for (i in points.indices) {
            for (j in i + 2 until points.size) {
                val d = dist(points[i], points[j])
                if (d > maxSpan) {
                    maxSpan = d
                    idxA = i
                    idxB = j
                }
            }
        }
        if (maxSpan < 40f || idxA < 2 || idxB >= points.lastIndex - 1 || idxB - idxA < 4) return null

        val startHead = points.subList(0, idxA + 1)
        val shaft = points.subList(idxA, idxB + 1)
        val endHead = points.subList(idxB, points.size)
        val startLen = polylineLength(startHead)
        val shaftLen = polylineLength(shaft)
        val endLen = polylineLength(endHead)
        if (startLen < maxSpan * 0.09f || startLen > maxSpan * 0.55f) return null
        if (endLen < maxSpan * 0.09f || endLen > maxSpan * 0.55f) return null
        if (shaftLen / maxSpan > 1.18f) return null

        val tipA = points[idxA]
        val tipB = points[idxB]
        val shaftDev = maxPerpendicularDistance(shaft, tipA, tipB)
        if (shaftDev / maxSpan > 0.09f) return null

        val dirX = (tipB.x - tipA.x) / maxSpan
        val dirY = (tipB.y - tipA.y) / maxSpan
        val startProj = startHead.maxOf { (it.x - tipA.x) * dirX + (it.y - tipA.y) * dirY }
        val endProj = endHead.minOf { (it.x - tipB.x) * dirX + (it.y - tipB.y) * dirY }
        if (startProj < maxSpan * 0.07f || endProj > -maxSpan * 0.07f) return null

        val angle = atan2((tipB.y - tipA.y).toDouble(), (tipB.x - tipA.x).toDouble())
        val snappedAngle = snapAngle(angle)
        val midX = (tipA.x + tipB.x) * 0.5f
        val midY = (tipA.y + tipB.y) * 0.5f
        val hx = (cos(snappedAngle) * maxSpan * 0.5).toFloat()
        val hy = (sin(snappedAngle) * maxSpan * 0.5).toFloat()
        val a = Dot(midX - hx, midY - hy, pressure)
        val b = Dot(midX + hx, midY + hy, pressure)
        val barbLen = (maxSpan * 0.20f).coerceIn(10f, 32f)
        val spread = 0.50

        val bL = Dot((b.x - barbLen * cos(snappedAngle - spread)).toFloat(), (b.y - barbLen * sin(snappedAngle - spread)).toFloat(), pressure)
        val bR = Dot((b.x - barbLen * cos(snappedAngle + spread)).toFloat(), (b.y - barbLen * sin(snappedAngle + spread)).toFloat(), pressure)
        val aL = Dot((a.x + barbLen * cos(snappedAngle - spread)).toFloat(), (a.y + barbLen * sin(snappedAngle - spread)).toFloat(), pressure)
        val aR = Dot((a.x + barbLen * cos(snappedAngle + spread)).toFloat(), (a.y + barbLen * sin(snappedAngle + spread)).toFloat(), pressure)

        val out = ArrayList<Dot>()
        out.addAll(sampleSegment(aL, a, pressure))
        out.addAll(sampleSegment(a, aR, pressure).drop(1))
        out.addAll(sampleSegment(aR, a, pressure).drop(1))
        out.addAll(sampleSegment(a, b, pressure).drop(1))
        out.addAll(sampleSegment(b, bL, pressure).drop(1))
        out.addAll(sampleSegment(bL, b, pressure).drop(1))
        out.addAll(sampleSegment(b, bR, pressure).drop(1))

        val conf = (0.95f - (shaftDev / maxSpan) * 2.5f).coerceIn(0.78f, 0.95f)
        return aiResult(AiShapeKind.DOUBLE_ARROW, listOf(out), conf)
    }

    private fun tryRecognizeCurvedArrow(points: List<Dot>, span: Float, pressure: Float): AiRecognizedShape? {
        if (points.size < 14 || span < 42f) return null
        // Look for sharp barb turning back in the last 30% of the stroke
        val startSearch = (points.size * 0.62f).toInt().coerceIn(5, points.lastIndex - 2)
        var bestTip = -1
        var sharpestDeg = 180f
        for (i in startSearch until points.lastIndex - 1) {
            val prev = points[(i - 2).coerceAtLeast(0)]
            val curr = points[i]
            val next = points[(i + 2).coerceAtMost(points.lastIndex)]
            val deg = cornerAngleDeg(prev, curr, next)
            if (deg < sharpestDeg) {
                sharpestDeg = deg
                bestTip = i
            }
        }
        if (bestTip < 6 || sharpestDeg > 82f) return null

        val arcPts = points.subList(0, bestTip + 1)
        val headPts = points.subList(bestTip, points.size)
        val arcLen = polylineLength(arcPts)
        val headLen = polylineLength(headPts)
        if (arcLen < 36f || headLen < arcLen * 0.08f || headLen > arcLen * 0.55f) return null

        // Shaft must be clearly curved (not a straight arrow!)
        val chord = dist(arcPts.first(), arcPts.last()).coerceAtLeast(1f)
        val maxDev = maxPerpendicularDistance(arcPts, arcPts.first(), arcPts.last())
        if (maxDev / chord < 0.14f) return null

        // Fit circle through start, mid, and tip of arc
        val p1 = arcPts.first()
        val p2 = arcPts[arcPts.size / 2]
        val p3 = arcPts.last()
        val circle = fitCircleThreePoints(p1, p2, p3) ?: return null
        val (cx, cy, r) = circle
        if (r < 18f || r > span * 4f) return null

        val radialErr = arcPts.map { abs(hypot(it.x - cx, it.y - cy) - r) / r }.average().toFloat()
        if (radialErr > 0.11f) return null

        val startA = atan2((p1.y - cy).toDouble(), (p1.x - cx).toDouble())
        val midA = atan2((p2.y - cy).toDouble(), (p2.x - cx).toDouble())
        val endA = atan2((p3.y - cy).toDouble(), (p3.x - cx).toDouble())
        val ccwSweep = positiveAngle(endA - startA)
        val midCcw = positiveAngle(midA - startA)
        val sweep = if (midCcw <= ccwSweep) ccwSweep else ccwSweep - 2.0 * PI
        val sweepDeg = Math.toDegrees(abs(sweep))
        if (sweepDeg < 45.0 || sweepDeg > 235.0) return null

        // Verify head folds back along the tangent at the tip
        val tangentAngle = endA + if (sweep >= 0.0) PI / 2.0 else -PI / 2.0
        val tx = cos(tangentAngle).toFloat()
        val ty = sin(tangentAngle).toFloat()
        val minProj = headPts.minOf { (it.x - p3.x) * tx + (it.y - p3.y) * ty }
        if (minProj > -arcLen * 0.06f) return null

        // Generate smooth curved arc + symmetrical barbs
        val steps = 36
        val out = ArrayList<Dot>(steps + 16)
        for (i in 0..steps) {
            val a = startA + sweep * i / steps
            out.add(Dot(cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat(), pressure))
        }
        val tip = out.last()
        val barbLen = (arcLen * 0.18f).coerceIn(10f, 30f)
        val spread = 0.50
        val bL = Dot((tip.x - barbLen * cos(tangentAngle - spread)).toFloat(), (tip.y - barbLen * sin(tangentAngle - spread)).toFloat(), pressure)
        val bR = Dot((tip.x - barbLen * cos(tangentAngle + spread)).toFloat(), (tip.y - barbLen * sin(tangentAngle + spread)).toFloat(), pressure)
        out.addAll(sampleSegment(tip, bL, pressure).drop(1))
        out.addAll(sampleSegment(bL, tip, pressure).drop(1))
        out.addAll(sampleSegment(tip, bR, pressure).drop(1))

        val conf = (0.93f - radialErr * 1.8f).coerceIn(0.76f, 0.93f)
        return aiResult(AiShapeKind.CURVED_ARROW, listOf(out), conf)
    }

    // =========================================================================
    // GEOMETRY & SIGNAL PROCESSING HELPERS
    // =========================================================================

    private fun prepareClosedLoop(points: List<Dot>, count: Int): List<Dot> {
        val closed = ArrayList<Dot>(points.size + 1).apply {
            addAll(points)
            if (dist(points.first(), points.last()) > 0.5f) add(points.first())
        }
        val resampled = resampleUniform(closed, count + 1).dropLast(1)
        // Normalize to positive signed area (CW in screen Y-down coords)
        return if (polygonSignedArea(resampled) < 0f) resampled.reversed() else resampled
    }

    private fun smoothClosedLoop(loop: List<Dot>, passes: Int): List<Dot> {
        var cur = loop
        val n = loop.size
        repeat(passes) {
            cur = List(n) { i ->
                val a = cur[(i - 1 + n) % n]
                val b = cur[i]
                val c = cur[(i + 1) % n]
                Dot((a.x + 2f * b.x + c.x) * 0.25f, (a.y + 2f * b.y + c.y) * 0.25f, b.pressure)
            }
        }
        return cur
    }

    private fun countNegativeTurnValleys(turns: FloatArray, minPeakNeg: Float, minAreaNeg: Float): Int {
        val n = turns.size
        if (n == 0) return 0
        // Find a starting index that is NOT in a negative valley so wrap-around doesn't split one valley into two
        val start = turns.indices.firstOrNull { turns[it] >= -0.05f } ?: return 0
        var count = 0
        var inValley = false
        var minVal = 0f
        var area = 0f
        for (offset in 0..n) {
            val v = turns[(start + offset) % n]
            if (v < -0.05f) {
                inValley = true
                if (v < minVal) minVal = v
                area += v
            } else if (inValley) {
                if (minVal <= minPeakNeg || area <= minAreaNeg) count++
                inValley = false
                minVal = 0f
                area = 0f
            }
        }
        return count
    }

    private fun countPositiveTurnPeaks(turns: FloatArray, minPeakPos: Float): Int {
        val n = turns.size
        if (n == 0) return 0
        val start = turns.indices.firstOrNull { turns[it] < minPeakPos } ?: return 0
        var count = 0
        var inPeak = false
        for (offset in 0..n) {
            val v = turns[(start + offset) % n]
            if (v >= minPeakPos) {
                inPeak = true
            } else if (inPeak) {
                count++
                inPeak = false
            }
        }
        return count
    }

    private fun findCircularExtrema(
        values: FloatArray,
        minProminence: Float,
        minGap: Int
    ): Pair<List<Int>, List<Int>> {
        val n = values.size
        if (n < 6) return emptyList<Int>() to emptyList()
        val rawPeaks = ArrayList<Int>()
        val rawValleys = ArrayList<Int>()
        val w = 2
        for (i in 0 until n) {
            val v = values[i]
            var isPeak = true
            var isValley = true
            for (d in 1..w) {
                val l = values[(i - d + n) % n]
                val r = values[(i + d) % n]
                if (v < l || v <= r) isPeak = false
                if (v > l || v >= r) isValley = false
            }
            if (isPeak) rawPeaks.add(i)
            if (isValley) rawValleys.add(i)
        }

        fun filterByGapAndProminence(indices: List<Int>, isPeak: Boolean): List<Int> {
            val kept = ArrayList<Int>()
            for (idx in indices) {
                // Check local contrast within ±(n/6) window
                val span = (n / 6).coerceAtLeast(4)
                var opp = values[idx]
                for (d in -span..span) {
                    val v = values[(idx + d + n) % n]
                    opp = if (isPeak) min(opp, v) else max(opp, v)
                }
                val prom = abs(values[idx] - opp)
                if (prom < minProminence) continue

                val prev = kept.lastOrNull()
                if (prev != null && circularDist(prev, idx, n) < minGap) {
                    val better = if (isPeak) values[idx] > values[prev] else values[idx] < values[prev]
                    if (better) kept[kept.lastIndex] = idx
                } else {
                    kept.add(idx)
                }
            }
            if (kept.size >= 2 && circularDist(kept.first(), kept.last(), n) < minGap) {
                val betterFirst = if (isPeak) values[kept.first()] >= values[kept.last()] else values[kept.first()] <= values[kept.last()]
                if (betterFirst) kept.removeAt(kept.lastIndex) else kept.removeAt(0)
            }
            return kept
        }

        return filterByGapAndProminence(rawPeaks, true) to filterByGapAndProminence(rawValleys, false)
    }

    private fun circularDist(a: Int, b: Int, n: Int): Int {
        val d = abs(a - b)
        return min(d, n - d)
    }

    private fun ellipseFitError(loop: List<Dot>): Float {
        if (loop.size < 8) return 1f
        val cx = loop.map { it.x }.average().toFloat()
        val cy = loop.map { it.y }.average().toFloat()
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (p in loop) {
            val dx = (p.x - cx).toDouble()
            val dy = (p.y - cy).toDouble()
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        val theta = 0.5 * atan2(2.0 * sxy, sxx - syy)
        val c = cos(theta)
        val s = sin(theta)
        var sumU2 = 0.0
        var sumV2 = 0.0
        for (p in loop) {
            val dx = (p.x - cx).toDouble()
            val dy = (p.y - cy).toDouble()
            val u = dx * c + dy * s
            val v = -dx * s + dy * c
            sumU2 += u * u
            sumV2 += v * v
        }
        val rx = sqrt(2.0 * sumU2 / loop.size).coerceAtLeast(1.0)
        val ry = sqrt(2.0 * sumV2 / loop.size).coerceAtLeast(1.0)
        var errSq = 0.0
        for (p in loop) {
            val dx = (p.x - cx).toDouble()
            val dy = (p.y - cy).toDouble()
            val u = dx * c + dy * s
            val v = -dx * s + dy * c
            val e = abs(hypot(u / rx, v / ry) - 1.0)
            errSq += e * e
        }
        return sqrt(errSq / loop.size).toFloat()
    }

    /**
     * Bidirectional normalized Chamfer distance in [0..1] x [0..1] bounding box space.
     * Invariant to starting point and stroke direction (CW/CCW).
     */
    private fun normalizedChamfer(points: List<Dot>, template: List<Pair<Float, Float>>): Float {
        if (points.isEmpty() || template.isEmpty()) return 1f
        val a = normalizeDotsToUnitBox(points)
        val b = normalizePairsToUnitBox(template)
        var sumA = 0f
        for (pa in a) {
            var best = Float.POSITIVE_INFINITY
            for (pb in b) {
                val d = hypot(pa.first - pb.first, pa.second - pb.second)
                if (d < best) best = d
            }
            sumA += best
        }
        var sumB = 0f
        for (pb in b) {
            var best = Float.POSITIVE_INFINITY
            for (pa in a) {
                val d = hypot(pa.first - pb.first, pa.second - pb.second)
                if (d < best) best = d
            }
            sumB += best
        }
        return 0.5f * (sumA / a.size + sumB / b.size)
    }

    private fun normalizeDotsToUnitBox(points: List<Dot>): List<Pair<Float, Float>> {
        val b = computeBounds(points)
        val w = b.width.coerceAtLeast(1f)
        val h = b.height.coerceAtLeast(1f)
        return points.map { Pair((it.x - b.minX) / w, (it.y - b.minY) / h) }
    }

    private fun normalizePairsToUnitBox(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for ((x, y) in points) {
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        val w = (maxX - minX).coerceAtLeast(1e-4f)
        val h = (maxY - minY).coerceAtLeast(1e-4f)
        return points.map { Pair((it.first - minX) / w, (it.second - minY) / h) }
    }

    private fun fitUnitPointsToBounds(
        unitPts: List<Pair<Float, Float>>,
        bounds: InkBounds,
        pressure: Float,
        closed: Boolean
    ): List<Dot> {
        val norm = normalizePairsToUnitBox(unitPts)
        val out = ArrayList<Dot>(norm.size + if (closed) 1 else 0)
        for ((ux, uy) in norm) {
            out.add(
                Dot(
                    x = bounds.minX + ux * bounds.width,
                    y = bounds.minY + uy * bounds.height,
                    pressure = pressure
                )
            )
        }
        if (closed && out.isNotEmpty()) out.add(out.first())
        return out
    }

    private fun sampleUnitPolygon(verts: List<Pair<Float, Float>>, segsPerEdge: Int): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>(verts.size * segsPerEdge)
        for (i in verts.indices) {
            val a = verts[i]
            val b = verts[(i + 1) % verts.size]
            for (s in 0 until segsPerEdge) {
                val t = s.toFloat() / segsPerEdge
                out.add(Pair(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t))
            }
        }
        return out
    }

    private fun convexHull(points: List<Dot>): List<Dot> {
        val sorted = points.sortedWith(compareBy<Dot> { it.x }.thenBy { it.y })
        if (sorted.size <= 2) return sorted
        fun cross(o: Dot, a: Dot, b: Dot): Float =
            (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

        val lower = ArrayList<Dot>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }
        val upper = ArrayList<Dot>()
        for (i in sorted.lastIndex downTo 0) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        return lower + upper
    }

    private fun segmentsProperlyIntersect(a1: Dot, a2: Dot, b1: Dot, b2: Dot): Boolean {
        fun orient(p: Dot, q: Dot, r: Dot): Float =
            (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        val o1 = orient(a1, a2, b1)
        val o2 = orient(a1, a2, b2)
        val o3 = orient(b1, b2, a1)
        val o4 = orient(b1, b2, a2)
        return (o1 * o2 < 0f) && (o3 * o4 < 0f)
    }

    private fun fitCircleThreePoints(a: Dot, b: Dot, c: Dot): Triple<Float, Float, Float>? {
        val d = 2.0 * (a.x * (b.y - c.y) + b.x * (c.y - a.y) + c.x * (a.y - b.y))
        if (abs(d) < 1e-3) return null
        val a2 = (a.x * a.x + a.y * a.y).toDouble()
        val b2 = (b.x * b.x + b.y * b.y).toDouble()
        val c2 = (c.x * c.x + c.y * c.y).toDouble()
        val ux = ((a2 * (b.y - c.y) + b2 * (c.y - a.y) + c2 * (a.y - b.y)) / d).toFloat()
        val uy = ((a2 * (c.x - b.x) + b2 * (a.x - c.x) + c2 * (b.x - a.x)) / d).toFloat()
        val r = hypot(a.x - ux, a.y - uy)
        return Triple(ux, uy, r)
    }

    private fun positiveAngle(a: Double): Double {
        var r = a % (2.0 * PI)
        if (r < 0.0) r += 2.0 * PI
        return r
    }

    private fun snapAngle(rad: Double): Double {
        val step = PI / 2.0
        val nearest = kotlin.math.round(rad / step) * step
        return if (abs(rad - nearest) <= 0.105) nearest else rad
    }

    private fun buildClosedPolygonDots(vertices: List<Dot>, pressure: Float): List<Dot> {
        val out = ArrayList<Dot>()
        for (i in vertices.indices) {
            val seg = sampleSegment(vertices[i], vertices[(i + 1) % vertices.size], pressure)
            if (out.isEmpty()) out.addAll(seg) else out.addAll(seg.drop(1))
        }
        return out
    }

    private fun sampleSegment(a: Dot, b: Dot, pressure: Float): List<Dot> {
        val len = dist(a, b)
        val steps = (len / 6f).toInt().coerceIn(2, 64)
        return List(steps + 1) { i ->
            val t = i.toFloat() / steps.toFloat()
            Dot(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, pressure)
        }
    }

    private fun resampleUniform(points: List<Dot>, count: Int): List<Dot> {
        val total = polylineLength(points)
        if (total <= 0.001f || points.size < 2) return points
        val step = total / (count - 1).coerceAtLeast(1)
        val out = ArrayList<Dot>(count)
        out.add(points.first())
        var accum = 0f
        var prev = points.first()
        var i = 1
        while (i < points.size && out.size < count) {
            val curr = points[i]
            val d = dist(prev, curr)
            if (accum + d >= step && d > 0.0001f) {
                val t = (step - accum) / d
                val added = Dot(
                    prev.x + (curr.x - prev.x) * t,
                    prev.y + (curr.y - prev.y) * t,
                    prev.pressure + (curr.pressure - prev.pressure) * t
                )
                out.add(added)
                prev = added
                accum = 0f
            } else {
                accum += d
                prev = curr
                i++
            }
        }
        while (out.size < count) out.add(points.last())
        return out
    }

    private fun rdpSimplify(points: List<Dot>, epsilon: Float): List<Dot> {
        if (points.size <= 2) return points
        var maxDist = 0f
        var index = 0
        val start = points.first()
        val end = points.last()
        for (i in 1 until points.lastIndex) {
            val d = pointToSegmentDist(points[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpSimplify(points.subList(0, index + 1), epsilon)
            val right = rdpSimplify(points.subList(index, points.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun mergeNearVertices(verts: List<Dot>, minDist: Float): List<Dot> {
        if (verts.size <= 3) return verts
        val result = mutableListOf<Dot>()
        for (v in verts) {
            val last = result.lastOrNull()
            if (last == null || dist(last, v) >= minDist) result.add(v)
        }
        if (result.size > 3 && dist(result.first(), result.last()) < minDist) {
            result.removeAt(result.lastIndex)
        }
        return result
    }

    private fun removeCollinearVertices(verts: List<Dot>, cosThreshold: Float): List<Dot> {
        if (verts.size <= 3) return verts
        val out = mutableListOf<Dot>()
        val n = verts.size
        for (i in 0 until n) {
            val prev = verts[(i + n - 1) % n]
            val curr = verts[i]
            val next = verts[(i + 1) % n]
            val ux = curr.x - prev.x
            val uy = curr.y - prev.y
            val vx = next.x - curr.x
            val vy = next.y - curr.y
            val lu = hypot(ux, uy)
            val lv = hypot(vx, vy)
            if (lu < 0.001f || lv < 0.001f) continue
            if ((ux * vx + uy * vy) / (lu * lv) < cosThreshold) out.add(curr)
        }
        return if (out.size >= 3) out else verts
    }

    private fun averageDistanceToPolygon(points: List<Dot>, polygon: List<Dot>): Float {
        var total = 0f
        for (p in points) {
            var best = Float.POSITIVE_INFINITY
            for (i in polygon.indices) {
                val d = pointToSegmentDist(p, polygon[i], polygon[(i + 1) % polygon.size])
                if (d < best) best = d
            }
            total += best
        }
        return total / points.size.coerceAtLeast(1)
    }

    private fun averageDistanceToPolyline(points: List<Dot>, polyline: List<Dot>): Float {
        var total = 0f
        for (p in points) {
            var best = Float.POSITIVE_INFINITY
            for (i in 0 until polyline.lastIndex) {
                val d = pointToSegmentDist(p, polyline[i], polyline[i + 1])
                if (d < best) best = d
            }
            total += best
        }
        return total / points.size.coerceAtLeast(1)
    }

    private fun maxPerpendicularDistance(points: List<Dot>, a: Dot, b: Dot): Float {
        var maxD = 0f
        for (p in points) {
            val d = pointToSegmentDist(p, a, b)
            if (d > maxD) maxD = d
        }
        return maxD
    }

    private fun cornerAngleDeg(prev: Dot, curr: Dot, next: Dot): Float {
        val ux = prev.x - curr.x
        val uy = prev.y - curr.y
        val vx = next.x - curr.x
        val vy = next.y - curr.y
        val denom = (hypot(ux, uy) * hypot(vx, vy)).coerceAtLeast(0.0001f)
        val cosA = ((ux * vx + uy * vy) / denom).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cosA.toDouble())).toFloat()
    }

    private fun polygonSignedArea(verts: List<Dot>): Float {
        var sum = 0f
        for (i in verts.indices) {
            val a = verts[i]
            val b = verts[(i + 1) % verts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum * 0.5f
    }

    private fun closedPolylineLength(verts: List<Dot>): Float {
        if (verts.size < 2) return 0f
        var sum = 0f
        for (i in verts.indices) sum += dist(verts[i], verts[(i + 1) % verts.size])
        return sum
    }

    private fun polylineLength(points: List<Dot>): Float {
        var sum = 0f
        for (i in 1 until points.size) sum += dist(points[i - 1], points[i])
        return sum
    }

    private fun computeBounds(points: List<Dot>): InkBounds {
        var lx = Float.POSITIVE_INFINITY
        var rx = Float.NEGATIVE_INFINITY
        var ty = Float.POSITIVE_INFINITY
        var by = Float.NEGATIVE_INFINITY
        for (p in points) {
            if (p.x < lx) lx = p.x
            if (p.x > rx) rx = p.x
            if (p.y < ty) ty = p.y
            if (p.y > by) by = p.y
        }
        return InkBounds(lx, ty, rx, by)
    }

    private fun medianPressure(points: List<Dot>): Float {
        val sorted = points.map { it.pressure }.sorted()
        return sorted[sorted.size / 2].coerceIn(0.45f, 1.95f)
    }

    private fun pointToSegmentDist(p: Dot, a: Dot, b: Dot): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + dx * t), p.y - (a.y + dy * t))
    }

    private fun dist(a: Dot, b: Dot): Float = hypot(b.x - a.x, b.y - a.y)
}
