package com.bykyo.sparknote

import android.content.Context
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

internal data class TextPatch(
    val start: Int,
    val deleteCount: Int,
    val inserted: String
) {
    fun applyTo(text: String): String {
        val s = start.coerceIn(0, text.length)
        val e = (s + deleteCount).coerceIn(s, text.length)
        return buildString(text.length - (e - s) + inserted.length) {
            append(text, 0, s)
            append(inserted)
            append(text, e, text.length)
        }
    }

    fun applyPartial(text: String, fraction: Float): String {
        if (fraction >= 1f || inserted.length <= 1) return applyTo(text)
        val count = (inserted.length * fraction).toInt().coerceIn(0, inserted.length)
        val s = start.coerceIn(0, text.length)
        val e = (s + deleteCount).coerceIn(s, text.length)
        return buildString(text.length - (e - s) + count) {
            append(text, 0, s)
            append(inserted, 0, count)
            append(text, e, text.length)
        }
    }
}

internal sealed class ReplayEvent {
    data class Snapshot(
        val title: String,
        val body: String,
        val light: Boolean,
        val pattern: Int,
        val pageWidth: Float,
        val lines: List<Stroke>
    ) : ReplayEvent()

    data class TitlePatch(val patch: TextPatch) : ReplayEvent()
    data class BodyPatch(val patch: TextPatch) : ReplayEvent()
    data class PaperStyle(val light: Boolean, val pattern: Int, val pageWidth: Float) : ReplayEvent()
    data class StrokeAdd(val stroke: Stroke) : ReplayEvent()
    data class StrokeRemove(val uids: List<Long>) : ReplayEvent()
    data class StrokeReplace(val lines: List<Stroke>) : ReplayEvent()
}

internal data class ReplayFrame(
    val title: String = "",
    val body: String = "",
    val light: Boolean = false,
    val pattern: Int = 0,
    val pageWidth: Float = 0f,
    val strokes: List<Stroke> = emptyList(),
    val activeStroke: Stroke? = null,
    val activePointCount: Int = 0,
    val focusY: Float? = null
)

internal class ReplayTimeline(val events: List<ReplayEvent>) {
    private data class Segment(
        val eventIndex: Int,
        val startTick: Int,
        val tickCount: Int
    )

    private data class Checkpoint(
        val eventIndex: Int,
        val state: MutableState
    )

    private class MutableState(
        var title: String = "",
        var body: String = "",
        var light: Boolean = false,
        var pattern: Int = 0,
        var pageWidth: Float = 0f,
        val strokes: MutableList<Stroke> = mutableListOf()
    ) {
        fun copy(): MutableState = MutableState(
            title = title,
            body = body,
            light = light,
            pattern = pattern,
            pageWidth = pageWidth,
            strokes = strokes.toMutableList()
        )

        fun apply(event: ReplayEvent) {
            when (event) {
                is ReplayEvent.Snapshot -> {
                    title = event.title
                    body = event.body
                    light = event.light
                    pattern = event.pattern
                    pageWidth = event.pageWidth
                    strokes.clear()
                    strokes.addAll(event.lines)
                }
                is ReplayEvent.TitlePatch -> title = event.patch.applyTo(title)
                is ReplayEvent.BodyPatch -> body = event.patch.applyTo(body)
                is ReplayEvent.PaperStyle -> {
                    light = event.light
                    pattern = event.pattern
                    pageWidth = event.pageWidth
                }
                is ReplayEvent.StrokeAdd -> strokes.add(event.stroke)
                is ReplayEvent.StrokeRemove -> {
                    if (event.uids.isNotEmpty()) {
                        val removeSet = event.uids.toHashSet()
                        strokes.removeAll { it.uid in removeSet }
                    }
                }
                is ReplayEvent.StrokeReplace -> {
                    strokes.clear()
                    strokes.addAll(event.lines)
                }
            }
        }
    }

    private val segments: List<Segment>
    private val checkpoints: List<Checkpoint>
    val totalTicks: Int
    val actionCount: Int

    init {
        val segs = ArrayList<Segment>(events.size)
        val cps = ArrayList<Checkpoint>()
        val state = MutableState()
        var cursor = 0
        var actions = 0
        cps.add(Checkpoint(0, state.copy()))

        for (i in events.indices) {
            val ev = events[i]
            val ticks = ticksFor(ev)
            if (ev !is ReplayEvent.Snapshot) actions++
            if (ticks > 0) {
                segs.add(Segment(i, cursor, ticks))
                cursor += ticks
            }
            state.apply(ev)
            if ((i + 1) % CHECKPOINT_INTERVAL == 0) {
                cps.add(Checkpoint(i + 1, state.copy()))
            }
        }
        if (cursor == 0 && events.isNotEmpty()) {
            segs.add(Segment(events.lastIndex, 0, 1))
            cursor = 1
        }
        segments = segs
        checkpoints = cps
        totalTicks = cursor
        actionCount = if (actions > 0) actions else if (events.isNotEmpty()) 1 else 0
    }

    val isEmpty: Boolean get() = events.isEmpty()

    fun frameAt(tickPosition: Float): ReplayFrame {
        if (events.isEmpty()) return ReplayFrame()
        val clamped = tickPosition.coerceIn(0f, totalTicks.toFloat())
        if (clamped >= totalTicks.toFloat()) {
            val state = stateBefore(events.size)
            return ReplayFrame(
                title = state.title,
                body = state.body,
                light = state.light,
                pattern = state.pattern,
                pageWidth = state.pageWidth,
                strokes = state.strokes.toList()
            )
        }

        val segIdx = findSegment(clamped)
        val seg = segments[segIdx]
        val state = stateBefore(seg.eventIndex)
        val event = events[seg.eventIndex]
        val local = ((clamped - seg.startTick) / seg.tickCount.coerceAtLeast(1)).coerceIn(0f, 1f)

        return when (event) {
            is ReplayEvent.StrokeAdd -> {
                val totalPts = event.stroke.points.size
                val shown = (local * totalPts).toInt().coerceIn(1, totalPts)
                val tipY = event.stroke.points.getOrNull(shown - 1)?.y
                ReplayFrame(
                    title = state.title,
                    body = state.body,
                    light = state.light,
                    pattern = state.pattern,
                    pageWidth = state.pageWidth,
                    strokes = state.strokes.toList(),
                    activeStroke = event.stroke,
                    activePointCount = shown,
                    focusY = tipY
                )
            }
            is ReplayEvent.BodyPatch -> {
                val nextBody = event.patch.applyPartial(state.body, local)
                ReplayFrame(
                    title = state.title,
                    body = nextBody,
                    light = state.light,
                    pattern = state.pattern,
                    pageWidth = state.pageWidth,
                    strokes = state.strokes.toList()
                )
            }
            is ReplayEvent.TitlePatch -> {
                val nextTitle = event.patch.applyPartial(state.title, local)
                ReplayFrame(
                    title = nextTitle,
                    body = state.body,
                    light = state.light,
                    pattern = state.pattern,
                    pageWidth = state.pageWidth,
                    strokes = state.strokes.toList()
                )
            }
            else -> {
                if (event is ReplayEvent.Snapshot || local >= 0.5f) state.apply(event)
                ReplayFrame(
                    title = state.title,
                    body = state.body,
                    light = state.light,
                    pattern = state.pattern,
                    pageWidth = state.pageWidth,
                    strokes = state.strokes.toList()
                )
            }
        }
    }

    private fun findSegment(tick: Float): Int {
        var lo = 0
        var hi = segments.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val s = segments[mid]
            when {
                tick < s.startTick -> hi = mid - 1
                tick >= s.startTick + s.tickCount -> lo = mid + 1
                else -> return mid
            }
        }
        return lo.coerceIn(0, segments.lastIndex)
    }

    private fun stateBefore(targetEventIndex: Int): MutableState {
        val cpIndex = (targetEventIndex / CHECKPOINT_INTERVAL).coerceIn(0, checkpoints.lastIndex)
        val cp = checkpoints[cpIndex]
        val state = cp.state.copy()
        for (i in cp.eventIndex until targetEventIndex) {
            state.apply(events[i])
        }
        return state
    }

    companion object {
        private const val CHECKPOINT_INTERVAL = 48
        const val BASE_TICKS_PER_SECOND = 16f

        private fun ticksFor(event: ReplayEvent): Int = when (event) {
            is ReplayEvent.Snapshot -> 0
            is ReplayEvent.TitlePatch -> (event.patch.inserted.length / 4).coerceIn(1, 6)
            is ReplayEvent.BodyPatch -> (event.patch.inserted.length / 6).coerceIn(1, 10)
            is ReplayEvent.PaperStyle -> 2
            is ReplayEvent.StrokeAdd -> (event.stroke.points.size / 4).coerceIn(3, 18)
            is ReplayEvent.StrokeRemove -> 2
            is ReplayEvent.StrokeReplace -> 2
        }
    }
}

object Replay {
    private const val DIR_NAME = "replay"
    private const val FORMAT_VERSION: Byte = 1
    private const val MAX_FRAME_BYTES = 16 * 1024 * 1024
    private const val MAX_TEXT_BYTES = 8 * 1024 * 1024

    private const val TYPE_SNAPSHOT: Byte = 1
    private const val TYPE_TITLE_PATCH: Byte = 2
    private const val TYPE_BODY_PATCH: Byte = 3
    private const val TYPE_PAPER_STYLE: Byte = 4
    private const val TYPE_STROKE_ADD: Byte = 5
    private const val TYPE_STROKE_REMOVE: Byte = 6
    private const val TYPE_STROKE_REPLACE: Byte = 7

    private val generations = ConcurrentHashMap<Long, AtomicLong>()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "sparknote-replay-io").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }

    private fun generationOf(id: Long): AtomicLong =
        generations.computeIfAbsent(id) { AtomicLong(0L) }

    /**
     * Called on the UI thread inside Editor's change().
     * Performs only O(1) reference/equality checks on the caller thread and dispatches
     * diff calculation, Vault sealing, and append-only disk IO to a serial background worker.
     * Idle time between edits is never stored.
     */
    fun record(context: Context, before: Note, after: Note) {
        if (before.id != after.id) return
        val sameSheet = before.sheet === after.sheet || (
            before.sheet.light == after.sheet.light &&
                before.sheet.pattern == after.sheet.pattern &&
                before.sheet.pageWidth == after.sheet.pageWidth &&
                before.sheet.lines === after.sheet.lines
            )
        if (before.title === after.title && before.body === after.body && sameSheet) return
        if (sameSheet && before.title == after.title && before.body == after.body) return

        val appContext = context.applicationContext
        val gen = generationOf(before.id).get()
        executor.execute {
            if (generationOf(before.id).get() != gen) return@execute
            appendDiff(appContext, before, after)
        }
    }

    /**
     * Called when a note is permanently deleted after confirmation.
     * Invalidates any queued writes for this note id and deletes its encrypted replay log.
     */
    fun purge(context: Context, id: Long) {
        val appContext = context.applicationContext
        val nextGen = generationOf(id).incrementAndGet()
        executor.execute {
            if (generationOf(id).get() != nextGen) return@execute
            runCatching {
                val file = logFile(appContext, id)
                if (file.exists()) file.delete()
            }
        }
    }

    internal suspend fun loadTimeline(context: Context, id: Long, fallbackNote: Note? = null): ReplayTimeline {
        val appContext = context.applicationContext
        return suspendCancellableCoroutine { cont ->
            executor.execute {
                val rawEvents = runCatching { readEvents(appContext, id) }.getOrElse { emptyList() }
                val finalEvents = if (rawEvents.isNotEmpty()) {
                    val tl = ReplayTimeline(rawEvents)
                    val endFrame = tl.frameAt(tl.totalTicks.toFloat())
                    val merged = ArrayList(rawEvents)
                    if (fallbackNote != null) {
                        if (endFrame.title != fallbackNote.title) {
                            computeTextPatch(endFrame.title, fallbackNote.title)?.let { merged.add(ReplayEvent.TitlePatch(it)) }
                        }
                        if (endFrame.body != fallbackNote.body) {
                            computeTextPatch(endFrame.body, fallbackNote.body)?.let { merged.add(ReplayEvent.BodyPatch(it)) }
                        }
                        if (endFrame.strokes.size != fallbackNote.sheet.lines.size && fallbackNote.sheet.lines.isNotEmpty()) {
                            merged.add(ReplayEvent.StrokeReplace(fallbackNote.sheet.lines))
                        }
                    }
                    merged
                } else if (fallbackNote != null && hasVisibleContent(fallbackNote)) {
                    synthesizeTimelineEvents(fallbackNote)
                } else {
                    emptyList()
                }
                val timeline = runCatching { ReplayTimeline(finalEvents) }
                    .getOrElse { ReplayTimeline(emptyList()) }
                if (cont.isActive) cont.resume(timeline)
            }
        }
    }

    private fun synthesizeTimelineEvents(note: Note): List<ReplayEvent> {
        val events = ArrayList<ReplayEvent>()
        events.add(ReplayEvent.PaperStyle(note.sheet.light, note.sheet.pattern, note.sheet.pageWidth))
        if (note.title.isNotEmpty()) {
            var pos = 0
            while (pos < note.title.length) {
                val end = (pos + 6).coerceAtMost(note.title.length)
                events.add(ReplayEvent.TitlePatch(TextPatch(pos, 0, note.title.substring(pos, end))))
                pos = end
            }
        }
        if (note.body.isNotEmpty()) {
            var pos = 0
            while (pos < note.body.length) {
                val end = (pos + 12).coerceAtMost(note.body.length)
                events.add(ReplayEvent.BodyPatch(TextPatch(pos, 0, note.body.substring(pos, end))))
                pos = end
            }
        }
        for (stroke in note.sheet.lines) {
            events.add(ReplayEvent.StrokeAdd(stroke))
        }
        return events
    }

    private fun logFile(context: Context, id: Long): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.rpl")
    }

    private fun appendDiff(context: Context, before: Note, after: Note) {
        val diffEvents = buildDiffEvents(before, after)
        if (diffEvents.isEmpty()) return

        runCatching {
            val file = logFile(context, after.id)
            val batch = ArrayList<ReplayEvent>(diffEvents.size + 1)
            if ((!file.exists() || file.length() == 0L) && hasVisibleContent(before)) {
                batch.add(
                    ReplayEvent.Snapshot(
                        title = before.title,
                        body = before.body,
                        light = before.sheet.light,
                        pattern = before.sheet.pattern,
                        pageWidth = before.sheet.pageWidth,
                        lines = before.sheet.lines
                    )
                )
            }
            batch.addAll(diffEvents)

            val plain = encodeBatch(batch)
            val sealed = Vault.seal(plain)
            FileOutputStream(file, true).use { fos ->
                DataOutputStream(fos).use { out ->
                    out.writeInt(sealed.size)
                    out.write(sealed)
                    out.flush()
                }
            }
        }
    }

    private fun hasVisibleContent(note: Note): Boolean =
        note.title.isNotEmpty() ||
            note.body.isNotEmpty() ||
            note.sheet.lines.isNotEmpty() ||
            note.sheet.light ||
            note.sheet.pattern != 0

    internal fun buildDiffEvents(before: Note, after: Note): List<ReplayEvent> {
        val out = ArrayList<ReplayEvent>(4)

        if (before.sheet.light != after.sheet.light ||
            before.sheet.pattern != after.sheet.pattern ||
            before.sheet.pageWidth != after.sheet.pageWidth
        ) {
            out.add(ReplayEvent.PaperStyle(after.sheet.light, after.sheet.pattern, after.sheet.pageWidth))
        }

        if (before.title != after.title) {
            computeTextPatch(before.title, after.title)?.let { out.add(ReplayEvent.TitlePatch(it)) }
        }

        if (before.body != after.body) {
            computeTextPatch(before.body, after.body)?.let { out.add(ReplayEvent.BodyPatch(it)) }
        }

        if (before.sheet.lines !== after.sheet.lines) {
            computeStrokeEvents(before.sheet.lines, after.sheet.lines, out)
        }

        return out
    }

    internal fun computeTextPatch(before: String, after: String): TextPatch? {
        if (before == after) return null
        val minLen = minOf(before.length, after.length)
        var prefix = 0
        while (prefix < minLen && before[prefix] == after[prefix]) prefix++
        var beforeEnd = before.length
        var afterEnd = after.length
        while (beforeEnd > prefix && afterEnd > prefix && before[beforeEnd - 1] == after[afterEnd - 1]) {
            beforeEnd--
            afterEnd--
        }
        return TextPatch(prefix, beforeEnd - prefix, after.substring(prefix, afterEnd))
    }

    private fun computeStrokeEvents(
        before: List<Stroke>,
        after: List<Stroke>,
        out: MutableList<ReplayEvent>
    ) {
        if (before.size == after.size) {
            var identical = true
            for (i in before.indices) {
                if (before[i].uid != after[i].uid) {
                    identical = false
                    break
                }
            }
            if (identical) return
        }

        // Fast path: appended one or more strokes
        if (after.size > before.size) {
            var prefixMatch = true
            for (i in before.indices) {
                if (before[i].uid != after[i].uid) {
                    prefixMatch = false
                    break
                }
            }
            if (prefixMatch) {
                for (i in before.size until after.size) {
                    out.add(ReplayEvent.StrokeAdd(after[i]))
                }
                return
            }
        }

        // Fast path: erased one or more strokes while preserving order
        if (after.size < before.size) {
            val removed = ArrayList<Long>(before.size - after.size)
            var j = 0
            for (i in before.indices) {
                if (j < after.size && before[i].uid == after[j].uid) {
                    j++
                } else {
                    removed.add(before[i].uid)
                }
            }
            if (j == after.size) {
                if (removed.isNotEmpty()) out.add(ReplayEvent.StrokeRemove(removed))
                return
            }
        }

        // Fallback: general replacement (e.g. complex undo/redo or reorder)
        out.add(ReplayEvent.StrokeReplace(after))
    }

    private fun readEvents(context: Context, id: Long): List<ReplayEvent> {
        val file = logFile(context, id)
        if (!file.exists() || file.length() == 0L) return emptyList()
        val result = ArrayList<ReplayEvent>()
        FileInputStream(file).buffered().use { fis ->
            val input = DataInputStream(fis)
            while (true) {
                val frameLen = try {
                    input.readInt()
                } catch (_: EOFException) {
                    break
                }
                if (frameLen <= 0 || frameLen > MAX_FRAME_BYTES) break
                val sealed = ByteArray(frameLen)
                try {
                    input.readFully(sealed)
                } catch (_: EOFException) {
                    break
                }
                val plain = runCatching { Vault.open(sealed) }.getOrNull() ?: break
                runCatching { decodeBatch(plain, result) }.onFailure { break }
            }
        }
        return result
    }

    private fun encodeBatch(events: List<ReplayEvent>): ByteArray {
        val baos = ByteArrayOutputStream(256)
        DataOutputStream(baos).use { out ->
            out.writeByte(FORMAT_VERSION.toInt())
            out.writeShort(events.size)
            for (event in events) {
                when (event) {
                    is ReplayEvent.Snapshot -> {
                        out.writeByte(TYPE_SNAPSHOT.toInt())
                        out.writeText(event.title)
                        out.writeText(event.body)
                        out.writeBoolean(event.light)
                        out.writeInt(event.pattern)
                        out.writeFloat(event.pageWidth)
                        out.writeStrokes(event.lines)
                    }
                    is ReplayEvent.TitlePatch -> {
                        out.writeByte(TYPE_TITLE_PATCH.toInt())
                        out.writeInt(event.patch.start)
                        out.writeInt(event.patch.deleteCount)
                        out.writeText(event.patch.inserted)
                    }
                    is ReplayEvent.BodyPatch -> {
                        out.writeByte(TYPE_BODY_PATCH.toInt())
                        out.writeInt(event.patch.start)
                        out.writeInt(event.patch.deleteCount)
                        out.writeText(event.patch.inserted)
                    }
                    is ReplayEvent.PaperStyle -> {
                        out.writeByte(TYPE_PAPER_STYLE.toInt())
                        out.writeBoolean(event.light)
                        out.writeInt(event.pattern)
                        out.writeFloat(event.pageWidth)
                    }
                    is ReplayEvent.StrokeAdd -> {
                        out.writeByte(TYPE_STROKE_ADD.toInt())
                        out.writeStroke(event.stroke)
                    }
                    is ReplayEvent.StrokeRemove -> {
                        out.writeByte(TYPE_STROKE_REMOVE.toInt())
                        out.writeInt(event.uids.size)
                        for (uid in event.uids) out.writeLong(uid)
                    }
                    is ReplayEvent.StrokeReplace -> {
                        out.writeByte(TYPE_STROKE_REPLACE.toInt())
                        out.writeStrokes(event.lines)
                    }
                }
            }
        }
        return baos.toByteArray()
    }

    private fun decodeBatch(plain: ByteArray, out: MutableList<ReplayEvent>) {
        DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val version = input.readByte()
            if (version != FORMAT_VERSION) return
            val count = input.readUnsignedShort()
            repeat(count) {
                when (input.readByte()) {
                    TYPE_SNAPSHOT -> {
                        val title = input.readText()
                        val body = input.readText()
                        val light = input.readBoolean()
                        val pattern = input.readInt()
                        val pageWidth = input.readFloat()
                        val lines = input.readStrokes()
                        out.add(ReplayEvent.Snapshot(title, body, light, pattern, pageWidth, lines))
                    }
                    TYPE_TITLE_PATCH -> {
                        val start = input.readInt()
                        val del = input.readInt()
                        val ins = input.readText()
                        out.add(ReplayEvent.TitlePatch(TextPatch(start, del, ins)))
                    }
                    TYPE_BODY_PATCH -> {
                        val start = input.readInt()
                        val del = input.readInt()
                        val ins = input.readText()
                        out.add(ReplayEvent.BodyPatch(TextPatch(start, del, ins)))
                    }
                    TYPE_PAPER_STYLE -> {
                        val light = input.readBoolean()
                        val pattern = input.readInt()
                        val pageWidth = input.readFloat()
                        out.add(ReplayEvent.PaperStyle(light, pattern, pageWidth))
                    }
                    TYPE_STROKE_ADD -> {
                        out.add(ReplayEvent.StrokeAdd(input.readStroke()))
                    }
                    TYPE_STROKE_REMOVE -> {
                        val n = input.readInt()
                        require(n in 0..100_000)
                        val uids = List(n) { input.readLong() }
                        out.add(ReplayEvent.StrokeRemove(uids))
                    }
                    TYPE_STROKE_REPLACE -> {
                        out.add(ReplayEvent.StrokeReplace(input.readStrokes()))
                    }
                }
            }
        }
    }

    private fun DataOutputStream.writeText(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readText(): String {
        val len = readInt()
        require(len in 0..MAX_TEXT_BYTES)
        val bytes = ByteArray(len)
        readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun DataOutputStream.writeStroke(stroke: Stroke) {
        val encoded = stroke.encode()
        writeLong(stroke.uid)
        writeInt(encoded.size)
        write(encoded)
    }

    private fun DataInputStream.readStroke(): Stroke {
        val uid = readLong()
        val len = readInt()
        require(len in 20..MAX_FRAME_BYTES)
        val bytes = ByteArray(len)
        readFully(bytes)
        return Stroke.decode(uid, bytes)
    }

    private fun DataOutputStream.writeStrokes(strokes: List<Stroke>) {
        writeInt(strokes.size)
        for (s in strokes) writeStroke(s)
    }

    private fun DataInputStream.readStrokes(): List<Stroke> {
        val n = readInt()
        require(n in 0..100_000)
        return List(n) { readStroke() }
    }
}
