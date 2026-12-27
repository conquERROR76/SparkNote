package com.bykyo.sparknote

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.NoiseSuppressor
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PLAYBACK_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Library.AudioControls(note: Note, change: (Note) -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestNote by rememberUpdatedState(note)
    val latestChange by rememberUpdatedState(change)

    var studioOpen by remember { mutableStateOf(false) }
    var dictationOpen by remember { mutableStateOf(false) }
    var studioFocusClips by remember { mutableStateOf(false) }
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingExportSingle by remember { mutableStateOf<String?>(null) }
    var pendingExportBatch by remember { mutableStateOf<List<String>>(emptyList()) }
    var confirmRemoveFile by remember { mutableStateOf<String?>(null) }
    var showPermissionHelp by remember { mutableStateOf(false) }

    val recorder = remember(note.id) { StudioAudioRecorder(context) }
    val player = remember(note.id) { StudioAudioPlayer(context, audioPlaybackSpeed()) }
    val dictator = remember(note.id) { OfflineDictator(context) }

    val finishScope=remember { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()+Dispatchers.Main.immediate) }
    var disposed by remember {mutableStateOf(false)}
    fun saveRecordingResult(result: RecordingResult) {
        val current = latestNote
        if(disposed) {
            finishScope.launch {
                val saved=full(current.id) ?: current
                if(saved.trash==0L) save(saved.copy(audio=saved.audio+result.fileName))
            }
            return
        }
        latestChange(current.copy(audio = current.audio + result.fileName))
        if (result.fellBackFrom != null) {
            toast(
                t(
                    "${result.fellBackFrom.label} kodlayıcı yok; ${result.format.label} kaydedildi",
                    "${result.fellBackFrom.label} encoder unavailable; saved as ${result.format.label}"
                )
            )
        } else {
            toast(
                t(
                    "${result.format.label} kaydı eklendi (${formatAudioTime(result.durationMs)})",
                    "${result.format.label} recording saved (${formatAudioTime(result.durationMs)})"
                )
            )
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (granted) {
            action?.invoke()
        } else {
            showPermissionHelp = true
        }
    }

    fun requireMicPermission(onGranted: () -> Unit) {
        val hasPerm = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            onGranted()
        } else {
            pendingPermissionAction = onGranted
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val targetFile = pendingExportSingle
        pendingExportSingle = null
        if (uri != null && targetFile != null) {
            scope.launch {
                val ok = exportSingleAudioToUri(context, targetFile, uri)
                toast(
                    if (ok) t("Ses dosyası dışa aktarıldı", "Audio file exported")
                    else t("Dışa aktarma başarısız", "Export failed")
                )
            }
        }
    }

    val openTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        val files = pendingExportBatch
        pendingExportBatch = emptyList()
        if (treeUri != null && files.isNotEmpty()) {
            scope.launch {
                val count = exportMediaToFolder(context, files, treeUri)
                toast(
                    if (count > 0) t("$count medya dosyası dışa aktarıldı", "Exported $count media files")
                    else t("Dosyalar dışa aktarılamadı", "Could not export files")
                )
            }
        }
    }

    DisposableEffect(note.id, ctx) {
        val owner = ctx as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (recorder.recording) {
                    finishScope.launch {
                        recorder.stopAndSave()?.let { saveRecordingResult(it) }
                    }
                }
                player.pause()
                dictator.stop()
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            owner?.lifecycle?.removeObserver(observer)
            disposed=true
            if(recorder.recording) finishScope.launch { recorder.stopAndSave()?.let { saveRecordingResult(it) } }
            player.release()
            dictator.release()
        }
    }

    // Toolbar icons rendered directly inside the horizontal editor toolbar Row
    Action(
        icon = Icons.Rounded.Mic,
        hint = t("Ses stüdyosu", "Audio studio"),
        tint = when {
            recorder.recording -> Danger
            note.audio.isNotEmpty() -> Gold
            else -> Paper
        }
    ) {
        studioFocusClips = false
        studioOpen = true
    }

    Action(
        icon = Icons.Rounded.RecordVoiceOver,
        hint = t("Ücretsiz dikte", "Free dictation"),
        tint = if (dictator.listening) Gold else Paper
    ) {
        dictationOpen = true
    }

    if (note.audio.isNotEmpty()) {
        BadgedBox(
            badge = {
                Badge(containerColor = Gold, contentColor = Ink) {
                    Text(note.audio.size.toString())
                }
            }
        ) {
            Action(
                icon = Icons.Rounded.GraphicEq,
                hint = t("Ses kayıtları ve zaman damgaları", "Audio clips & timestamps"),
                tint = if (player.playing) Gold else Paper
            ) {
                studioFocusClips = true
                studioOpen = true
            }
        }
    }

    if (studioOpen) {
        AudioStudioModal(
            note = latestNote,
            recorder = recorder,
            player = player,
            focusClips = studioFocusClips,
            onDismiss = {
                if (recorder.recording) {
                    finishScope.launch {
                        recorder.stopAndSave()?.let { saveRecordingResult(it) }
                        studioOpen = false
                    }
                } else {
                    studioOpen = false
                }
            },
            onStartRecording = { format ->
                requireMicPermission {
                    player.pause()
                    dictator.stop()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    recorder.start(
                        scope = scope,
                        requestedFormat = format,
                        noiseSuppression = audioNoiseSuppression(),
                        en = en,
                        onError = { msg -> toast(msg) }
                    )
                }
            },
            onStopRecording = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                finishScope.launch {
                    recorder.stopAndSave()?.let { saveRecordingResult(it) }
                }
            },
            onCancelRecording = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                recorder.cancelAndRelease()
                toast(t("Kayıt iptal edildi", "Recording discarded"))
            },
            onAppendTimestampLine = { positionMs, text, audioIndex, totalTracks ->
                val current = latestNote
                val updatedBody = appendSyncedLine(
                    body = current.body,
                    positionMs = positionMs,
                    text = text,
                    audioIndex = audioIndex,
                    audioCount = totalTracks
                )
                latestChange(current.copy(body = updatedBody))
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                toast(
                    t(
                        "Zaman damgası eklendi (${formatAudioTime(positionMs)})",
                        "Timestamp added (${formatAudioTime(positionMs)})"
                    )
                )
            },
            onExportSingle = { fileName ->
                pendingExportSingle = fileName
                runCatching { createDocumentLauncher.launch(fileName) }
                    .onFailure {
                        pendingExportSingle = null
                        toast(t("Dosya seçici açılamadı", "Could not open file picker"))
                    }
            },
            onExportAll = { files ->
                pendingExportBatch = files
                runCatching { openTreeLauncher.launch(null) }
                    .onFailure {
                        pendingExportBatch = emptyList()
                        toast(t("Klasör seçici açılamadı", "Could not open folder picker"))
                    }
            },
            onShareSingle = { fileName ->
                scope.launch {
                val shared = shareAudioFile(
                    context = ctx,
                    fileName = fileName,
                    chooserTitle = t("Ses kaydını paylaş", "Share audio recording")
                )
                if (!shared) {
                    pendingExportSingle = fileName
                    runCatching { createDocumentLauncher.launch(fileName) }
                        .onFailure {
                            pendingExportSingle = null
                            toast(t("Paylaşılamadı", "Could not share"))
                        }
                }
                }
            },
            onRequestRemove = { fileName ->
                confirmRemoveFile = fileName
            }
        )
    }

    if (dictationOpen) {
        DictationModal(
            dictator = dictator,
            onDismiss = {
                dictator.stop()
                dictationOpen = false
            },
            onStartListening = { langTag, preferOffline ->
                requireMicPermission {
                    player.pause()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    dictator.start(langTag, preferOffline, en)
                }
            },
            onInsertText = { text ->
                if (text.isNotBlank()) {
                    val current = latestNote
                    latestChange(current.copy(body = appendDictatedText(current.body, text)))
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    toast(t("Dikte metni nota eklendi", "Dictated text inserted"))
                }
                dictator.stop()
                dictator.clear()
                dictationOpen = false
            }
        )
    }

    confirmRemoveFile?.let { fileName ->
        AlertDialog(
            onDismissRequest = { confirmRemoveFile = null },
            containerColor = CardBg,
            titleContentColor = Paper,
            textContentColor = Meta,
            title = { Text(t("Ses kaydı kaldırılsın mı?", "Remove audio recording?")) },
            text = {
                Text(
                    t(
                        "Bu ses dosyası nottan kaldırılacak ve yerel depolamadan silinecek.",
                        "This audio file will be removed from the note and deleted from local storage."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoveFile = null
                        player.stopIfPlaying(fileName)
                        val current = latestNote
                        latestChange(current.copy(audio = current.audio - fileName))
                        scope.launch(Dispatchers.IO) {
                            runCatching { File(context.filesDir, fileName).delete() }
                        }
                        toast(t("Ses kaydı kaldırıldı", "Audio recording removed"))
                    }
                ) {
                    Text(t("Kaldır", "Remove"), color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveFile = null }) {
                    Text(t("İptal", "Cancel"), color = Paper)
                }
            }
        )
    }

    if (showPermissionHelp) {
        AlertDialog(
            onDismissRequest = { showPermissionHelp = false },
            containerColor = CardBg,
            titleContentColor = Paper,
            textContentColor = Meta,
            title = { Text(t("Mikrofon izni gerekli", "Microphone permission required")) },
            text = {
                Text(
                    t(
                        "Ses kaydı ve ücretsiz dikte için SparkNote'a mikrofon izni vermelisin.",
                        "Allow microphone access for SparkNote to record audio and use free dictation."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionHelp = false
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${ctx.packageName}")
                        )
                        runCatching { ctx.startActivity(intent) }
                            .onFailure { toast(t("Ayarlar açılamadı", "Could not open settings")) }
                    }
                ) {
                    Text(t("Ayarları aç", "Open settings"), color = Gold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionHelp = false }) {
                    Text(t("Kapat", "Close"), color = Paper)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Library.AudioStudioModal(
    note: Note,
    recorder: StudioAudioRecorder,
    player: StudioAudioPlayer,
    focusClips: Boolean,
    onDismiss: () -> Unit,
    onStartRecording: (AudioFormatOption) -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onAppendTimestampLine: (positionMs: Long, text: String, audioIndex: Int, totalTracks: Int) -> Unit,
    onExportSingle: (String) -> Unit,
    onExportAll: (List<String>) -> Unit,
    onShareSingle: (String) -> Unit,
    onRequestRemove: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var selectedFormat by remember { mutableStateOf(audioFormat()) }
    var syncDraft by remember { mutableStateOf("") }
    var syncCapturedMs by remember { mutableStateOf<Long?>(null) }
    var playbackNoteTarget by remember { mutableStateOf<Int?>(null) }
    var playbackNoteDraft by remember { mutableStateOf("") }
    var metas by remember { mutableStateOf<Map<String, AudioClipMeta>>(emptyMap()) }

    LaunchedEffect(note.audio) {
        val loaded = withContext(Dispatchers.IO) {
            note.audio.associateWith { readAudioClipMeta(context, it) }
        }
        metas = loaded
    }

    val markers = remember(note.body, note.audio.size) {
        parseAudioMarkers(note.body, note.audio.size)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardBg,
        contentColor = Paper,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Line) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t("Ses Stüdyosu", "Audio Studio"),
                        style = Heading.copy(fontSize = 22.sp)
                    )
                    Text(
                        "${recorder.activeSampleRate / 1000} kHz · ${
                            if (recorder.recording) recorder.activeFormat.label else selectedFormat.label
                        }" + if (audioNoiseSuppression()) " · ${t("Gürültü azaltma", "Noise reduction")}" else "",
                        style = Small,
                        color = Meta
                    )
                }
                Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
            }

            // Format quick selector (when idle)
            if (!recorder.recording) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AudioFormatOption.entries.forEach { fmt ->
                        val active = selectedFormat == fmt
                        val available = remember(fmt) { fmt.isEncoderAvailable() }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(CircleShape)
                                .background(if (active) Gold else Lift)
                                .border(1.dp, if (active) Gold else Line, CircleShape)
                                .clickable {
                                    selectedFormat = fmt
                                    setAudioFormat(fmt)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (!available) {
                                        toast(
                                            t(
                                                "Cihazda yerleşik ${fmt.label} kodlayıcı yok; kayıt sırasında güvenli yedek kullanılır",
                                                "No built-in ${fmt.label} encoder on this device; safe fallback will be used"
                                            )
                                        )
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (available) fmt.label else "${fmt.label}*",
                                color = if (active) Ink else Paper,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            // Studio Recorder Card
            if (!focusClips || recorder.recording || note.audio.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Round)
                        .background(Lift)
                        .border(1.dp, if (recorder.recording) Gold.copy(alpha = 0.5f) else Line, Round)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        recorder.recording && !recorder.paused -> Danger
                                        recorder.recording && recorder.paused -> Gold
                                        else -> Meta
                                    }
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                recorder.recording && recorder.paused -> t("Duraklatıldı", "Paused")
                                recorder.recording -> t("Kaydediliyor", "Recording")
                                else -> t("Kayıt hazır", "Ready to record")
                            },
                            style = Small,
                            color = if (recorder.recording) Paper else Meta,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatAudioTime(recorder.elapsedMs),
                            style = Heading.copy(fontSize = 22.sp),
                            color = if (recorder.recording) Gold else Paper
                        )
                    }

                    // Live waveform
                    WaveformCanvas(
                        bars = recorder.waveform,
                        active = recorder.recording && !recorder.paused,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    )

                    recorder.error?.let { err ->
                        Text(err, style = Small, color = Danger)
                    }

                    // Controls
                    if (!recorder.recording) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(CircleShape)
                                .background(Gold)
                                .clickable { onStartRecording(selectedFormat) }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.FiberManualRecord, null, tint = Ink, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    t("Kaydı Başlat", "Start Recording"),
                                    color = Ink,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(CardBg)
                                    .clickable { onCancelRecording() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, t("İptal", "Discard"), tint = Danger)
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(CardBg)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        recorder.togglePause()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (recorder.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    if (recorder.paused) t("Devam et", "Resume") else t("Duraklat", "Pause"),
                                    tint = Paper
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .background(Gold)
                                    .clickable { onStopRecording() }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Stop, null, tint = Ink)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        t("Durdur ve Kaydet", "Stop & Save"),
                                        color = Ink,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }

                        // Live Audio Sync line input during recording
                        HorizontalDivider(color = Line)
                        Text(
                            t("Kayıt anına zaman damgalı satır ekle", "Add timestamped line at current time"),
                            style = Small,
                            color = Meta
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardBg)
                                .border(1.dp, Line, RoundedCornerShape(14.dp))
                                .padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "[${formatAudioTime(syncCapturedMs ?: recorder.elapsedMs)}]",
                                style = Small,
                                color = Gold
                            )
                            Spacer(Modifier.width(8.dp))
                            BasicTextField(
                                value = syncDraft,
                                onValueChange = { next ->
                                    if (syncDraft.isEmpty() && next.isNotEmpty()) {
                                        syncCapturedMs = recorder.elapsedMs
                                    } else if (next.isEmpty()) {
                                        syncCapturedMs = null
                                    }
                                    syncDraft = next
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 12.dp),
                                singleLine = true,
                                textStyle = Body.copy(color = Paper, fontSize = 14.sp),
                                cursorBrush = SolidColor(Gold),
                                decorationBox = { inner ->
                                    if (syncDraft.isEmpty()) {
                                        Text(
                                            t("Not veya işaret yaz…", "Write a note or marker…"),
                                            style = Body.copy(fontSize = 14.sp),
                                            color = Meta
                                        )
                                    }
                                    inner()
                                }
                            )
                            Action(
                                icon = if (syncDraft.isBlank()) Icons.Rounded.BookmarkAdd else Icons.Rounded.Add,
                                hint = t("Zaman damgası ekle", "Add timestamp"),
                                tint = Gold
                            ) {
                                val stampMs = syncCapturedMs ?: recorder.elapsedMs
                                val lineText = syncDraft.trim().ifEmpty { t("★ İşaret", "★ Marker") }
                                onAppendTimestampLine(
                                    stampMs,
                                    lineText,
                                    note.audio.size,
                                    note.audio.size + 1
                                )
                                syncDraft = ""
                                syncCapturedMs = null
                            }
                        }
                    }
                }
            }

            // Recordings & Player section
            if (note.audio.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        t("Ses Kayıtları (${note.audio.size})", "Recordings (${note.audio.size})"),
                        style = MaterialTheme.typography.labelLarge,
                        color = Gold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val allFiles = note.audio + note.images
                            onExportAll(allFiles)
                        }
                    ) {
                        Icon(Icons.Rounded.FolderCopy, null, tint = Gold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (note.images.isNotEmpty()) t("Medyayı Dışa Aktar", "Export Media")
                            else t("Tümünü Dışa Aktar", "Export All"),
                            color = Gold
                        )
                    }
                }

                player.error?.let { err ->
                    Text(err, style = Small, color = Danger)
                }

                note.audio.forEachIndexed { index, fileName ->
                    val meta = metas[fileName]
                    val isCurrent = player.activeFileName == fileName
                    val clipDuration = if (isCurrent && player.durationMs > 0L) player.durationMs else (meta?.durationMs ?: 0L)
                    val clipPos = if (isCurrent) player.positionMs else 0L

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(Round)
                            .background(Lift)
                            .border(1.dp, if (isCurrent) Gold.copy(alpha = 0.55f) else Line, Round)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (isCurrent && player.playing) Gold else CardBg)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        player.togglePlay(scope, fileName, en)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (isCurrent && player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    if (isCurrent && player.playing) t("Duraklat", "Pause") else t("Oynat", "Play"),
                                    tint = if (isCurrent && player.playing) Ink else Gold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = t("Kayıt #${index + 1}", "Recording #${index + 1}") +
                                        " · ${(meta?.format ?: AudioFormatOption.fromFileName(fileName)).label}",
                                    style = Body.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(formatAudioTime(clipDuration))
                                        meta?.takeIf { it.exists }?.let {
                                            append("  ·  ")
                                            append(formatByteSize(it.sizeBytes))
                                        }
                                    },
                                    style = Small,
                                    color = Meta
                                )
                            }
                            Action(Icons.Rounded.Download, t("Dosyaya kaydet", "Save to file"), Meta) {
                                onExportSingle(fileName)
                            }
                            Action(Icons.Rounded.Share, t("Paylaş", "Share"), Meta) {
                                onShareSingle(fileName)
                            }
                            Action(Icons.Rounded.DeleteOutline, t("Kaldır", "Remove"), Danger) {
                                onRequestRemove(fileName)
                            }
                        }

                        if (isCurrent) {
                            val totalFloat = clipDuration.coerceAtLeast(1L).toFloat()
                            Slider(
                                value = clipPos.coerceIn(0L, clipDuration.coerceAtLeast(1L)).toFloat(),
                                onValueChange = { player.seekTo(it.toLong()) },
                                valueRange = 0f..totalFloat,
                                colors = SliderDefaults.colors(
                                    thumbColor = Gold,
                                    activeTrackColor = Gold,
                                    inactiveTrackColor = Line
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(formatAudioTime(clipPos), style = Small, color = Gold)
                                Spacer(Modifier.weight(1f))
                                Action(Icons.Rounded.Replay10, "-10s", Paper) { player.skipBy(-10_000L) }
                                Action(Icons.Rounded.Forward10, "+10s", Paper) { player.skipBy(10_000L) }
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(CircleShape)
                                        .background(CardBg)
                                        .clickable {
                                            val curIdx = PLAYBACK_SPEEDS.indexOfFirst { it == player.speed }
                                            val next = PLAYBACK_SPEEDS[(curIdx + 1) % PLAYBACK_SPEEDS.size]
                                            player.updateSpeed(next)
                                            setAudioPlaybackSpeed(next)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("${player.speed}x", style = Small, color = Gold)
                                }
                                Action(
                                    icon = Icons.Rounded.AddComment,
                                    hint = t("Bu saniyeye not ekle", "Add note at this time"),
                                    tint = Gold
                                ) {
                                    playbackNoteTarget = if (playbackNoteTarget == index) null else index
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(formatAudioTime(clipDuration), style = Small, color = Meta)
                            }

                            if (playbackNoteTarget == index) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CardBg)
                                        .border(1.dp, Line, RoundedCornerShape(12.dp))
                                        .padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("[${formatAudioTime(clipPos)}]", style = Small, color = Gold)
                                    Spacer(Modifier.width(8.dp))
                                    BasicTextField(
                                        value = playbackNoteDraft,
                                        onValueChange = { playbackNoteDraft = it },
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(vertical = 10.dp),
                                        singleLine = true,
                                        textStyle = Body.copy(color = Paper, fontSize = 14.sp),
                                        cursorBrush = SolidColor(Gold),
                                        decorationBox = { inner ->
                                            if (playbackNoteDraft.isEmpty()) {
                                                Text(
                                                    t("Bu an için not…", "Note for this moment…"),
                                                    style = Body.copy(fontSize = 14.sp),
                                                    color = Meta
                                                )
                                            }
                                            inner()
                                        }
                                    )
                                    Action(Icons.Rounded.Add, t("Ekle", "Add"), Gold) {
                                        val txt = playbackNoteDraft.trim().ifEmpty { t("★ İşaret", "★ Marker") }
                                        onAppendTimestampLine(clipPos, txt, index, note.audio.size)
                                        playbackNoteDraft = ""
                                        playbackNoteTarget = null
                                    }
                                }
                            }
                        }
                    }
                }

                // Audio Synced Timestamps Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Round)
                        .background(Lift)
                        .border(1.dp, Line, Round)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        t("Satır Zaman Damgaları (Audio Sync)", "Line Timestamps (Audio Sync)"),
                        style = MaterialTheme.typography.labelLarge,
                        color = Gold
                    )
                    if (markers.isEmpty()) {
                        Text(
                            t(
                                "Not metninde [01:24] gibi zaman damgaları yazdığında veya kayıt sırasında satır eklediğinde buraya tıklayarak doğrudan o saniyeden oynatabilirsin.",
                                "Add lines while recording or write timestamps like [01:24] in your note to jump straight to that second."
                            ),
                            style = Small,
                            color = Meta
                        )
                    } else {
                        markers.forEach { marker ->
                            val targetFile = note.audio.getOrNull(marker.audioIndex)
                            if (targetFile != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CardBg)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            player.seekAndPlay(scope, targetFile, marker.positionMs, en)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Gold.copy(alpha = 0.16f))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = formatAudioMarkerTag(
                                                marker.positionMs,
                                                marker.audioIndex,
                                                note.audio.size
                                            ),
                                            style = Small,
                                            color = Gold
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = marker.text.ifBlank { t("İşaretli an", "Bookmarked moment") },
                                        style = Body.copy(fontSize = 14.sp),
                                        color = Paper,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Rounded.PlayArrow, null, tint = Gold, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Library.DictationModal(
    dictator: OfflineDictator,
    onDismiss: () -> Unit,
    onStartListening: (languageTag: String, preferOffline: Boolean) -> Unit,
    onInsertText: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    var lang by remember { mutableStateOf(audioDictationLanguage()) }
    var preferOffline by remember { mutableStateOf(audioOfflineDictation()) }
    val pulse by animateFloatAsState(
        targetValue = if (dictator.listening) 1f + dictator.rmsLevel * 0.28f else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
        label = "dictation_pulse"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardBg,
        contentColor = Paper,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Line) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t("Ücretsiz Dikte", "Free Dictation"), style = Heading.copy(fontSize = 22.sp))
                    Text(
                        text = when {
                            dictator.usingOnDevice -> t("Cihaz içi çevrimdışı tanıma", "On-device offline recognition")
                            preferOffline -> t("Android yerleşik · Yalnız cihazda", "Android built-in · On device only")
                            else -> t("Android yerleşik konuşma tanıma", "Android built-in speech recognition")
                        },
                        style = Small,
                        color = Meta
                    )
                }
                Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
            }

            // Language & Offline chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    DictationLanguage.TR to "TR",
                    DictationLanguage.EN to "EN",
                    DictationLanguage.AUTO to t("Oto", "Auto")
                ).forEach { (option, title) ->
                    val selected = lang == option
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(CircleShape)
                            .background(if (selected) Gold else Lift)
                            .clickable {
                                lang = option
                                setAudioDictationLanguage(option)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(title, color = if (selected) Ink else Paper, style = Small)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(CircleShape)
                        .background(if (preferOffline) Gold.copy(alpha = 0.18f) else Lift)
                        .border(1.dp, if (preferOffline) Gold else Line, CircleShape)
                        .clickable {
                            preferOffline = !preferOffline
                            setAudioOfflineDictation(preferOffline)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (preferOffline) t("Çevrimdışı ✓", "Offline ✓") else t("Çevrimdışı", "Offline"),
                        color = if (preferOffline) Gold else Meta,
                        style = Small
                    )
                }
            }

            // Live transcript surface
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 128.dp, max = 220.dp)
                    .clip(Round)
                    .background(Lift)
                    .border(1.dp, if (dictator.listening) Gold.copy(alpha = 0.55f) else Line, Round)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                if (dictator.committedText.isBlank() && dictator.partialText.isBlank()) {
                    Text(
                        if (dictator.listening) t("Dinleniyor… Konuşmaya başla.", "Listening… Start speaking.")
                        else t("Mikrofona dokun ve konuş. Metin anlık olarak burada görünür.", "Tap the mic and speak. Live text appears here."),
                        style = Body.copy(fontSize = 15.sp),
                        color = Meta
                    )
                } else {
                    if (dictator.committedText.isNotBlank()) {
                        Text(dictator.committedText, style = Body, color = Paper)
                    }
                    if (dictator.partialText.isNotBlank()) {
                        Text(dictator.partialText, style = Body, color = Gold)
                    }
                }
            }

            dictator.errorMessage?.let { err ->
                Text(err, style = Small, color = Danger)
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Lift)
                        .clickable { dictator.clear() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, t("Temizle", "Clear"), tint = Meta)
                }

                Box(
                    modifier = Modifier
                        .size((56 * pulse).coerceAtMost(68f).dp)
                        .clip(CircleShape)
                        .background(if (dictator.listening) Danger else Gold)
                        .clickable {
                            if (dictator.listening) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dictator.stop()
                            } else {
                                onStartListening(lang.resolveTag(en), preferOffline)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (dictator.listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        if (dictator.listening) t("Durdur", "Stop") else t("Dinle", "Listen"),
                        tint = if (dictator.listening) Paper else Ink
                    )
                }

                val readyText = dictator.combinedText()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(if (readyText.isNotBlank()) Gold else Lift)
                        .clickable(enabled = readyText.isNotBlank()) {
                            onInsertText(readyText)
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        t("Nota Ekle", "Insert into Note"),
                        color = if (readyText.isNotBlank()) Ink else Meta,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveformCanvas(
    bars: List<Float>,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (bars.isEmpty()) return@Canvas
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (bars.size - 1)) / bars.size).coerceAtLeast(2f)
        val centerY = size.height / 2f
        bars.forEachIndexed { idx, value ->
            val h = (value.coerceIn(0.08f, 1f) * size.height * 0.9f).coerceAtLeast(4.dp.toPx())
            val x = idx * (barWidth + gap)
            drawRoundRect(
                color = if (active) Gold else Meta.copy(alpha = 0.45f),
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun Library.AudioSettings() {
    val haptic = LocalHapticFeedback.current
    var format by remember { mutableStateOf(audioFormat()) }
    var noiseSuppression by remember { mutableStateOf(audioNoiseSuppression()) }
    var offlineDictation by remember { mutableStateOf(audioOfflineDictation()) }
    var dictLang by remember { mutableStateOf(audioDictationLanguage()) }
    var playbackSpeed by remember { mutableStateOf(audioPlaybackSpeed()) }

    val hwNoiseAvailable = remember { runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false) }
    val mp3Supported = remember { AudioFormatOption.MP3.isEncoderAvailable() }
    val flacSupported = remember { AudioFormatOption.FLAC.isEncoderAvailable() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg, Round)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            t("Ses ve dikte", "Audio & dictation"),
            style = MaterialTheme.typography.labelLarge,
            color = Gold
        )

        // Recording format
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("Kayıt formatı (48 kHz)", "Recording format (48 kHz)"), style = Body)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioFormatOption.entries.forEach { option ->
                    val selected = format == option
                    Box(
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clip(CircleShape)
                            .background(if (selected) Gold else Lift)
                            .border(1.dp, if (selected) Gold else Line, CircleShape)
                            .clickable {
                                format = option
                                setAudioFormat(option)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option.label,
                            color = if (selected) Ink else Paper,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
            val formatNote = when (format) {
                AudioFormatOption.WAV -> t("Kayıpsız 48 kHz PCM (.wav)", "Lossless 48 kHz PCM (.wav)")
                AudioFormatOption.FLAC ->
                    if (flacSupported) t("Kayıpsız sıkıştırılmış 48 kHz (.flac)", "Lossless compressed 48 kHz (.flac)")
                    else t("Cihazda FLAC kodlayıcı yok; WAV (48 kHz) kullanılır.", "No FLAC encoder on device; falls back to WAV (48 kHz).")
                AudioFormatOption.M4A -> t("Yüksek kalite 48 kHz AAC (.m4a)", "High-quality 48 kHz AAC (.m4a)")
                AudioFormatOption.MP3 ->
                    if (mp3Supported) t("48 kHz MP3 (.mp3)", "48 kHz MP3 (.mp3)")
                    else t("Cihazda yerleşik MP3 kodlayıcı yok; M4A (48 kHz) kullanılır.", "No built-in MP3 encoder on device; falls back to M4A (48 kHz).")
            }
            Text(formatNote, style = Small, color = Meta)
        }

        // Noise suppression toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(t("Gürültü azaltma", "Noise suppression"), style = Body)
                Text(
                    if (hwNoiseAvailable) t("Donanım gürültü azaltma etkin", "Hardware noise suppressor available")
                    else t("Ses tanıma mikrofon profili kullanılır", "Uses voice-optimized microphone profile"),
                    style = Small,
                    color = Meta
                )
            }
            Switch(
                checked = noiseSuppression,
                onCheckedChange = {
                    noiseSuppression = it
                    setAudioNoiseSuppression(it)
                }
            )
        }

        // Offline dictation toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(t("Yalnız çevrimdışı dikte", "Offline dictation only"), style = Body)
                Text(
                    t(
                        "Kapalıyken sistem tanıyıcısı sesi internet üzerinden işleyebilir.",
                        "When off, the system recognizer may process speech online."
                    ),
                    style = Small,
                    color = Meta
                )
            }
            Switch(
                checked = offlineDictation,
                onCheckedChange = {
                    offlineDictation = it
                    setAudioOfflineDictation(it)
                }
            )
        }

        // Dictation language
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("Dikte dili", "Dictation language"), style = Body)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    DictationLanguage.AUTO to t("Uygulama dili", "App language"),
                    DictationLanguage.TR to "Türkçe",
                    DictationLanguage.EN to "English"
                ).forEach { (opt, label) ->
                    val selected = dictLang == opt
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .background(if (selected) Gold else Lift)
                            .clickable {
                                dictLang = opt
                                setAudioDictationLanguage(opt)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (selected) Ink else Paper, style = Small)
                    }
                }
            }
        }

        // Default playback speed
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("Varsayılan oynatma hızı", "Default playback speed"), style = Body)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PLAYBACK_SPEEDS.forEach { spd ->
                    val selected = playbackSpeed == spd
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(CircleShape)
                            .background(if (selected) Gold else Lift)
                            .clickable {
                                playbackSpeed = spd
                                setAudioPlaybackSpeed(spd)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${spd}x", color = if (selected) Ink else Paper, style = Small)
                    }
                }
            }
        }
    }
}
