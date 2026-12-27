package com.bykyo.sparknote

import java.io.*
import java.util.UUID

data class Dot(val x: Float, val y: Float, val pressure: Float = 1f)

data class InkBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val width: Float get() = (maxX - minX).coerceAtLeast(0f)
    val height: Float get() = (maxY - minY).coerceAtLeast(0f)
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerY: Float get() = (minY + maxY) * 0.5f
    fun intersectsVertical(topY: Float, bottomY: Float): Boolean = maxY >= topY && minY <= bottomY
    fun intersects(other: InkBounds): Boolean =
        maxX >= other.minX && minX <= other.maxX && maxY >= other.minY && minY <= other.maxY
}

class Stroke(
    val points: List<Dot>,
    val tone: Int,
    val width: Float,
    val uid: Long = UUID.randomUUID().mostSignificantBits
) {
    val minX: Float
    val maxX: Float
    val minY: Float
    val maxY: Float
    val bottom: Float

    init {
        if (points.isEmpty()) {
            minX = 0f; maxX = 0f; minY = 0f; maxY = 0f; bottom = 0f
        } else {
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
            minX = lx; maxX = rx; minY = ty; maxY = by; bottom = by
        }
    }

    val bounds: InkBounds get() = InkBounds(minX, minY, maxX, maxY)

    fun touches(x: Float, y: Float, radius: Float): Boolean {
        if (points.isEmpty()) return false
        val limit = radius + width / 2f
        if (x < minX - limit || x > maxX + limit || y < minY - limit || y > maxY + limit) return false
        var a = points.first()
        for (b in points) {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val length = dx * dx + dy * dy
            val t = if (length == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / length).coerceIn(0f, 1f)
            val ex = x - a.x - dx * t
            val ey = y - a.y - dy * t
            if (ex * ex + ey * ey <= limit * limit) return true
            a = b
        }
        return false
    }

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(tone)
            out.writeFloat(width)
            for (p in points) {
                out.writeFloat(p.x)
                out.writeFloat(p.y)
                out.writeFloat(p.pressure)
            }
        }
        return bytes.toByteArray()
    }

    companion object {
        fun decode(uid: Long, bytes: ByteArray): Stroke {
            require(bytes.size >= 20 && (bytes.size - 8) % 12 == 0)
            return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                val tone = input.readInt()
                val width = input.readFloat()
                val points = List((bytes.size - 8) / 12) { Dot(input.readFloat(), input.readFloat(), input.readFloat()) }
                Stroke(points, tone, width, uid)
            }
        }
    }
}

fun insideLasso(p: Dot, polygon: List<Dot>): Boolean {
    if (polygon.size < 3) return false
    var a = polygon.last()
    var inside = false
    for (b in polygon) {
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        a = b
    }
    return inside
}

fun List<Stroke>.contentBounds(): InkBounds? {
    var lx = Float.POSITIVE_INFINITY
    var rx = Float.NEGATIVE_INFINITY
    var ty = Float.POSITIVE_INFINITY
    var by = Float.NEGATIVE_INFINITY
    var any = false
    for (s in this) {
        if (s.points.isEmpty()) continue
        any = true
        if (s.minX < lx) lx = s.minX
        if (s.maxX > rx) rx = s.maxX
        if (s.minY < ty) ty = s.minY
        if (s.maxY > by) by = s.maxY
    }
    return if (any) InkBounds(lx, ty, rx, by) else null
}

fun List<Stroke>.fingerprint(): Long {
    var hash = 1125899906842597L
    hash = hash * 31L + size.toLong()
    for (s in this) {
        hash = hash * 31L + s.uid
        hash = hash * 31L + s.points.size.toLong()
        hash = hash * 31L + s.minX.toRawBits().toLong()
        hash = hash * 31L + s.maxY.toRawBits().toLong()
    }
    return hash
}

fun Sheet.contentBounds(): InkBounds? = lines.contentBounds()

data class Sheet(
    val light: Boolean = false,
    val pattern: Int = 0,
    val pageWidth: Float = 0f,
    val lines: List<Stroke> = emptyList()
)
