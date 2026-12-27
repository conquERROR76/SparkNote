package com.bykyo.sparknote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PDF("PDF", "pdf", "application/pdf"),
    MARKDOWN("MD", "md", "text/markdown"),
    HTML("HTML", "html", "text/html"),
    DOCX("DOCX", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PNG("PNG", "png", "image/png"),
    JPG("JPG", "jpg", "image/jpeg"),
    ZIP("ZIP", "zip", "application/zip")
}

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    A5("A5", 420, 595)
}

enum class PdfMargin(val pt: Float) {
    NARROW(24f),
    NORMAL(44f),
    WIDE(68f)
}

enum class ExportTheme {
    LIGHT,
    DARK
}

enum class ExportDpi(val dpi: Int, val maxImageEdge: Int, val jpegQuality: Int, val canvasWidthPx: Int) {
    STANDARD(150, 1200, 82, 1080),
    HIGH(220, 1800, 90, 1440),
    PRINT(300, 2400, 95, 1800)
}

data class ExportOptions(
    val format: ExportFormat = ExportFormat.PDF,
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val margin: PdfMargin = PdfMargin.NORMAL,
    val dpi: ExportDpi = ExportDpi.HIGH,
    val theme: ExportTheme = ExportTheme.LIGHT,
    val ignoreImages: Boolean = false,
    val hideAudio: Boolean = false,
    val includeDrawing: Boolean = true,
    val obsidianFrontmatter: Boolean = true
)

data class ExportResult(
    val exportedNotes: Int = 1,
    val exportedMedia: Int = 0
)

internal fun sanitizeFileName(raw: String, fallback: String = "SparkNote"): String {
    val cleaned = raw
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.')
    return cleaned.ifBlank { fallback }.take(80)
}

internal fun suggestedFileName(note: Note, format: ExportFormat, fallback: String): String {
    val base = sanitizeFileName(note.title, fallback)
    return "$base.${format.extension}"
}

internal fun mediaMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "wav" -> "audio/wav"
    "flac" -> "audio/flac"
    "m4a" -> "audio/mp4"
    "mp3" -> "audio/mpeg"
    "ogg" -> "audio/ogg"
    "aac" -> "audio/aac"
    else -> "application/octet-stream"
}

internal fun formatTimestamp(epochMillis: Long, en: Boolean): String {
    val locale = if (en) Locale.ENGLISH else Locale.forLanguageTag("tr-TR")
    val zdt = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
    return zdt.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", locale))
}

internal fun formatIsoTimestamp(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)

internal fun formatFileSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

internal fun extractTags(text: String): List<String> {
    val regex = Regex("(?<!\\S)#([\\p{L}\\p{N}_/-]+)")
    return regex.findAll(text).map { it.groupValues[1] }.distinct().toList()
}

internal fun existingFiles(context: Context, names: List<String>): List<File> =
    names.map { File(context.filesDir, it) }.filter { it.exists() && it.isFile && it.length() > 0L }

internal fun escapeHtml(text: String): String = buildString(text.length + 16) {
    for (ch in text) {
        when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(ch)
        }
    }
}

internal fun escapeXml(text: String): String = buildString(text.length + 16) {
    for (ch in text) {
        when {
            ch == '&' -> append("&amp;")
            ch == '<' -> append("&lt;")
            ch == '>' -> append("&gt;")
            ch == '"' -> append("&quot;")
            ch == '\'' -> append("&apos;")
            ch.code == 0x9 || ch.code == 0xA || ch.code == 0xD || ch.code >= 0x20 -> append(ch)
        }
    }
}

private fun escapeYaml(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""

internal fun buildMarkdown(
    context: Context,
    note: Note,
    options: ExportOptions,
    en: Boolean,
    mediaPrefix: String = "",
    drawingFileName: String? = null
): String = buildString {
    val title = note.title.ifBlank { if (en) "Untitled" else "Başlıksız" }
    val tags = extractTags(note.body)

    if (options.obsidianFrontmatter) {
        appendLine("---")
        appendLine("title: ${escapeYaml(title)}")
        appendLine("modified: ${escapeYaml(formatIsoTimestamp(note.modified))}")
        if (note.source.isNotBlank()) {
            appendLine("source: ${escapeYaml(note.source)}")
        }
        if (tags.isNotEmpty()) {
            appendLine("tags:")
            for (tag in tags) {
                appendLine("  - ${escapeYaml(tag)}")
            }
        }
        appendLine("---")
        appendLine()
    }

    appendLine("# $title")
    appendLine()

    if (note.source.isNotBlank() && !options.obsidianFrontmatter) {
        appendLine("> ${note.source}")
        appendLine()
    }

    if (note.body.isNotBlank()) {
        val converted = note.body.lines().joinToString("\n") { line ->
            when {
                line.startsWith("☐ ") -> "- [ ] " + line.removePrefix("☐ ")
                line.startsWith("☑ ") -> "- [x] " + line.removePrefix("☑ ")
                else -> line
            }
        }
        appendLine(converted)
        appendLine()
    }

    if (options.includeDrawing && note.sheet.lines.isNotEmpty()) {
        if (drawingFileName != null) {
            appendLine("![${if (en) "Drawing" else "Çizim"}](${mediaPrefix}$drawingFileName)")
        } else {
            val count = note.sheet.lines.size
            appendLine("> ${if (en) "Drawing attached ($count strokes)" else "Çizim eklendi ($count çizgi)"}")
        }
        appendLine()
    }

    if (!options.ignoreImages) {
        val imgs = existingFiles(context, note.images)
        if (imgs.isNotEmpty()) {
            for (file in imgs) {
                appendLine("![](${mediaPrefix}${file.name})")
            }
            appendLine()
        }
    }

    if (!options.hideAudio) {
        val audios = existingFiles(context, note.audio)
        if (audios.isNotEmpty()) {
            appendLine(if (en) "## Audio Recordings" else "## Ses Kayıtları")
            appendLine()
            for (file in audios) {
                if (mediaPrefix.isNotEmpty()) {
                    appendLine("- [${file.name}](${mediaPrefix}${file.name}) (${formatFileSize(file.length())})")
                } else {
                    appendLine("- ![[${file.name}]] (${formatFileSize(file.length())})")
                }
            }
            appendLine()
        }
    }
}.trimEnd() + "\n"

internal fun buildHtml(
    context: Context,
    note: Note,
    options: ExportOptions,
    en: Boolean
): String {
    val light = options.theme == ExportTheme.LIGHT
    val bg = if (light) "#FAFAFC" else "#0D0D0F"
    val surface = if (light) "#FFFFFF" else "#18181D"
    val border = if (light) "#D7DFEB" else "#2C2C35"
    val fg = if (light) "#0D0D0F" else "#F5F5F7"
    val meta = if (light) "#686878" else "#9A9AA6"
    val accent = if (light) "#BD6200" else "#FFDD00"
    val title = note.title.ifBlank { if (en) "Untitled" else "Başlıksız" }

    val bodyHtml = note.body.lines().joinToString("\n") { rawLine ->
        if (rawLine.isBlank()) {
            "<p class=\"spacer\">&nbsp;</p>"
        } else {
            val (prefix, content) = when {
                rawLine.startsWith("☐ ") -> "<span class=\"chk\">&#9744;</span> " to rawLine.removePrefix("☐ ")
                rawLine.startsWith("☑ ") -> "<span class=\"chk done\">&#9745;</span> " to rawLine.removePrefix("☑ ")
                else -> "" to rawLine
            }
            val escaped = escapeHtml(content)
                .replace(Regex("\\[\\[([^\\]]+)\\]\\]")) { "<span class=\"wikilink\">[[${it.groupValues[1]}]]</span>" }
                .replace(Regex("(?<!\\S)#([\\p{L}\\p{N}_/-]+)")) { "<span class=\"tag\">#${it.groupValues[1]}</span>" }
            "<p>$prefix$escaped</p>"
        }
    }

    val drawingHtml = if (options.includeDrawing && note.sheet.lines.isNotEmpty()) {
        "<section class=\"drawing\">${buildSheetSvg(note.sheet, light)}</section>"
    } else ""

    val imagesHtml = if (!options.ignoreImages) {
        val imgs = existingFiles(context, note.images)
        if (imgs.isEmpty()) "" else buildString {
            append("<section class=\"images\">")
            for (file in imgs) {
                val bytes = encodeImageForEmbed(file, options.dpi.maxImageEdge, options.dpi.jpegQuality) ?: continue
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                append("<figure><img src=\"data:image/jpeg;base64,$b64\" alt=\"${escapeHtml(file.name)}\"/></figure>")
            }
            append("</section>")
        }
    } else ""

    val audioHtml = if (!options.hideAudio) {
        val audios = existingFiles(context, note.audio)
        if (audios.isEmpty()) "" else buildString {
            append("<section class=\"audio-list\"><h2>${if (en) "Audio Recordings" else "Ses Kayıtları"}</h2>")
            for (file in audios) {
                val mime = mediaMimeType(file.name)
                val sizeLabel = formatFileSize(file.length())
                append("<div class=\"audio-card\"><div class=\"audio-name\">${escapeHtml(file.name)} <span>$sizeLabel</span></div>")
                if (file.length() <= 12L * 1024L * 1024L) {
                    val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                    append("<audio controls preload=\"none\" src=\"data:$mime;base64,$b64\"></audio>")
                }
                append("</div>")
            }
            append("</section>")
        }
    } else ""

    return """<!DOCTYPE html>
<html lang="${if (en) "en" else "tr"}">
<head>
<meta charset="UTF-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0"/>
<title>${escapeHtml(title)}</title>
<style>
  :root { color-scheme: ${if (light) "light" else "dark"}; }
  body { margin: 0; padding: 32px 20px; background: $bg; color: $fg; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Inter, Roboto, sans-serif; line-height: 1.6; }
  main { max-width: 760px; margin: 0 auto; background: $surface; border: 1px solid $border; border-radius: 18px; padding: 32px; }
  header { border-bottom: 1px solid $border; padding-bottom: 16px; margin-bottom: 24px; }
  h1 { margin: 0 0 8px 0; font-size: 28px; line-height: 1.25; letter-spacing: -0.02em; }
  h2 { font-size: 16px; color: $accent; margin: 24px 0 12px 0; }
  .meta { font-size: 13px; color: $meta; }
  .content p { margin: 0 0 10px 0; font-size: 16px; word-break: break-word; }
  .content p.spacer { margin-bottom: 6px; }
  .chk { color: $accent; font-weight: 700; }
  .wikilink { color: $accent; font-weight: 600; }
  .tag { display: inline-block; padding: 1px 8px; border-radius: 999px; border: 1px solid $border; color: $accent; font-size: 13px; }
  .drawing { margin: 24px 0; border: 1px solid $border; border-radius: 12px; overflow: hidden; }
  .drawing svg { display: block; width: 100%; height: auto; }
  .images { display: grid; gap: 16px; margin: 24px 0; }
  .images figure { margin: 0; }
  .images img { display: block; max-width: 100%; height: auto; border-radius: 12px; border: 1px solid $border; }
  .audio-card { padding: 12px 14px; border: 1px solid $border; border-radius: 12px; margin-bottom: 10px; }
  .audio-name { font-size: 14px; font-weight: 600; margin-bottom: 8px; }
  .audio-name span { color: $meta; font-weight: 400; margin-left: 8px; }
  audio { width: 100%; }
</style>
</head>
<body>
<main>
  <header>
    <h1>${escapeHtml(title)}</h1>
    <div class="meta">${escapeHtml(formatTimestamp(note.modified, en))}${if (note.source.isNotBlank()) " · " + escapeHtml(note.source) else ""}</div>
  </header>
  <article class="content">$bodyHtml</article>
  $drawingHtml
  $imagesHtml
  $audioHtml
</main>
</body>
</html>
"""
}

private fun buildSheetSvg(sheet: Sheet, light: Boolean): String {
    val maxX = sheet.lines.maxOfOrNull { s -> s.points.maxOfOrNull { it.x } ?: 0f } ?: 0f
    val maxY = sheet.lines.maxOfOrNull { it.bottom } ?: 0f
    val width = if (sheet.pageWidth > 0f) maxOf(sheet.pageWidth, maxX + 16f) else maxOf(360f, maxX + 24f)
    val height = maxOf(120f, maxY + 24f)
    val bg = if (light) "#FAFAFC" else "#0D0D0F"
    val grid = if (light) "#D7DFEB" else "#303039"

    fun strokeHex(tone: Int): String = when (tone) {
        1 -> if (light) "#BD6200" else "#FFDD00"
        2 -> if (light) "#2854B6" else "#8EB6FF"
        else -> if (light) "#0D0D0F" else "#F5F5F7"
    }

    return buildString {
        append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${f(width)} ${f(height)}\">")
        append("<rect width=\"100%\" height=\"100%\" fill=\"$bg\"/>")
        if (sheet.pattern != 0) {
            val step = 24f
            var y = step
            while (y < height) {
                if (sheet.pattern != 3) {
                    append("<line x1=\"0\" y1=\"${f(y)}\" x2=\"${f(width)}\" y2=\"${f(y)}\" stroke=\"$grid\" stroke-width=\"0.75\"/>")
                } else {
                    var x = step
                    while (x < width) {
                        append("<circle cx=\"${f(x)}\" cy=\"${f(y)}\" r=\"1.1\" fill=\"$grid\"/>")
                        x += step
                    }
                }
                y += step
            }
            if (sheet.pattern == 2) {
                var x = step
                while (x < width) {
                    append("<line x1=\"${f(x)}\" y1=\"0\" x2=\"${f(x)}\" y2=\"${f(height)}\" stroke=\"$grid\" stroke-width=\"0.75\"/>")
                    x += step
                }
            }
        }
        for (stroke in sheet.lines) {
            val pts = stroke.points
            if (pts.isEmpty()) continue
            val color = strokeHex(stroke.tone)
            if (pts.size == 1) {
                val p = pts.first()
                append("<circle cx=\"${f(p.x)}\" cy=\"${f(p.y)}\" r=\"${f(stroke.width * p.pressure / 2f)}\" fill=\"$color\"/>")
            } else {
                var a = pts.first()
                for (i in 1 until pts.size) {
                    val b = pts[i]
                    val sw = (stroke.width * (a.pressure + b.pressure) / 2f).coerceAtLeast(0.75f)
                    append("<line x1=\"${f(a.x)}\" y1=\"${f(a.y)}\" x2=\"${f(b.x)}\" y2=\"${f(b.y)}\" stroke=\"$color\" stroke-width=\"${f(sw)}\" stroke-linecap=\"round\"/>")
                    a = b
                }
            }
        }
        append("</svg>")
    }
}

private fun f(v: Float): String = String.format(Locale.US, "%.2f", v)

internal fun encodeImageForEmbed(file: File, maxEdge: Int, jpegQuality: Int): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize(maxOf(bounds.outWidth, bounds.outHeight), maxEdge)
    }
    val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
    return try {
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
        baos.toByteArray()
    } finally {
        bmp.recycle()
    }
}

private data class DocxMedia(
    val rId: String,
    val zipPath: String,
    val displayName: String,
    val bytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int
)

internal fun writeDocx(
    context: Context,
    note: Note,
    options: ExportOptions,
    en: Boolean,
    out: OutputStream
) {
    val title = note.title.ifBlank { if (en) "Untitled" else "Başlıksız" }
    val media = mutableListOf<DocxMedia>()
    var nextRelId = 2

    if (options.includeDrawing && note.sheet.lines.isNotEmpty()) {
        val drawingBmp = renderSheetBitmap(note.sheet, options.theme == ExportTheme.LIGHT, options.dpi.canvasWidthPx)
        if (drawingBmp != null) {
            val w = drawingBmp.width
            val h = drawingBmp.height
            val bytes = try {
                ByteArrayOutputStream().use {
                    drawingBmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                    it.toByteArray()
                }
            } finally {
                drawingBmp.recycle()
            }
            if (w > 0 && h > 0) {
                media.add(
                    DocxMedia(
                        rId = "rId${nextRelId++}",
                        zipPath = "word/media/drawing.png",
                        displayName = "drawing.png",
                        bytes = bytes,
                        widthPx = w,
                        heightPx = h
                    )
                )
            }
        }
    }

    if (!options.ignoreImages) {
        val imgs = existingFiles(context, note.images)
        imgs.forEachIndexed { idx, file ->
            val bytes = encodeImageForEmbed(file, options.dpi.maxImageEdge, options.dpi.jpegQuality) ?: return@forEachIndexed
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                media.add(
                    DocxMedia(
                        rId = "rId${nextRelId++}",
                        zipPath = "word/media/image_${idx + 1}.jpg",
                        displayName = file.name,
                        bytes = bytes,
                        widthPx = bounds.outWidth,
                        heightPx = bounds.outHeight
                    )
                )
            }
        }
    }

    val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Default Extension="jpeg" ContentType="image/jpeg"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    val docRelsXml = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        for (item in media) {
            val target = item.zipPath.removePrefix("word/")
            append("""<Relationship Id="${item.rId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="$target"/>""")
        }
        append("</Relationships>")
    }

    val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/><w:color w:val="18181D"/></w:rPr>
    <w:pPr><w:spacing w:after="120" w:line="276" w:lineRule="auto"/></w:pPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Title">
    <w:name w:val="Title"/>
    <w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:sz w:val="44"/><w:color w:val="0D0D0F"/></w:rPr>
    <w:pPr><w:spacing w:after="140"/></w:pPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Meta">
    <w:name w:val="Meta"/>
    <w:basedOn w:val="Normal"/>
    <w:rPr><w:sz w:val="18"/><w:color w:val="686878"/></w:rPr>
    <w:pPr><w:spacing w:after="240"/></w:pPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="Heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:rPr><w:b/><w:sz w:val="28"/><w:color w:val="0D0D0F"/></w:rPr>
    <w:pPr><w:spacing w:before="200" w:after="100"/></w:pPr>
  </w:style>
</w:styles>"""

    val pageWidthTwips = options.pageSize.widthPt * 20
    val pageHeightTwips = options.pageSize.heightPt * 20
    val marginTwips = (options.margin.pt * 20f).toInt()
    val contentWidthPt = options.pageSize.widthPt - options.margin.pt * 2f
    val maxEmuW = (contentWidthPt * 12700f).toLong().coerceAtLeast(914400L)
    val maxEmuH = ((options.pageSize.heightPt - options.margin.pt * 2f) * 0.72f * 12700f).toLong().coerceAtLeast(914400L)

    val documentXml = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
        append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
        append("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
        append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
        append("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
        append("<w:body>")

        // Title
        append("""<w:p><w:pPr><w:pStyle w:val="Title"/></w:pPr><w:r><w:t xml:space="preserve">${escapeXml(title)}</w:t></w:r></w:p>""")

        // Metadata
        val metaLine = buildString {
            append(formatTimestamp(note.modified, en))
            if (note.source.isNotBlank()) {
                append("  ·  ")
                append(note.source)
            }
        }
        append("""<w:p><w:pPr><w:pStyle w:val="Meta"/></w:pPr><w:r><w:t xml:space="preserve">${escapeXml(metaLine)}</w:t></w:r></w:p>""")

        // Body lines
        if (note.body.isNotBlank()) {
            for (line in note.body.lines()) {
                append("""<w:p><w:r><w:t xml:space="preserve">${escapeXml(line)}</w:t></w:r></w:p>""")
            }
        }

        // Drawing + Images
        media.forEachIndexed { idx, item ->
            val aspect = item.heightPx.toDouble() / item.widthPx.toDouble().coerceAtLeast(1.0)
            var cx = maxEmuW
            var cy = (cx * aspect).toLong()
            if (cy > maxEmuH) {
                cy = maxEmuH
                cx = (cy / aspect).toLong().coerceAtLeast(914400L)
            }
            val docPrId = idx + 1
            val safeName = escapeXml(item.displayName)
            append(
                """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""" +
                    """<wp:extent cx="$cx" cy="$cy"/>""" +
                    """<wp:docPr id="$docPrId" name="$safeName"/>""" +
                    """<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect="1"/></wp:cNvGraphicFramePr>""" +
                    """<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
                    """<pic:pic><pic:nvPicPr><pic:cNvPr id="$docPrId" name="$safeName"/><pic:cNvPicPr/></pic:nvPicPr>""" +
                    """<pic:blipFill><a:blip r:embed="${item.rId}"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
                    """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""" +
                    """</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
            )
        }

        // Audio blocks
        if (!options.hideAudio) {
            val audios = existingFiles(context, note.audio)
            if (audios.isNotEmpty()) {
                val heading = if (en) "Audio Recordings" else "Ses Kayıtları"
                append("""<w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>${escapeXml(heading)}</w:t></w:r></w:p>""")
                for (file in audios) {
                    val line = "• ${file.name} (${formatFileSize(file.length())})"
                    append("""<w:p><w:r><w:t xml:space="preserve">${escapeXml(line)}</w:t></w:r></w:p>""")
                }
            }
        }

        append(
            """<w:sectPr><w:pgSz w:w="$pageWidthTwips" w:h="$pageHeightTwips"/>""" +
                """<w:pgMar w:top="$marginTwips" w:right="$marginTwips" w:bottom="$marginTwips" w:left="$marginTwips" w:header="720" w:footer="720" w:gutter="0"/>""" +
                """</w:sectPr>"""
        )
        append("</w:body></w:document>")
    }

    ZipOutputStream(out).use { zip ->
        fun putText(path: String, content: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(content.toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
        }
        putText("[Content_Types].xml", contentTypesXml)
        putText("_rels/.rels", rootRelsXml)
        putText("word/document.xml", documentXml)
        putText("word/_rels/document.xml.rels", docRelsXml)
        putText("word/styles.xml", stylesXml)
        for (item in media) {
            zip.putNextEntry(ZipEntry(item.zipPath))
            zip.write(item.bytes)
            zip.closeEntry()
        }
    }
}

internal fun writeZipBundle(
    context: Context,
    note: Note,
    options: ExportOptions,
    en: Boolean,
    out: OutputStream
): ExportResult {
    var mediaCount = 0
    val hasDrawing = options.includeDrawing && note.sheet.lines.isNotEmpty()
    val drawingName = if (hasDrawing) "drawing.png" else null

    ZipOutputStream(out).use { zip ->
        fun putBytes(path: String, bytes: ByteArray) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(bytes)
            zip.closeEntry()
        }

        val md = buildMarkdown(context, note, options, en, mediaPrefix = "media/", drawingFileName = drawingName)
        putBytes("note.md", md.toByteArray(StandardCharsets.UTF_8))

        val html = buildHtml(context, note, options, en)
        putBytes("note.html", html.toByteArray(StandardCharsets.UTF_8))

        if (hasDrawing) {
            val bmp = renderSheetBitmap(note.sheet, options.theme == ExportTheme.LIGHT, options.dpi.canvasWidthPx)
            if (bmp != null) {
                try {
                    val bytes = ByteArrayOutputStream().use {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                        it.toByteArray()
                    }
                    putBytes("media/drawing.png", bytes)
                    mediaCount++
                } finally {
                    bmp.recycle()
                }
            }
        }

        if (!options.ignoreImages) {
            for (file in existingFiles(context, note.images)) {
                zip.putNextEntry(ZipEntry("media/${file.name}"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                mediaCount++
            }
        }

        if (!options.hideAudio) {
            for (file in existingFiles(context, note.audio)) {
                zip.putNextEntry(ZipEntry("media/${file.name}"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                mediaCount++
            }
        }

        val meta = JSONObject().apply {
            put("id", note.id)
            put("title", note.title)
            put("modified", note.modified)
            put("modifiedIso", formatIsoTimestamp(note.modified))
            put("source", note.source)
            put("tags", JSONArray(extractTags(note.body)))
            put("images", JSONArray(if (options.ignoreImages) emptyList<String>() else note.images))
            put("audio", JSONArray(if (options.hideAudio) emptyList<String>() else note.audio))
            put("strokeCount", if (options.includeDrawing) note.sheet.lines.size else 0)
        }
        putBytes("metadata.json", meta.toString(2).toByteArray(StandardCharsets.UTF_8))
    }

    return ExportResult(exportedNotes = 1, exportedMedia = mediaCount)
}

internal suspend fun Library.exportNoteToUri(
    note: Note,
    uri: Uri,
    options: ExportOptions
): ExportResult = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    resolver.openOutputStream(uri, "wt")?.use { out ->
        when (options.format) {
            ExportFormat.PDF -> {
                writePdf(context, note, options, en, out)
                ExportResult(exportedNotes = 1)
            }
            ExportFormat.MARKDOWN -> {
                val md = buildMarkdown(context, note, options, en)
                out.write(md.toByteArray(StandardCharsets.UTF_8))
                ExportResult(exportedNotes = 1)
            }
            ExportFormat.HTML -> {
                val html = buildHtml(context, note, options, en)
                out.write(html.toByteArray(StandardCharsets.UTF_8))
                ExportResult(exportedNotes = 1)
            }
            ExportFormat.DOCX -> {
                writeDocx(context, note, options, en, out)
                ExportResult(exportedNotes = 1)
            }
            ExportFormat.PNG -> {
                writeNoteImage(context, note, options, en, Bitmap.CompressFormat.PNG, 100, out)
                ExportResult(exportedNotes = 1)
            }
            ExportFormat.JPG -> {
                writeNoteImage(context, note, options, en, Bitmap.CompressFormat.JPEG, options.dpi.jpegQuality, out)
                ExportResult(exportedNotes = 1)
            }
            ExportFormat.ZIP -> writeZipBundle(context, note, options, en, out)
        }
    } ?: error("Cannot open output stream for $uri")
}

internal suspend fun Library.exportSingleMediaToUri(
    fileName: String,
    uri: Uri
): ExportResult = withContext(Dispatchers.IO) {
    val src = File(context.filesDir, fileName)
    require(src.exists() && src.isFile) { "Media file missing: $fileName" }
    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
        src.inputStream().use { it.copyTo(out) }
    } ?: error("Cannot open output stream for $uri")
    ExportResult(exportedNotes = 0, exportedMedia = 1)
}

internal suspend fun Library.exportNoteMediaToTree(
    note: Note,
    treeUri: Uri,
    includeImages: Boolean = true,
    includeAudio: Boolean = true
): ExportResult = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val rootDocUri = treeRootDocUri(treeUri)
    val files = buildList {
        if (includeImages) addAll(existingFiles(context, note.images))
        if (includeAudio) addAll(existingFiles(context, note.audio))
    }
    var count = 0
    for (file in files) {
        val docUri = DocumentsContract.createDocument(resolver, rootDocUri, mediaMimeType(file.name), file.name)
            ?: continue
        resolver.openOutputStream(docUri, "wt")?.use { out ->
            file.inputStream().use { it.copyTo(out) }
            count++
        }
    }
    ExportResult(exportedNotes = 0, exportedMedia = count)
}

internal suspend fun Library.exportFolderMarkdownToTree(
    folderId: Long,
    treeUri: Uri,
    options: ExportOptions,
    liveNote: Note? = null
): ExportResult = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val rootDocUri = treeRootDocUri(treeUri)
    val active = notes.filter { it.trash == 0L }
    val childrenByParent = active.groupBy { it.parent }

    var noteCount = 0
    var mediaCount = 0

    suspend fun exportLevel(parentId: Long, parentDocUri: Uri) {
        val items = childrenByParent[parentId].orEmpty().sortedBy { it.title.lowercase(Locale.ROOT) }
        val usedNames = mutableSetOf<String>()
        var attachmentsDirUri: Uri? = null

        fun uniqueName(base: String, ext: String = ""): String {
            var candidate = if (ext.isEmpty()) base else "$base.$ext"
            var index = 2
            while (!usedNames.add(candidate.lowercase(Locale.ROOT))) {
                candidate = if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
                index++
            }
            return candidate
        }

        fun ensureAttachmentsDir(): Uri? {
            if (attachmentsDirUri == null) {
                attachmentsDirUri = DocumentsContract.createDocument(
                    resolver,
                    parentDocUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    "attachments"
                )
            }
            return attachmentsDirUri
        }

        for (item in items) {
            if (item.kind == Kind.FOLDER || item.kind == Kind.BOOK) {
                val dirName = uniqueName(sanitizeFileName(item.title, if (en) "Folder" else "Klasor"))
                val subDirUri = DocumentsContract.createDocument(
                    resolver,
                    parentDocUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    dirName
                ) ?: continue
                exportLevel(item.id, subDirUri)
            } else {
                val fullNote = if (liveNote != null && liveNote.id == item.id) {
                    liveNote
                } else {
                    full(item.id) ?: item
                }
                val baseName = sanitizeFileName(fullNote.title, if (en) "Untitled" else "Basliksiz")
                val mdFileName = uniqueName(baseName, "md")

                var drawingName: String? = null
                val hasDrawing = options.includeDrawing && fullNote.sheet.lines.isNotEmpty()
                val imgs = if (options.ignoreImages) emptyList() else existingFiles(context, fullNote.images)
                val audios = if (options.hideAudio) emptyList() else existingFiles(context, fullNote.audio)
                val hasAttachments = hasDrawing || imgs.isNotEmpty() || audios.isNotEmpty()

                if (hasAttachments) {
                    val attUri = ensureAttachmentsDir()
                    if (attUri != null) {
                        if (hasDrawing) {
                            val bmp = renderSheetBitmap(
                                fullNote.sheet,
                                options.theme == ExportTheme.LIGHT,
                                options.dpi.canvasWidthPx
                            )
                            if (bmp != null) {
                                try {
                                    val name = "${baseName}_drawing.png"
                                    val drawUri = DocumentsContract.createDocument(resolver, attUri, "image/png", name)
                                    if (drawUri != null) {
                                        resolver.openOutputStream(drawUri, "wt")?.use { out ->
                                            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                                        }
                                        drawingName = name
                                        mediaCount++
                                    }
                                } finally {
                                    bmp.recycle()
                                }
                            }
                        }
                        for (file in imgs + audios) {
                            val mUri = DocumentsContract.createDocument(resolver, attUri, mediaMimeType(file.name), file.name)
                                ?: continue
                            resolver.openOutputStream(mUri, "wt")?.use { out ->
                                file.inputStream().use { it.copyTo(out) }
                                mediaCount++
                            }
                        }
                    }
                }

                val mdContent = buildMarkdown(
                    context = context,
                    note = fullNote,
                    options = options,
                    en = en,
                    mediaPrefix = if (hasAttachments) "attachments/" else "",
                    drawingFileName = drawingName
                )
                val mdUri = DocumentsContract.createDocument(resolver, parentDocUri, "text/markdown", mdFileName)
                    ?: continue
                resolver.openOutputStream(mdUri, "wt")?.use { out ->
                    out.write(mdContent.toByteArray(StandardCharsets.UTF_8))
                    noteCount++
                }
            }
        }
    }

    val startUri = if (folderId != 0L) {
        val folder = find(folderId)
        val dirName = sanitizeFileName(folder?.title.orEmpty(), if (en) "SparkNote" else "SparkNote")
        DocumentsContract.createDocument(resolver, rootDocUri, DocumentsContract.Document.MIME_TYPE_DIR, dirName)
            ?: rootDocUri
    } else {
        rootDocUri
    }

    exportLevel(folderId, startUri)
    ExportResult(exportedNotes = noteCount, exportedMedia = mediaCount)
}

private fun treeRootDocUri(treeUri: Uri): Uri {
    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
    return DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
}
