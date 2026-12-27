package com.bykyo.sparknote

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File

private data class CreateDocumentRequest(
    val mimeType: String,
    val fileName: String
)

private class CreateTypedDocument : ActivityResultContract<CreateDocumentRequest, Uri?>() {
    override fun createIntent(context: Context, input: CreateDocumentRequest): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.fileName)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
}

private enum class TreeExportAction {
    FOLDER_MD,
    ALL_MEDIA
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Library.ExportControls(note: Note) {
    val scope = rememberCoroutineScope()
    val host=androidx.compose.ui.platform.LocalContext.current as MainActivity
    var sheetOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) } // 0: Document, 1: Folder MD, 2: Media
    var options by remember(note.id) {
        mutableStateOf(
            ExportOptions(
                theme = if (note.sheet.light) ExportTheme.LIGHT else ExportTheme.DARK
            )
        )
    }
    var selectedFolderId by remember(note.id) { mutableLongStateOf(note.parent) }
    var pendingSingleMedia by remember { mutableStateOf<String?>(null) }
    var pendingTreeAction by remember { mutableStateOf<TreeExportAction?>(null) }

    val createDocLauncher = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val mediaFile = pendingSingleMedia
        pendingSingleMedia = null
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            runCatching {
                if (mediaFile != null) {
                    exportSingleMediaToUri(mediaFile, uri)
                } else {
                    exportNoteToUri(note, uri, options)
                }
            }.onSuccess {
                toast(
                    if (mediaFile != null) t("Medya dışa aktarıldı", "Media exported")
                    else t("${options.format.label} dışa aktarıldı", "${options.format.label} exported")
                )
                sheetOpen = false
            }.onFailure {
                toast(t("Dışa aktarma başarısız oldu", "Export failed"))
            }
            busy = false
        }
    }

    val openTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        val action = pendingTreeAction
        pendingTreeAction = null
        if (treeUri == null || action == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            runCatching {
                when (action) {
                    TreeExportAction.FOLDER_MD -> exportFolderMarkdownToTree(
                        folderId = selectedFolderId,
                        treeUri = treeUri,
                        options = options,
                        liveNote = note
                    )
                    TreeExportAction.ALL_MEDIA -> exportNoteMediaToTree(
                        note = note,
                        treeUri = treeUri,
                        includeImages = true,
                        includeAudio = true
                    )
                }
            }.onSuccess { res ->
                val msg = when (action) {
                    TreeExportAction.FOLDER_MD -> t(
                        "${res.exportedNotes} not (.md) dışa aktarıldı",
                        "Exported ${res.exportedNotes} notes (.md)"
                    )
                    TreeExportAction.ALL_MEDIA -> t(
                        "${res.exportedMedia} medya dosyası aktarıldı",
                        "Exported ${res.exportedMedia} media files"
                    )
                }
                toast(msg)
                sheetOpen = false
            }.onFailure {
                toast(t("Klasöre aktarma başarısız oldu", "Folder export failed"))
            }
            busy = false
        }
    }

    Action(
        icon = Icons.Rounded.IosShare,
        hint = t("Dışa aktar", "Export"),
        tint = if (sheetOpen || busy) Gold else Paper
    ) {
        if (!busy) { if(lockedFolders.isNotEmpty() && !host.access.unlocked) host.access.verify {sheetOpen=true} else sheetOpen=true }
    }

    if (sheetOpen) {
        val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { if (!busy) sheetOpen = false },
            sheetState = modalState,
            containerColor = CardBg,
            contentColor = Paper,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("Dışa aktar", "Export"), style = Heading.copy(fontSize = 22.sp))
                            Text(label(note), style = Small, color = Meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = Gold, strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta) {
                            if (!busy) sheetOpen = false
                        }
                    }

                    // Mode tabs
                    val tabs = listOf(
                        t("Belge", "Document"),
                        t("Klasör MD", "Folder MD"),
                        t("Medya", "Media")
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEachIndexed { idx, title ->
                            val selected = tab == idx
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Gold else Lift)
                                    .clickable(enabled = !busy) { tab = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    title,
                                    color = if (selected) Ink else Paper,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    when (tab) {
                        0 -> {
                            // Format selector
                            ExportSectionTitle(t("Format", "Format"))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportFormat.entries.forEach { fmt ->
                                    ExportChip(
                                        text = fmt.label,
                                        selected = options.format == fmt,
                                        enabled = !busy
                                    ) { options = options.copy(format = fmt) }
                                }
                            }

                            val fmt = options.format

                            // Theme selector for visual formats
                            if (fmt in setOf(ExportFormat.PDF, ExportFormat.HTML, ExportFormat.PNG, ExportFormat.JPG, ExportFormat.ZIP)) {
                                ExportSectionTitle(t("Tema", "Theme"))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExportChip(
                                        text = t("Açık", "Light"),
                                        selected = options.theme == ExportTheme.LIGHT,
                                        enabled = !busy
                                    ) { options = options.copy(theme = ExportTheme.LIGHT) }
                                    ExportChip(
                                        text = t("Koyu (bykyo)", "Dark (bykyo)"),
                                        selected = options.theme == ExportTheme.DARK,
                                        enabled = !busy
                                    ) { options = options.copy(theme = ExportTheme.DARK) }
                                }
                            }

                            // Page layout options for PDF & DOCX
                            if (fmt == ExportFormat.PDF || fmt == ExportFormat.DOCX) {
                                ExportSectionTitle(t("Sayfa düzeni", "Page layout"))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PdfPageSize.entries.forEach { sz ->
                                        ExportChip(
                                            text = sz.label,
                                            selected = options.pageSize == sz,
                                            enabled = !busy
                                        ) { options = options.copy(pageSize = sz) }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        PdfMargin.NARROW to t("Dar boşluk", "Narrow"),
                                        PdfMargin.NORMAL to t("Normal", "Normal"),
                                        PdfMargin.WIDE to t("Geniş boşluk", "Wide")
                                    ).forEach { (m, labelText) ->
                                        ExportChip(
                                            text = labelText,
                                            selected = options.margin == m,
                                            enabled = !busy
                                        ) { options = options.copy(margin = m) }
                                    }
                                }
                            }

                            // DPI / Quality for PDF, PNG, JPG, DOCX
                            if (fmt in setOf(ExportFormat.PDF, ExportFormat.PNG, ExportFormat.JPG, ExportFormat.DOCX)) {
                                ExportSectionTitle(t("Kalite / DPI", "Quality / DPI"))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExportDpi.entries.forEach { d ->
                                        ExportChip(
                                            text = "${d.dpi} DPI",
                                            selected = options.dpi == d,
                                            enabled = !busy
                                        ) { options = options.copy(dpi = d) }
                                    }
                                }
                            }

                            HorizontalDivider(color = Line)

                            // Filters
                            ExportSectionTitle(t("Filtreler ve seçenekler", "Filters & options"))
                            ExportFilterSwitches(
                                note = note,
                                options = options,
                                showFrontmatter = fmt == ExportFormat.MARKDOWN || fmt == ExportFormat.ZIP,
                                enabled = !busy,
                                onUpdate = { options = it }
                            )

                            Button(
                                onClick = {
                                    pendingSingleMedia = null
                                    val fileName = suggestedFileName(note, fmt, t("Not", "Note"))
                                    createDocLauncher.launch(CreateDocumentRequest(fmt.mimeType, fileName))
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Text(
                                    t("${fmt.label} olarak kaydet", "Export as ${fmt.label}"),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        1 -> {
                            // Folder MD (Obsidian) export
                            Text(
                                t(
                                    "Seçilen klasör ve alt klasörlerdeki tüm notları [[bağlantı]], #etiket ve YAML frontmatter uyumlu .md dosyaları olarak aktarır.",
                                    "Exports all notes in the selected folder and subfolders as Obsidian-ready .md files with [[links]], #tags, and YAML frontmatter."
                                ),
                                style = Small,
                                color = Meta
                            )

                            ExportSectionTitle(t("Kaynak klasör", "Source folder"))
                            val containers = remember(notes) {
                                notes.filter { it.trash == 0L && it.kind != Kind.PAGE }
                                    .sortedBy { it.title.lowercase() }
                            }
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(Round)
                                    .background(Lift)
                                    .padding(vertical = 4.dp)
                            ) {
                                FolderPickRow(
                                    icon = Icons.Rounded.FolderOpen,
                                    title = t("Tüm notlar (Ana dizin)", "All notes (Root)"),
                                    selected = selectedFolderId == 0L,
                                    enabled = !busy
                                ) { selectedFolderId = 0L }

                                containers.forEach { folder ->
                                    HorizontalDivider(color = Line)
                                    FolderPickRow(
                                        icon = if (folder.kind == Kind.BOOK) Icons.Rounded.MenuBook else Icons.Rounded.FolderOpen,
                                        title = label(folder),
                                        selected = selectedFolderId == folder.id,
                                        enabled = !busy
                                    ) { selectedFolderId = folder.id }
                                }
                            }

                            ExportSectionTitle(t("Aktarım seçenekleri", "Export options"))
                            ExportFilterSwitches(
                                note = note,
                                options = options,
                                showFrontmatter = true,
                                enabled = !busy,
                                onUpdate = { options = it }
                            )

                            Button(
                                onClick = {
                                    pendingTreeAction = TreeExportAction.FOLDER_MD
                                    openTreeLauncher.launch(null)
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Text(
                                    t("Hedef klasör seç ve .md aktar", "Choose folder & export .md"),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        2 -> {
                            // External Media Export (Photos + Audio)
                            val images = remember(note.images) { existingFiles(context, note.images) }
                            val audios = remember(note.audio) { existingFiles(context, note.audio) }

                            if (images.isEmpty() && audios.isEmpty()) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(Round)
                                        .background(Lift)
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        t("Bu notta dışa aktarılacak fotoğraf veya ses kaydı yok.", "No photos or audio recordings in this note."),
                                        color = Meta,
                                        style = Body.copy(fontSize = 14.sp)
                                    )
                                }
                            } else {
                                Text(
                                    t(
                                        "${images.size} fotoğraf  ·  ${audios.size} ses kaydı",
                                        "${images.size} photos  ·  ${audios.size} audio files"
                                    ),
                                    style = Small,
                                    color = Meta
                                )

                                Button(
                                    onClick = {
                                        pendingTreeAction = TreeExportAction.ALL_MEDIA
                                        openTreeLauncher.launch(null)
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                                ) {
                                    Text(
                                        t("Tüm medyayı klasöre aktar", "Export all media to folder"),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }

                                if (images.isNotEmpty()) {
                                    ExportSectionTitle(t("Fotoğraflar", "Photos"))
                                    Column(
                                        Modifier.fillMaxWidth().clip(Round).background(Lift)
                                    ) {
                                        images.forEachIndexed { i, file ->
                                            if (i > 0) HorizontalDivider(color = Line)
                                            MediaExportRow(
                                                file = file,
                                                isAudio = false,
                                                enabled = !busy,
                                                hint = t("Kaydet", "Save")
                                            ) {
                                                pendingSingleMedia = file.name
                                                createDocLauncher.launch(CreateDocumentRequest(mediaMimeType(file.name), file.name))
                                            }
                                        }
                                    }
                                }

                                if (audios.isNotEmpty()) {
                                    ExportSectionTitle(t("Ses kayıtları", "Audio recordings"))
                                    Column(
                                        Modifier.fillMaxWidth().clip(Round).background(Lift)
                                    ) {
                                        audios.forEachIndexed { i, file ->
                                            if (i > 0) HorizontalDivider(color = Line)
                                            MediaExportRow(
                                                file = file,
                                                isAudio = true,
                                                enabled = !busy,
                                                hint = t("Kaydet", "Save")
                                            ) {
                                                pendingSingleMedia = file.name
                                                createDocLauncher.launch(CreateDocumentRequest(mediaMimeType(file.name), file.name))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportSectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Gold)
}

@Composable
private fun ExportChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (selected) Gold else Lift)
            .border(1.dp, if (selected) Gold else Line, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (selected) Ink else Paper,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)
        )
    }
}

@Composable
private fun Library.ExportFilterSwitches(
    note: Note,
    options: ExportOptions,
    showFrontmatter: Boolean,
    enabled: Boolean,
    onUpdate: (ExportOptions) -> Unit
) {
    Column(Modifier.fillMaxWidth().clip(Round).background(Lift).padding(horizontal = 14.dp, vertical = 4.dp)) {
        FilterSwitchRow(
            title = t("Fotoğrafları yok say", "Ignore photos"),
            subtitle = if (note.images.isNotEmpty()) "${note.images.size}" else null,
            checked = options.ignoreImages,
            enabled = enabled
        ) { onUpdate(options.copy(ignoreImages = it)) }

        HorizontalDivider(color = Line)

        FilterSwitchRow(
            title = t("Ses kaydı bloklarını gizle", "Hide audio blocks"),
            subtitle = if (note.audio.isNotEmpty()) "${note.audio.size}" else null,
            checked = options.hideAudio,
            enabled = enabled
        ) { onUpdate(options.copy(hideAudio = it)) }

        HorizontalDivider(color = Line)

        FilterSwitchRow(
            title = t("Çizimleri dahil et", "Include drawings"),
            subtitle = if (note.sheet.lines.isNotEmpty()) "${note.sheet.lines.size}" else null,
            checked = options.includeDrawing,
            enabled = enabled
        ) { onUpdate(options.copy(includeDrawing = it)) }

        if (showFrontmatter) {
            HorizontalDivider(color = Line)
            FilterSwitchRow(
                title = t("Obsidian frontmatter", "Obsidian frontmatter"),
                subtitle = null,
                checked = options.obsidianFrontmatter,
                enabled = enabled
            ) { onUpdate(options.copy(obsidianFrontmatter = it)) }
        }
    }
}

@Composable
private fun FilterSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = Body.copy(fontSize = 14.sp), color = Paper)
        if (subtitle != null) {
            Text(subtitle, style = Small, color = Meta, modifier = Modifier.padding(end = 10.dp))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun FolderPickRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Gold else Meta, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            Modifier.weight(1f),
            style = Body.copy(fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
            color = if (selected) Gold else Paper,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (selected) Icon(Icons.Rounded.Check, null, tint = Gold, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun MediaExportRow(
    file: File,
    isAudio: Boolean,
    enabled: Boolean,
    hint: String,
    onExport: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isAudio) Icons.Rounded.AudioFile else Icons.Rounded.Image,
            contentDescription = null,
            tint = Gold,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, style = Body.copy(fontSize = 14.sp), color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatFileSize(file.length()), style = Small, color = Meta)
        }
        Action(Icons.Rounded.Download, hint, if (enabled) Gold else Meta) {
            if (enabled) onExport()
        }
    }
}
