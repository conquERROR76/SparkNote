package com.bykyo.sparknote

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil

internal object ReplayRenderer {
    private const val COLOR_INK = 0xFF0D0D0F.toInt()
    private const val COLOR_PAPER_DARK = 0xFF0D0D0F.toInt()
    private const val COLOR_PAPER_LIGHT = 0xFFFAFAFC.toInt()
    private const val COLOR_TEXT_DARK = 0xFFF5F5F7.toInt()
    private const val COLOR_GRID_LIGHT = 0xFFD7DFEB.toInt()
    private const val COLOR_GRID_DARK = 0xFF303039.toInt()
    private const val COLOR_GOLD = 0xFFFFDD00.toInt()
    private const val COLOR_AMBER_LIGHT = 0xFFBD6200.toInt()
    private const val COLOR_BLUE_LIGHT = 0xFF2854B6.toInt()
    private const val COLOR_BLUE_DARK = 0xFF8EB6FF.toInt()
    private const val COLOR_DIVIDER_LIGHT = 0xFFE3E7F0.toInt()
    private const val COLOR_DIVIDER_DARK = 0xFF222229.toInt()

    @Volatile
    private var cachedTypeface: Typeface? = null

    fun typeface(context: Context): Typeface {
        cachedTypeface?.let { return it }
        val loaded = runCatching { ResourcesCompat.getFont(context, R.font.inter) }.getOrNull()
            ?: Typeface.SANS_SERIF
        cachedTypeface = loaded
        return loaded
    }

    private fun penColorInt(tone: Int, light: Boolean): Int = when (tone) {
        1 -> if (light) COLOR_AMBER_LIGHT else COLOR_GOLD
        2 -> if (light) COLOR_BLUE_LIGHT else COLOR_BLUE_DARK
        else -> if (light) COLOR_INK else COLOR_TEXT_DARK
    }

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        frame: ReplayFrame,
        typeface: Typeface = Typeface.SANS_SERIF
    ) {
        if (width <= 0 || height <= 0) return

        val baseWidthDp = if (frame.pageWidth > 120f) frame.pageWidth else 360f
        val scale = width.toFloat() / baseWidthDp
        val fgColor = penColorInt(0, frame.light)
        val bgColor = if (frame.light) COLOR_PAPER_LIGHT else COLOR_PAPER_DARK
        val gridColor = if (frame.light) COLOR_GRID_LIGHT else COLOR_GRID_DARK

        canvas.drawColor(bgColor)

        val padX = 16f * scale
        val padTop = 18f * scale
        var contentTop = padTop

        // Title header (drawn pinned at the top of the page)
        if (frame.title.isNotEmpty()) {
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = 21f * scale
                this.typeface = Typeface.create(typeface, Typeface.BOLD)
            }
            val titleWidth = (width - padX * 2f).toInt().coerceAtLeast(1)
            val titleLayout = StaticLayout.Builder
                .obtain(frame.title, 0, frame.title.length, titlePaint, titleWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .setLineSpacing(2f * scale, 1.15f)
                .build()

            canvas.save()
            canvas.translate(padX, contentTop)
            titleLayout.draw(canvas)
            canvas.restore()

            contentTop += titleLayout.height + 10f * scale

            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (frame.light) COLOR_DIVIDER_LIGHT else COLOR_DIVIDER_DARK
                strokeWidth = 1f * scale
            }
            canvas.drawLine(padX, contentTop, width - padX, contentTop, dividerPaint)
            contentTop += 8f * scale
        }

        val viewportHeight = (height - contentTop).coerceAtLeast(1f)

        // Build body text layout
        val bodyPadX = 10f * scale
        val bodyPadY = 6f * scale
        val bodyWidth = (width - bodyPadX * 2f).toInt().coerceAtLeast(1)
        val bodyLayout = if (frame.body.isNotEmpty()) {
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = 16f * scale
                this.typeface = typeface
            }
            StaticLayout.Builder
                .obtain(frame.body, 0, frame.body.length, bodyPaint, bodyWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f * scale, 1.2f)
                .build()
        } else null

        // Determine vertical scroll so active strokes or long text remain visible in frame
        val bodyBottomPx = (bodyLayout?.height?.toFloat() ?: 0f) + bodyPadY * 2f
        val focusPx = frame.focusY?.let { it * scale }
        val maxStrokePx = frame.strokes.maxOfOrNull { it.bottom }?.let { it * scale } ?: 0f
        val targetBottom = when {
            focusPx != null -> focusPx + 64f * scale
            bodyBottomPx > viewportHeight -> bodyBottomPx + 24f * scale
            maxStrokePx > viewportHeight -> maxStrokePx + 24f * scale
            else -> 0f
        }
        val scrollY = (targetBottom - viewportHeight).coerceAtLeast(0f)

        // Clip and draw writing surface (paper pattern + body text + strokes)
        canvas.save()
        canvas.clipRect(0f, contentTop, width.toFloat(), height.toFloat())
        canvas.translate(0f, contentTop - scrollY)

        val surfaceHeight = maxOf(viewportHeight + scrollY, bodyBottomPx, maxStrokePx + 48f * scale)
        drawPaperPattern(canvas, width.toFloat(), surfaceHeight, frame.pattern, scale, gridColor)

        if (bodyLayout != null) {
            canvas.save()
            canvas.translate(bodyPadX, bodyPadY)
            bodyLayout.draw(canvas)
            canvas.restore()
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        for (stroke in frame.strokes) {
            drawStroke(canvas, stroke.points, stroke.points.size, stroke.width, penColorInt(stroke.tone, frame.light), scale, strokePaint, dotPaint)
        }
        val active = frame.activeStroke
        if (active != null && frame.activePointCount > 0) {
            drawStroke(
                canvas,
                active.points,
                frame.activePointCount.coerceAtMost(active.points.size),
                active.width,
                penColorInt(active.tone, frame.light),
                scale,
                strokePaint,
                dotPaint
            )
        }

        canvas.restore()
    }

    private fun drawPaperPattern(
        canvas: Canvas,
        width: Float,
        height: Float,
        pattern: Int,
        scale: Float,
        gridColor: Int
    ) {
        if (pattern == 0) return
        val step = 24f * scale
        if (step <= 1f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gridColor
            strokeWidth = maxOf(1f, 0.75f * scale)
            style = if (pattern == 3) Paint.Style.FILL else Paint.Style.STROKE
        }
        var y = step
        while (y < height) {
            if (pattern != 3) {
                canvas.drawLine(0f, y, width, y, paint)
            } else {
                val radius = 1.25f * scale
                var x = step
                while (x < width) {
                    canvas.drawCircle(x, y, radius, paint)
                    x += step
                }
            }
            y += step
        }
        if (pattern == 2) {
            var x = step
            while (x < width) {
                canvas.drawLine(x, 0f, x, height, paint)
                x += step
            }
        }
    }

    private fun drawStroke(
        canvas: Canvas,
        points: List<Dot>,
        count: Int,
        widthDp: Float,
        color: Int,
        scale: Float,
        strokePaint: Paint,
        dotPaint: Paint
    ) {
        if (count <= 0 || points.isEmpty()) return
        val limit = count.coerceAtMost(points.size)
        if (limit == 1) {
            val p = points[0]
            dotPaint.color = color
            canvas.drawCircle(p.x * scale, p.y * scale, widthDp * scale * p.pressure / 2f, dotPaint)
            return
        }
        strokePaint.color = color
        var a = points[0]
        for (i in 1 until limit) {
            val b = points[i]
            strokePaint.strokeWidth = widthDp * scale * (a.pressure + b.pressure) / 2f
            canvas.drawLine(a.x * scale, a.y * scale, b.x * scale, b.y * scale, strokePaint)
            a = b
        }
    }
}

internal object ReplayVideo {
    private const val VIDEO_WIDTH = 720
    private const val VIDEO_HEIGHT = 1280
    private const val FPS = 30
    private const val BIT_RATE = 3_000_000
    private const val I_FRAME_INTERVAL = 1
    private const val FINAL_HOLD_FRAMES = 24
    private const val TIMEOUT_US = 10_000L

    suspend fun exportMp4(
        context: Context,
        timeline: ReplayTimeline,
        speedMultiplier: Float,
        targetUri: Uri,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.Default) {
        require(!timeline.isEmpty) { "Timeline is empty" }
        val typeface = ReplayRenderer.typeface(context)
        val tempFile = File(context.cacheDir, "sparknote_replay_${System.nanoTime()}.mp4")
        val ticksPerSecond = ReplayTimeline.BASE_TICKS_PER_SECOND * speedMultiplier.coerceIn(1f, 8f)
        val durationSec = (timeline.totalTicks.toFloat() / ticksPerSecond).coerceAtLeast(0.5f)
        val animFrames = ceil(durationSec * FPS).toInt().coerceAtLeast(1)
        val totalFrames = animFrames + FINAL_HOLD_FRAMES
        val frameDurationUs = 1_000_000L / FPS

        var codec: MediaCodec? = null
        var surface: android.view.Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var writtenFrames = 0L

        fun drain(endOfStream: Boolean) {
            val activeCodec = codec ?: return
            if (endOfStream) activeCodec.signalEndOfInputStream()
            val info = MediaCodec.BufferInfo()
            var eosSpins = 0
            while (true) {
                val outIndex = activeCodec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || ++eosSpins > 300) break
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            val activeMuxer = muxer ?: error("Muxer unavailable")
                            trackIndex = activeMuxer.addTrack(activeCodec.outputFormat)
                            activeMuxer.start()
                            muxerStarted = true
                        }
                    }
                    outIndex >= 0 -> {
                        val buffer = activeCodec.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            if (muxerStarted) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                info.presentationTimeUs = writtenFrames * frameDurationUs
                                muxer?.writeSampleData(trackIndex, buffer, info)
                                writtenFrames++
                            }
                        }
                        activeCodec.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VIDEO_WIDTH, VIDEO_HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            surface = inputSurface
            encoder.start()

            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val finalFrame = timeline.frameAt(timeline.totalTicks.toFloat())
            for (i in 0 until totalFrames) {
                coroutineContext.ensureActive()
                val frame = if (i < animFrames) {
                    val fraction = if (animFrames <= 1) 1f else i.toFloat() / (animFrames - 1).toFloat()
                    timeline.frameAt(fraction * timeline.totalTicks)
                } else {
                    finalFrame
                }

                val canvas = inputSurface.lockCanvas(null)
                try {
                    ReplayRenderer.draw(canvas, VIDEO_WIDTH, VIDEO_HEIGHT, frame, typeface)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drain(endOfStream = false)
                onProgress((i + 1).toFloat() / totalFrames.toFloat())
            }

            drain(endOfStream = true)

            runCatching { surface?.release() }
            surface = null
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            codec = null
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            muxer = null

            coroutineContext.ensureActive()

            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                FileInputStream(tempFile).use { input ->
                    input.copyTo(out, 64 * 1024)
                }
                out.flush()
            } ?: error("Could not open target URI")
        } finally {
            runCatching { surface?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }
}
