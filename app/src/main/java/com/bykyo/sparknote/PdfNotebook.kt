package com.bykyo.sparknote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.NavigateBefore
import androidx.compose.material.icons.rounded.NavigateNext
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class PdfPageSpec(
    val index: Int,
    val widthPt: Int,
    val heightPt: Int,
    val blank: Boolean = false
)

internal data class PdfPageRect(
    val pageIndex: Int,
    val leftDp: Float,
    val topDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val blank: Boolean = false
) {
    val bottomDp: Float get() = topDp + heightDp
    val rightDp: Float get() = leftDp + widthDp
}

internal object PdfNotebookLayout {
    const val DEFAULT_LOGICAL_WIDTH_DP = 560f
    const val PAGE_GAP_DP = 16f

    fun compute(
        pages: List<PdfPageSpec>,
        extraBlankPages: Int = 0,
        logicalWidthDp: Float = DEFAULT_LOGICAL_WIDTH_DP,
        gapDp: Float = PAGE_GAP_DP
    ): List<PdfPageRect> {
        val safeW = logicalWidthDp.coerceIn(280f, 1600f)
        val out = ArrayList<PdfPageRect>(pages.size + extraBlankPages)
        var y = 0f
        for (p in pages) {
            val aspect = if (p.widthPt > 0 && p.heightPt > 0) {
                (p.heightPt.toFloat() / p.widthPt.toFloat()).coerceIn(0.35f, 3.5f)
            } else {
                1.414f
            }
            val h = safeW * aspect
            out.add(PdfPageRect(p.index, 0f, y, safeW, h, blank = p.blank))
            y += h + gapDp
        }
        val lastAspect = pages.lastOrNull()?.let {
            if (it.widthPt > 0 && it.heightPt > 0) (it.heightPt.toFloat() / it.widthPt.toFloat()).coerceIn(0.5f, 2.5f)
            else 1.414f
        } ?: 1.414f
        val blankH = safeW * lastAspect
        for (k in 0 until extraBlankPages.coerceAtLeast(0)) {
            val idx = pages.size + k
            out.add(PdfPageRect(idx, 0f, y, safeW, blankH, blank = true))
            y += blankH + gapDp
        }
        return out
    }

    fun visiblePageIndices(
        rects: List<PdfPageRect>,
        minY: Float,
        maxY: Float,
        bufferPages: Int = 1
    ): IntRange {
        if (rects.isEmpty()) return IntRange.EMPTY
        var first = -1
        var last = -1
        for (i in rects.indices) {
            val r = rects[i]
            if (r.bottomDp >= minY && r.topDp <= maxY) {
                if (first == -1) first = i
                last = i
            }
        }
        if (first == -1) {
            return if (maxY < rects.first().topDp) 0..minOf(bufferPages, rects.lastIndex)
            else maxOf(0, rects.lastIndex - bufferPages)..rects.lastIndex
        }
        return maxOf(0, first - bufferPages)..minOf(rects.lastIndex, last + bufferPages)
    }

    fun pageAtY(rects: List<PdfPageRect>, y: Float): Int {
        if (rects.isEmpty()) return 0
        for (i in rects.indices) {
            val r = rects[i]
            if (y <= r.bottomDp + PAGE_GAP_DP * 0.5f) return i
        }
        return rects.lastIndex
    }
}

internal data class PdfNotebookDoc(
    val noteId: Long,
    val displayName: String,
    val logicalWidthDp: Float,
    val pages: List<PdfPageSpec>,
    val extraBlankPages: Int = 0
) {
    val layout: List<PdfPageRect> = PdfNotebookLayout.compute(pages, extraBlankPages, logicalWidthDp)
    val pageCount: Int get() = layout.size
    val pdfPageCount: Int get() = pages.size
    val totalHeightDp: Float get() = layout.lastOrNull()?.bottomDp ?: 0f

    fun pageAtY(worldY: Float): Int = PdfNotebookLayout.pageAtY(layout, worldY)
}

internal object PdfNotebookStore {
    private const val DIR_NAME = "pdf_notebooks"
    private const val MAX_PDF_BYTES = 120L * 1024L * 1024L

    private fun dir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    fun pdfFile(context: Context, noteId: Long): File = File(dir(context), "$noteId.pdf")
    private fun metaFile(context: Context, noteId: Long): File = File(dir(context), "$noteId.meta")

    fun hasPdf(context: Context, noteId: Long): Boolean {
        val f = pdfFile(context, noteId)
        return f.exists() && f.isFile && f.length() > 0L
    }

    suspend fun load(context: Context, noteId: Long): PdfNotebookDoc? = withContext(Dispatchers.IO) {
        val pdf = pdfFile(context, noteId)
        if (!pdf.exists() || pdf.length() == 0L) return@withContext null
        val meta = metaFile(context, noteId)
        if (meta.exists() && meta.length() > 0L) {
            runCatching { decodeMeta(noteId, meta.readBytes()) }.getOrNull()?.let { return@withContext it }
        }
        // Fallback: inspect PDF directly if meta missing or corrupted
        runCatching {
            val specs = inspectPdfPages(pdf)
            if (specs.isEmpty()) return@withContext null
            val doc = PdfNotebookDoc(
                noteId = noteId,
                displayName = "PDF.pdf",
                logicalWidthDp = PdfNotebookLayout.DEFAULT_LOGICAL_WIDTH_DP,
                pages = specs,
                extraBlankPages = 0
            )
            saveMeta(context, doc)
            doc
        }.getOrNull()
    }

    suspend fun importFromUri(
        context: Context,
        noteId: Long,
        uri: Uri,
        preferredWidthDp: Float = PdfNotebookLayout.DEFAULT_LOGICAL_WIDTH_DP
    ): PdfNotebookDoc = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(context, uri)
        val folder = dir(context)
        val tempFile = File(folder, "$noteId.importing.pdf")
        try {
            var copied = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        copied += n
                        if (copied > MAX_PDF_BYTES) {
                            throw IOException("PDF exceeds 120 MB limit")
                        }
                        out.write(buf, 0, n)
                    }
                }
            } ?: throw IOException("Unable to read selected PDF")

            val specs = inspectPdfPages(tempFile)
            if (specs.isEmpty()) throw IOException("PDF has no readable pages")

            val target = pdfFile(context, noteId)
            // Both files live in the same app directory. Preserve the previous PDF if replacement fails.
            android.system.Os.rename(tempFile.absolutePath, target.absolutePath)

            val logicalW = if (preferredWidthDp >= 280f) preferredWidthDp else PdfNotebookLayout.DEFAULT_LOGICAL_WIDTH_DP
            val doc = PdfNotebookDoc(
                noteId = noteId,
                displayName = displayName,
                logicalWidthDp = logicalW,
                pages = specs,
                extraBlankPages = 0
            )
            saveMeta(context, doc)
            PdfPageRenderer.evictNote(noteId)
            doc
        } catch (t: Throwable) {
            runCatching { if (tempFile.exists()) tempFile.delete() }
            throw t
        }
    }

    suspend fun addBlankPage(context: Context, doc: PdfNotebookDoc): PdfNotebookDoc = withContext(Dispatchers.IO) {
        val updated = doc.copy(extraBlankPages = doc.extraBlankPages + 1)
        saveMeta(context, updated)
        updated
    }

    suspend fun detachPdf(context: Context, noteId: Long) = withContext(Dispatchers.IO) {
        PdfPageRenderer.evictNote(noteId)
        runCatching { pdfFile(context, noteId).delete() }
        runCatching { metaFile(context, noteId).delete() }
    }

    suspend fun importAsNewNote(
        library: Library,
        uri: Uri,
        parentId: Long = 0L
    ): Note {
        val noteId = Note().id
        val doc = importFromUri(library.context, noteId, uri)
        val cleanTitle = doc.displayName
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .ifBlank { library.t("PDF Defteri", "PDF Notebook") }
        val pageLabel = library.t("PDF · ${doc.pageCount} sayfa", "PDF · ${doc.pageCount} pages")
        val note = Note(
            id = noteId,
            kind = Kind.PAGE,
            parent = parentId,
            title = cleanTitle,
            source = pageLabel,
            sheet = Sheet(light = true, pattern = 0, pageWidth = doc.logicalWidthDp)
        )
        withContext(Dispatchers.Main) {
            library.save(note)
        }
        return note
    }

    private fun inspectPdfPages(file: File): List<PdfPageSpec> {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount
                val list = ArrayList<PdfPageSpec>(count)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        list.add(PdfPageSpec(i, page.width.coerceAtLeast(1), page.height.coerceAtLeast(1)))
                    }
                }
                return list
            }
        }
    }

    private fun saveMeta(context: Context, doc: PdfNotebookDoc) {
        val pagesArr = JSONArray()
        for (p in doc.pages) {
            pagesArr.put(
                JSONObject()
                    .put("i", p.index)
                    .put("w", p.widthPt)
                    .put("h", p.heightPt)
            )
        }
        val json = JSONObject()
            .put("v", 1)
            .put("name", doc.displayName)
            .put("logicalW", doc.logicalWidthDp.toDouble())
            .put("extraBlank", doc.extraBlankPages)
            .put("pages", pagesArr)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val sealed = Vault.seal(json)
        metaFile(context, doc.noteId).writeBytes(sealed)
    }

    private fun decodeMeta(noteId: Long, raw: ByteArray): PdfNotebookDoc {
        val plain = runCatching { Vault.open(raw) }.getOrElse { raw }
        val obj = JSONObject(String(plain, Charsets.UTF_8))
        val name = obj.optString("name", "PDF.pdf")
        val logicalW = obj.optDouble("logicalW", PdfNotebookLayout.DEFAULT_LOGICAL_WIDTH_DP.toDouble()).toFloat()
        val extraBlank = obj.optInt("extraBlank", 0).coerceAtLeast(0)
        val arr = obj.getJSONArray("pages")
        val pages = List(arr.length()) { idx ->
            val p = arr.getJSONObject(idx)
            PdfPageSpec(
                index = p.optInt("i", idx),
                widthPt = p.optInt("w", 595).coerceAtLeast(1),
                heightPt = p.optInt("h", 842).coerceAtLeast(1)
            )
        }
        return PdfNotebookDoc(noteId, name, logicalW, pages, extraBlank)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "PDF.pdf"
    }
}

internal object PdfPageRenderer {
    private val mutex = Mutex()
    private val cache = object : LruCache<String, Bitmap>(28 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun zoomBucket(scale: Float): Int = when {
        scale <= 1.25f -> 1
        scale <= 2.25f -> 2
        else -> 3
    }

    private fun cacheKey(noteId: Long, pageIndex: Int, bucket: Int): String = "$noteId:$pageIndex:$bucket"

    fun getBestCached(noteId: Long, pageIndex: Int, preferredBucket: Int): Pair<Bitmap, Int>? {
        cache.get(cacheKey(noteId, pageIndex, preferredBucket))?.let {
            if (!it.isRecycled) return it to preferredBucket
        }
        for (b in listOf(3, 2, 1)) {
            if (b == preferredBucket) continue
            cache.get(cacheKey(noteId, pageIndex, b))?.let {
                if (!it.isRecycled) return it to b
            }
        }
        return null
    }

    fun evictNote(noteId: Long) {
        val prefix = "$noteId:"
        val keys = cache.snapshot().keys.filter { it.startsWith(prefix) }
        for (k in keys) cache.remove(k)
    }

    suspend fun renderPage(
        context: Context,
        doc: PdfNotebookDoc,
        pageIndex: Int,
        density: Float,
        bucket: Int
    ): Bitmap? {
        if (pageIndex !in 0 until doc.pdfPageCount) return null
        val key = cacheKey(doc.noteId, pageIndex, bucket)
        cache.get(key)?.let { if (!it.isRecycled) return it }

        return withContext(Dispatchers.IO) {
            mutex.withLock {
                cache.get(key)?.let { if (!it.isRecycled) return@withLock it }
                val file = PdfNotebookStore.pdfFile(context, doc.noteId)
                if (!file.exists()) return@withLock null
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (pageIndex >= renderer.pageCount) return@withLock null
                            renderer.openPage(pageIndex).use { page ->
                                val qualityScale = when (bucket) {
                                    1 -> 1.15f
                                    2 -> 1.85f
                                    else -> 2.5f
                                }
                                val rawW = (doc.logicalWidthDp * density * qualityScale).roundToInt().coerceIn(480, 2048)
                                val aspect = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                                val rawH = ceil(rawW * aspect).toInt().coerceAtLeast(160)
                                val maxPixels = if(Runtime.getRuntime().maxMemory()<=256L*1024*1024) 1_000_000L else 1_750_000L
                                val factor = if (rawW.toLong() * rawH.toLong() > maxPixels) {
                                    sqrt(maxPixels.toDouble() / (rawW.toLong() * rawH.toLong())).toFloat()
                                } else 1f
                                val w = (rawW * factor).roundToInt().coerceAtLeast(240)
                                val h = (rawH * factor).roundToInt().coerceIn(160,(maxPixels / w).toInt())

                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(AndroidColor.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                cache.put(key, bmp)
                                bmp
                            }
                        }
                    }
                }.getOrNull()
            }
        }
    }
}

internal object PdfNotebookExporter {
    private fun strokeColor(tone: Int, onLightPaper: Boolean): Int = when (tone) {
        1 -> if (onLightPaper) 0xFFBD6200.toInt() else 0xFFFFDD00.toInt()
        2 -> if (onLightPaper) 0xFF2854B6.toInt() else 0xFF8EB6FF.toInt()
        else -> if (onLightPaper) 0xFF0D0D0F.toInt() else 0xFFF5F5F7.toInt()
    }

    suspend fun exportAnnotatedPdf(
        context: Context,
        doc: PdfNotebookDoc,
        sheet: Sheet,
        targetUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        val srcFile = PdfNotebookStore.pdfFile(context, doc.noteId)
        require(srcFile.exists()) { "Source PDF missing" }

        val outPdf = PdfDocument()
        try {
            ParcelFileDescriptor.open(srcFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                    }
                    val bgPaint = Paint().apply { style = Paint.Style.FILL }
                    val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)

                    for (rect in doc.layout) {
                        val isPdf = !rect.blank && rect.pageIndex < renderer.pageCount
                        val spec = doc.pages.getOrNull(rect.pageIndex)
                        val pageW = spec?.widthPt ?: 595
                        val pageH = spec?.heightPt ?: 842

                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, rect.pageIndex + 1).create()
                        val outPage = outPdf.startPage(pageInfo)
                        val canvas: Canvas = outPage.canvas

                        if (isPdf) {
                            renderer.openPage(rect.pageIndex).use { srcPage ->
                                val renderW = (pageW * 2).coerceIn(720, 1800)
                                val renderH = (pageH * 2).coerceIn(720, 2400)
                                val bmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                                try {
                                    bmp.eraseColor(AndroidColor.WHITE)
                                    srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    canvas.drawBitmap(bmp, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), bmpPaint)
                                } finally {
                                    bmp.recycle()
                                }
                            }
                        } else {
                            bgPaint.color = if (sheet.light) 0xFFFAFAFC.toInt() else 0xFF0D0D0F.toInt()
                            canvas.drawRect(0f, 0f, pageW.toFloat(), pageH.toFloat(), bgPaint)
                        }

                        // Overlay strokes belonging to this page
                        val scaleX = pageW.toFloat() / rect.widthDp.coerceAtLeast(1f)
                        val scaleY = pageH.toFloat() / rect.heightDp.coerceAtLeast(1f)
                        val strokeScale = (scaleX + scaleY) * 0.5f
                        val onLight = isPdf || sheet.light

                        for (stroke in sheet.lines) {
                            if (stroke.maxY < rect.topDp || stroke.minY > rect.bottomDp) continue
                            val pts = stroke.points
                            if (pts.isEmpty()) continue
                            val color = strokeColor(stroke.tone, onLight)
                            strokePaint.color = color
                            fillPaint.color = color
                            if (pts.size == 1) {
                                val p = pts.first()
                                canvas.drawCircle(
                                    (p.x - rect.leftDp) * scaleX,
                                    (p.y - rect.topDp) * scaleY,
                                    (stroke.width * strokeScale * p.pressure * 0.5f).coerceAtLeast(0.6f),
                                    fillPaint
                                )
                            } else {
                                var a = pts.first()
                                for (i in 1 until pts.size) {
                                    val b = pts[i]
                                    strokePaint.strokeWidth =
                                        (stroke.width * strokeScale * (a.pressure + b.pressure) * 0.5f).coerceAtLeast(0.6f)
                                    canvas.drawLine(
                                        (a.x - rect.leftDp) * scaleX,
                                        (a.y - rect.topDp) * scaleY,
                                        (b.x - rect.leftDp) * scaleX,
                                        (b.y - rect.topDp) * scaleY,
                                        strokePaint
                                    )
                                    a = b
                                }
                            }
                        }

                        outPdf.finishPage(outPage)
                    }
                }
            }

            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                outPdf.writeTo(out)
            } ?: throw IOException("Cannot write exported PDF")
            doc.pageCount
        } finally {
            outPdf.close()
        }
    }
}

@Composable
internal fun Library.PdfPageNavigatorBar(
    doc: PdfNotebookDoc,
    currentPage: Int,
    onJumpToPage: (Int) -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pickerOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(CardBg.copy(alpha = 0.94f))
            .border(1.dp, Gold.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            Icons.Rounded.NavigateBefore,
            contentDescription = t("Önceki sayfa", "Previous page"),
            tint = if (currentPage > 0) Paper else Meta,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(enabled = currentPage > 0) { onJumpToPage((currentPage - 1).coerceAtLeast(0)) }
                .padding(4.dp)
        )
        Text(
            text = "${currentPage + 1} / ${doc.pageCount}",
            style = Small.copy(fontWeight = FontWeight.Bold),
            color = Gold,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { pickerOpen = true }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Icon(
            Icons.Rounded.NavigateNext,
            contentDescription = t("Sonraki sayfa", "Next page"),
            tint = if (currentPage < doc.pageCount - 1) Paper else Meta,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(enabled = currentPage < doc.pageCount - 1) {
                    onJumpToPage((currentPage + 1).coerceAtMost(doc.pageCount - 1))
                }
                .padding(4.dp)
        )
        Icon(
            Icons.Rounded.PictureAsPdf,
            contentDescription = t("PDF seçenekleri", "PDF options"),
            tint = Gold,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenMenu)
                .padding(5.dp)
        )
    }

    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            title = { Text(t("Sayfaya git", "Go to page"), style = Body.copy(fontWeight = FontWeight.Bold)) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(doc.layout, key = { it.pageIndex }) { rect ->
                        val active = rect.pageIndex == currentPage
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) Gold.copy(alpha = 0.18f) else Lift)
                                .clickable {
                                    pickerOpen = false
                                    onJumpToPage(rect.pageIndex)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (rect.blank) {
                                    t("Sayfa ${rect.pageIndex + 1} · Boş not sayfası", "Page ${rect.pageIndex + 1} · Blank page")
                                } else {
                                    t("Sayfa ${rect.pageIndex + 1}", "Page ${rect.pageIndex + 1}")
                                },
                                style = Body.copy(fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal),
                                color = if (active) Gold else Paper,
                                modifier = Modifier.weight(1f)
                            )
                            if (active) Text("✓", color = Gold, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ pickerOpen = false }) { Text(t("Kapat", "Close")) }
            }
        )
    }
}

@Composable
internal fun Library.PdfNotebookDialog(
    doc: PdfNotebookDoc?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onImportPdf: () -> Unit,
    onAddBlankPage: () -> Unit,
    onExportAnnotated: () -> Unit,
    onDetachPdf: () -> Unit
) {
    var confirmRemove by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PictureAsPdf, null, tint = Gold, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("PDF Not Defteri", "PDF Notebook"), style = Body.copy(fontWeight = FontWeight.Bold))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (doc == null) {
                    Text(
                        t(
                            "Çok sayfalı bir PDF belgesini bu nota içe aktar; tüm sayfalar üzerinde kalıcı el yazısı, akıllı şekil ve çizim notları al.",
                            "Import a multi-page PDF into this note to annotate every page persistently with ink and smart shapes."
                        ),
                        style = Small,
                        color = Meta
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Lift)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = doc.displayName,
                            style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            color = Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = t(
                                "${doc.pdfPageCount} PDF sayfası" +
                                    if (doc.extraBlankPages > 0) " + ${doc.extraBlankPages} boş sayfa" else "",
                                "${doc.pdfPageCount} PDF pages" +
                                    if (doc.extraBlankPages > 0) " + ${doc.extraBlankPages} blank pages" else ""
                            ),
                            style = Small,
                            color = Gold
                        )
                    }
                }

                PdfDialogActionRow(
                    icon = Icons.Rounded.UploadFile,
                    label = if (doc == null) t("PDF dosyası içe aktar", "Import PDF file")
                    else t("Farklı PDF ile değiştir", "Replace with another PDF"),
                    accent = true,
                    enabled = !busy,
                    onClick = {
                        onDismiss()
                        onImportPdf()
                    }
                )

                if (doc != null) {
                    PdfDialogActionRow(
                        icon = Icons.Rounded.NoteAdd,
                        label = t("Sona boş not sayfası ekle", "Append blank note page"),
                        enabled = !busy,
                        onClick = {
                            onDismiss()
                            onAddBlankPage()
                        }
                    )
                    PdfDialogActionRow(
                        icon = Icons.Rounded.FileDownload,
                        label = t("Notlu PDF olarak dışa aktar", "Export annotated PDF"),
                        enabled = !busy,
                        onClick = {
                            onDismiss()
                            onExportAnnotated()
                        }
                    )
                    HorizontalDivider(color = Line)
                    PdfDialogActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = t("PDF arka planını kaldır", "Remove PDF background"),
                        danger = true,
                        enabled = !busy,
                        onClick = { confirmRemove = true }
                    )
                }
            }
        },
        confirmButton = {
            TextButton({ if (!busy) onDismiss() }) { Text(t("Kapat", "Close")) }
        }
    )

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(t("PDF arka planı kaldırılsın mı?", "Remove PDF background?")) },
            text = {
                Text(
                    t(
                        "Bu nottaki PDF sayfaları kaldırılır, çizim ve metin notların korunur.",
                        "The PDF pages will be detached from this note; your strokes and text stay intact."
                    ),
                    style = Small,
                    color = Meta
                )
            },
            confirmButton = {
                TextButton({
                    confirmRemove = false
                    onDismiss()
                    onDetachPdf()
                }) { Text(t("Kaldır", "Remove"), color = Danger) }
            },
            dismissButton = {
                TextButton({ confirmRemove = false }) { Text(t("İptal", "Cancel")) }
            }
        )
    }
}

@Composable
private fun PdfDialogActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (accent) Gold.copy(alpha = 0.16f) else Lift)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                danger -> Danger
                accent -> Gold
                else -> Paper
            },
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = Body.copy(fontSize = 14.sp, fontWeight = if (accent) FontWeight.Bold else FontWeight.Medium),
            color = when {
                danger -> Danger
                accent -> Gold
                else -> Paper
            }
        )
    }
}
