package com.bykyo.sparknote

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal object CanvasViewportMath {
    const val MIN_SCALE = 0.25f
    const val MAX_SCALE = 5.0f
    const val INFINITE_WORLD_LIMIT = 100_000f

    fun screenToWorldDp(
        screenPx: Offset,
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        density: Float
    ): Offset {
        val denom = (density * scale).coerceAtLeast(0.0001f)
        return Offset(
            x = (screenPx.x - offsetX) / denom,
            y = (screenPx.y - offsetY) / denom
        )
    }

    fun worldDpToScreenPx(
        worldDp: Offset,
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        density: Float
    ): Offset = Offset(
        x = worldDp.x * density * scale + offsetX,
        y = worldDp.y * density * scale + offsetY
    )

    fun applyTransform(
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        centroidPx: Offset,
        panPx: Offset,
        zoomFactor: Float,
        minScale: Float = MIN_SCALE,
        maxScale: Float = MAX_SCALE
    ): Triple<Float, Float, Float> {
        val oldScale = scale.coerceIn(minScale, maxScale)
        val newScale = (oldScale * zoomFactor).coerceIn(minScale, maxScale)
        val ratio = newScale / oldScale
        val newOffsetX = centroidPx.x - (centroidPx.x - offsetX) * ratio + panPx.x
        val newOffsetY = centroidPx.y - (centroidPx.y - offsetY) * ratio + panPx.y
        return Triple(newScale, newOffsetX, newOffsetY)
    }

    fun clampOffsets(
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        contentWidthDp: Float,
        contentHeightDp: Float,
        density: Float,
        infinite: Boolean
    ): Pair<Float, Float> {
        if (infinite) {
            val maxPan = INFINITE_WORLD_LIMIT * density * scale
            return offsetX.coerceIn(-maxPan, maxPan) to offsetY.coerceIn(-maxPan, maxPan)
        }
        val scaledW = contentWidthDp * density * scale
        val scaledH = contentHeightDp * density * scale
        val clampedX = if (scaledW <= viewportWidthPx) {
            (viewportWidthPx - scaledW) * 0.5f
        } else {
            val minX = viewportWidthPx - scaledW - 24f * density
            val maxX = 24f * density
            offsetX.coerceIn(minX, maxX)
        }
        val minY = (viewportHeightPx - scaledH - 80f * density).coerceAtMost(0f)
        val maxY = 24f * density
        val clampedY = offsetY.coerceIn(minY, maxY)
        return clampedX to clampedY
    }

    fun fitBounds(
        bounds: InkBounds,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        density: Float,
        paddingDp: Float = 28f,
        minScale: Float = MIN_SCALE,
        maxScale: Float = 2.5f
    ): Triple<Float, Float, Float> {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return Triple(1f, 0f, 0f)
        val padPx = paddingDp * density
        val availW = (viewportWidthPx - padPx * 2f).coerceAtLeast(32f)
        val availH = (viewportHeightPx - padPx * 2f).coerceAtLeast(32f)
        val bwPx = bounds.width.coerceAtLeast(60f) * density
        val bhPx = bounds.height.coerceAtLeast(60f) * density
        val targetScale = minOf(availW / bwPx, availH / bhPx).coerceIn(minScale, maxScale)
        val newOffsetX = viewportWidthPx * 0.5f - bounds.centerX * density * targetScale
        val newOffsetY = viewportHeightPx * 0.5f - bounds.centerY * density * targetScale
        return Triple(targetScale, newOffsetX, newOffsetY)
    }

    fun focusTarget(
        worldX: Float,
        worldY: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        targetScale: Float,
        density: Float
    ): Pair<Float, Float> {
        val ox = viewportWidthPx * 0.5f - worldX * density * targetScale
        val oy = viewportHeightPx * 0.42f - worldY * density * targetScale
        return ox to oy
    }
}

internal class CanvasViewportState {
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
    var viewportWidthPx by mutableFloatStateOf(0f)
    var viewportHeightPx by mutableFloatStateOf(0f)

    fun screenToWorld(screenPx: Offset, density: Float): Offset =
        CanvasViewportMath.screenToWorldDp(screenPx, offsetX, offsetY, scale, density)

    fun worldToScreen(worldDp: Offset, density: Float): Offset =
        CanvasViewportMath.worldDpToScreenPx(worldDp, offsetX, offsetY, scale, density)

    fun visibleWorldBounds(density: Float): InkBounds {
        val topLeft = screenToWorld(Offset.Zero, density)
        val bottomRight = screenToWorld(Offset(viewportWidthPx, viewportHeightPx), density)
        return InkBounds(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
    }

    fun applyGesture(
        centroidPx: Offset,
        panPx: Offset,
        zoomFactor: Float,
        contentWidthDp: Float,
        contentHeightDp: Float,
        density: Float,
        infinite: Boolean
    ) {
        val (ns, nx, ny) = CanvasViewportMath.applyTransform(
            scale = scale,
            offsetX = offsetX,
            offsetY = offsetY,
            centroidPx = centroidPx,
            panPx = panPx,
            zoomFactor = zoomFactor
        )
        val (cx, cy) = CanvasViewportMath.clampOffsets(
            scale = ns,
            offsetX = nx,
            offsetY = ny,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentWidthDp = contentWidthDp,
            contentHeightDp = contentHeightDp,
            density = density,
            infinite = infinite
        )
        scale = ns
        offsetX = cx
        offsetY = cy
    }

    fun zoomBy(
        factor: Float,
        contentWidthDp: Float,
        contentHeightDp: Float,
        density: Float,
        infinite: Boolean
    ) {
        val center = Offset(viewportWidthPx * 0.5f, viewportHeightPx * 0.5f)
        applyGesture(center, Offset.Zero, factor, contentWidthDp, contentHeightDp, density, infinite)
    }

    fun reset(contentWidthDp: Float = 0f, density: Float = 1f, fitWidth: Boolean = false) {
        if (fitWidth && contentWidthDp > 0f && viewportWidthPx > 0f) {
            val target = (viewportWidthPx / (contentWidthDp * density))
                .coerceIn(CanvasViewportMath.MIN_SCALE, 2.0f)
            scale = target
            offsetX = (viewportWidthPx - contentWidthDp * density * target) * 0.5f
            offsetY = 0f
        } else {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    fun fitToContent(bounds: InkBounds?, density: Float) {
        if (bounds == null) {
            reset()
            return
        }
        val (s, ox, oy) = CanvasViewportMath.fitBounds(bounds, viewportWidthPx, viewportHeightPx, density)
        scale = s
        offsetX = ox
        offsetY = oy
    }

    fun scrollToWorldY(
        worldY: Float,
        contentWidthDp: Float,
        contentHeightDp: Float,
        density: Float,
        infinite: Boolean
    ) {
        val rawY = -worldY * density * scale + 12f * density
        val (cx, cy) = CanvasViewportMath.clampOffsets(
            scale = scale,
            offsetX = offsetX,
            offsetY = rawY,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentWidthDp = contentWidthDp,
            contentHeightDp = contentHeightDp,
            density = density,
            infinite = infinite
        )
        offsetX = cx
        offsetY = cy
    }

    fun focusOnBounds(
        bounds: InkBounds,
        contentWidthDp: Float,
        contentHeightDp: Float,
        density: Float,
        infinite: Boolean
    ) {
        val targetScale = scale.coerceIn(1.1f, 2.4f)
        val (rawX, rawY) = CanvasViewportMath.focusTarget(
            worldX = bounds.centerX,
            worldY = bounds.centerY,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            targetScale = targetScale,
            density = density
        )
        val (cx, cy) = CanvasViewportMath.clampOffsets(
            scale = targetScale,
            offsetX = rawX,
            offsetY = rawY,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentWidthDp = contentWidthDp,
            contentHeightDp = contentHeightDp,
            density = density,
            infinite = infinite
        )
        scale = targetScale
        offsetX = cx
        offsetY = cy
    }

    val isTransformed: Boolean
        get() = kotlin.math.abs(scale - 1f) > 0.02f ||
            kotlin.math.abs(offsetX) > 2f ||
            kotlin.math.abs(offsetY) > 2f
}

internal object CanvasViewportPrefs {
    private const val PREFS = "canvas_viewport"

    data class SavedViewport(
        val infinite: Boolean,
        val scale: Float,
        val offsetX: Float,
        val offsetY: Float
    )

    fun load(context: Context, noteId: Long): SavedViewport? {
        val prefs = context.getSharedPreferences(PREFS, 0)
        val key = "n_$noteId"
        if (!prefs.contains("${key}_inf")) return null
        return SavedViewport(
            infinite = prefs.getBoolean("${key}_inf", false),
            scale = prefs.getFloat("${key}_s", 1f).coerceIn(CanvasViewportMath.MIN_SCALE, CanvasViewportMath.MAX_SCALE),
            offsetX = prefs.getFloat("${key}_x", 0f),
            offsetY = prefs.getFloat("${key}_y", 0f)
        )
    }

    fun save(context: Context, noteId: Long, infinite: Boolean, viewport: CanvasViewportState) {
        val prefs = context.getSharedPreferences(PREFS, 0)
        val key = "n_$noteId"
        prefs.edit()
            .putBoolean("${key}_inf", infinite)
            .putFloat("${key}_s", viewport.scale)
            .putFloat("${key}_x", viewport.offsetX)
            .putFloat("${key}_y", viewport.offsetY)
            .apply()
    }
}

@Composable
internal fun Library.CanvasZoomHud(
    scale: Float,
    infinite: Boolean,
    onZoomOut: () -> Unit,
    onReset: () -> Unit,
    onZoomIn: () -> Unit,
    onFit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pct = (scale * 100f).roundToInt().coerceIn(25, 500)
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(CardBg.copy(alpha = 0.92f))
            .border(1.dp, if (infinite) Gold.copy(alpha = 0.45f) else Line, CircleShape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            Icons.Rounded.ZoomOut,
            contentDescription = t("Uzaklaştır", "Zoom out"),
            tint = Paper,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onZoomOut)
                .padding(5.dp)
        )
        Text(
            text = "%$pct",
            style = Small.copy(fontWeight = FontWeight.Bold),
            color = if (pct != 100 || infinite) Gold else Paper,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onReset)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
        Icon(
            Icons.Rounded.ZoomIn,
            contentDescription = t("Yakınlaştır", "Zoom in"),
            tint = Paper,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onZoomIn)
                .padding(5.dp)
        )
        Icon(
            Icons.Rounded.CenterFocusStrong,
            contentDescription = t("İçeriğe sığdır", "Fit to content"),
            tint = Gold,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onFit)
                .padding(5.dp)
        )
    }
}
