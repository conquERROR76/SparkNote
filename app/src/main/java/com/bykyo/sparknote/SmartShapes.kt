package com.bykyo.sparknote

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class SmartShapeKind(val tr: String, val en: String) {
    LINE("Doğru", "Line"),
    ARROW("Ok", "Arrow"),
    CIRCLE("Daire", "Circle"),
    ELLIPSE("Elips", "Ellipse"),
    SQUARE("Kare", "Square"),
    RECTANGLE("Dikdörtgen", "Rectangle"),
    TRIANGLE("Üçgen", "Triangle"),
    DIAMOND("Eşkenar dörtgen", "Diamond"),
    POLYGON("Çokgen", "Polygon")
}

internal data class RecognizedShape(
    val kind: SmartShapeKind,
    val points: List<Dot>,
    val confidence: Float
)

internal fun transformShapePoints(
    points: List<Dot>,
    pivotX: Float,
    pivotY: Float,
    scaleFactor: Float,
    rotationRad: Float
): List<Dot> {
    if (points.isEmpty()) return emptyList()
    val cosR = cos(rotationRad.toDouble())
    val sinR = sin(rotationRad.toDouble())
    return points.map { p ->
        val dx = (p.x - pivotX).toDouble() * scaleFactor
        val dy = (p.y - pivotY).toDouble() * scaleFactor
        Dot(
            x = pivotX + (dx * cosR - dy * sinR).toFloat(),
            y = pivotY + (dx * sinR + dy * cosR).toFloat(),
            pressure = p.pressure
        )
    }
}

internal object SmartShapeRecognizer {
    private const val MIN_LINE_SPAN_DP = 28f
    private const val MIN_CLOSED_SPAN_DP = 26f
    private const val AXIS_SNAP_RAD = 0.105f // ~6 degrees

    fun recognize(rawPoints: List<Dot>): RecognizedShape? {
        if (rawPoints.size < 4) return null

        val pressure = medianPressure(rawPoints)
        val totalLen = polylineLength(rawPoints)
        if (totalLen < MIN_LINE_SPAN_DP) return null

        val bounds = computeBounds(rawPoints)
        val span = max(bounds.width, bounds.height)
        if (span < MIN_CLOSED_SPAN_DP) return null

        val first = rawPoints.first()
        val last = rawPoints.last()
        val endDist = dist(first, last)

        // 1. Straight line (open stroke with low deviation from chord)
        if (endDist >= MIN_LINE_SPAN_DP && totalLen / endDist <= 1.14f) {
            val maxDev = maxPerpendicularDistance(rawPoints, first, last)
            if (maxDev / endDist <= 0.085f) {
                val (snappedA, snappedB) = snapLineOrientation(first, last)
                val pts = sampleSegment(snappedA, snappedB, pressure)
                val conf = (1f - (maxDev / endDist) / 0.085f).coerceIn(0.6f, 0.99f)
                return RecognizedShape(SmartShapeKind.LINE, pts, conf)
            }
        }

        // 2. Single-stroke arrow (straight shaft ending in a quick barb/hook back)
        tryRecognizeArrow(rawPoints, totalLen, pressure)?.let { return it }

        // 3. Closed shapes (circle, ellipse, triangle, rectangle, square, diamond, polygon)
        val isClosed = endDist <= max(totalLen * 0.24f, span * 0.38f)
        if (!isClosed) return null

        // Check circle / ellipse first against polygon fit so circles don't become hexagons
        val ellipseCandidate = tryRecognizeEllipse(rawPoints, totalLen, pressure)
        val polygonCandidate = tryRecognizePolygon(rawPoints, totalLen, bounds, pressure)

        return when {
            ellipseCandidate != null && polygonCandidate != null -> {
                // Prefer crisp 3- or 4-sided polygons when polygon confidence clearly beats ellipse
                if (polygonCandidate.kind in setOf(
                        SmartShapeKind.TRIANGLE,
                        SmartShapeKind.SQUARE,
                        SmartShapeKind.RECTANGLE,
                        SmartShapeKind.DIAMOND
                    ) && polygonCandidate.confidence >= ellipseCandidate.confidence - 0.04f
                ) {
                    polygonCandidate
                } else if (ellipseCandidate.confidence >= polygonCandidate.confidence) {
                    ellipseCandidate
                } else {
                    polygonCandidate
                }
            }
            polygonCandidate != null -> polygonCandidate
            ellipseCandidate != null -> ellipseCandidate
            else -> null
        }
    }

    private fun tryRecognizeArrow(points: List<Dot>, totalLen: Float, pressure: Float): RecognizedShape? {
        if (points.size < 8) return null

        // Check for clean double-headed arrow first (barb at start + straight shaft + barb at end)
        tryRecognizeDoubleHeadedArrow(points, pressure)?.let { return it }

        val start = points.first()

        // Find the point furthest from start: candidate arrow tip
        var tipIdx = 0
        var maxD = 0f
        for (i in points.indices) {
            val d = dist(start, points[i])
            if (d > maxD) {
                maxD = d
                tipIdx = i
            }
        }
        if (maxD < MIN_LINE_SPAN_DP * 1.2f) return null
        if (tipIdx < 3 || tipIdx >= points.lastIndex - 1) return null

        val shaft = points.subList(0, tipIdx + 1)
        val head = points.subList(tipIdx, points.size)
        val shaftLen = polylineLength(shaft)
        val headLen = polylineLength(head)

        if (shaftLen < MIN_LINE_SPAN_DP || headLen < maxD * 0.10f || headLen > maxD * 0.95f) return null
        if (shaftLen / maxD > 1.18f) return null

        val tip = points[tipIdx]
        val shaftDev = maxPerpendicularDistance(shaft, start, tip)
        if (shaftDev / maxD > 0.095f) return null

        // Verify the head goes backwards relative to the shaft direction
        val dirX = (tip.x - start.x) / maxD
        val dirY = (tip.y - start.y) / maxD
        val headVecX = points.last().x - tip.x
        val headVecY = points.last().y - tip.y
        val proj = headVecX * dirX + headVecY * dirY
        // Head should fold back along the shaft (or return near tip for a two-barb arrow)
        val minProj = head.minOf { (it.x - tip.x) * dirX + (it.y - tip.y) * dirY }
        if (minProj > -maxD * 0.08f) return null
        if (proj > maxD * 0.12f) return null

        val (a, b) = snapLineOrientation(start, tip)
        val finalLen = dist(a, b)
        val angle = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
        val barbLen = (finalLen * 0.22f).coerceIn(10f, 34f)
        val barbSpread = 0.50 // ~28.6 degrees

        val leftBarb = Dot(
            x = (b.x - barbLen * cos(angle - barbSpread)).toFloat(),
            y = (b.y - barbLen * sin(angle - barbSpread)).toFloat(),
            pressure = pressure
        )
        val rightBarb = Dot(
            x = (b.x - barbLen * cos(angle + barbSpread)).toFloat(),
            y = (b.y - barbLen * sin(angle + barbSpread)).toFloat(),
            pressure = pressure
        )

        val out = ArrayList<Dot>()
        out.addAll(sampleSegment(a, b, pressure))
        out.addAll(sampleSegment(b, leftBarb, pressure).drop(1))
        out.addAll(sampleSegment(leftBarb, b, pressure).drop(1))
        out.addAll(sampleSegment(b, rightBarb, pressure).drop(1))

        val conf = (1f - (shaftDev / maxD) / 0.095f).coerceIn(0.65f, 0.96f)
        return RecognizedShape(SmartShapeKind.ARROW, out, conf)
    }

    private fun tryRecognizeDoubleHeadedArrow(points: List<Dot>, pressure: Float): RecognizedShape? {
        if (points.size < 14) return null
        // Find the two points furthest apart along the stroke as candidate endpoints (tipA, tipB)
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
        if (maxSpan < MIN_LINE_SPAN_DP * 1.4f) return null
        if (idxA < 2 || idxB >= points.lastIndex - 1 || idxB - idxA < 4) return null

        val startHead = points.subList(0, idxA + 1)
        val shaft = points.subList(idxA, idxB + 1)
        val endHead = points.subList(idxB, points.size)
        val startHeadLen = polylineLength(startHead)
        val shaftLen = polylineLength(shaft)
        val endHeadLen = polylineLength(endHead)

        if (startHeadLen < maxSpan * 0.09f || startHeadLen > maxSpan * 0.55f) return null
        if (endHeadLen < maxSpan * 0.09f || endHeadLen > maxSpan * 0.55f) return null
        if (shaftLen / maxSpan > 1.18f) return null

        val tipA = points[idxA]
        val tipB = points[idxB]
        val shaftDev = maxPerpendicularDistance(shaft, tipA, tipB)
        if (shaftDev / maxSpan > 0.09f) return null

        val dirX = (tipB.x - tipA.x) / maxSpan
        val dirY = (tipB.y - tipA.y) / maxSpan
        val startBarbProj = startHead.maxOf { (it.x - tipA.x) * dirX + (it.y - tipA.y) * dirY }
        val endBarbProj = endHead.minOf { (it.x - tipB.x) * dirX + (it.y - tipB.y) * dirY }
        if (startBarbProj < maxSpan * 0.07f || endBarbProj > -maxSpan * 0.07f) return null

        val (a, b) = snapLineOrientation(tipA, tipB)
        val finalLen = dist(a, b)
        val angle = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
        val barbLen = (finalLen * 0.20f).coerceIn(10f, 32f)
        val barbSpread = 0.50

        val bLeft = Dot((b.x - barbLen * cos(angle - barbSpread)).toFloat(), (b.y - barbLen * sin(angle - barbSpread)).toFloat(), pressure)
        val bRight = Dot((b.x - barbLen * cos(angle + barbSpread)).toFloat(), (b.y - barbLen * sin(angle + barbSpread)).toFloat(), pressure)
        val aLeft = Dot((a.x + barbLen * cos(angle - barbSpread)).toFloat(), (a.y + barbLen * sin(angle - barbSpread)).toFloat(), pressure)
        val aRight = Dot((a.x + barbLen * cos(angle + barbSpread)).toFloat(), (a.y + barbLen * sin(angle + barbSpread)).toFloat(), pressure)

        val out = ArrayList<Dot>()
        out.addAll(sampleSegment(aLeft, a, pressure))
        out.addAll(sampleSegment(a, aRight, pressure).drop(1))
        out.addAll(sampleSegment(aRight, a, pressure).drop(1))
        out.addAll(sampleSegment(a, b, pressure).drop(1))
        out.addAll(sampleSegment(b, bLeft, pressure).drop(1))
        out.addAll(sampleSegment(bLeft, b, pressure).drop(1))
        out.addAll(sampleSegment(b, bRight, pressure).drop(1))

        val conf = (1f - (shaftDev / maxSpan) / 0.095f).coerceIn(0.68f, 0.96f)
        return RecognizedShape(SmartShapeKind.ARROW, out, conf)
    }

    private fun tryRecognizeEllipse(points: List<Dot>, totalLen: Float, pressure: Float): RecognizedShape? {
        if (points.size < 10) return null
        val resampled = resampleUniform(points, 48)
        val cx = resampled.map { it.x }.average().toFloat()
        val cy = resampled.map { it.y }.average().toFloat()

        // 2D covariance for principal axis orientation
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (p in resampled) {
            val dx = (p.x - cx).toDouble()
            val dy = (p.y - cy).toDouble()
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        val theta = 0.5 * atan2(2.0 * sxy, sxx - syy)
        val cosT = cos(theta)
        val sinT = sin(theta)

        var maxU = 0.0
        var maxV = 0.0
        var sumU2 = 0.0
        var sumV2 = 0.0
        for (p in resampled) {
            val dx = (p.x - cx).toDouble()
            val dy = (p.y - cy).toDouble()
            val u = dx * cosT + dy * sinT
            val v = -dx * sinT + dy * cosT
            if (abs(u) > maxU) maxU = abs(u)
            if (abs(v) > maxV) maxV = abs(v)
            sumU2 += u * u
            sumV2 += v * v
        }
        // RMS radius for an ellipse uniformly sampled is r / sqrt(2)
        val rx = sqrt(2.0 * sumU2 / resampled.size).toFloat().coerceAtLeast(1f)
        val ry = sqrt(2.0 * sumV2 / resampled.size).toFloat().coerceAtLeast(1f)
        if (min(rx, ry) < 8f) return null

        // Check normalized radial error and angular coverage
        var errSum = 0.0
        var totalAngle = 0.0
        var prevAngle: Double? = null
        for (p in resampled) {
            val dx = (p.x - cx).toDouble()
            val dy = (p.y - cy).toDouble()
            val u = dx * cosT + dy * sinT
            val v = -dx * sinT + dy * cosT
            val normR = hypot(u / rx, v / ry)
            val err = abs(normR - 1.0)
            errSum += err * err

            val ang = atan2(v / ry, u / rx)
            prevAngle?.let { pa ->
                var delta = ang - pa
                while (delta > PI) delta -= 2.0 * PI
                while (delta < -PI) delta += 2.0 * PI
                totalAngle += delta
            }
            prevAngle = ang
        }
        val rmsErr = sqrt(errSum / resampled.size).toFloat()
        val coverageDeg = Math.toDegrees(abs(totalAngle))
        if (rmsErr > 0.145f || coverageDeg < 270.0) return null

        // Verify perimeter sanity (prevents scribble loops from matching circle)
        val approxPerim = PI * (3.0 * (rx + ry) - sqrt((3.0 * rx + ry) * (rx + 3.0 * ry)))
        if (totalLen > approxPerim * 1.65) return null

        val ratio = min(rx, ry) / max(rx, ry)
        val isCircle = ratio >= 0.80f
        val finalRx = if (isCircle) (rx + ry) * 0.5f else rx
        val finalRy = if (isCircle) (rx + ry) * 0.5f else ry
        val finalTheta = if (isCircle) 0.0 else snapAngleToAxes(theta)

        val steps = 64
        val fCos = cos(finalTheta)
        val fSin = sin(finalTheta)
        val out = ArrayList<Dot>(steps + 1)
        for (i in 0..steps) {
            val a = 2.0 * PI * i / steps
            val u = finalRx * cos(a)
            val v = finalRy * sin(a)
            val x = cx + (u * fCos - v * fSin).toFloat()
            val y = cy + (u * fSin + v * fCos).toFloat()
            out.add(Dot(x, y, pressure))
        }
        val conf = (1f - rmsErr / 0.15f).coerceIn(0.55f, 0.98f)
        return RecognizedShape(
            kind = if (isCircle) SmartShapeKind.CIRCLE else SmartShapeKind.ELLIPSE,
            points = out,
            confidence = conf
        )
    }

    private fun tryRecognizePolygon(
        points: List<Dot>,
        totalLen: Float,
        bounds: InkBounds,
        pressure: Float
    ): RecognizedShape? {
        // Close the loop for simplification
        val closed = ArrayList<Dot>(points.size + 1).apply {
            addAll(points)
            add(points.first())
        }
        val span = max(bounds.width, bounds.height)
        val epsilon = max(totalLen * 0.042f, span * 0.075f)
        var simplified = rdpSimplify(closed, epsilon)
        if (simplified.size >= 2 && dist(simplified.first(), simplified.last()) < span * 0.22f) {
            simplified = simplified.dropLast(1)
        }
        simplified = mergeNearVertices(simplified, span * 0.14f)
        simplified = removeCollinearVertices(simplified, cosThreshold = 0.94f)

        val n = simplified.size
        if (n !in 3..6) return null

        // Measure how well raw points hug the simplified polygon edges
        val avgErr = averageDistanceToPolygon(points, simplified)
        val normErr = avgErr / span.coerceAtLeast(1f)
        if (normErr > 0.085f) return null

        // Check polygon area sanity
        val polyArea = abs(polygonSignedArea(simplified))
        val boxArea = (bounds.width * bounds.height).coerceAtLeast(1f)
        if (polyArea < boxArea * 0.18f) return null

        val confidence = (1f - normErr / 0.09f).coerceIn(0.55f, 0.97f)

        return when (n) {
            3 -> {
                val snapped = snapTriangle(simplified)
                RecognizedShape(SmartShapeKind.TRIANGLE, buildClosedPolygonDots(snapped, pressure), confidence)
            }
            4 -> classifyQuad(simplified, bounds, pressure, confidence)
            5, 6 -> {
                val snapped = snapRegularPolygon(simplified, pressure) ?: simplified
                RecognizedShape(SmartShapeKind.POLYGON, buildClosedPolygonDots(snapped, pressure), confidence * 0.93f)
            }
            else -> RecognizedShape(SmartShapeKind.POLYGON, buildClosedPolygonDots(simplified, pressure), confidence * 0.92f)
        }
    }

    private fun classifyQuad(
        verts: List<Dot>,
        bounds: InkBounds,
        pressure: Float,
        confidence: Float
    ): RecognizedShape {
        // Check corner angles
        var rightAngles = 0
        for (i in 0 until 4) {
            val prev = verts[(i + 3) % 4]
            val curr = verts[i]
            val next = verts[(i + 1) % 4]
            val angleDeg = cornerAngleDeg(prev, curr, next)
            if (abs(angleDeg - 90f) <= 22f) rightAngles++
        }

        // Check if axis-aligned diamond (vertices near midpoints of bounding box edges)
        val cx = bounds.centerX
        val cy = bounds.centerY
        val halfW = bounds.width * 0.5f
        val halfH = bounds.height * 0.5f
        val diamondTargets = listOf(
            Dot(cx, bounds.minY),
            Dot(bounds.maxX, cy),
            Dot(cx, bounds.maxY),
            Dot(bounds.minX, cy)
        )
        val diamondErr = verts.maxOf { v -> diamondTargets.minOf { t -> dist(v, t) } }
        val span = max(bounds.width, bounds.height).coerceAtLeast(1f)
        if (diamondErr / span < 0.20f && halfW > 10f && halfH > 10f) {
            val snappedDiamond = listOf(
                Dot(cx, bounds.minY, pressure),
                Dot(bounds.maxX, cy, pressure),
                Dot(cx, bounds.maxY, pressure),
                Dot(bounds.minX, cy, pressure)
            )
            return RecognizedShape(
                SmartShapeKind.DIAMOND,
                buildClosedPolygonDots(snappedDiamond, pressure),
                (confidence + 0.02f).coerceAtMost(0.98f)
            )
        }

        if (rightAngles >= 3) {
            // Determine dominant orientation from longest edge
            val e0 = atan2((verts[1].y - verts[0].y).toDouble(), (verts[1].x - verts[0].x).toDouble())
            val snappedAngle = snapAngleToAxes(e0)
            if (abs(snappedAngle % (PI / 2.0)) < 0.01) {
                // Clean axis-aligned rectangle or square
                val w = bounds.width
                val h = bounds.height
                val isSquare = min(w, h) / max(w, h).coerceAtLeast(1f) >= 0.84f
                val finalW = if (isSquare) (w + h) * 0.5f else w
                val finalH = if (isSquare) (w + h) * 0.5f else h
                val left = cx - finalW * 0.5f
                val top = cy - finalH * 0.5f
                val rectVerts = listOf(
                    Dot(left, top, pressure),
                    Dot(left + finalW, top, pressure),
                    Dot(left + finalW, top + finalH, pressure),
                    Dot(left, top + finalH, pressure)
                )
                return RecognizedShape(
                    kind = if (isSquare) SmartShapeKind.SQUARE else SmartShapeKind.RECTANGLE,
                    points = buildClosedPolygonDots(rectVerts, pressure),
                    confidence = (confidence + 0.02f).coerceAtMost(0.98f)
                )
            } else {
                // Rotated rectangle fitted in local frame
                val cosA = cos(snappedAngle)
                val sinA = sin(snappedAngle)
                var minU = Double.POSITIVE_INFINITY
                var maxU = Double.NEGATIVE_INFINITY
                var minV = Double.POSITIVE_INFINITY
                var maxV = Double.NEGATIVE_INFINITY
                for (v in verts) {
                    val u = (v.x - cx) * cosA + (v.y - cy) * sinA
                    val w = -(v.x - cx) * sinA + (v.y - cy) * cosA
                    if (u < minU) minU = u
                    if (u > maxU) maxU = u
                    if (w < minV) minV = w
                    if (w > maxV) maxV = w
                }
                val rw = (maxU - minU).toFloat()
                val rh = (maxV - minV).toFloat()
                val isSquare = min(rw, rh) / max(rw, rh).coerceAtLeast(1f) >= 0.84f
                val cornersUV = listOf(minU to minV, maxU to minV, maxU to maxV, minU to maxV)
                val rotVerts = cornersUV.map { (u, w) ->
                    Dot(
                        x = cx + (u * cosA - w * sinA).toFloat(),
                        y = cy + (u * sinA + w * cosA).toFloat(),
                        pressure = pressure
                    )
                }
                return RecognizedShape(
                    kind = if (isSquare) SmartShapeKind.SQUARE else SmartShapeKind.RECTANGLE,
                    points = buildClosedPolygonDots(rotVerts, pressure),
                    confidence = confidence
                )
            }
        }

        return RecognizedShape(SmartShapeKind.POLYGON, buildClosedPolygonDots(verts, pressure), confidence * 0.92f)
    }

    private fun snapTriangle(verts: List<Dot>): List<Dot> {
        val out = verts.toMutableList()
        // 1. Snap nearly horizontal or vertical edges first
        for (i in 0 until 3) {
            val a = out[i]
            val b = out[(i + 1) % 3]
            val dy = abs(b.y - a.y)
            val dx = abs(b.x - a.x)
            if (dx > 20f && dy / dx < 0.09f) {
                val avgY = (a.y + b.y) * 0.5f
                out[i] = a.copy(y = avgY)
                out[(i + 1) % 3] = b.copy(y = avgY)
                break
            } else if (dy > 20f && dx / dy < 0.09f) {
                val avgX = (a.x + b.x) * 0.5f
                out[i] = a.copy(x = avgX)
                out[(i + 1) % 3] = b.copy(x = avgX)
                break
            }
        }

        // 2. Right-triangle snap if any interior angle is close to 90 degrees
        for (i in 0 until 3) {
            val prev = out[(i + 2) % 3]
            val corner = out[i]
            val next = out[(i + 1) % 3]
            val deg = cornerAngleDeg(prev, corner, next)
            if (abs(deg - 90f) <= 11f) {
                val ux = next.x - corner.x
                val uy = next.y - corner.y
                val lu = hypot(ux, uy)
                if (lu > 8f) {
                    val nx = -uy / lu
                    val ny = ux / lu
                    val vx = prev.x - corner.x
                    val vy = prev.y - corner.y
                    val proj = vx * nx + vy * ny
                    val lenPrev = hypot(vx, vy)
                    val sign = if (proj >= 0f) 1f else -1f
                    out[(i + 2) % 3] = prev.copy(
                        x = corner.x + nx * sign * lenPrev,
                        y = corner.y + ny * sign * lenPrev
                    )
                    return out
                }
            }
        }

        // 3. Isosceles / equilateral snap: if two legs meeting at apex are similar in length, center apex over base
        for (apexIdx in 0 until 3) {
            val a = out[(apexIdx + 1) % 3]
            val b = out[(apexIdx + 2) % 3]
            val apex = out[apexIdx]
            val legA = dist(apex, a)
            val legB = dist(apex, b)
            val baseLen = dist(a, b)
            if (baseLen > 12f && max(legA, legB) > 12f && min(legA, legB) / max(legA, legB) >= 0.86f) {
                val midX = (a.x + b.x) * 0.5f
                val midY = (a.y + b.y) * 0.5f
                val bx = (b.x - a.x) / baseLen
                val by = (b.y - a.y) / baseLen
                val px = -by
                val py = bx
                val heightSigned = (apex.x - midX) * px + (apex.y - midY) * py
                out[apexIdx] = apex.copy(
                    x = midX + px * heightSigned,
                    y = midY + py * heightSigned
                )
                break
            }
        }
        return out
    }

    private fun snapRegularPolygon(verts: List<Dot>, pressure: Float): List<Dot>? {
        val n = verts.size
        if (n !in 5..6) return null
        val cx = verts.map { it.x }.average().toFloat()
        val cy = verts.map { it.y }.average().toFloat()
        val radii = verts.map { hypot(it.x - cx, it.y - cy) }
        val minR = radii.minOrNull() ?: return null
        val maxR = radii.maxOrNull() ?: return null
        if (minR < 10f || maxR / minR > 1.38f) return null

        // Require convex winding (all cross products same sign)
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

        val meanR = radii.average().toFloat()
        val step = 2.0 * PI / n
        // Circular mean of vertex angle offsets relative to a regular n-gon
        var sumCos = 0.0
        var sumSin = 0.0
        val sortedAngles = verts.map { atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }.sorted()
        for (i in 0 until n) {
            val residual = (sortedAngles[i] - i * step) * n
            sumCos += cos(residual)
            sumSin += sin(residual)
        }
        var baseAngle = atan2(sumSin, sumCos) / n
        // Snap cleanly to upright top vertex (-PI/2) or flat top (-PI/2 + step/2) if within ~12 deg
        val uprightCandidates = listOf(-PI / 2.0, -PI / 2.0 + step / 2.0, 0.0)
        for (cand in uprightCandidates) {
            var diff = (baseAngle - cand) % step
            if (diff > step / 2.0) diff -= step
            if (diff < -step / 2.0) diff += step
            if (abs(diff) <= 0.21) { // ~12 degrees
                baseAngle = cand
                break
            }
        }

        return List(n) { i ->
            val a = baseAngle + i * step
            Dot(
                x = cx + (meanR * cos(a)).toFloat(),
                y = cy + (meanR * sin(a)).toFloat(),
                pressure = pressure
            )
        }
    }

    private fun snapLineOrientation(a: Dot, b: Dot): Pair<Dot, Dot> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val angle = atan2(dy.toDouble(), dx.toDouble())
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val snapped = snapAngleToAxes(angle)
        if (snapped == angle) return a to b
        val midX = (a.x + b.x) * 0.5f
        val midY = (a.y + b.y) * 0.5f
        val hx = (cos(snapped) * len * 0.5).toFloat()
        val hy = (sin(snapped) * len * 0.5).toFloat()
        return Dot(midX - hx, midY - hy, a.pressure) to Dot(midX + hx, midY + hy, b.pressure)
    }

    private fun snapAngleToAxes(rad: Double): Double {
        val step = PI / 2.0
        val nearest = kotlin.math.round(rad / step) * step
        return if (abs(rad - nearest) <= AXIS_SNAP_RAD) nearest else rad
    }

    private fun buildClosedPolygonDots(vertices: List<Dot>, pressure: Float): List<Dot> {
        val out = ArrayList<Dot>()
        for (i in vertices.indices) {
            val a = vertices[i]
            val b = vertices[(i + 1) % vertices.size]
            val seg = sampleSegment(a, b, pressure)
            if (out.isEmpty()) out.addAll(seg) else out.addAll(seg.drop(1))
        }
        return out
    }

    private fun sampleSegment(a: Dot, b: Dot, pressure: Float): List<Dot> {
        val len = dist(a, b)
        val steps = (len / 6f).toInt().coerceIn(2, 64)
        return List(steps + 1) { i ->
            val t = i.toFloat() / steps.toFloat()
            Dot(
                x = a.x + (b.x - a.x) * t,
                y = a.y + (b.y - a.y) * t,
                pressure = pressure
            )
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
                val nx = prev.x + (curr.x - prev.x) * t
                val ny = prev.y + (curr.y - prev.y) * t
                val np = prev.pressure + (curr.pressure - prev.pressure) * t
                val added = Dot(nx, ny, np)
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
            if (last == null || dist(last, v) >= minDist) {
                result.add(v)
            }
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
            val cosA = (ux * vx + uy * vy) / (lu * lv)
            if (cosA < cosThreshold) out.add(curr)
        }
        return if (out.size >= 3) out else verts
    }

    private fun averageDistanceToPolygon(points: List<Dot>, polygon: List<Dot>): Float {
        var total = 0f
        for (p in points) {
            var best = Float.POSITIVE_INFINITY
            for (i in polygon.indices) {
                val a = polygon[i]
                val b = polygon[(i + 1) % polygon.size]
                val d = pointToSegmentDist(p, a, b)
                if (d < best) best = d
            }
            total += best
        }
        return total / points.size.coerceAtLeast(1)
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

    private fun medianPressure(points: List<Dot>): Float {
        val sorted = points.map { it.pressure }.sorted()
        return sorted[sorted.size / 2].coerceIn(0.45f, 1.95f)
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

    private fun polylineLength(points: List<Dot>): Float {
        var sum = 0f
        for (i in 1 until points.size) sum += dist(points[i - 1], points[i])
        return sum
    }

    private fun maxPerpendicularDistance(points: List<Dot>, a: Dot, b: Dot): Float {
        var maxD = 0f
        for (p in points) {
            val d = pointToSegmentDist(p, a, b)
            if (d > maxD) maxD = d
        }
        return maxD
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
