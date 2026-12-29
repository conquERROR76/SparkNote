package com.bykyo.sparknote

import androidx.compose.ui.graphics.Color
import java.io.*
import java.util.UUID

data class Dot(val x: Float, val y: Float, val pressure: Float = 1f)

enum class PenType(val code: Int, val tr: String, val en: String) {
    BALLPOINT(0, "Tükenmez", "Ballpoint"),
    FOUNTAIN(1, "Dolma kalem", "Fountain"),
    HIGHLIGHTER(2, "Fosforlu", "Highlighter"),
    PENCIL(3, "Kurşun kalem", "Pencil"),
    DASHED(4, "Kesik çizgi", "Dashed"),
    NEON(5, "Neon", "Neon");

    companion object {
        fun fromCode(code: Int): PenType = entries.firstOrNull { it.code == code } ?: BALLPOINT
    }
}

data class InkSwatch(
    val index: Int,
    val tr: String,
    val en: String,
    val darkPaperArgb: Int,
    val lightPaperArgb: Int
)

object InkPalette {
    val swatches: List<InkSwatch> = listOf(
        InkSwatch(0, "Otomatik", "Auto", 0xFFF5F5F7.toInt(), 0xFF0D0D0F.toInt()),
        InkSwatch(1, "bykyo Sarı", "bykyo Gold", 0xFFFFDD00.toInt(), 0xFFBD6200.toInt()),
        InkSwatch(2, "Mavi", "Blue", 0xFF8EB6FF.toInt(), 0xFF2854B6.toInt()),
        InkSwatch(3, "Kırmızı", "Red", 0xFFFF6B6B.toInt(), 0xFFD32F2F.toInt()),
        InkSwatch(4, "Yeşil", "Green", 0xFF34D399.toInt(), 0xFF15803D.toInt()),
        InkSwatch(5, "Mor", "Purple", 0xFFC084FC.toInt(), 0xFF7E22CE.toInt()),
        InkSwatch(6, "Turuncu", "Orange", 0xFFFB923C.toInt(), 0xFFEA580C.toInt()),
        InkSwatch(7, "Pembe", "Pink", 0xFFF472B6.toInt(), 0xFFDB2777.toInt()),
        InkSwatch(8, "Turkuaz", "Teal", 0xFF2DD4BF.toInt(), 0xFF0F766E.toInt()),
        InkSwatch(9, "Gri", "Gray", 0xFF9CA3AF.toInt(), 0xFF4B5563.toInt())
    )

    fun packTone(colorIndex: Int, penType: PenType = PenType.BALLPOINT): Int =
        (colorIndex.coerceIn(0, swatches.lastIndex) and 0xFF) or ((penType.code and 0x0F) shl 8)

    fun colorIndex(tone: Int): Int = (tone and 0xFF).coerceIn(0, swatches.lastIndex)

    fun penType(tone: Int): PenType = PenType.fromCode((tone ushr 8) and 0x0F)

    fun colorArgb(tone: Int, lightPaper: Boolean): Int {
        val swatch = swatches[colorIndex(tone)]
        return if (lightPaper) swatch.lightPaperArgb else swatch.darkPaperArgb
    }

    fun color(tone: Int, lightPaper: Boolean): Color = Color(colorArgb(tone, lightPaper))
}

/**
 * Trims ultra-low-pressure lift-off tails from the end of a stylus stroke so
 * consecutive letters don't connect with unwanted trailing hairlines.
 */
internal fun trimStylusLiftTail(points: List<Dot>, liftLevel: Float): List<Dot> {
    if (points.size <= 4 || liftLevel <= 0.01f) return points
    val cutoff = 0.45f + liftLevel * 0.24f
    val maxTrim = (points.size / 3).coerceIn(2, 6)
    var end = points.size
    var trimmed = 0
    while (end > 3 && trimmed < maxTrim && points[end - 1].pressure <= cutoff) {
        end--
        trimmed++
    }
    return if (end == points.size) points else points.subList(0, end)
}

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
