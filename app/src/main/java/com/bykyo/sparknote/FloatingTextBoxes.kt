package com.bykyo.sparknote

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

enum class TextAlignMode(val code: Int, val tr: String, val en: String) {
    START(0, "Sola dayalı", "Align left"),
    CENTER(1, "Ortala", "Align center"),
    END(2, "Sağa dayalı", "Align right"),
    JUSTIFY(3, "İki yana yasla", "Justify");

    fun toCompose(): TextAlign = when (this) {
        START -> TextAlign.Start
        CENTER -> TextAlign.Center
        END -> TextAlign.End
        JUSTIFY -> TextAlign.Justify
    }

    companion object {
        fun fromCode(code: Int): TextAlignMode = entries.firstOrNull { it.code == code } ?: START
    }
}

enum class NoteFontKind(val code: Int, val tr: String, val en: String) {
    SANS(0, "Sans", "Sans"),
    SERIF(1, "Serif", "Serif"),
    MONO(2, "Kod", "Mono");

    fun toCompose(): FontFamily = when (this) {
        SANS -> Inter
        SERIF -> FontFamily.Serif
        MONO -> FontFamily.Monospace
    }

    companion object {
        fun fromCode(code: Int): NoteFontKind = entries.firstOrNull { it.code == code } ?: SANS
    }
}

data class NoteTextFormat(
    val align: TextAlignMode = TextAlignMode.START,
    val fontSizeSp: Float = 16f,
    val lineHeightMultiplier: Float = 1.5f,
    val fontKind: NoteFontKind = NoteFontKind.SANS
) {
    fun toTextStyle(color: Color): TextStyle = Body.copy(
        color = color,
        fontFamily = fontKind.toCompose(),
        fontSize = fontSizeSp.coerceIn(12f, 28f).sp,
        lineHeight = (fontSizeSp.coerceIn(12f, 28f) * lineHeightMultiplier.coerceIn(1.15f, 2.1f)).sp,
        textAlign = align.toCompose()
    )
}

object NoteTextFormatStore {
    private const val PREFS = "note_text_formats"

    fun load(context: Context, noteId: Long): NoteTextFormat {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(noteId.toString(), null) ?: return NoteTextFormat()
        return runCatching {
            val obj = JSONObject(raw)
            NoteTextFormat(
                align = TextAlignMode.fromCode(obj.optInt("align", 0)),
                fontSizeSp = obj.optDouble("size", 16.0).toFloat().coerceIn(12f, 28f),
                lineHeightMultiplier = obj.optDouble("lh", 1.5).toFloat().coerceIn(1.15f, 2.1f),
                fontKind = NoteFontKind.fromCode(obj.optInt("font", 0))
            )
        }.getOrDefault(NoteTextFormat())
    }

    fun save(context: Context, noteId: Long, format: NoteTextFormat) {
        val obj = JSONObject().apply {
            put("align", format.align.code)
            put("size", format.fontSizeSp.toDouble())
            put("lh", format.lineHeightMultiplier.toDouble())
            put("font", format.fontKind.code)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(noteId.toString(), obj.toString())
            .apply()
    }

    fun remove(context: Context, noteId: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(noteId.toString())
            .apply()
    }
}

data class FloatingTextBox(
    val id: Long = UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE),
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float = 200f,
    val text: String = "",
    val fontSizeSp: Float = 15f,
    val align: TextAlignMode = TextAlignMode.START,
    val colorIndex: Int = 0,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underlined: Boolean = false,
    val boxed: Boolean = true
)

object FloatingTextBoxStore {
    private fun fileFor(context: Context, noteId: Long): File =
        File(context.filesDir, "tboxes_$noteId.json")

    fun serialize(boxes: List<FloatingTextBox>): String = buildString {
        append("SNTB1\n")
        for (b in boxes) {
            val encodedText = java.util.Base64.getEncoder().encodeToString(b.text.toByteArray(Charsets.UTF_8))
            append(b.id).append('|')
            append(b.xDp).append('|')
            append(b.yDp).append('|')
            append(b.widthDp).append('|')
            append(b.fontSizeSp).append('|')
            append(b.align.code).append('|')
            append(b.colorIndex).append('|')
            append(if (b.bold) 1 else 0).append('|')
            append(if (b.italic) 1 else 0).append('|')
            append(if (b.underlined) 1 else 0).append('|')
            append(if (b.boxed) 1 else 0).append('|')
            append(encodedText).append('\n')
        }
    }

    fun deserialize(raw: String): List<FloatingTextBox> {
        if (raw.isBlank()) return emptyList()
        if (raw.startsWith("SNTB1")) {
            return raw.lineSequence()
                .drop(1)
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    runCatching {
                        val parts = line.split('|', limit = 12)
                        if (parts.size < 12) return@mapNotNull null
                        FloatingTextBox(
                            id = parts[0].toLong(),
                            xDp = parts[1].toFloat(),
                            yDp = parts[2].toFloat(),
                            widthDp = parts[3].toFloat().coerceIn(90f, 640f),
                            fontSizeSp = parts[4].toFloat().coerceIn(11f, 32f),
                            align = TextAlignMode.fromCode(parts[5].toInt()),
                            colorIndex = parts[6].toInt().coerceIn(0, InkPalette.swatches.lastIndex),
                            bold = parts[7] == "1",
                            italic = parts[8] == "1",
                            underlined = parts[9] == "1",
                            boxed = parts[10] == "1",
                            text = java.util.Base64.getDecoder().decode(parts[11]).toString(Charsets.UTF_8)
                        )
                    }.getOrNull()
                }
                .toList()
        }
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                FloatingTextBox(
                    id = o.optLong("id", UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE)),
                    xDp = o.optDouble("x", 24.0).toFloat(),
                    yDp = o.optDouble("y", 40.0).toFloat(),
                    widthDp = o.optDouble("w", 200.0).toFloat().coerceIn(90f, 640f),
                    text = o.optString("t", ""),
                    fontSizeSp = o.optDouble("s", 15.0).toFloat().coerceIn(11f, 32f),
                    align = TextAlignMode.fromCode(o.optInt("a", 0)),
                    colorIndex = o.optInt("c", 0).coerceIn(0, InkPalette.swatches.lastIndex),
                    bold = o.optBoolean("b", false),
                    italic = o.optBoolean("i", false),
                    underlined = o.optBoolean("u", false),
                    boxed = o.optBoolean("box", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun load(context: Context, noteId: Long): List<FloatingTextBox> {
        val file = fileFor(context, noteId)
        if (!file.exists()) return emptyList()
        return runCatching {
            val encoded = file.readText()
            val plain = runCatching { Vault.decode(encoded) }.getOrDefault(encoded)
            deserialize(plain)
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, noteId: Long, boxes: List<FloatingTextBox>) {
        val file = fileFor(context, noteId)
        if (boxes.isEmpty()) {
            runCatching { file.delete() }
            return
        }
        runCatching {
            val json = serialize(boxes)
            val encoded = runCatching { Vault.encode(json) }.getOrDefault(json)
            file.writeText(encoded)
        }
    }

    fun purge(context: Context, noteId: Long) {
        runCatching { fileFor(context, noteId).delete() }
        NoteTextFormatStore.remove(context, noteId)
    }
}

@Composable
internal fun FloatingTextBoxOverlayItem(
    box: FloatingTextBox,
    selected: Boolean,
    readOnly: Boolean,
    paperLight: Boolean,
    viewportScale: Float,
    viewportOffsetX: Float,
    viewportOffsetY: Float,
    autoFocus: Boolean,
    onSelect: () -> Unit,
    onUpdate: (FloatingTextBox) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    val scale = viewportScale.coerceAtLeast(0.25f)

    val screenX = (box.xDp * density.density * scale + viewportOffsetX).roundToInt()
    val screenY = (box.yDp * density.density * scale + viewportOffsetY).roundToInt()
    val boxWidthDp = (box.widthDp * scale).coerceIn(96f, 680f).dp
    val textColor = InkPalette.color(box.colorIndex, paperLight)
    val cardBgColor = when {
        !box.boxed -> if (selected) (if (paperLight) Color(0x180D0D0F) else Color(0x28F5F5F7)) else Color.Transparent
        paperLight -> Color(0xF5FFFFFF)
        else -> Color(0xEA18181D)
    }
    val borderColor = when {
        selected -> Gold
        box.boxed -> if (paperLight) Color(0xFFD0D7E5) else Color(0xFF333340)
        else -> Color.Transparent
    }

    LaunchedEffect(autoFocus, selected) {
        if (autoFocus && selected && !readOnly) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .offset { IntOffset(screenX, screenY) }
            .width(boxWidthDp)
    ) {
        // Mini floating toolbar when selected
        if (selected && !readOnly) {
            Row(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardBg.copy(alpha = 0.96f))
                    .border(1.dp, Gold.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Drag handle
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Gold.copy(alpha = 0.16f))
                        .pointerInput(box.id, scale) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                val dxDp = drag.x / (density.density * scale)
                                val dyDp = drag.y / (density.density * scale)
                                onUpdate(box.copy(xDp = box.xDp + dxDp, yDp = box.yDp + dyDp))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.OpenWith, tx("Taşı", "Move"), tint = Gold, modifier = Modifier.size(16.dp))
                }

                // Alignment cycle button
                val alignIcon = when (box.align) {
                    TextAlignMode.START -> Icons.AutoMirrored.Rounded.FormatAlignLeft
                    TextAlignMode.CENTER -> Icons.Rounded.FormatAlignCenter
                    TextAlignMode.END -> Icons.AutoMirrored.Rounded.FormatAlignRight
                    TextAlignMode.JUSTIFY -> Icons.Rounded.FormatAlignJustify
                }
                MiniBoxChip(
                    active = box.align != TextAlignMode.START,
                    onClick = {
                        val next = TextAlignMode.fromCode((box.align.code + 1) % TextAlignMode.entries.size)
                        onUpdate(box.copy(align = next))
                    }
                ) {
                    Icon(alignIcon, tx(box.align.tr, box.align.en), tint = Paper, modifier = Modifier.size(16.dp))
                }

                MiniBoxChip(active = box.bold, onClick = { onUpdate(box.copy(bold = !box.bold)) }) {
                    Icon(Icons.Rounded.FormatBold, tx("Kalın", "Bold"), tint = if (box.bold) OnGold else Paper, modifier = Modifier.size(16.dp))
                }
                MiniBoxChip(active = box.italic, onClick = { onUpdate(box.copy(italic = !box.italic)) }) {
                    Icon(Icons.Rounded.FormatItalic, tx("İtalik", "Italic"), tint = if (box.italic) OnGold else Paper, modifier = Modifier.size(16.dp))
                }
                MiniBoxChip(active = box.underlined, onClick = { onUpdate(box.copy(underlined = !box.underlined)) }) {
                    Icon(Icons.Rounded.FormatUnderlined, tx("Altı çizili", "Underline"), tint = if (box.underlined) OnGold else Paper, modifier = Modifier.size(16.dp))
                }

                // Font size - / +
                MiniBoxChip(active = false, onClick = {
                    onUpdate(box.copy(fontSizeSp = (box.fontSizeSp - 2f).coerceAtLeast(11f)))
                }) {
                    Text("A-", style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                }
                MiniBoxChip(active = false, onClick = {
                    onUpdate(box.copy(fontSizeSp = (box.fontSizeSp + 2f).coerceAtMost(30f)))
                }) {
                    Text("A+", style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                }

                // Color cycle dot
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Lift)
                        .clickable {
                            onUpdate(box.copy(colorIndex = (box.colorIndex + 1) % InkPalette.swatches.size))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(InkPalette.color(box.colorIndex, false))
                            .border(1.dp, Paper.copy(alpha = 0.5f), CircleShape)
                    )
                }

                // Boxed frame toggle
                MiniBoxChip(active = box.boxed, onClick = { onUpdate(box.copy(boxed = !box.boxed)) }) {
                    Icon(
                        Icons.Rounded.CheckBoxOutlineBlank,
                        tx("Kutu çerçevesi", "Box frame"),
                        tint = if (box.boxed) OnGold else Paper,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Duplicate
                MiniBoxChip(active = false, onClick = onDuplicate) {
                    Icon(Icons.Rounded.ContentCopy, tx("Çoğalt", "Duplicate"), tint = Paper, modifier = Modifier.size(15.dp))
                }

                // Delete
                MiniBoxChip(active = false, onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, tx("Sil", "Delete"), tint = Danger, modifier = Modifier.size(16.dp))
                }
            }
        }

        // The actual floating text box body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cardBgColor)
                .border(
                    width = if (selected) 1.5.dp else if (box.boxed) 1.dp else 0.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable(enabled = !selected) { onSelect() }
        ) {
            Column(Modifier.fillMaxWidth()) {
                // Top subtle drag strip so user can drag even without clicking tiny icon
                if (selected && !readOnly) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .background(Gold.copy(alpha = 0.14f))
                            .pointerInput(box.id, scale) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    val dxDp = drag.x / (density.density * scale)
                                    val dyDp = drag.y / (density.density * scale)
                                    onUpdate(box.copy(xDp = box.xDp + dxDp, yDp = box.yDp + dyDp))
                                }
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.DragIndicator,
                            null,
                            tint = Gold,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                val scaledSp = (box.fontSizeSp * scale).coerceIn(9f, 44f).sp
                val style = TextStyle(
                    fontFamily = Inter,
                    fontSize = scaledSp,
                    lineHeight = (scaledSp.value * 1.38f).sp,
                    color = textColor,
                    fontWeight = if (box.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (box.italic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = if (box.underlined) TextDecoration.Underline else TextDecoration.None,
                    textAlign = box.align.toCompose()
                )

                BasicTextField(
                    value = box.text,
                    onValueChange = { onUpdate(box.copy(text = it)) },
                    enabled = !readOnly && selected,
                    readOnly = readOnly,
                    textStyle = style,
                    cursorBrush = SolidColor(if (paperLight) SheetInk else Gold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        if (box.text.isEmpty()) {
                            Text(
                                tx("Metin kutusu…", "Text box…"),
                                style = style.copy(color = (if (paperLight) Color(0xFF686878) else Meta).copy(alpha = 0.75f))
                            )
                        }
                        inner()
                    }
                )
            }

            // Right-bottom width resize handle when selected
            if (selected && !readOnly) {
                var accumResize by remember(box.id) { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Gold)
                        .pointerInput(box.id, scale) {
                            detectDragGestures(
                                onDragStart = { accumResize = 0f },
                                onDrag = { change, drag ->
                                    change.consume()
                                    val dwDp = drag.x / (density.density * scale)
                                    val nextW = (box.widthDp + dwDp).coerceIn(100f, 560f)
                                    onUpdate(box.copy(widthDp = nextW))
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("↔", style = Small.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = OnGold)
                }
            }
        }
    }
}

@Composable
private fun MiniBoxChip(
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .height(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Gold else Lift)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
