package com.bykyo.sparknote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun exportSingleAudioToUri(
    context: Context,
    fileName: String,
    targetUri: Uri
): Boolean = withContext(Dispatchers.IO) {
    val source = File(context.filesDir, fileName)
    if (!source.exists()) return@withContext false
    runCatching {
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            source.inputStream().use { input -> input.copyTo(out) }
            out.flush()
            true
        } ?: false
    }.getOrDefault(false)
}

internal suspend fun exportMediaToFolder(
    context: Context,
    fileNames: List<String>,
    treeUri: Uri
): Int = withContext(Dispatchers.IO) {
    if (fileNames.isEmpty()) return@withContext 0
    val resolver = context.contentResolver
    val parentDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        ?: return@withContext 0
    val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
    var exported = 0
    for (fileName in fileNames) {
        val source = File(context.filesDir, fileName)
        if (!source.exists()) continue
        val mime = audioAttachmentMimeType(fileName)
        val created = runCatching {
            DocumentsContract.createDocument(resolver, parentUri, mime, fileName)
        }.getOrNull() ?: continue
        val ok = runCatching {
            resolver.openOutputStream(created)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
                out.flush()
                true
            } ?: false
        }.getOrDefault(false)
        if (ok) exported++
    }
    exported
}

internal suspend fun shareAudioFile(context: Context, fileName: String, chooserTitle: String): Boolean {
    val file = File(context.filesDir, fileName)
    if (!file.exists()) return false
    return runCatching {
        val shared=withContext(Dispatchers.IO) {
            val dir=File(context.cacheDir,"outgoing").apply {mkdirs()}
            val now=System.currentTimeMillis()
            dir.listFiles()?.filter { it.isFile && now-it.lastModified()>86400000L }?.forEach { it.delete() }
            file.copyTo(File(dir,java.util.UUID.randomUUID().toString()+"."+file.extension))
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", shared)
        val format = AudioFormatOption.fromFileName(fileName)
        val mime = if (format == AudioFormatOption.ARW) "audio/*" else format.mimeType
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}

private fun audioAttachmentMimeType(fileName: String): String = when (
    fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
) {
    "wav" -> "audio/wav"
    "arw" -> "application/octet-stream"
    "flac" -> "audio/flac"
    "m4a" -> "audio/mp4"
    "mp3" -> "audio/mpeg"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    else -> "application/octet-stream"
}
