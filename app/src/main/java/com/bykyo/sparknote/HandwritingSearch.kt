package com.bykyo.sparknote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class HandwritingWord(
    val text: String,
    val leftDp: Float,
    val topDp: Float,
    val rightDp: Float,
    val bottomDp: Float,
    val pageIndex: Int = 0
) {
    val bounds: InkBounds get() = InkBounds(leftDp, topDp, rightDp, bottomDp)
}

internal data class HandwritingIndex(
    val noteId: Long,
    val strokeFingerprint: Long,
    val fullText: String,
    val words: List<HandwritingWord>,
    val updatedAt: Long = System.currentTimeMillis()
)

internal data class HandwritingMatch(
    val word: HandwritingWord,
    val wordIndex: Int
)

internal object HandwritingMatcher {
    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val trimPunct = Regex("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$")

    fun normalizeTr(raw: String): String =
        raw.lowercase(trLocale).replace(trimPunct, "")

    fun foldAscii(raw: String): String {
        val lower = normalizeTr(raw)
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            sb.append(
                when (ch) {
                    'ç' -> 'c'
                    'ğ' -> 'g'
                    'ı', 'i', '\u0307' -> 'i'
                    'ö' -> 'o'
                    'ş' -> 's'
                    'ü' -> 'u'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun tokenMatches(wordNorm: String, wordFold: String, qNorm: String, qFold: String): Boolean {
        if (qFold.isEmpty()) return false
        if (wordNorm.contains(qNorm) || wordFold.contains(qFold)) return true
        if (qFold.length >= 4 && abs(wordFold.length - qFold.length) <= 1) {
            return levenshtein(wordFold, qFold) <= 1
        }
        return false
    }

    fun findMatches(words: List<HandwritingWord>, query: String): List<HandwritingMatch> {
        val tokens = query.trim().split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty() || words.isEmpty()) return emptyList()

        val normWords = words.map { normalizeTr(it.text) }
        val foldWords = words.map { foldAscii(it.text) }

        if (tokens.size == 1) {
            val qNorm = normalizeTr(tokens[0])
            val qFold = foldAscii(tokens[0])
            val matches = ArrayList<HandwritingMatch>()
            for (i in words.indices) {
                if (tokenMatches(normWords[i], foldWords[i], qNorm, qFold)) {
                    matches.add(HandwritingMatch(words[i], i))
                }
            }
            return matches
        }

        // Multi-word phrase search: match ordered sequence within small window
        val qNorms = tokens.map { normalizeTr(it) }
        val qFolds = tokens.map { foldAscii(it) }
        val matchedIndices = LinkedHashSet<Int>()
        for (i in words.indices) {
            if (!tokenMatches(normWords[i], foldWords[i], qNorms[0], qFolds[0])) continue
            val chain = mutableListOf(i)
            var cursor = i
            var ok = true
            for (k in 1 until tokens.size) {
                var found = -1
                val maxLookahead = min(words.lastIndex, cursor + 2)
                for (j in (cursor + 1)..maxLookahead) {
                    if (tokenMatches(normWords[j], foldWords[j], qNorms[k], qFolds[k])) {
                        found = j
                        break
                    }
                }
                if (found == -1) {
                    ok = false
                    break
                }
                chain.add(found)
                cursor = found
            }
            if (ok) matchedIndices.addAll(chain)
        }
        return matchedIndices.map { HandwritingMatch(words[it], it) }
    }

    fun matchesFullText(fullText: String, query: String): Boolean {
        if (query.isBlank() || fullText.isBlank()) return false
        val qNorm = normalizeTr(query)
        val qFold = foldAscii(query)
        if (qFold.isEmpty()) return false
        val textNorm = fullText.lowercase(trLocale)
        if (textNorm.contains(qNorm)) return true
        val textFold = foldAscii(fullText)
        return textFold.contains(qFold)
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[b.length]
    }
}

internal object HandwritingRecognizer {
    private const val CLUSTER_GAP_Y_DP = 84f
    private const val MAX_CLUSTER_SPAN_DP = 1100f
    private const val PAD_DP = 22f

    private data class StrokeCluster(
        val strokes: List<Stroke>,
        val bounds: InkBounds
    )

    private fun clusterStrokes(strokes: List<Stroke>): List<StrokeCluster> {
        val nonEmpty = strokes.filter { it.points.isNotEmpty() }.sortedBy { it.minY }
        if (nonEmpty.isEmpty()) return emptyList()

        val groups = mutableListOf<MutableList<Stroke>>()
        var current = mutableListOf(nonEmpty.first())
        var curMinY = nonEmpty.first().minY
        var curMaxY = nonEmpty.first().maxY

        for (i in 1 until nonEmpty.size) {
            val s = nonEmpty[i]
            val gap = s.minY - curMaxY
            val projectedSpan = max(curMaxY, s.maxY) - min(curMinY, s.minY)
            if (gap <= CLUSTER_GAP_Y_DP && projectedSpan <= MAX_CLUSTER_SPAN_DP) {
                current.add(s)
                if (s.minY < curMinY) curMinY = s.minY
                if (s.maxY > curMaxY) curMaxY = s.maxY
            } else {
                groups.add(current)
                current = mutableListOf(s)
                curMinY = s.minY
                curMaxY = s.maxY
            }
        }
        groups.add(current)

        return groups.mapNotNull { list ->
            val b = list.contentBounds() ?: return@mapNotNull null
            StrokeCluster(list, b)
        }
    }

    private fun renderClusterBitmap(cluster: StrokeCluster): Pair<Bitmap, Float> {
        val wDp = cluster.bounds.width.coerceAtLeast(36f) + PAD_DP * 2f
        val hDp = cluster.bounds.height.coerceAtLeast(36f) + PAD_DP * 2f
        val longest = max(wDp, hDp)
        val scale = (1800f / longest).coerceIn(2.0f, 3.5f)
        val pxW = ceil(wDp * scale).toInt().coerceIn(96, 2200)
        val pxH = ceil(hDp * scale).toInt().coerceIn(96, 2200)
        val effScale = min(pxW / wDp, pxH / hDp)

        val bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(AndroidColor.WHITE)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            style = Paint.Style.FILL
        }

        val originX = cluster.bounds.minX - PAD_DP
        val originY = cluster.bounds.minY - PAD_DP

        for (stroke in cluster.strokes) {
            val pts = stroke.points
            if (pts.isEmpty()) continue
            if (pts.size == 1) {
                val p = pts.first()
                val r = (stroke.width * effScale * 0.6f).coerceAtLeast(2.2f)
                canvas.drawCircle((p.x - originX) * effScale, (p.y - originY) * effScale, r, dotPaint)
            } else {
                var a = pts.first()
                for (i in 1 until pts.size) {
                    val b = pts[i]
                    strokePaint.strokeWidth =
                        (stroke.width * effScale * ((a.pressure + b.pressure) * 0.5f)).coerceIn(3.2f, 16f)
                    canvas.drawLine(
                        (a.x - originX) * effScale,
                        (a.y - originY) * effScale,
                        (b.x - originX) * effScale,
                        (b.y - originY) * effScale,
                        strokePaint
                    )
                    a = b
                }
            }
        }
        return bmp to effScale
    }

    suspend fun recognize(
        noteId: Long,
        strokes: List<Stroke>,
        pdfDoc: PdfNotebookDoc? = null
    ): HandwritingIndex = withContext(Dispatchers.Default) {
        val fp = strokes.fingerprint()
        if (strokes.isEmpty()) {
            return@withContext HandwritingIndex(noteId, fp, "", emptyList())
        }

        val clusters = clusterStrokes(strokes)
        val words = ArrayList<HandwritingWord>()
        val linesText = ArrayList<String>()

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            for (cluster in clusters) {
                val (bmp, scale) = renderClusterBitmap(cluster)
                val originX = cluster.bounds.minX - PAD_DP
                val originY = cluster.bounds.minY - PAD_DP
                try {
                    val deferred = CompletableDeferred<com.google.mlkit.vision.text.Text>()
                    recognizer.process(InputImage.fromBitmap(bmp, 0))
                        .addOnSuccessListener { deferred.complete(it) }
                        .addOnFailureListener { deferred.completeExceptionally(it) }
                    val recognized = deferred.await()

                    for (block in recognized.textBlocks) {
                        for (line in block.lines) {
                            val lineStr = line.text.trim()
                            if (lineStr.isNotEmpty()) linesText.add(lineStr)
                            for (el in line.elements) {
                                val text = el.text.trim()
                                val box = el.boundingBox ?: continue
                                if (text.isEmpty()) continue
                                val leftDp = originX + box.left / scale
                                val topDp = originY + box.top / scale
                                val rightDp = originX + box.right / scale
                                val bottomDp = originY + box.bottom / scale
                                val pageIdx = pdfDoc?.pageAtY((topDp + bottomDp) * 0.5f) ?: 0
                                words.add(HandwritingWord(text, leftDp, topDp, rightDp, bottomDp, pageIdx))
                            }
                        }
                    }
                } finally {
                    bmp.recycle()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { recognizer.close() }
        }

        val sortedWords = words.sortedWith(compareBy<HandwritingWord> { (it.topDp / 18f).roundToInt() }.thenBy { it.leftDp })
        val fullText = linesText.joinToString("\n")
        HandwritingIndex(
            noteId = noteId,
            strokeFingerprint = fp,
            fullText = fullText,
            words = sortedWords
        )
    }
}

internal object HandwritingIndexStore {
    private const val DIR_NAME = "handwriting_index"

    private fun dir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context, noteId: Long): File = File(dir(context), "$noteId.idx")

    suspend fun load(context: Context, noteId: Long): HandwritingIndex? = withContext(Dispatchers.IO) {
        val f = indexFile(context, noteId)
        if (!f.exists() || f.length() == 0L) return@withContext null
        runCatching { decode(noteId, f.readBytes()) }.getOrNull()
    }

    suspend fun save(context: Context, index: HandwritingIndex) = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = encode(index)
            val sealed = Vault.seal(encoded)
            indexFile(context, index.noteId).writeBytes(sealed)
        }
    }

    suspend fun getOrRecognize(
        context: Context,
        noteId: Long,
        strokes: List<Stroke>,
        pdfDoc: PdfNotebookDoc? = null,
        forceRefresh: Boolean = false
    ): HandwritingIndex {
        val fp = strokes.fingerprint()
        if (!forceRefresh) {
            val cached = load(context, noteId)
            if (cached != null && cached.strokeFingerprint == fp) {
                return cached
            }
        }
        val recognized = HandwritingRecognizer.recognize(noteId, strokes, pdfDoc)
        save(context, recognized)
        return recognized
    }

    fun searchAllNotes(context: Context, query: String): Set<Long> {
        if (query.isBlank()) return emptySet()
        val folder = File(context.filesDir, DIR_NAME)
        if (!folder.exists() || !folder.isDirectory) return emptySet()
        val files = folder.listFiles() ?: return emptySet()
        val hits = HashSet<Long>()
        for (f in files) {
            if (!f.name.endsWith(".idx")) continue
            val id = f.name.removeSuffix(".idx").toLongOrNull() ?: continue
            val idx = runCatching { decode(id, f.readBytes()) }.getOrNull() ?: continue
            if (HandwritingMatcher.matchesFullText(idx.fullText, query) ||
                HandwritingMatcher.findMatches(idx.words, query).isNotEmpty()
            ) {
                hits.add(id)
            }
        }
        return hits
    }

    private fun encode(index: HandwritingIndex): ByteArray {
        val arr = JSONArray()
        for (w in index.words) {
            arr.put(
                JSONObject()
                    .put("t", w.text)
                    .put("l", w.leftDp.toDouble())
                    .put("y", w.topDp.toDouble())
                    .put("r", w.rightDp.toDouble())
                    .put("b", w.bottomDp.toDouble())
                    .put("p", w.pageIndex)
            )
        }
        return JSONObject()
            .put("v", 1)
            .put("fp", index.strokeFingerprint)
            .put("full", index.fullText)
            .put("at", index.updatedAt)
            .put("w", arr)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    private fun decode(noteId: Long, raw: ByteArray): HandwritingIndex {
        val plain = runCatching { Vault.open(raw) }.getOrElse { raw }
        val obj = JSONObject(String(plain, Charsets.UTF_8))
        val fp = obj.getLong("fp")
        val full = obj.optString("full", "")
        val at = obj.optLong("at", 0L)
        val arr = obj.getJSONArray("w")
        val words = List(arr.length()) { i ->
            val w = arr.getJSONObject(i)
            HandwritingWord(
                text = w.getString("t"),
                leftDp = w.getDouble("l").toFloat(),
                topDp = w.getDouble("y").toFloat(),
                rightDp = w.getDouble("r").toFloat(),
                bottomDp = w.getDouble("b").toFloat(),
                pageIndex = w.optInt("p", 0)
            )
        }
        return HandwritingIndex(noteId, fp, full, words, at)
    }
}

@Composable
internal fun Library.HandwritingSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    scanning: Boolean,
    matches: List<HandwritingMatch>,
    activeMatchIndex: Int,
    recognizedText: String,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onRescan: () -> Unit,
    onInsertToNote: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var convertDialog by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg.copy(alpha = 0.96f))
            .border(1.dp, Gold.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (scanning) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = Gold,
                strokeWidth = 2.dp
            )
        } else {
            Icon(Icons.Rounded.Search, null, tint = Gold, modifier = Modifier.size(18.dp))
        }

        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = Body.copy(fontSize = 14.sp, color = Paper),
            cursorBrush = SolidColor(Gold),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            decorationBox = { inner ->
                if (query.isEmpty()) {
                    Text(
                        text = if (scanning) t("El yazısı taranıyor…", "Scanning handwriting…")
                        else t("El yazısında ara…", "Search handwriting…"),
                        style = Body.copy(fontSize = 14.sp),
                        color = Meta
                    )
                }
                inner()
            }
        )

        if (query.isNotBlank() && !scanning) {
            val badge = if (matches.isEmpty()) "0" else "${activeMatchIndex + 1}/${matches.size}"
            Text(
                text = badge,
                style = Small.copy(fontWeight = FontWeight.Bold),
                color = if (matches.isNotEmpty()) Gold else Meta,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Icon(
                Icons.Rounded.KeyboardArrowUp,
                contentDescription = t("Önceki eşleşme", "Previous match"),
                tint = if (matches.isNotEmpty()) Paper else Meta,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = matches.isNotEmpty(), onClick = onPrevMatch)
                    .padding(3.dp)
            )
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = t("Sonraki eşleşme", "Next match"),
                tint = if (matches.isNotEmpty()) Paper else Meta,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = matches.isNotEmpty(), onClick = onNextMatch)
                    .padding(3.dp)
            )
        }

        Icon(
            Icons.Rounded.TextFields,
            contentDescription = t("El yazısını metne çevir", "Convert handwriting to text"),
            tint = if (recognizedText.isNotBlank()) Gold else Meta,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(enabled = !scanning) { convertDialog = true }
                .padding(4.dp)
        )
        Icon(
            Icons.Rounded.Refresh,
            contentDescription = t("Yeniden tara", "Re-scan"),
            tint = Meta,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(enabled = !scanning, onClick = onRescan)
                .padding(4.dp)
        )
        Icon(
            Icons.Rounded.Close,
            contentDescription = t("Kapat", "Close"),
            tint = Meta,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose)
                .padding(4.dp)
        )
    }

    if (convertDialog) {
        AlertDialog(
            onDismissRequest = { convertDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TextFields, null, tint = Gold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Tanınan El Yazısı", "Recognized Handwriting"), style = Body.copy(fontWeight = FontWeight.Bold))
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (recognizedText.isBlank()) {
                        Text(
                            t(
                                "Henüz tanınan el yazısı yok. Tuvale yazıp Yeniden Tara simgesine dokun.",
                                "No handwriting recognized yet. Write on the canvas and tap Re-scan."
                            ),
                            style = Small,
                            color = Meta
                        )
                    } else {
                        Text(recognizedText, style = Body.copy(fontSize = 14.sp), color = Paper)
                    }
                }
            },
            confirmButton = {
                if (recognizedText.isNotBlank()) {
                    TextButton({
                        onInsertToNote(recognizedText)
                        convertDialog = false
                        toast(t("El yazısı nota eklendi", "Handwriting appended to note"))
                    }) { Text(t("Nota ekle", "Append to note"), color = Gold) }
                }
            },
            dismissButton = {
                Row {
                    if (recognizedText.isNotBlank()) {
                        TextButton({
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("SparkNote", recognizedText))
                            toast(t("Kopyalandı", "Copied"))
                        }) { Text(t("Kopyala", "Copy")) }
                    }
                    TextButton({ convertDialog = false }) { Text(t("Kapat", "Close")) }
                }
            }
        )
    }
}
