package com.bykyo.sparknote

import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun penColor(tone: Int, light: Boolean): Color = InkPalette.color(tone, light)

private fun DrawScope.render(points: List<Dot>, width: Float, tone: Int, light: Boolean, overrideColor: Color? = null) {
    if (points.isEmpty()) return
    val baseColor = overrideColor ?: penColor(tone, light)
    val type = InkPalette.penType(tone)
    val d = density

    when (type) {
        PenType.HIGHLIGHTER -> {
            val hiColor = baseColor.copy(alpha = if (light) 0.34f else 0.38f)
            val hiWidth = (width * 2.6f).coerceAtLeast(10f) * d
            var a = points.first()
            if (points.size == 1) {
                drawCircle(hiColor, hiWidth / 2f, Offset(a.x * d, a.y * d))
                return
            }
            for (i in 1 until points.size) {
                val b = points[i]
                drawLine(hiColor, Offset(a.x * d, a.y * d), Offset(b.x * d, b.y * d), hiWidth, StrokeCap.Round)
                a = b
            }
        }
        PenType.DASHED -> {
            val path = androidx.compose.ui.graphics.Path()
            path.moveTo(points.first().x * d, points.first().y * d)
            for (i in 1 until points.size) path.lineTo(points[i].x * d, points[i].y * d)
            val wPx = (width * d).coerceAtLeast(1.5f)
            drawPath(
                path = path,
                color = baseColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = wPx,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(wPx * 3.0f, wPx * 2.2f), 0f)
                )
            )
        }
        PenType.NEON -> {
            val halo = baseColor.copy(alpha = if (light) 0.22f else 0.28f)
            val core = if (light) baseColor else Color.White.copy(alpha = 0.88f)
            var a = points.first()
            if (points.size == 1) {
                drawCircle(halo, width * 1.4f * d, Offset(a.x * d, a.y * d))
                drawCircle(core, width * 0.45f * d, Offset(a.x * d, a.y * d))
                return
            }
            for (i in 1 until points.size) {
                val b = points[i]
                val p1 = Offset(a.x * d, a.y * d)
                val p2 = Offset(b.x * d, b.y * d)
                val avgP = (a.pressure + b.pressure) * 0.5f
                drawLine(halo, p1, p2, width * 2.6f * d * avgP, StrokeCap.Round)
                drawLine(baseColor.copy(alpha = 0.55f), p1, p2, width * 1.45f * d * avgP, StrokeCap.Round)
                drawLine(core, p1, p2, width * 0.72f * d * avgP, StrokeCap.Round)
                a = b
            }
        }
        PenType.PENCIL -> {
            var a = points.first()
            if (points.size == 1) {
                drawCircle(baseColor.copy(alpha = 0.72f), width * d * a.pressure * 0.48f, Offset(a.x * d, a.y * d))
                return
            }
            for (i in 1 until points.size) {
                val b = points[i]
                val avgP = (a.pressure + b.pressure) * 0.5f
                val alpha = (0.42f + 0.34f * avgP).coerceIn(0.32f, 0.82f)
                val wPx = width * d * (0.62f + 0.45f * avgP)
                val p1 = Offset(a.x * d, a.y * d)
                val p2 = Offset(b.x * d, b.y * d)
                drawLine(baseColor.copy(alpha = alpha), p1, p2, wPx, StrokeCap.Round)
                // Subtle textured graphite grain pass
                val grainShift = 0.45f * d
                drawLine(
                    baseColor.copy(alpha = alpha * 0.38f),
                    p1 + Offset(grainShift, -grainShift),
                    p2 + Offset(grainShift, -grainShift),
                    wPx * 0.55f,
                    StrokeCap.Round
                )
                a = b
            }
        }
        PenType.FOUNTAIN -> {
            var a = points.first()
            if (points.size == 1) {
                drawCircle(baseColor, width * d * a.pressure * 0.6f, Offset(a.x * d, a.y * d))
                return
            }
            for (i in 1 until points.size) {
                val b = points[i]
                val avgP = (a.pressure + b.pressure) * 0.5f
                val wPx = (width * d * (0.34f + 1.05f * avgP)).coerceAtLeast(1f)
                drawLine(baseColor, Offset(a.x * d, a.y * d), Offset(b.x * d, b.y * d), wPx, StrokeCap.Round)
                a = b
            }
        }
        PenType.BALLPOINT -> {
            var a = points.first()
            if (points.size == 1) {
                drawCircle(baseColor, width * d * a.pressure / 2f, Offset(a.x * d, a.y * d))
                return
            }
            for (i in 1 until points.size) {
                val b = points[i]
                drawLine(
                    baseColor,
                    Offset(a.x * d, a.y * d),
                    Offset(b.x * d, b.y * d),
                    width * d * (a.pressure + b.pressure) / 2f,
                    StrokeCap.Round
                )
                a = b
            }
        }
    }
}

private fun DrawScope.drawPatternRect(
    pattern: Int,
    gridColor: Color,
    minXDp: Float,
    minYDp: Float,
    maxXDp: Float,
    maxYDp: Float
) {
    if (pattern == 0) return
    val stepDp = 24f
    val startY = (floor(minYDp / stepDp) * stepDp).let { if (it < minYDp) it + stepDp else it }
    val startX = (floor(minXDp / stepDp) * stepDp).let { if (it < minXDp) it + stepDp else it }
    val leftPx = minXDp * density
    val rightPx = maxXDp * density
    val topPx = minYDp * density
    val bottomPx = maxYDp * density

    var yDp = startY
    while (yDp <= maxYDp) {
        val yPx = yDp * density
        if (pattern != 3) {
            drawLine(gridColor, Offset(leftPx, yPx), Offset(rightPx, yPx), 1f)
        } else {
            var xDp = startX
            while (xDp <= maxXDp) {
                drawCircle(gridColor, 1.25f * density, Offset(xDp * density, yPx))
                xDp += stepDp
            }
        }
        yDp += stepDp
    }
    if (pattern == 2) {
        var xDp = startX
        while (xDp <= maxXDp) {
            val xPx = xDp * density
            drawLine(gridColor, Offset(xPx, topPx), Offset(xPx, bottomPx), 1f)
            xDp += stepDp
        }
    }
}

private fun DrawScope.drawSearchHighlights(
    matches: List<HandwritingMatch>,
    activeIndex: Int
) {
    if (matches.isEmpty()) return
    for (i in matches.indices) {
        val w = matches[i].word
        val active = i == activeIndex
        val pad = 3f * density
        val left = w.leftDp * density - pad
        val top = w.topDp * density - pad
        val width = ((w.rightDp - w.leftDp) * density + pad * 2f).coerceAtLeast(10f * density)
        val height = ((w.bottomDp - w.topDp) * density + pad * 2f).coerceAtLeast(10f * density)
        val corner = CornerRadius(4f * density, 4f * density)
        drawRoundRect(
            color = Gold.copy(alpha = if (active) 0.42f else 0.22f),
            topLeft = Offset(left, top),
            size = Size(width, height),
            cornerRadius = corner
        )
        drawRoundRect(
            color = if (active) Gold else Gold.copy(alpha = 0.72f),
            topLeft = Offset(left, top),
            size = Size(width, height),
            cornerRadius = corner,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = (if (active) 2f else 1f) * density)
        )
    }
}

internal class PenTools {
    var drawing by mutableStateOf(false)
    var textMode by mutableStateOf(false)
    var lasso by mutableStateOf(false)
    var erasing by mutableStateOf(false)
    var panning by mutableStateOf(false)
    var finger by mutableStateOf(true)
    var infiniteCanvas by mutableStateOf(false)
    var smartShapes by mutableStateOf(false)
    var holdToSnap by mutableStateOf(true)
    var aiShapes by mutableStateOf(false)
    var textFormatOpen by mutableStateOf(false)
    var addTextBoxSignal by mutableIntStateOf(0)
    var selectedTextBoxId by mutableStateOf<Long?>(null)
    var stylusLiftLevel by mutableFloatStateOf(0.20f)
    var stylusTailTrim by mutableStateOf(true)
    var handwritingSearchOpen by mutableStateOf(false)
    var pdfDialogOpen by mutableStateOf(false)
    var pdfImportSignal by mutableIntStateOf(0)
    var activePdf by mutableStateOf<PdfNotebookDoc?>(null)
    var lastSnapLabel by mutableStateOf<String?>(null)
    var lastSnapRawRestore by mutableStateOf<Pair<List<Dot>, Int>?>(null)
    val viewport = CanvasViewportState()

    var tone by mutableIntStateOf(0)
    var penType by mutableStateOf(PenType.BALLPOINT)
    var width by mutableFloatStateOf(2.5f)
    val packedTone: Int get() = InkPalette.packTone(tone, penType)
    private val undo = ArrayDeque<List<Stroke>>()
    private val redo = ArrayDeque<List<Stroke>>()
    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)

    private fun sync() {
        canUndo = undo.isNotEmpty()
        canRedo = redo.isNotEmpty()
    }

    fun edited(previous: List<Stroke>) {
        undo.addLast(previous)
        if (undo.size > 40) undo.removeFirst()
        redo.clear()
        sync()
    }

    fun travel(sheet: Sheet, back: Boolean): Sheet {
        val from = if (back) undo else redo
        val to = if (back) redo else undo
        if (from.isEmpty()) return sheet
        to.addLast(sheet.lines)
        val lines = from.removeLast()
        sync()
        return sheet.copy(lines = lines)
    }

    fun handleStylusAction(
        action: Int,
        sheet: Sheet,
        applySheet: (Sheet) -> Unit,
        toggleDrawing: (Boolean) -> Unit
    ) {
        if (action == 4) {
            toggleDrawing(!drawing)
            return
        }
        if (action == 8) {
            handwritingSearchOpen = !handwritingSearchOpen
            return
        }
        if (!drawing) toggleDrawing(true)
        when (action) {
            0 -> {
                lasso = false
                panning = false
                erasing = !erasing
            }
            1 -> applySheet(travel(sheet, true))
            2 -> tone = (tone + 1) % InkPalette.swatches.size
            3 -> applySheet(travel(sheet, false))
            5 -> {
                erasing = false
                panning = false
                lasso = !lasso
            }
            6 -> {
                erasing = false
                lasso = false
                panning = false
                smartShapes = !smartShapes
            }
            7 -> {
                erasing = false
                lasso = false
                panning = !panning
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Library.WritingSurface(
    note: Note,
    tools: PenTools,
    requester: FocusRequester,
    modifier: Modifier,
    textFormat: NoteTextFormat = NoteTextFormat(),
    bodyFieldValue: TextFieldValue? = null,
    onBodyFieldChange: ((TextFieldValue) -> Unit)? = null,
    text: (String) -> Unit,
    paper: (Sheet) -> Unit
) {
    val sheet = note.sheet
    val current by rememberUpdatedState(sheet)
    val currentNote by rememberUpdatedState(note)
    val saveSheet by rememberUpdatedState(paper)
    val saveText by rememberUpdatedState(text)
    val localDensity = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val host = LocalContext.current as PenActivity

    val scroll = rememberScrollState()
    val across = rememberScrollState()

    var selected by remember(tools.lasso, tools.drawing, tools.panning) { mutableStateOf(emptySet<Long>()) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    val live = remember { mutableStateListOf<Dot>() }
    val liveExtras = remember { mutableStateListOf<List<Dot>>() }
    var remaining by remember { mutableStateOf<List<Stroke>?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hover = remember { mutableStateOf<Offset?>(null) }
    val tilt = remember { mutableFloatStateOf(0f) }
    var widthDp by remember { mutableFloatStateOf(0f) }

    // Floating Text Boxes state
    var textBoxes by remember(note.id) { mutableStateOf<List<FloatingTextBox>>(emptyList()) }
    var newlyCreatedBoxId by remember(note.id) { mutableStateOf<Long?>(null) }
    val readOnlyNote = note.source.startsWith("Peer:") && note.source.contains(" · RO · ")

    fun persistTextBoxes(updated: List<FloatingTextBox>) {
        textBoxes = updated
        FloatingTextBoxStore.save(context, currentNote.id, updated)
    }

    // PDF Notebook state
    var pdfDoc by remember(note.id) { mutableStateOf<PdfNotebookDoc?>(null) }
    var pdfBusy by remember(note.id) { mutableStateOf(false) }
    var pdfRenderTick by remember(note.id) { mutableIntStateOf(0) }

    // Handwriting Search & Recognition state
    var hwQuery by remember(note.id) { mutableStateOf("") }
    var hwIndex by remember(note.id) { mutableStateOf<HandwritingIndex?>(null) }
    var hwScanning by remember(note.id) { mutableStateOf(false) }
    var hwActiveMatch by remember(note.id) { mutableIntStateOf(0) }
    var hwRescanTick by remember(note.id) { mutableIntStateOf(0) }

    val hwMatches = remember(hwIndex, hwQuery, tools.handwritingSearchOpen) {
        if (!tools.handwritingSearchOpen || hwQuery.isBlank()) emptyList()
        else HandwritingMatcher.findMatches(hwIndex?.words.orEmpty(), hwQuery)
    }

    // Load persisted PDF notebook & viewport state for this note
    LaunchedEffect(note.id) {
        val savedView = CanvasViewportPrefs.load(context, note.id)
        if (savedView != null) {
            tools.infiniteCanvas = savedView.infinite
            tools.viewport.scale = savedView.scale
            tools.viewport.offsetX = savedView.offsetX
            tools.viewport.offsetY = savedView.offsetY
        } else {
            tools.infiniteCanvas = false
            tools.viewport.reset()
        }
        val loadedPdf = PdfNotebookStore.load(context, note.id)
        pdfDoc = loadedPdf
        tools.activePdf = loadedPdf
        hwIndex = HandwritingIndexStore.load(context, note.id)
        textBoxes = FloatingTextBoxStore.load(context, note.id)
        tools.selectedTextBoxId = null
    }

    // Save viewport state on note switch / dispose
    DisposableEffect(note.id) {
        onDispose {
            CanvasViewportPrefs.save(context, note.id, tools.infiniteCanvas, tools.viewport)
        }
    }

    // Auto-clear brief shape snap pill
    LaunchedEffect(tools.lastSnapLabel) {
        if (tools.lastSnapLabel != null) {
            delay(3600L)
            tools.lastSnapLabel = null
            tools.lastSnapRawRestore = null
        }
    }

    // Stylus hover tracking
    DisposableEffect(tools.drawing) {
        if (tools.drawing) {
            host.hover = { e ->
                tilt.floatValue = e.getAxisValue(MotionEvent.AXIS_TILT)
                hover.value = when (e.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> Offset(e.x, e.y) - origin
                    else -> null
                }
            }
        }
        onDispose {
            host.hover = null
            hover.value = null
        }
    }

    // PDF Import & Annotated Export launchers
    val pdfImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pdfBusy = true
        scope.launch {
            try {
                val preferredW = if (current.pageWidth >= 280f) current.pageWidth
                else PdfNotebookLayout.DEFAULT_LOGICAL_WIDTH_DP
                val imported = PdfNotebookStore.importFromUri(context, currentNote.id, uri, preferredW)
                tools.textMode=false
                pdfDoc = imported
                tools.activePdf = imported
                tools.infiniteCanvas = false
                saveSheet(current.copy(pageWidth = imported.logicalWidthDp))
                tools.viewport.reset(
                    contentWidthDp = imported.logicalWidthDp,
                    density = localDensity.density,
                    fitWidth = true
                )
                pdfRenderTick++
                toast(t("PDF içe aktarıldı ({0} sayfa)","PDF imported ({0} pages)", imported.pageCount))
            } catch (_: Throwable) {
                toast(t("PDF okunamadı","Could not import PDF"))
            } finally {
                pdfBusy = false
            }
        }
    }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val doc = pdfDoc ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        pdfBusy = true
        scope.launch {
            try {
                val count = PdfNotebookExporter.exportAnnotatedPdf(context, doc, current, uri)
                toast(t("Notlu PDF dışa aktarıldı ({0} sayfa)","Annotated PDF exported ({0} pages)", count))
            } catch (_: Throwable) {
                toast(t("PDF dışa aktarılamadı","Could not export annotated PDF"))
            } finally {
                pdfBusy = false
            }
        }
    }

    LaunchedEffect(tools.pdfImportSignal) {
        if (tools.pdfImportSignal > 0) {
            pdfImportLauncher.launch(arrayOf("application/pdf"))
        }
    }

    // On-device Handwriting OCR trigger when search bar opens or strokes change
    val strokeFingerprint = remember(sheet.lines) { sheet.lines.fingerprint() }
    LaunchedEffect(tools.handwritingSearchOpen, strokeFingerprint, hwRescanTick) {
        if (!tools.handwritingSearchOpen) return@LaunchedEffect
        if (sheet.lines.isEmpty()) {
            hwIndex = HandwritingIndex(note.id, strokeFingerprint, "", emptyList())
            return@LaunchedEffect
        }
        val force = hwRescanTick > 0
        if (!force && hwIndex?.strokeFingerprint == strokeFingerprint) return@LaunchedEffect
        hwScanning = true
        try {
            val result = HandwritingIndexStore.getOrRecognize(
                context = context,
                noteId = note.id,
                strokes = sheet.lines,
                pdfDoc = pdfDoc,
                forceRefresh = force
            )
            hwIndex = result
            if (force && result.words.isEmpty()) {
                toast(t("El yazısı metni bulunamadı","No handwriting text detected"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            toast(t("El yazısı tanıma için Google Play Hizmetleri gerekli","Handwriting recognition requires Google Play services"))
        } finally {
            hwScanning = false
        }
    }

    // An unpainted page shows the app background, so a light theme needs dark ink on it.
    val paperLight = sheet.light || (Themes.current.light && (pdfDoc == null || tools.textMode))
    val effectiveLight = paperLight || (pdfDoc != null && !tools.textMode)
    val foreground = penColor(0, effectiveLight)
    val grid = if (paperLight) Color(0xFFD7DFEB) else Color(0xFF303039)
    val bg = when {
        pdfDoc != null && !tools.textMode -> Color(0xFF141418)
        sheet.light -> Color(0xFFFAFAFC)
        else -> Color.Transparent
    }
    val interactiveCanvas = tools.drawing || (!tools.textMode && (pdfDoc != null || tools.infiniteCanvas))
    val lastY = remember(sheet.lines) { sheet.lines.maxOfOrNull { it.bottom } ?: 0f }

    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .onGloballyPositioned { origin = it.positionInWindow() }
            .onSizeChanged { sz ->
                tools.viewport.viewportWidthPx = sz.width.toFloat()
                tools.viewport.viewportHeightPx = sz.height.toFloat()
                widthDp = sz.width / localDensity.density
            }
    ) {
        val viewportDpH = maxHeight.value
        val viewportDpW = maxWidth.value
        val contentWidthDp = when {
            pdfDoc != null -> pdfDoc!!.logicalWidthDp
            sheet.pageWidth > 0f -> sheet.pageWidth
            else -> viewportDpW.coerceAtLeast(320f)
        }
        val contentHeightDp = when {
            interactiveCanvas && pdfDoc != null -> maxOf(pdfDoc!!.totalHeightDp + 80f, lastY + 120f, viewportDpH)
            !interactiveCanvas && (tools.infiniteCanvas || pdfDoc != null) -> viewportDpH
            else -> maxOf(viewportDpH, lastY + if (tools.drawing) 240f else 48f)
        }

        // Visible PDF pages & current page tracking
        val visibleWorld = tools.viewport.visibleWorldBounds(localDensity.density)
        val pdfZoomBucket = PdfPageRenderer.zoomBucket(tools.viewport.scale)
        val currentPdfPage = remember(pdfDoc, visibleWorld.centerY) {
            pdfDoc?.pageAtY(visibleWorld.centerY) ?: 0
        }
        val visiblePdfRange = remember(pdfDoc, visibleWorld.minY, visibleWorld.maxY) {
            pdfDoc?.let { PdfNotebookLayout.visiblePageIndices(it.layout, visibleWorld.minY, visibleWorld.maxY, bufferPages = 1) }
                ?: IntRange.EMPTY
        }

        // Lazily render visible PDF pages into LRU cache
        LaunchedEffect(pdfDoc, visiblePdfRange.first, visiblePdfRange.last, pdfZoomBucket, interactiveCanvas) {
            if (!interactiveCanvas) return@LaunchedEffect
            val doc = pdfDoc ?: return@LaunchedEffect
            if (visiblePdfRange.isEmpty()) return@LaunchedEffect
            for (idx in visiblePdfRange.sortedByDescending { kotlin.math.abs(it - currentPdfPage) }) {
                if (idx >= doc.pdfPageCount) continue
                val cached = PdfPageRenderer.getBestCached(doc.noteId, idx, pdfZoomBucket)
                if (cached != null && cached.second == pdfZoomBucket) continue
                val bmp = PdfPageRenderer.renderPage(context, doc, idx, localDensity.density, pdfZoomBucket)
                if (bmp != null) pdfRenderTick++
            }
        }

        // Fit PDF width nicely when first loaded and viewport dimensions become known
        LaunchedEffect(pdfDoc?.noteId, pdfDoc?.pdfPageCount, tools.viewport.viewportWidthPx) {
            val doc = pdfDoc ?: return@LaunchedEffect
            if (tools.viewport.viewportWidthPx > 0f && !tools.viewport.isTransformed) {
                tools.viewport.reset(doc.logicalWidthDp, localDensity.density, fitWidth = true)
            }
        }

        // Focus viewport on active handwriting search match
        fun focusMatch(index: Int) {
            val match = hwMatches.getOrNull(index) ?: return
            if (interactiveCanvas) {
                tools.viewport.focusOnBounds(
                    bounds = match.word.bounds,
                    contentWidthDp = contentWidthDp,
                    contentHeightDp = contentHeightDp,
                    density = localDensity.density,
                    infinite = tools.infiniteCanvas
                )
            } else {
                scope.launch {
                    val targetPx = (match.word.topDp * localDensity.density - 120f).roundToInt().coerceAtLeast(0)
                    scroll.animateScrollTo(targetPx)
                }
            }
        }

        LaunchedEffect(hwMatches) {
            hwActiveMatch = 0
            if (hwMatches.isNotEmpty()) {
                focusMatch(0)
            }
        }

        // Add a new floating text box when requested from either toolbar
        LaunchedEffect(tools.addTextBoxSignal) {
            if (tools.addTextBoxSignal > 0 && !readOnlyNote) {
                val placeX: Float
                val placeY: Float
                if (interactiveCanvas) {
                    val vis = tools.viewport.visibleWorldBounds(localDensity.density)
                    placeX = (vis.centerX - 100f).let { if (tools.infiniteCanvas) it else it.coerceAtLeast(12f) }
                    placeY = (vis.centerY - 36f).let { if (tools.infiniteCanvas) it else it.coerceAtLeast(16f) }
                } else {
                    val scrollYDp = scroll.value / localDensity.density
                    val scrollXDp = across.value / localDensity.density
                    placeX = scrollXDp + 24f + ((textBoxes.size % 3) * 18f)
                    placeY = scrollYDp + 72f + ((textBoxes.size % 4) * 26f)
                }
                val newBox = FloatingTextBox(xDp = placeX, yDp = placeY)
                persistTextBoxes(textBoxes + newBox)
                tools.selectedTextBoxId = newBox.id
                newlyCreatedBoxId = newBox.id
            }
        }

        if (!interactiveCanvas) {
            // Classic seamless document text + ink mode
            val pageWidth = contentWidthDp.dp
            val pageHeight = contentHeightDp.dp
            val resolvedStyle = remember(textFormat, foreground) { textFormat.toTextStyle(foreground) }
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .horizontalScroll(across)
                    .verticalScroll(scroll)
            ) {
                Box(
                    Modifier
                        .width(pageWidth)
                        .heightIn(min = pageHeight)
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        drawPatternRect(sheet.pattern, grid, 0f, 0f, size.width / density, size.height / density)
                    }
                    if (bodyFieldValue != null && onBodyFieldChange != null) {
                        BasicTextField(
                            value = bodyFieldValue,
                            onValueChange = {
                                tools.selectedTextBoxId = null
                                onBodyFieldChange(it)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = pageHeight)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .focusRequester(requester),
                            enabled = true,
                            readOnly = readOnlyNote,
                            textStyle = resolvedStyle,
                            visualTransformation = remember(paperLight) { blockStyle(paperLight) },
                            cursorBrush = SolidColor(if (paperLight) SheetInk else Gold),
                            decorationBox = { inner ->
                                if (note.body.isEmpty() && sheet.lines.isEmpty() && textBoxes.isEmpty()) {
                                    Text(
                                        t("Yazmaya başla…","Start writing…"),
                                        color = if (paperLight) Color(0xFF686878) else Meta,
                                        style = resolvedStyle
                                    )
                                }
                                inner()
                            }
                        )
                    } else {
                        BasicTextField(
                            value = note.body,
                            onValueChange = {
                                tools.selectedTextBoxId = null
                                text(it)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = pageHeight)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .focusRequester(requester),
                            enabled = true,
                            readOnly = readOnlyNote,
                            textStyle = resolvedStyle,
                            visualTransformation = remember(paperLight) { blockStyle(paperLight) },
                            cursorBrush = SolidColor(if (paperLight) SheetInk else Gold),
                            decorationBox = { inner ->
                                if (note.body.isEmpty() && sheet.lines.isEmpty() && textBoxes.isEmpty()) {
                                    Text(
                                        t("Yazmaya başla…","Start writing…"),
                                        color = if (paperLight) Color(0xFF686878) else Meta,
                                        style = resolvedStyle
                                    )
                                }
                                inner()
                            }
                        )
                    }
                    Canvas(Modifier.matchParentSize()) {
                        if(pdfDoc==null && !tools.infiniteCanvas) for (line in sheet.lines) {
                            render(line.points, line.width, line.tone, paperLight)
                        }
                        if (tools.handwritingSearchOpen && hwMatches.isNotEmpty()) {
                            drawSearchHighlights(hwMatches, hwActiveMatch)
                        }
                    }
                    for (tbox in textBoxes) {
                        FloatingTextBoxOverlayItem(
                            box = tbox,
                            selected = tools.selectedTextBoxId == tbox.id,
                            readOnly = readOnlyNote,
                            paperLight = paperLight,
                            viewportScale = 1f,
                            viewportOffsetX = 0f,
                            viewportOffsetY = 0f,
                            autoFocus = newlyCreatedBoxId == tbox.id,
                            onSelect = { tools.selectedTextBoxId = tbox.id; newlyCreatedBoxId = null },
                            onUpdate = { updated ->
                                persistTextBoxes(textBoxes.map { if (it.id == updated.id) updated else it })
                            },
                            onDuplicate = {
                                val copy = tbox.copy(
                                    id = java.util.UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE),
                                    xDp = tbox.xDp + 18f,
                                    yDp = tbox.yDp + 24f
                                )
                                persistTextBoxes(textBoxes + copy)
                                tools.selectedTextBoxId = copy.id
                            },
                            onDelete = {
                                persistTextBoxes(textBoxes.filterNot { it.id == tbox.id })
                                if (tools.selectedTextBoxId == tbox.id) tools.selectedTextBoxId = null
                            }
                        )
                    }
                }
            }
        } else {
            // Unified Interactive Infinite Canvas / Multi-Page PDF Annotation Surface
            val resolvedStyle = remember(textFormat, foreground) { textFormat.toTextStyle(foreground) }
            Box(Modifier.fillMaxSize().clipToBounds()) {
                // Non-interactive synced text layer when note has body text alongside ink
                if (note.body.isNotEmpty() && pdfDoc == null) {
                    Box(
                        modifier = Modifier
                            .width(contentWidthDp.dp)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0f)
                                translationX = tools.viewport.offsetX
                                translationY = tools.viewport.offsetY
                                scaleX = tools.viewport.scale
                                scaleY = tools.viewport.scale
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        BasicTextField(
                            value = note.body,
                            onValueChange = {},
                            enabled = false,
                            readOnly = true,
                            textStyle = resolvedStyle,
                            visualTransformation = remember(paperLight) { blockStyle(paperLight) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Main Vector + PDF + Ink + Search Highlights Canvas
                Canvas(Modifier.fillMaxSize()) {
                    // Observe pdfRenderTick to redraw as lazy PDF bitmaps finish rendering
                    if (pdfRenderTick < 0) return@Canvas
                    val vis = tools.viewport.visibleWorldBounds(density)

                    withTransform({
                        translate(left = tools.viewport.offsetX, top = tools.viewport.offsetY)
                        scale(scaleX = tools.viewport.scale, scaleY = tools.viewport.scale, pivot = Offset.Zero)
                    }) {
                        // 1. Background pattern (infinite or page-bounded)
                        val doc = pdfDoc
                        if (doc == null) {
                            if (tools.infiniteCanvas) {
                                drawPatternRect(sheet.pattern, grid, vis.minX - 24f, vis.minY - 24f, vis.maxX + 24f, vis.maxY + 24f)
                            } else {
                                drawPatternRect(sheet.pattern, grid, 0f, 0f, contentWidthDp, contentHeightDp)
                            }
                        } else {
                            // 2. Multi-page PDF pages + extra blank pages
                            for (rect in doc.layout) {
                                if (rect.bottomDp < vis.minY - 40f || rect.topDp > vis.maxY + 40f) continue
                                val pxL = rect.leftDp * density
                                val pxT = rect.topDp * density
                                val pxW = rect.widthDp * density
                                val pxH = rect.heightDp * density

                                // Page card background + subtle border
                                val pageBg = if (!rect.blank || paperLight) Color(0xFFFAFAFC) else Color(0xFF18181D)
                                drawRect(pageBg, Offset(pxL, pxT), Size(pxW, pxH))

                                if (!rect.blank) {
                                    val cached = PdfPageRenderer.getBestCached(doc.noteId, rect.pageIndex, pdfZoomBucket)
                                    if (cached != null && !cached.first.isRecycled) {
                                        drawImage(
                                            image = cached.first.asImageBitmap(),
                                            dstOffset = IntOffset(pxL.roundToInt(), pxT.roundToInt()),
                                            dstSize = IntSize(pxW.roundToInt().coerceAtLeast(1), pxH.roundToInt().coerceAtLeast(1))
                                        )
                                    }
                                } else {
                                    drawPatternRect(
                                        pattern = if (sheet.pattern == 0) 1 else sheet.pattern,
                                        gridColor = if (paperLight) Color(0xFFD7DFEB) else Color(0xFF303039),
                                        minXDp = rect.leftDp,
                                        minYDp = rect.topDp,
                                        maxXDp = rect.rightDp,
                                        maxYDp = rect.bottomDp
                                    )
                                }

                                drawRect(
                                    color = Color(0xFF2C2C35),
                                    topLeft = Offset(pxL, pxT),
                                    size = Size(pxW, pxH),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (1f / tools.viewport.scale.coerceAtLeast(0.5f)) * density)
                                )
                            }
                        }

                        // 3. Committed strokes with viewport frustum culling
                        val strokeList = remaining ?: sheet.lines
                        val padCull = 28f
                        for (line in strokeList) {
                            if (line.points.isEmpty()) continue
                            val isSelected = tools.lasso && line.uid in selected
                            if (!isSelected) {
                                if (line.maxX < vis.minX - padCull || line.minX > vis.maxX + padCull ||
                                    line.maxY < vis.minY - padCull || line.minY > vis.maxY + padCull
                                ) {
                                    continue
                                }
                                render(line.points, line.width, line.tone, effectiveLight)
                            } else {
                                drawContext.canvas.save()
                                val invScale = 1f / tools.viewport.scale.coerceAtLeast(0.01f)
                                drawContext.canvas.translate(shift.x * invScale, shift.y * invScale)
                                render(line.points, line.width + 2f, line.tone, effectiveLight, overrideColor = penColor(2, effectiveLight))
                                drawContext.canvas.restore()
                            }
                        }

                        // 4. Handwriting search match highlights
                        if (tools.handwritingSearchOpen && hwMatches.isNotEmpty()) {
                            drawSearchHighlights(hwMatches, hwActiveMatch)
                        }

                        // 5. Live active stroke or lasso loop (plus optional extra strokes from AI shapes)
                        if (live.isNotEmpty()) {
                            if (tools.lasso) {
                                render(live, 1.5f / tools.viewport.scale.coerceAtLeast(0.5f), 2, effectiveLight)
                            } else {
                                render(live, tools.width, tools.packedTone, effectiveLight)
                                for (extra in liveExtras) {
                                    render(extra, tools.width, tools.packedTone, effectiveLight)
                                }
                            }
                        }
                    }

                    // 6. Stylus hover ring in screen coordinates
                    if (tools.drawing) {
                        val color = penColor(tools.tone, effectiveLight)
                        hover.value?.let { point ->
                            val r = if (tools.erasing) 10.dp.toPx()
                            else maxOf(3f, tools.width * tools.viewport.scale) * density
                            drawCircle(
                                color = color,
                                radius = r,
                                center = point,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
                            )
                        }
                    }
                }

                // Unified Multi-Touch Pan/Zoom + Stylus/Finger Ink + Smart Shapes Gesture Layer
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(
                            tools.drawing,
                            tools.finger,
                            tools.erasing,
                            tools.panning,
                            tools.tone,
                            tools.penType,
                            tools.width,
                            tools.lasso,
                            tools.infiniteCanvas,
                            tools.smartShapes,
                            tools.holdToSnap,
                            tools.aiShapes,
                            tools.stylusLiftLevel,
                            tools.stylusTailTrim,
                            contentWidthDp,
                            contentHeightDp
                        ) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                if (tools.selectedTextBoxId != null) tools.selectedTextBoxId = null
                                val isStylus = firstDown.type == PointerType.Stylus || firstDown.type == PointerType.Eraser
                                val canDraw = tools.drawing && !tools.panning && (isStylus || tools.finger)

                                // Direct pan/zoom path (e.g. hand tool, pen-only finger pan, or reading PDF)
                                if (!canDraw) {
                                    firstDown.consume()
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = false)
                                        if (zoom != 1f || pan != Offset.Zero) {
                                            tools.viewport.applyGesture(
                                                centroidPx = if (centroid == Offset.Unspecified) firstDown.position else centroid,
                                                panPx = pan,
                                                zoomFactor = zoom,
                                                contentWidthDp = contentWidthDp,
                                                contentHeightDp = contentHeightDp,
                                                density = localDensity.density,
                                                infinite = tools.infiniteCanvas
                                            )
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                    return@awaitEachGesture
                                }

                                // Drawing / Erasing / Lasso path with automatic 2-finger pinch-zoom handoff
                                firstDown.consume()
                                val erase = tools.erasing || firstDown.type == PointerType.Eraser
                                val start = current
                                val selecting = tools.lasso && !erase
                                val moving = selecting && selected.isNotEmpty()
                                var snappedBaseStrokes: List<List<Dot>>? = null
                                var snappedOriginalRaw: List<Dot>? = null
                                var snapPivot = Offset.Zero
                                var snapAnchorDist = 1f
                                var snapAnchorAngle = 0f
                                var snapAnchorWorld = Offset.Zero
                                var holdJob: Job? = null
                                var gestureActive = true
                                var holdAnchor = Offset.Zero
                                var travelPx = 0f
                                var lastScreenPos = firstDown.position
                                val splitCommitted = mutableListOf<Stroke>()
                                var liftedMidGesture = false
                                val activeTone = tools.packedTone

                                fun toWorld(pos: Offset): Offset {
                                    val w = tools.viewport.screenToWorld(pos, localDensity.density)
                                    return if (tools.infiniteCanvas) w
                                    else Offset(w.x.coerceIn(0f, contentWidthDp), w.y.coerceAtLeast(0f))
                                }

                                fun applyRecognizedHold(strokes: List<List<Dot>>, rawSnapshot: List<Dot>, label: String, anchorWorld: Offset) {
                                    if (strokes.isEmpty() || strokes.first().isEmpty()) return
                                    snappedBaseStrokes = strokes
                                    snappedOriginalRaw = rawSnapshot
                                    val allDots = strokes.flatten()
                                    val minX = allDots.minOf { it.x }
                                    val maxX = allDots.maxOf { it.x }
                                    val minY = allDots.minOf { it.y }
                                    val maxY = allDots.maxOf { it.y }
                                    snapPivot = Offset((minX + maxX) * 0.5f, (minY + maxY) * 0.5f)
                                    snapAnchorWorld = anchorWorld
                                    snapAnchorDist = hypot(anchorWorld.x - snapPivot.x, anchorWorld.y - snapPivot.y).coerceAtLeast(12f)
                                    snapAnchorAngle = atan2(anchorWorld.y - snapPivot.y, anchorWorld.x - snapPivot.x)
                                    live.clear()
                                    live.addAll(strokes.first())
                                    liveExtras.clear()
                                    if (strokes.size > 1) liveExtras.addAll(strokes.drop(1))
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    tools.lastSnapLabel = label
                                }

                                fun scheduleHoldSnap(worldPos: Offset) {
                                    if (erase || selecting || (!tools.holdToSnap && !tools.aiShapes) || snappedBaseStrokes != null) return
                                    val moveThreshold = 4.5f / tools.viewport.scale.coerceAtLeast(0.5f)
                                    if (live.size <= 1 || hypot(worldPos.x - holdAnchor.x, worldPos.y - holdAnchor.y) > moveThreshold) {
                                        holdAnchor = worldPos
                                        holdJob?.cancel()
                                        holdJob = scope.launch {
                                            delay(440L)
                                            if (!gestureActive || snappedBaseStrokes != null || live.size < 6) return@launch
                                            val rawSnapshot = live.toList()
                                            if (tools.aiShapes) {
                                                val aiRec = AiShapeRecognizer.recognize(rawSnapshot)
                                                if (aiRec != null) {
                                                    applyRecognizedHold(
                                                        strokes = aiRec.strokes,
                                                        rawSnapshot = rawSnapshot,
                                                        label = "AI · ${tx(aiRec.labelTr, aiRec.labelEn)}",
                                                        anchorWorld = holdAnchor
                                                    )
                                                }
                                            } else if (tools.holdToSnap) {
                                                val recognized = SmartShapeRecognizer.recognize(rawSnapshot)
                                                if (recognized != null) {
                                                    applyRecognizedHold(
                                                        strokes = listOf(recognized.points),
                                                        rawSnapshot = rawSnapshot,
                                                        label = tx(recognized.kind.tr, recognized.kind.en),
                                                        anchorWorld = holdAnchor
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                fun addSample(screenPos: Offset, pressure: Float) {
                                    travelPx += hypot(screenPos.x - lastScreenPos.x, screenPos.y - lastScreenPos.y)
                                    lastScreenPos = screenPos
                                    val world = toWorld(screenPos)
                                    if (moving) {
                                        shift = screenPos - firstDown.position
                                    } else if (erase) {
                                        val before = remaining ?: start.lines
                                        val eraserRadiusDp = 10f / tools.viewport.scale.coerceAtLeast(0.45f)
                                        val after = before.filterNot { it.touches(world.x, world.y, eraserRadiusDp) }
                                        if (after.size != before.size) remaining = after
                                    } else if (snappedBaseStrokes != null) {
                                        val dragFromAnchor = hypot(world.x - snapAnchorWorld.x, world.y - snapAnchorWorld.y)
                                        if (dragFromAnchor > 7f / tools.viewport.scale.coerceAtLeast(0.5f)) {
                                            val curDist = hypot(world.x - snapPivot.x, world.y - snapPivot.y).coerceAtLeast(8f)
                                            val curAngle = atan2(world.y - snapPivot.y, world.x - snapPivot.x)
                                            val scaleFactor = (curDist / snapAnchorDist).coerceIn(0.35f, 3.0f)
                                            val deltaAngle = curAngle - snapAnchorAngle
                                            val base = snappedBaseStrokes!!
                                            val transformedList = base.map { pts ->
                                                transformShapePoints(pts, snapPivot.x, snapPivot.y, scaleFactor, deltaAngle)
                                            }
                                            live.clear()
                                            live.addAll(transformedList.first())
                                            liveExtras.clear()
                                            if (transformedList.size > 1) liveExtras.addAll(transformedList.drop(1))
                                        }
                                    } else {
                                        if (isStylus && !selecting && StylusDistanceConfig.shouldBreakContact(
                                                pressure = pressure,
                                                distance = host.lastStylusDistance,
                                                level = tools.stylusLiftLevel
                                            )
                                        ) {
                                            if (!liftedMidGesture && live.size >= 2) {
                                                val finishedSub = if (tools.stylusTailTrim) {
                                                    trimStylusLiftTail(live.toList(), tools.stylusLiftLevel)
                                                } else live.toList()
                                                if (finishedSub.isNotEmpty()) {
                                                    splitCommitted.add(Stroke(finishedSub, activeTone, tools.width))
                                                    remaining = (remaining ?: start.lines) + splitCommitted.last()
                                                }
                                                live.clear()
                                                holdJob?.cancel()
                                            }
                                            liftedMidGesture = true
                                            return
                                        }
                                        liftedMidGesture = false
                                        val minStep = 0.25f / tools.viewport.scale.coerceAtLeast(0.5f)
                                        val prev = live.lastOrNull()
                                        if (prev == null || abs(prev.x - world.x) + abs(prev.y - world.y) > minStep) {
                                            live.add(
                                                Dot(
                                                    world.x,
                                                    world.y,
                                                    if (isStylus) (.45f + pressure + .22f * tilt.floatValue).coerceIn(.45f, 1.95f) else 1f
                                                )
                                            )
                                        }
                                        scheduleHoldSnap(world)
                                    }
                                }

                                try {
                                    addSample(firstDown.position, firstDown.pressure)
                                    var finished = false
                                    var transformed = false

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressedPointers = event.changes.filter { it.pressed }

                                        // Seamless transition to 2-finger pinch-zoom / pan if non-stylus multi-touch starts
                                        if (!isStylus && pressedPointers.size >= 2 && travelPx < 36f) {
                                            holdJob?.cancel()
                                            gestureActive = false
                                            live.clear()
                                            liveExtras.clear()
                                            remaining = null
                                            shift = Offset.Zero
                                            snappedBaseStrokes = null
                                            transformed = true
                                            // Continue tracking multi-touch pan & zoom until all fingers lift
                                            while (true) {
                                                val ev = if (transformed) {
                                                    transformed = false
                                                    event
                                                } else {
                                                    awaitPointerEvent()
                                                }
                                                val active = ev.changes.filter { it.pressed }
                                                if (active.isEmpty()) break
                                                val zoom = ev.calculateZoom()
                                                val pan = ev.calculatePan()
                                                val centroid = ev.calculateCentroid(useCurrent = false)
                                                if (zoom != 1f || pan != Offset.Zero) {
                                                    tools.viewport.applyGesture(
                                                        centroidPx = if (centroid == Offset.Unspecified) firstDown.position else centroid,
                                                        panPx = pan,
                                                        zoomFactor = zoom,
                                                        contentWidthDp = contentWidthDp,
                                                        contentHeightDp = contentHeightDp,
                                                        density = localDensity.density,
                                                        infinite = tools.infiniteCanvas
                                                    )
                                                }
                                                ev.changes.forEach { it.consume() }
                                            }
                                            break
                                        }

                                        val p = event.changes.firstOrNull { it.id == firstDown.id } ?: break
                                        if (p.isConsumed) break
                                        for (sample in p.historical) addSample(sample.position, p.pressure)
                                        addSample(p.position, p.pressure)
                                        p.consume()
                                        if (!p.pressed) {
                                            finished = true
                                            break
                                        }
                                    }

                                    gestureActive = false
                                    holdJob?.cancel()

                                    if (finished && moving) {
                                        val dxDp = shift.x / (localDensity.density * tools.viewport.scale)
                                        val dyDp = shift.y / (localDensity.density * tools.viewport.scale)
                                        val moved = start.lines.map { line ->
                                            if (line.uid !in selected) line else Stroke(
                                                line.points.map { pt ->
                                                    val nx = pt.x + dxDp
                                                    val ny = pt.y + dyDp
                                                    if (tools.infiniteCanvas) pt.copy(x = nx, y = ny)
                                                    else pt.copy(x = nx.coerceIn(0f, contentWidthDp), y = ny.coerceAtLeast(0f))
                                                },
                                                line.tone,
                                                line.width
                                            )
                                        }
                                        tools.edited(start.lines)
                                        saveSheet(start.copy(lines = moved))
                                        selected = emptySet()
                                    } else if (finished && selecting) {
                                        val area = live.toList()
                                        selected = start.lines
                                            .filter { line -> line.points.any { insideLasso(it, area) } }
                                            .map { it.uid }
                                            .toSet()
                                    } else if (finished && (!erase || remaining != null)) {
                                        val baseLines = if (erase && remaining != null) remaining!! else start.lines + splitCommitted
                                        val lines = if (erase) {
                                            baseLines
                                        } else {
                                            val rawUntrimmed = live.toList()
                                            val raw = if (isStylus && tools.stylusTailTrim && snappedBaseStrokes == null) {
                                                trimStylusLiftTail(rawUntrimmed, tools.stylusLiftLevel)
                                            } else rawUntrimmed

                                            val finalStrokes: List<Stroke> = when {
                                                snappedBaseStrokes != null -> {
                                                    val allGroups = buildList {
                                                        if (live.isNotEmpty()) add(live.toList())
                                                        addAll(liveExtras)
                                                    }
                                                    snappedOriginalRaw?.let { orig ->
                                                        tools.lastSnapRawRestore = orig to allGroups.size
                                                    }
                                                    allGroups.map { pts -> Stroke(pts, activeTone, tools.width) }
                                                }
                                                tools.aiShapes && raw.size >= 6 -> {
                                                    val aiRec = AiShapeRecognizer.recognize(raw)
                                                    if (aiRec != null && aiRec.strokes.isNotEmpty()) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        tools.lastSnapLabel = "AI · ${tx(aiRec.labelTr, aiRec.labelEn)}"
                                                        tools.lastSnapRawRestore = raw to aiRec.strokes.size
                                                        aiRec.strokes.map { pts -> Stroke(pts, activeTone, tools.width) }
                                                    } else if (raw.isEmpty()) emptyList()
                                                    else listOf(Stroke(raw, activeTone, tools.width))
                                                }
                                                tools.smartShapes && raw.size >= 4 -> {
                                                    val rec = SmartShapeRecognizer.recognize(raw)
                                                    if (rec != null) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        tools.lastSnapLabel = tx(rec.kind.tr, rec.kind.en)
                                                        tools.lastSnapRawRestore = raw to 1
                                                        listOf(Stroke(rec.points, activeTone, tools.width))
                                                    } else if (raw.isEmpty()) emptyList()
                                                    else listOf(Stroke(raw, activeTone, tools.width))
                                                }
                                                else -> if (raw.isEmpty()) emptyList() else listOf(Stroke(raw, activeTone, tools.width))
                                            }
                                            baseLines + finalStrokes
                                        }
                                        if (lines != start.lines) {
                                            tools.edited(start.lines)
                                            val savedWidth = if (start.pageWidth > 0f) start.pageWidth else contentWidthDp
                                            saveSheet(start.copy(pageWidth = savedWidth, lines = lines))
                                        }
                                    }
                                } finally {
                                    gestureActive = false
                                    holdJob?.cancel()
                                    shift = Offset.Zero
                                    live.clear()
                                    liveExtras.clear()
                                    remaining = null
                                }
                            }
                        }
                )

                // Floating text boxes rendered over the interactive canvas
                for (tbox in textBoxes) {
                    FloatingTextBoxOverlayItem(
                        box = tbox,
                        selected = tools.selectedTextBoxId == tbox.id,
                        readOnly = readOnlyNote,
                        paperLight = effectiveLight,
                        viewportScale = tools.viewport.scale,
                        viewportOffsetX = tools.viewport.offsetX,
                        viewportOffsetY = tools.viewport.offsetY,
                        autoFocus = newlyCreatedBoxId == tbox.id,
                        onSelect = { tools.selectedTextBoxId = tbox.id; newlyCreatedBoxId = null },
                        onUpdate = { updated ->
                            persistTextBoxes(textBoxes.map { if (it.id == updated.id) updated else it })
                        },
                        onDuplicate = {
                            val copy = tbox.copy(
                                id = java.util.UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE),
                                xDp = tbox.xDp + 18f,
                                yDp = tbox.yDp + 24f
                            )
                            persistTextBoxes(textBoxes + copy)
                            tools.selectedTextBoxId = copy.id
                        },
                        onDelete = {
                            persistTextBoxes(textBoxes.filterNot { it.id == tbox.id })
                            if (tools.selectedTextBoxId == tbox.id) tools.selectedTextBoxId = null
                        }
                    )
                }
            }
        }

        // Top Overlay: Handwriting Search Bar + Smart Shape Snap Chip
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (tools.handwritingSearchOpen) {
                HandwritingSearchBar(
                    query = hwQuery,
                    onQueryChange = { hwQuery = it },
                    scanning = hwScanning,
                    matches = hwMatches,
                    activeMatchIndex = hwActiveMatch,
                    recognizedText = hwIndex?.fullText.orEmpty(),
                    onPrevMatch = {
                        if (hwMatches.isNotEmpty()) {
                            hwActiveMatch = (hwActiveMatch - 1 + hwMatches.size) % hwMatches.size
                            focusMatch(hwActiveMatch)
                        }
                    },
                    onNextMatch = {
                        if (hwMatches.isNotEmpty()) {
                            hwActiveMatch = (hwActiveMatch + 1) % hwMatches.size
                            focusMatch(hwActiveMatch)
                        }
                    },
                    onRescan = { hwRescanTick++ },
                    onInsertToNote = { recognized ->
                        val existing = currentNote.body
                        val combined = if (existing.isBlank()) recognized else "$existing\n$recognized"
                        saveText(combined)
                    },
                    onClose = {
                        tools.handwritingSearchOpen = false
                        hwQuery = ""
                    }
                )
            }

            tools.lastSnapLabel?.let { shapeName ->
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(CircleShape)
                        .background(CardBg.copy(alpha = 0.95f))
                        .border(1.dp, Gold.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Gold, modifier = Modifier.size(14.dp))
                    Text(shapeName, style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
                    tools.lastSnapRawRestore?.let { (rawDots, addedCount) ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Lift)
                                .clickable {
                                    if (current.lines.size >= addedCount) {
                                        val base = current.lines.dropLast(addedCount)
                                        val restoredTone = current.lines.lastOrNull()?.tone ?: tools.packedTone
                                        val restoredW = current.lines.lastOrNull()?.width ?: tools.width
                                        tools.edited(current.lines)
                                        saveSheet(current.copy(lines = base + Stroke(rawDots, restoredTone, restoredW)))
                                    }
                                    tools.lastSnapLabel = null
                                    tools.lastSnapRawRestore = null
                                }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(t("Orijinal", "Keep raw"), style = Small, color = Paper)
                        }
                    }
                }
            }
        }

        // Bottom-Left Overlay: Multi-Page PDF Navigator Bar
        if(interactiveCanvas) pdfDoc?.let { doc ->
            PdfPageNavigatorBar(
                doc = doc,
                currentPage = currentPdfPage,
                onJumpToPage = { pageIdx ->
                    val rect = doc.layout.getOrNull(pageIdx) ?: return@PdfPageNavigatorBar
                    tools.viewport.scrollToWorldY(
                        worldY = rect.topDp,
                        contentWidthDp = contentWidthDp,
                        contentHeightDp = contentHeightDp,
                        density = localDensity.density,
                        infinite = tools.infiniteCanvas
                    )
                },
                onOpenMenu = { tools.pdfDialogOpen = true },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )
        }

        // Bottom-Right Overlay: Infinite Canvas Zoom HUD
        if (interactiveCanvas && (tools.infiniteCanvas || tools.viewport.isTransformed || pdfDoc != null)) {
            CanvasZoomHud(
                scale = tools.viewport.scale,
                infinite = tools.infiniteCanvas,
                onZoomOut = {
                    tools.viewport.zoomBy(
                        factor = 0.8f,
                        contentWidthDp = contentWidthDp,
                        contentHeightDp = contentHeightDp,
                        density = localDensity.density,
                        infinite = tools.infiniteCanvas
                    )
                },
                onReset = {
                    tools.viewport.reset(
                        contentWidthDp = contentWidthDp,
                        density = localDensity.density,
                        fitWidth = pdfDoc != null
                    )
                },
                onZoomIn = {
                    tools.viewport.zoomBy(
                        factor = 1.25f,
                        contentWidthDp = contentWidthDp,
                        contentHeightDp = contentHeightDp,
                        density = localDensity.density,
                        infinite = tools.infiniteCanvas
                    )
                },
                onFit = {
                    val targetBounds = when {
                        sheet.lines.isNotEmpty() -> sheet.contentBounds()
                        pdfDoc != null -> pdfDoc!!.layout.firstOrNull()?.let {
                            InkBounds(it.leftDp, it.topDp, it.rightDp, it.bottomDp)
                        }
                        else -> null
                    }
                    tools.viewport.fitToContent(targetBounds, localDensity.density)
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }

        if (pdfBusy) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardBg.copy(alpha = 0.95f))
                    .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Gold, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(t("PDF işleniyor…","Processing PDF…"), style = Small, color = Paper)
                }
            }
        }
    }

    // PDF Notebook Management Dialog
    if (tools.pdfDialogOpen) {
        PdfNotebookDialog(
            doc = pdfDoc,
            busy = pdfBusy,
            onDismiss = { tools.pdfDialogOpen = false },
            onImportPdf = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
            onAddBlankPage = {
                val doc = pdfDoc ?: return@PdfNotebookDialog
                scope.launch {
                    val updated = PdfNotebookStore.addBlankPage(context, doc)
                    pdfDoc = updated
                    saveSheet(current.copy())
                    tools.activePdf = updated
                    val newRect = updated.layout.lastOrNull()
                    if (newRect != null) {
                        tools.viewport.scrollToWorldY(
                            worldY = newRect.topDp,
                            contentWidthDp = updated.logicalWidthDp,
                            contentHeightDp = updated.totalHeightDp + 80f,
                            density = localDensity.density,
                            infinite = tools.infiniteCanvas
                        )
                    }
                    toast(t("Boş sayfa eklendi ({0}. sayfa)","Blank page added (page {0})", updated.pageCount))
                }
            },
            onExportAnnotated = {
                val doc = pdfDoc ?: return@PdfNotebookDialog
                val base = doc.displayName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "SparkNote" }
                pdfExportLauncher.launch("${base}_notlu.pdf")
            },
            onDetachPdf = {
                scope.launch {
                    PdfNotebookStore.detachPdf(context, currentNote.id)
                    pdfDoc = null
                    saveSheet(current.copy())
                    tools.activePdf = null
                    tools.viewport.reset()
                    toast(t("PDF arka planı kaldırıldı","PDF background removed"))
                }
            }
        )
    }
}

@Composable
internal fun Library.PenControls(
    tools: PenTools,
    sheet: Sheet,
    update: (Sheet) -> Unit
) {
    var palette by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf(false) }
    var shapeMenu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val penActive = !tools.erasing && !tools.lasso && !tools.panning
    val selected = if (penActive) Gold else Paper

    Box {
        Action(Icons.Rounded.Edit, t("Kalem, renk ve kalınlık", "Pen, color & width"), selected) {
            if (!penActive) {
                tools.erasing = false
                tools.lasso = false
                tools.panning = false
            } else {
                palette = true
            }
        }
        DropdownMenu(palette, { palette = false }) {
            Column(
                Modifier
                    .widthIn(min = 276.dp, max = 316.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(t("Kalem türü", "Pen type"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PenType.entries.forEach { pt ->
                        val active = tools.penType == pt
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (active) Gold else Lift)
                                .border(1.dp, if (active) Gold else Line, CircleShape)
                                .clickable { tools.penType = pt }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                tx(pt.tr, pt.en),
                                style = Small.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                color = if (active) OnGold else Paper
                            )
                        }
                    }
                }

                Text(t("Renk", "Color"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InkPalette.swatches.chunked(5).forEach { rowSwatches ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            rowSwatches.forEach { sw ->
                                val isSel = tools.tone == sw.index
                                val swatchColor = Color(sw.darkPaperArgb)
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (isSel) Gold.copy(alpha = 0.22f) else Color.Transparent)
                                        .clickable { tools.tone = sw.index },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        Modifier
                                            .size(if (isSel) 26.dp else 22.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor)
                                            .border(
                                                width = if (isSel) 2.5.dp else 1.dp,
                                                color = if (isSel) Gold else Line,
                                                shape = CircleShape
                                            )
                                    )
                                }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Kalınlık", "Thickness"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold, modifier = Modifier.weight(1f))
                    Text("${String.format(java.util.Locale.US, "%.1f", tools.width)} dp", style = Small, color = Meta)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(1.2f, 2.5f, 4.5f, 8.0f, 13.0f).forEach { w ->
                        val active = abs(tools.width - w) < 0.35f
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (active) Gold.copy(alpha = 0.20f) else Lift)
                                .border(1.dp, if (active) Gold else Line, CircleShape)
                                .clickable { tools.width = w },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size((w.coerceIn(1.2f, 13f) * 1.45f + 2f).dp.coerceAtMost(22.dp))
                                    .clip(CircleShape)
                                    .background(if (active) Gold else Paper)
                            )
                        }
                    }
                }
                Slider(
                    value = tools.width,
                    onValueChange = { tools.width = it },
                    valueRange = 0.8f..18f,
                    colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = Line)
                )

                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sheet.light) Color(0xFFFAFAFC) else Ink)
                        .border(1.dp, Line, RoundedCornerShape(10.dp))
                ) {
                    val samplePts = List(28) { idx ->
                        val tVal = idx / 27f
                        val xDp = (14f + tVal * ((size.width / density) - 28f))
                        val yDp = (size.height / density) * 0.5f + kotlin.math.sin(tVal * kotlin.math.PI * 2.0).toFloat() * 5.5f
                        val p = 0.65f + 0.55f * kotlin.math.sin(tVal * kotlin.math.PI).toFloat()
                        Dot(xDp, yDp, p)
                    }
                    render(samplePts, tools.width.coerceAtMost(10f), tools.packedTone, sheet.light)
                }

                HorizontalDivider(color = Line)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Kalem kalkış mesafesi", "Stylus lift distance"), style = Small.copy(fontWeight = FontWeight.Bold), color = Paper, modifier = Modifier.weight(1f))
                    Text("${(tools.stylusLiftLevel * 100).roundToInt()}%", style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
                }
                Slider(
                    value = tools.stylusLiftLevel,
                    onValueChange = {
                        tools.stylusLiftLevel = it
                        StylusDistanceConfig.setLiftLevel(settings, it)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = Line)
                )
            }
        }
    }

    // Smart Shapes (Hold-to-Snap & Auto-Snap) menu
    Box {
        Action(
            Icons.Rounded.AutoAwesome,
            t("Şekil algılama", "Shape recognition"),
            if (tools.smartShapes || tools.holdToSnap) Gold else Paper
        ) {
            shapeMenu = true
        }
        DropdownMenu(shapeMenu, { shapeMenu = false }) {
            DropdownMenuItem(
                text = { Text(t("Basılı tutunca şekli düzelt", "Hold to snap shape")) },
                onClick = {
                    tools.holdToSnap = !tools.holdToSnap
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    toast(
                        if (tools.holdToSnap) t("Basılı tutunca şekil düzeltme açık", "Hold-to-snap on")
                        else t("Basılı tutunca şekil düzeltme kapalı", "Hold-to-snap off")
                    )
                },
                trailingIcon = { Switch(tools.holdToSnap, null) }
            )
            DropdownMenuItem(
                text = { Text(t("Bırakınca otomatik düzelt", "Auto-snap on lift")) },
                onClick = {
                    tools.smartShapes = !tools.smartShapes
                    if (tools.smartShapes) {
                        tools.erasing = false
                        tools.lasso = false
                        tools.panning = false
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    toast(
                        if (tools.smartShapes) t("Otomatik şekil düzeltme açık", "Auto-snap shapes on")
                        else t("Otomatik şekil düzeltme kapalı", "Auto-snap shapes off")
                    )
                },
                trailingIcon = { Switch(tools.smartShapes, null) }
            )
            HorizontalDivider(color = Line)
            DropdownMenuItem(
                text = {
                    Column {
                        Text(t("AI Şekil Algılama", "AI Shape Beautify"), color = Gold, fontWeight = FontWeight.Bold)
                        Text(t("Bulut, kalp, yıldız, balon, ok…", "Cloud, heart, star, bubble, arrow…"), style = Small, color = Meta)
                    }
                },
                onClick = {
                    tools.aiShapes = !tools.aiShapes
                    if (tools.aiShapes) {
                        tools.erasing = false
                        tools.lasso = false
                        tools.panning = false
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    toast(
                        if (tools.aiShapes) t("AI şekil algılama açık (bulut, kalp, yıldız…)", "AI shape beautify on (cloud, heart, star…)")
                        else t("AI şekil algılama kapalı", "AI shape beautify off")
                    )
                },
                trailingIcon = { Switch(tools.aiShapes, null) }
            )
        }
    }

    // Direct 1-tap AI Shape toggle right in the drawing toolbar
    Action(
        Icons.Rounded.AutoFixHigh,
        t("AI şekil düzeltme (bulut, kalp, yıldız…)", "AI shape beautify (cloud, heart, star…)"),
        if (tools.aiShapes) Gold else Paper
    ) {
        tools.aiShapes = !tools.aiShapes
        if (tools.aiShapes) {
            tools.erasing = false
            tools.lasso = false
            tools.panning = false
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        toast(
            if (tools.aiShapes) t("AI şekil algılama açık · Bulut, kalp, yıldız çiz", "AI shape beautify on · Draw cloud, heart, star")
            else t("AI şekil algılama kapalı", "AI shape beautify off")
        )
    }

    // Add free-placed floating text box right on the drawing canvas
    Action(
        Icons.Rounded.TextFields,
        t("Ekstra metin kutusu ekle", "Add floating text box"),
        Paper
    ) {
        tools.addTextBoxSignal++
    }

    Action(
        Icons.Rounded.AutoFixOff,
        t("Çizgiyi sil","Stroke eraser"),
        if (tools.erasing) Gold else Paper
    ) {
        tools.lasso = false
        tools.panning = false
        tools.erasing = !tools.erasing
    }

    Action(
        Icons.Rounded.Gesture,
        t("Kement","Lasso"),
        if (tools.lasso) Gold else Paper
    ) {
        tools.erasing = false
        tools.panning = false
        tools.lasso = !tools.lasso
        if (tools.lasso) toast(t("Çevresini çiz, sonra sürükle","Circle strokes, then drag"))
    }

    Action(
        Icons.Rounded.PanTool,
        t("Kaydır ve yakınlaştır","Pan & zoom"),
        if (tools.panning) Gold else Paper
    ) {
        tools.erasing = false
        tools.lasso = false
        tools.panning = !tools.panning
        if (tools.panning) toast(t("Sürükle veya iki parmakla yakınlaştır","Drag to pan or pinch to zoom"))
    }

    Action(
        Icons.Rounded.AllInclusive,
        t("Sonsuz tuval","Infinite canvas"),
        if (tools.infiniteCanvas) Gold else Paper
    ) {
        tools.infiniteCanvas = !tools.infiniteCanvas
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        toast(
            if (tools.infiniteCanvas) t("Sonsuz tuval açık (iki parmakla yakınlaştır)","Infinite canvas on (pinch to zoom)")
            else t("Sayfa modu","Page mode")
        )
    }

    Action(
        Icons.Rounded.PictureAsPdf,
        t("PDF defter","PDF notebook"),
        if (tools.activePdf != null) Gold else Paper
    ) {
        tools.pdfDialogOpen = true
    }

    Action(
        Icons.Rounded.Search,
        t("El yazısı ara","Search handwriting"),
        if (tools.handwritingSearchOpen) Gold else Paper
    ) {
        tools.handwritingSearchOpen = !tools.handwritingSearchOpen
    }

    Action(Icons.Rounded.Undo, t("Geri al","Undo"), if (tools.canUndo) Paper else Meta) {
        if (tools.canUndo) update(tools.travel(sheet, true))
    }
    Action(Icons.Rounded.Redo, t("Yinele","Redo"), if (tools.canRedo) Paper else Meta) {
        if (tools.canRedo) update(tools.travel(sheet, false))
    }

    Box {
        Action(
            Icons.Rounded.GridOn,
            t("Kâğıt","Paper"),
            if (sheet.light || sheet.pattern != 0) Gold else Paper
        ) { paper = true }
        DropdownMenu(paper, { paper = false }) {
            DropdownMenuItem(
                { Text(t("Beyaz kâğıt","White paper")) },
                { update(sheet.copy(light = !sheet.light)) },
                trailingIcon = { Switch(sheet.light, null) }
            )
            HorizontalDivider(color = Line)
            listOf(
                t("Düz","Plain"),
                t("Çizgili","Ruled"),
                t("Kareli","Grid"),
                t("Noktalı","Dotted")
            ).forEachIndexed { i, name ->
                DropdownMenuItem(
                    { Text(name) },
                    { update(sheet.copy(pattern = i)); paper = false },
                    trailingIcon = { if (sheet.pattern == i) Icon(Icons.Rounded.Check, null, tint = Gold) }
                )
            }
        }
    }

    Action(
        Icons.Rounded.TouchApp,
        t("Parmakla çiz","Draw with finger"),
        if (tools.finger) Gold else Meta
    ) {
        tools.finger = !tools.finger
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        toast(
            if (tools.finger) t("Parmak ve kalemle çiz","Draw with finger or pen")
            else t("Kalemle çiz, parmakla kaydır","Draw with pen, scroll with finger")
        )
    }
}

/**
 * Optional quick-access buttons for Editor.kt when tools.drawing == false
 * (so users can import a PDF notebook or search handwriting before toggling Draw mode).
 */
@Composable
internal fun Library.CanvasQuickTools(tools: PenTools) {
    Action(
        Icons.Rounded.PictureAsPdf,
        t("PDF defter","PDF notebook"),
        if (tools.activePdf != null) Gold else Paper
    ) {
        tools.pdfDialogOpen = true
    }
    Action(
        Icons.Rounded.Search,
        t("El yazısı ara","Search handwriting"),
        if (tools.handwritingSearchOpen) Gold else Paper
    ) {
        tools.handwritingSearchOpen = !tools.handwritingSearchOpen
    }
}
