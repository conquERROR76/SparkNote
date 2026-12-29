package com.bykyo.sparknote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

private data class RenderPalette(
    val background: Int,
    val surface: Int,
    val border: Int,
    val text: Int,
    val meta: Int,
    val accent: Int,
    val grid: Int
)

private fun renderPalette(light: Boolean): RenderPalette = if (light) {
    RenderPalette(
        background = 0xFFFAFAFC.toInt(),
        surface = 0xFFF0F1F5.toInt(),
        border = 0xFFD7DFEB.toInt(),
        text = 0xFF0D0D0F.toInt(),
        meta = 0xFF686878.toInt(),
        accent = 0xFFBD6200.toInt(),
        grid = 0xFFD7DFEB.toInt()
    )
} else {
    RenderPalette(
        background = 0xFF0D0D0F.toInt(),
        surface = 0xFF18181D.toInt(),
        border = 0xFF2C2C35.toInt(),
        text = 0xFFF5F5F7.toInt(),
        meta = 0xFF9A9AA6.toInt(),
        accent = 0xFFFFDD00.toInt(),
        grid = 0xFF303039.toInt()
    )
}

private fun strokeColorInt(tone: Int, light: Boolean): Int = InkPalette.colorArgb(tone, light)

private fun sheetLogicalSize(sheet: Sheet): Pair<Float, Float> {
    val maxX = sheet.lines.maxOfOrNull { s -> s.points.maxOfOrNull { it.x } ?: 0f } ?: 0f
    val maxY = sheet.lines.maxOfOrNull { it.bottom } ?: 0f
    val width = if (sheet.pageWidth > 0f) maxOf(sheet.pageWidth, maxX + 16f) else maxOf(360f, maxX + 24f)
    val height = maxOf(120f, maxY + 24f)
    return width to height
}

internal fun drawSheetOnCanvas(
    canvas: Canvas,
    sheet: Sheet,
    light: Boolean,
    targetWidth: Float,
    originX: Float = 0f,
    originY: Float = 0f
): Float {
    val (logicalW, logicalH) = sheetLogicalSize(sheet)
    val scale = targetWidth / logicalW
    val targetHeight = logicalH * scale
    val palette = renderPalette(light)

    canvas.save()
    canvas.translate(originX, originY)
    canvas.clipRect(0f, 0f, targetWidth, targetHeight)

    val bgPaint = Paint().apply {
        color = palette.background
        style = Paint.Style.FILL
    }
    canvas.drawRect(0f, 0f, targetWidth, targetHeight, bgPaint)

    if (sheet.pattern != 0) {
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.grid
            strokeWidth = maxOf(0.75f, 0.75f * scale)
            style = Paint.Style.STROKE
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.grid
            style = Paint.Style.FILL
        }
        val step = 24f * scale
        var y = step
        while (y < targetHeight) {
            if (sheet.pattern != 3) {
                canvas.drawLine(0f, y, targetWidth, y, gridPaint)
            } else {
                var x = step
                while (x < targetWidth) {
                    canvas.drawCircle(x, y, maxOf(0.9f, 1.15f * scale), dotPaint)
                    x += step
                }
            }
            y += step
        }
        if (sheet.pattern == 2) {
            var x = step
            while (x < targetWidth) {
                canvas.drawLine(x, 0f, x, targetHeight, gridPaint)
                x += step
            }
        }
    }

    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    for (stroke in sheet.lines) {
        val pts = stroke.points
        if (pts.isEmpty()) continue
        val baseColor = strokeColorInt(stroke.tone, light)
        val penType = InkPalette.penType(stroke.tone)
        strokePaint.pathEffect = null
        strokePaint.alpha = 255
        fillPaint.alpha = 255
        val drawColor = when (penType) {
            PenType.HIGHLIGHTER -> (baseColor and 0x00FFFFFF) or 0x5C000000
            PenType.PENCIL -> (baseColor and 0x00FFFFFF) or 0xB8000000.toInt()
            else -> baseColor
        }
        strokePaint.color = drawColor
        fillPaint.color = drawColor
        if (penType == PenType.DASHED) {
            val wPx = (stroke.width * scale).coerceAtLeast(1f)
            strokePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(wPx * 3f, wPx * 2.2f), 0f)
        }
        val widthMult = when (penType) {
            PenType.HIGHLIGHTER -> 2.6f
            PenType.FOUNTAIN -> 1.15f
            else -> 1f
        }
        if (pts.size == 1) {
            val p = pts.first()
            canvas.drawCircle(p.x * scale, p.y * scale, (stroke.width * widthMult * scale * p.pressure / 2f).coerceAtLeast(0.75f), fillPaint)
        } else {
            var a = pts.first()
            for (i in 1 until pts.size) {
                val b = pts[i]
                val avgP = if (penType == PenType.HIGHLIGHTER) 1f else (a.pressure + b.pressure) / 2f
                strokePaint.strokeWidth = (stroke.width * widthMult * scale * avgP).coerceAtLeast(0.75f)
                canvas.drawLine(a.x * scale, a.y * scale, b.x * scale, b.y * scale, strokePaint)
                a = b
            }
        }
        strokePaint.pathEffect = null
    }

    canvas.restore()
    return targetHeight
}

internal fun renderSheetBitmap(sheet: Sheet, light: Boolean, targetWidthPx: Int): Bitmap? {
    if (sheet.lines.isEmpty()) return null
    val (logicalW, logicalH) = sheetLogicalSize(sheet)
    val safeW = targetWidthPx.coerceIn(480, 2000)
    val rawH = ceil(logicalH * (safeW / logicalW)).toInt().coerceAtLeast(160)
    val maxPixels = 16_000_000L
    val scaleFactor = if (safeW.toLong() * rawH.toLong() > maxPixels) {
        kotlin.math.sqrt(maxPixels.toDouble() / (safeW.toLong() * rawH.toLong())).toFloat()
    } else 1f
    val finalW = (safeW * scaleFactor).roundToInt().coerceAtLeast(320)
    val finalH = (rawH * scaleFactor).roundToInt().coerceAtLeast(160)
    val bitmap = Bitmap.createBitmap(finalW, finalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawSheetOnCanvas(canvas, sheet, light, finalW.toFloat())
    return bitmap
}

private fun makeLayout(
    text: CharSequence,
    paint: TextPaint,
    width: Int,
    align: TextAlignMode = TextAlignMode.START,
    lineSpacingMult: Float = 1.35f
): StaticLayout {
    val layoutAlign = when (align) {
        TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
        TextAlignMode.END -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_NORMAL
    }
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
        .setAlignment(layoutAlign)
        .setLineSpacing(0f, lineSpacingMult)
        .setIncludePad(false)
        .apply {
            if (align == TextAlignMode.JUSTIFY && android.os.Build.VERSION.SDK_INT >= 26) {
                setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
            }
        }
        .build()
}

private fun decodeScaledBitmap(file: File, maxEdge: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize(maxOf(bounds.outWidth, bounds.outHeight), maxEdge)
    }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}

private fun drawAudioCard(
    canvas: Canvas,
    file: File,
    palette: RenderPalette,
    x: Float,
    y: Float,
    width: Float,
    unit: Float
): Float {
    val height = 38f * unit
    val radius = 10f * unit
    val rect = RectF(x, y, x + width, y + height)

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.surface
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.border
        style = Paint.Style.STROKE
        strokeWidth = maxOf(0.8f, 0.8f * unit)
    }
    canvas.drawRoundRect(rect, radius, radius, bgPaint)
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    val iconCenterX = x + 18f * unit
    val iconCenterY = y + height / 2f
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.accent
        style = Paint.Style.FILL
    }
    canvas.drawCircle(iconCenterX, iconCenterY, 9f * unit, dotPaint)

    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.background
        strokeWidth = maxOf(1.2f, 1.5f * unit)
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawLine(iconCenterX - 3f * unit, iconCenterY - 2.5f * unit, iconCenterX - 3f * unit, iconCenterY + 2.5f * unit, barPaint)
    canvas.drawLine(iconCenterX, iconCenterY - 4.5f * unit, iconCenterX, iconCenterY + 4.5f * unit, barPaint)
    canvas.drawLine(iconCenterX + 3f * unit, iconCenterY - 2.5f * unit, iconCenterX + 3f * unit, iconCenterY + 2.5f * unit, barPaint)

    val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.text
        textSize = 11.5f * unit
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val sizePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.meta
        textSize = 10f * unit
        typeface = Typeface.SANS_SERIF
    }

    val textX = x + 36f * unit
    val maxTextW = (width - 48f * unit).coerceAtLeast(40f)
    val ellipsized = android.text.TextUtils.ellipsize(file.name, namePaint, maxTextW, android.text.TextUtils.TruncateAt.MIDDLE).toString()
    canvas.drawText(ellipsized, textX, y + 16.5f * unit, namePaint)
    canvas.drawText(formatFileSize(file.length()), textX, y + 30f * unit, sizePaint)

    return height
}

internal fun writePdf(
    context: Context,
    note: Note,
    options: ExportOptions,
    en: Boolean,
    out: OutputStream
) {
    val light = options.theme == ExportTheme.LIGHT
    val palette = renderPalette(light)
    val pageW = options.pageSize.widthPt
    val pageH = options.pageSize.heightPt
    val margin = options.margin.pt
    val footerH = 22f
    val contentW = (pageW - margin * 2f).coerceAtLeast(100f)
    val maxY = pageH - margin - footerH

    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.text
        textSize = 20f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.meta
        textSize = 9.5f
        typeface = Typeface.SANS_SERIF
    }
    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.text
        textSize = 11.5f
        typeface = Typeface.SANS_SERIF
    }
    val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.accent
        textSize = 12f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val dividerPaint = Paint().apply {
        color = palette.border
        strokeWidth = 0.8f
    }
    val accentBarPaint = Paint().apply {
        color = palette.accent
        style = Paint.Style.FILL
    }
    val bgPaint = Paint().apply {
        color = palette.background
        style = Paint.Style.FILL
    }

    val pdf = PdfDocument()
    var pageNumber = 0
    var page: PdfDocument.Page? = null
    var canvas: Canvas? = null
    var cursorY = margin

    fun finishCurrentPage() {
        val activePage = page ?: return
        val c = canvas ?: return
        val label = pageNumber.toString()
        val labelW = metaPaint.measureText(label)
        c.drawText(label, pageW - margin - labelW, pageH - margin * 0.5f, metaPaint)
        pdf.finishPage(activePage)
        page = null
        canvas = null
    }

    fun startNewPage() {
        finishCurrentPage()
        pageNumber++
        val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create()
        val newPage = pdf.startPage(info)
        val c = newPage.canvas
        c.drawRect(0f, 0f, pageW.toFloat(), pageH.toFloat(), bgPaint)
        page = newPage
        canvas = c
        cursorY = margin
    }

    fun ensureSpace(needed: Float) {
        if (page == null) startNewPage()
        if (cursorY + needed > maxY && cursorY > margin) {
            startNewPage()
        }
    }

    try {
        startNewPage()

        // Title + accent bar + metadata
        val title = note.title.ifBlank { tx("Başlıksız","Untitled") }
        val titleLayout = makeLayout(title, titlePaint, contentW.roundToInt())
        ensureSpace(titleLayout.height + 28f)
        canvas!!.save()
        canvas!!.translate(margin, cursorY)
        titleLayout.draw(canvas!!)
        canvas!!.restore()
        cursorY += titleLayout.height + 6f

        canvas!!.drawRect(margin, cursorY, margin + 36f, cursorY + 2.5f, accentBarPaint)
        cursorY += 10f

        val metaText = buildString {
            append(formatTimestamp(note.modified, en))
            if (note.source.isNotBlank()) {
                append("  ·  ")
                append(note.source)
            }
        }
        val metaLayout = makeLayout(metaText, metaPaint, contentW.roundToInt())
        canvas!!.save()
        canvas!!.translate(margin, cursorY)
        metaLayout.draw(canvas!!)
        canvas!!.restore()
        cursorY += metaLayout.height + 10f

        canvas!!.drawLine(margin, cursorY, pageW - margin, cursorY, dividerPaint)
        cursorY += 14f

        // Body text (line-by-line pagination)
        val textFormat = NoteTextFormatStore.load(context, note.id)
        if (note.body.isNotBlank()) {
            bodyPaint.textSize = (textFormat.fontSizeSp * 0.72f).coerceIn(9f, 22f)
            bodyPaint.typeface = when (textFormat.fontKind) {
                NoteFontKind.SERIF -> Typeface.SERIF
                NoteFontKind.MONO -> Typeface.MONOSPACE
                NoteFontKind.SANS -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val layout = makeLayout(note.body, bodyPaint, contentW.roundToInt(), textFormat.align, textFormat.lineHeightMultiplier * 0.9f)
            var lineIdx = 0
            while (lineIdx < layout.lineCount) {
                val lineTop = layout.getLineTop(lineIdx)
                val lineBottom = layout.getLineBottom(lineIdx)
                val lineH = (lineBottom - lineTop).toFloat()
                ensureSpace(lineH)

                val available = maxY - cursorY
                var endLine = lineIdx
                while (endLine + 1 < layout.lineCount &&
                    (layout.getLineBottom(endLine + 1) - lineTop) <= available
                ) {
                    endLine++
                }
                val sliceHeight = (layout.getLineBottom(endLine) - lineTop).toFloat()
                val c = canvas!!
                c.save()
                c.clipRect(margin, cursorY, margin + contentW, cursorY + sliceHeight)
                c.translate(margin, cursorY - lineTop)
                layout.draw(c)
                c.restore()

                cursorY += sliceHeight
                lineIdx = endLine + 1
                if (lineIdx < layout.lineCount) startNewPage()
            }
            cursorY += 12f
        }

        // Floating text boxes (if any)
        val floatingBoxes = FloatingTextBoxStore.load(context, note.id).filter { it.text.isNotBlank() }
        if (floatingBoxes.isNotEmpty()) {
            for (box in floatingBoxes) {
                val boxPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = InkPalette.colorArgb(box.colorIndex, light)
                    textSize = (box.fontSizeSp * 0.74f).coerceIn(9f, 22f)
                    val styleFlag = when {
                        box.bold && box.italic -> Typeface.BOLD_ITALIC
                        box.bold -> Typeface.BOLD
                        box.italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    typeface = Typeface.create(Typeface.SANS_SERIF, styleFlag)
                    isUnderlineText = box.underlined
                }
                val innerW = (contentW - 18f).roundToInt().coerceAtLeast(60)
                val boxLayout = makeLayout(box.text, boxPaint, innerW, box.align, 1.3f)
                val cardH = boxLayout.height + 16f
                ensureSpace(cardH + 8f)
                val c = canvas!!
                if (box.boxed) {
                    val rect = RectF(margin, cursorY, margin + contentW, cursorY + cardH)
                    c.drawRoundRect(rect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.surface })
                    c.drawRoundRect(rect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.border
                        style = Paint.Style.STROKE
                        strokeWidth = 0.8f
                    })
                }
                c.save()
                c.translate(margin + 9f, cursorY + 8f)
                boxLayout.draw(c)
                c.restore()
                cursorY += cardH + 8f
            }
        }

        // Drawing (Note.sheet) with multi-page slicing if tall
        if (options.includeDrawing && note.sheet.lines.isNotEmpty()) {
            val (logicalW, logicalH) = sheetLogicalSize(note.sheet)
            val totalDrawH = logicalH * (contentW / logicalW)
            var drawnOffset = 0f
            val borderPaint = Paint().apply {
                color = palette.border
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            while (drawnOffset < totalDrawH) {
                val remainingPage = maxY - cursorY
                if (remainingPage < 80f) {
                    startNewPage()
                }
                val sliceH = minOf(totalDrawH - drawnOffset, maxY - cursorY)
                val c = canvas!!
                c.save()
                c.clipRect(margin, cursorY, margin + contentW, cursorY + sliceH)
                drawSheetOnCanvas(c, note.sheet, light, contentW, originX = margin, originY = cursorY - drawnOffset)
                c.restore()
                c.drawRect(margin, cursorY, margin + contentW, cursorY + sliceH, borderPaint)
                cursorY += sliceH + 10f
                drawnOffset += sliceH
                if (drawnOffset < totalDrawH) startNewPage()
            }
        }

        // Images
        if (!options.ignoreImages) {
            val imgs = existingFiles(context, note.images)
            val maxImgH = (maxY - margin) * 0.85f
            for (file in imgs) {
                val bmp = decodeScaledBitmap(file, options.dpi.maxImageEdge) ?: continue
                try {
                    val ratio = bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f)
                    var drawW = contentW
                    var drawH = drawW * ratio
                    if (drawH > maxImgH) {
                        drawH = maxImgH
                        drawW = drawH / ratio
                    }
                    ensureSpace(drawH + 10f)
                    val left = margin + (contentW - drawW) / 2f
                    val dst = RectF(left, cursorY, left + drawW, cursorY + drawH)
                    canvas!!.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    cursorY += drawH + 12f
                } finally {
                    bmp.recycle()
                }
            }
        }

        // Audio blocks
        if (!options.hideAudio) {
            val audios = existingFiles(context, note.audio)
            if (audios.isNotEmpty()) {
                ensureSpace(64f)
                val heading = tx("Ses Kayıtları","Audio Recordings")
                canvas!!.drawText(heading, margin, cursorY + 12f, sectionPaint)
                cursorY += 20f
                for (file in audios) {
                    ensureSpace(44f)
                    val cardH = drawAudioCard(canvas!!, file, palette, margin, cursorY, contentW, unit = 1f)
                    cursorY += cardH + 8f
                }
            }
        }

        finishCurrentPage()
        pdf.writeTo(out)
    } finally {
        pdf.close()
    }
}

internal fun writeNoteImage(
    context: Context,
    note: Note,
    options: ExportOptions,
    en: Boolean,
    compressFormat: Bitmap.CompressFormat,
    quality: Int,
    out: OutputStream
) {
    val light = options.theme == ExportTheme.LIGHT
    val palette = renderPalette(light)
    val widthPx = options.dpi.canvasWidthPx
    val unit = widthPx / 360f
    val padding = 24f * unit
    val contentW = widthPx - padding * 2f

    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.text
        textSize = 22f * unit
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.meta
        textSize = 11f * unit
        typeface = Typeface.SANS_SERIF
    }
    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.text
        textSize = 13.5f * unit
        typeface = Typeface.SANS_SERIF
    }
    val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.accent
        textSize = 13f * unit
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    val title = note.title.ifBlank { tx("Başlıksız","Untitled") }
    val titleLayout = makeLayout(title, titlePaint, contentW.roundToInt())
    val metaText = buildString {
        append(formatTimestamp(note.modified, en))
        if (note.source.isNotBlank()) {
            append("  ·  ")
            append(note.source)
        }
    }
    val metaLayout = makeLayout(metaText, metaPaint, contentW.roundToInt())
    val bodyLayout = if (note.body.isNotBlank()) makeLayout(note.body, bodyPaint, contentW.roundToInt()) else null

    val hasDrawing = options.includeDrawing && note.sheet.lines.isNotEmpty()
    val drawingH = if (hasDrawing) {
        val (lw, lh) = sheetLogicalSize(note.sheet)
        lh * (contentW / lw)
    } else 0f

    val imgFiles = if (options.ignoreImages) emptyList() else existingFiles(context, note.images)
    val imgHeights = imgFiles.map { file ->
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            contentW * (bounds.outHeight.toFloat() / bounds.outWidth.toFloat())
        } else 0f
    }

    val audioFiles = if (options.hideAudio) emptyList() else existingFiles(context, note.audio)

    var totalH = padding * 2f + titleLayout.height + 16f * unit + metaLayout.height + 20f * unit
    if (bodyLayout != null) totalH += bodyLayout.height + 16f * unit
    if (hasDrawing) totalH += drawingH + 16f * unit
    for (h in imgHeights) {
        if (h > 0f) totalH += h + 14f * unit
    }
    if (audioFiles.isNotEmpty()) {
        totalH += 24f * unit + audioFiles.size * (38f * unit + 8f * unit)
    }

    val maxHeightPx = (24_000_000L / widthPx.toLong()).toInt().coerceIn(2000, 16_000)
    val finalH = ceil(totalH).toInt().coerceIn(320, maxHeightPx)

    val bitmap = Bitmap.createBitmap(widthPx, finalH, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.background)

        var y = padding

        canvas.save()
        canvas.translate(padding, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 6f * unit

        val accentPaint = Paint().apply { color = palette.accent }
        canvas.drawRect(padding, y, padding + 42f * unit, y + 3f * unit, accentPaint)
        y += 10f * unit

        canvas.save()
        canvas.translate(padding, y)
        metaLayout.draw(canvas)
        canvas.restore()
        y += metaLayout.height + 10f * unit

        val dividerPaint = Paint().apply {
            color = palette.border
            strokeWidth = maxOf(1f, unit)
        }
        canvas.drawLine(padding, y, widthPx - padding, y, dividerPaint)
        y += 14f * unit

        if (bodyLayout != null) {
            canvas.save()
            canvas.translate(padding, y)
            bodyLayout.draw(canvas)
            canvas.restore()
            y += bodyLayout.height + 16f * unit
        }

        if (hasDrawing && y < finalH) {
            val drawn = drawSheetOnCanvas(canvas, note.sheet, light, contentW, originX = padding, originY = y)
            val borderPaint = Paint().apply {
                color = palette.border
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1f, unit)
            }
            canvas.drawRect(padding, y, padding + contentW, y + drawn, borderPaint)
            y += drawn + 16f * unit
        }

        for (i in imgFiles.indices) {
            val drawH = imgHeights[i]
            if (drawH <= 0f || y >= finalH) continue
            val bmp = decodeScaledBitmap(imgFiles[i], options.dpi.maxImageEdge) ?: continue
            try {
                val dst = RectF(padding, y, padding + contentW, y + drawH)
                canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                y += drawH + 14f * unit
            } finally {
                bmp.recycle()
            }
        }

        if (audioFiles.isNotEmpty() && y < finalH) {
            val heading = tx("Ses Kayıtları","Audio Recordings")
            canvas.drawText(heading, padding, y + 14f * unit, sectionPaint)
            y += 22f * unit
            for (file in audioFiles) {
                if (y >= finalH) break
                val cardH = drawAudioCard(canvas, file, palette, padding, y, contentW, unit)
                y += cardH + 8f * unit
            }
        }

        check(bitmap.compress(compressFormat, quality, out))
    } finally {
        bitmap.recycle()
    }
}
