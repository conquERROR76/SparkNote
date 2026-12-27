package com.bykyo.sparknote

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun Library.ReplayControls(note: Note, onRevert: ((Note) -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Action(
        icon = Icons.Rounded.SlowMotionVideo,
        hint = t("Tekrar ve Zaman Makinesi", "Replay & Time Machine"),
        tint = Paper
    ) {
        open = true
    }
    if (open) {
        ReplayModal(note = note, onRevert = onRevert, onDismiss = { open = false })
    }
}

@Composable
private fun Library.ReplayModal(note: Note, onRevert: ((Note) -> Unit)?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val typeface = remember(context) { ReplayRenderer.typeface(context) }

    var loading by remember(note.id) { mutableStateOf(true) }
    var timeline by remember(note.id) { mutableStateOf(ReplayTimeline(emptyList())) }
    var tick by remember(note.id) { mutableFloatStateOf(0f) }
    var playing by remember(note.id) { mutableStateOf(false) }
    var speed by remember(note.id) { mutableFloatStateOf(1f) }
    var exporting by remember(note.id) { mutableStateOf(false) }
    var exportProgress by remember(note.id) { mutableFloatStateOf(0f) }
    var exportJob by remember(note.id) { mutableStateOf<Job?>(null) }
    var confirmRevert by remember(note.id) { mutableStateOf<ReplayFrame?>(null) }

    fun buildSnapshotNote(frame: ReplayFrame): Note {
        val active = frame.activeStroke?.let { s ->
            val count = frame.activePointCount.coerceIn(1, s.points.size)
            if (count >= s.points.size) s else Stroke(s.points.take(count), s.tone, s.width)
        }
        val restoredLines = if (active != null) frame.strokes + active else frame.strokes
        return note.copy(
            title = frame.title,
            body = frame.body,
            sheet = Sheet(
                light = frame.light,
                pattern = frame.pattern,
                pageWidth = frame.pageWidth,
                lines = restoredLines
            )
        )
    }

    DisposableEffect(Unit) {
        onDispose { exportJob?.cancel() }
    }

    LaunchedEffect(note.id) {
        loading = true
        val loaded = Replay.loadTimeline(context, note.id, fallbackNote = note)
        timeline = loaded
        tick = 0f
        playing = !loaded.isEmpty
        loading = false
    }

    LaunchedEffect(playing, speed, timeline) {
        if (!playing || timeline.isEmpty) return@LaunchedEffect
        val maxTick = timeline.totalTicks.toFloat()
        if (tick >= maxTick) tick = 0f
        var lastNs = 0L
        while (playing) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dtSec = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    val next = tick + dtSec * ReplayTimeline.BASE_TICKS_PER_SECOND * speed
                    if (next >= maxTick) {
                        tick = maxTick
                        playing = false
                    } else {
                        tick = next
                    }
                }
                lastNs = frameNs
            }
        }
    }

    val mp4Launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri == null || timeline.isEmpty) return@rememberLauncherForActivityResult
        playing = false
        exporting = true
        exportProgress = 0f
        exportJob?.cancel()
        exportJob = scope.launch {
            try {
                ReplayVideo.exportMp4(
                    context = context,
                    timeline = timeline,
                    speedMultiplier = speed,
                    targetUri = uri
                ) { p ->
                    exportProgress = p.coerceIn(0f, 1f)
                }
                toast(t("MP4 kaydedildi", "MP4 saved"))
            } catch (_: CancellationException) {
                toast(t("Dışa aktarma iptal edildi", "Export cancelled"))
            } catch (_: Throwable) {
                toast(t("MP4 oluşturulamadı", "Could not export MP4"))
            } finally {
                exporting = false
                exportJob = null
            }
        }
    }

    fun closeModal() {
        exportJob?.cancel()
        onDismiss()
    }

    Dialog(
        onDismissRequest = { if (!exporting) closeModal() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SlowMotionVideo,
                        contentDescription = null,
                        tint = Gold,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = t("Tekrar & Zaman Makinesi", "Replay & Time Machine"),
                            style = Heading.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = label(note),
                            style = Small,
                            color = Meta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Action(
                        icon = Icons.Rounded.Close,
                        hint = t("Kapat", "Close"),
                        tint = Meta
                    ) { closeModal() }
                }

                Spacer(Modifier.height(12.dp))

                when {
                    loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ink),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Gold, modifier = Modifier.size(32.dp))
                        }
                    }

                    timeline.isEmpty -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ink)
                                .border(1.dp, Line, RoundedCornerShape(14.dp))
                                .padding(horizontal = 24.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SlowMotionVideo,
                                contentDescription = null,
                                tint = Gold,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = t("Henüz tekrar kaydı yok", "No replay history yet"),
                                style = Body.copy(fontWeight = FontWeight.Bold),
                                color = Paper,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = t(
                                    "Yazmaya veya çizmeye başladığında her adım otomatik kaydedilir. Boş bekleme süreleri yer kaplamaz.",
                                    "Edits and strokes are logged automatically as you work. Idle time takes zero space."
                                ),
                                style = Body.copy(fontSize = 13.sp, lineHeight = 19.sp),
                                color = Meta,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        val frame = remember(timeline, tick) { timeline.frameAt(tick) }
                        val maxTick = timeline.totalTicks.toFloat().coerceAtLeast(1f)
                        val percent = ((tick / maxTick) * 100f).roundToInt().coerceIn(0, 100)
                        val estSeconds = (timeline.totalTicks / (ReplayTimeline.BASE_TICKS_PER_SECOND * speed))
                            .coerceAtLeast(0.5f)

                        // Live canvas preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ink)
                                .border(1.dp, Line, RoundedCornerShape(14.dp))
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawIntoCanvas { canvas ->
                                    ReplayRenderer.draw(
                                        canvas = canvas.nativeCanvas,
                                        width = size.width.roundToInt(),
                                        height = size.height.roundToInt(),
                                        frame = frame,
                                        typeface = typeface
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Scrubber
                        Slider(
                            value = tick.coerceIn(0f, maxTick),
                            onValueChange = { value ->
                                playing = false
                                tick = value
                            },
                            valueRange = 0f..maxTick,
                            enabled = !exporting,
                            colors = SliderDefaults.colors(
                                thumbColor = Gold,
                                activeTrackColor = Gold,
                                inactiveTrackColor = Lift
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = t(
                                    "${timeline.actionCount} adım  ·  %$percent",
                                    "${timeline.actionCount} actions  ·  $percent%"
                                ),
                                style = Small,
                                color = Meta
                            )
                            Text(
                                text = formatDuration(estSeconds),
                                style = Small,
                                color = Meta
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        // Playback + step + speed controls
                        val stepDelta = remember(timeline) {
                            (timeline.totalTicks.toFloat() / timeline.actionCount.coerceAtLeast(1).toFloat())
                                .coerceAtLeast(1f)
                        }
                        val frameStrokeCount = frame.strokes.size + if (frame.activeStroke != null) 1 else 0
                        val sameAsCurrent = frame.title == note.title &&
                            frame.body == note.body &&
                            frameStrokeCount == note.sheet.lines.size &&
                            frame.light == note.sheet.light &&
                            frame.pattern == note.sheet.pattern

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Action(
                                    icon = Icons.Rounded.Replay,
                                    hint = t("Başa sar", "Restart"),
                                    tint = if (exporting) Meta else Paper
                                ) {
                                    if (!exporting) {
                                        tick = 0f
                                        playing = true
                                    }
                                }
                                Action(
                                    icon = Icons.Rounded.SkipPrevious,
                                    hint = t("Önceki adım", "Previous step"),
                                    tint = if (exporting || tick <= 0f) Meta else Paper
                                ) {
                                    if (!exporting) {
                                        playing = false
                                        tick = (tick - stepDelta).coerceAtLeast(0f)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (exporting) Lift else Gold)
                                        .clickable(enabled = !exporting) {
                                            if (!playing && tick >= maxTick) tick = 0f
                                            playing = !playing
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playing) t("Duraklat", "Pause") else t("Oynat", "Play"),
                                        tint = if (exporting) Meta else Ink
                                    )
                                }
                                Action(
                                    icon = Icons.Rounded.SkipNext,
                                    hint = t("Sonraki adım", "Next step"),
                                    tint = if (exporting || tick >= maxTick) Meta else Paper
                                ) {
                                    if (!exporting) {
                                        playing = false
                                        tick = (tick + stepDelta).coerceAtMost(maxTick)
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf(1f, 2f, 4f, 8f).forEach { factor ->
                                    val selected = speed == factor
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (selected) Gold else Lift)
                                            .clickable(enabled = !exporting) { speed = factor }
                                            .padding(horizontal = 9.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${factor.toInt()}x",
                                            style = Small.copy(fontWeight = FontWeight.Bold),
                                            color = if (selected) Ink else Paper
                                        )
                                    }
                                }
                            }
                        }

                        // Time Machine snapshot info + revert action
                        if (onRevert != null && !exporting) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Lift)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.History, null, tint = Gold, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (sameAsCurrent) {
                                            t("Güncel sürüm", "Current version")
                                        } else {
                                            t(
                                                "${frame.body.length} karakter · $frameStrokeCount çizgi",
                                                "${frame.body.length} chars · $frameStrokeCount strokes"
                                            )
                                        },
                                        style = Small,
                                        color = if (sameAsCurrent) Meta else Paper,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = t("Zaman Makinesi", "Time Machine"),
                                    style = Small.copy(fontWeight = FontWeight.Bold),
                                    color = Gold
                                )
                            }

                            Spacer(Modifier.height(8.dp))

                            OutlinedButton(
                                onClick = {
                                    playing = false
                                    confirmRevert = frame
                                },
                                enabled = !sameAsCurrent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                                shape = CircleShape
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    tint = if (sameAsCurrent) Meta else Gold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (sameAsCurrent) {
                                        t("Geri dönmek için geçmiş bir ana kaydır", "Scrub to an earlier point to revert")
                                    } else {
                                        t("Bu Ana Geri Dön (%$percent)", "Revert to This Moment ($percent%)")
                                    },
                                    style = Small.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    color = if (sameAsCurrent) Meta else Gold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // MP4 export bar
                        if (exporting) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = t(
                                            "MP4 dışa aktarılıyor… %${(exportProgress * 100).roundToInt()}",
                                            "Exporting MP4… ${(exportProgress * 100).roundToInt()}%"
                                        ),
                                        style = Small,
                                        color = Gold
                                    )
                                    TextButton(onClick = { exportJob?.cancel() }) {
                                        Text(t("İptal", "Cancel"), color = Danger)
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { exportProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = Gold,
                                    trackColor = Lift
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    mp4Launcher.launch(suggestedFileName(label(note)))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Gold,
                                    contentColor = Ink
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Movie,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = t("MP4 olarak dışa aktar (${speed.toInt()}x)", "Export MP4 (${speed.toInt()}x)"),
                                    style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    confirmRevert?.let { targetFrame ->
        val snapshot = remember(targetFrame) { buildSnapshotNote(targetFrame) }
        AlertDialog(
            onDismissRequest = { confirmRevert = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, null, tint = Gold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Zaman Makinesi Geri Dönüşü", "Time Machine Revert"))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t(
                            "Not seçili andaki hâline geri yüklenecek. Mevcut hâlin de tekrar geçmişinde saklı kalır.",
                            "The note will be restored to this point in time. Your current state stays preserved in replay history."
                        ),
                        style = Small,
                        color = Meta
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink)
                            .border(1.dp, Line, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            snapshot.title.ifBlank { t("Başlıksız", "Untitled") },
                            style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            color = Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (snapshot.body.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                snapshot.body,
                                style = Small,
                                color = Meta,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            t(
                                "${snapshot.body.length} karakter · ${snapshot.sheet.lines.size} çizgi",
                                "${snapshot.body.length} chars · ${snapshot.sheet.lines.size} strokes"
                            ),
                            style = Small,
                            color = Gold
                        )
                    }
                    TextButton(
                        onClick = {
                            val copyTitle = "${snapshot.title.ifBlank { label(note) }} (${t("Zaman Makinesi", "Time Machine")})"
                            scope.launch {
                                runCatching {
                                    val copy=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        snapshot.independentCopy(context.filesDir).copy(title=copyTitle)
                                    }
                                    save(copy)
                                    confirmRevert=null
                                    toast(t("Geçmiş sürüm kopya olarak kaydedildi", "Historical snapshot saved as copy"))
                                }.onFailure { toast(t("Ekler kopyalanamadı", "Could not copy attachments")) }
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, tint = Gold, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("Bunun yerine yeni kopya olarak kaydet", "Save as a separate copy instead"), color = Gold)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRevert = null
                        onRevert?.invoke(snapshot)
                        toast(t("Seçili ana geri dönüldü", "Reverted to selected point"))
                        closeModal()
                    }
                ) {
                    Text(t("Geri Dön", "Revert"), color = Gold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevert = null }) {
                    Text(t("İptal", "Cancel"), color = Paper)
                }
            }
        )
    }
}

private fun formatDuration(seconds: Float): String {
    val total = seconds.roundToInt().coerceAtLeast(1)
    val mins = total / 60
    val secs = total % 60
    return if (mins > 0) "%d:%02d".format(mins, secs) else "${secs}s"
}

private fun suggestedFileName(title: String): String {
    val clean = title
        .replace(Regex("""[^\p{L}\p{N}_-]+"""), "_")
        .trim('_')
        .take(36)
    return if (clean.isEmpty()) "SparkNote_timelapse.mp4" else "${clean}_timelapse.mp4"
}
