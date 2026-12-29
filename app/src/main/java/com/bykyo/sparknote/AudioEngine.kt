package com.bykyo.sparknote

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

const val AUDIO_SAMPLE_RATE = 48_000
private const val AUDIO_FALLBACK_RATE = 44_100
private const val AUDIO_BIT_RATE = 192_000

private const val KEY_AUDIO_FORMAT = "audio_format"
private const val KEY_AUDIO_NOISE_SUPPRESSION = "audio_noise_suppression"
private const val KEY_AUDIO_OFFLINE_DICTATION = "audio_offline_dictation"
private const val KEY_AUDIO_DICTATION_LANG = "audio_dictation_lang"
private const val KEY_AUDIO_PLAYBACK_SPEED = "audio_playback_speed"

enum class AudioFormatOption(
    val id: String,
    val extension: String,
    val mimeType: String,
    val label: String
) {
    WAV("wav", "wav", "audio/wav", "WAV"),
    ARW("arw", "arw", "audio/wav", "ARW"),
    FLAC("flac", "flac", MediaFormat.MIMETYPE_AUDIO_FLAC, "FLAC"),
    M4A("m4a", "m4a", "audio/mp4", "M4A"),
    MP3("mp3", "mp3", MediaFormat.MIMETYPE_AUDIO_MPEG, "MP3");

    fun isEncoderAvailable(): Boolean = when (this) {
        WAV -> true
        ARW -> true
        M4A -> findAudioEncoder(MediaFormat.MIMETYPE_AUDIO_AAC) != null
        FLAC -> findAudioEncoder(MediaFormat.MIMETYPE_AUDIO_FLAC) != null
        MP3 -> true
    }

    companion object {
        fun fromId(id: String?): AudioFormatOption =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: M4A

        fun fromFileName(name: String): AudioFormatOption {
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return entries.firstOrNull { it.extension == ext } ?: M4A
        }
    }
}

enum class DictationLanguage(val id: String, val tag: String?) {
    AUTO("auto", null),
    TR("tr", "tr-TR"),
    EN("en", "en-US"),
    AR("ar", "ar-SA"),
    RU("ru", "ru-RU"),
    DE("de", "de-DE"),
    SL("sl", "sl-SI"),
    ES("es", "es-ES"),
    ZH("zh", "zh-CN"),
    PT("pt", "pt-PT"),
    PT_BR("pt-BR", "pt-BR"),
    FR("fr", "fr-FR"),
    HI("hi", "hi-IN");

    fun resolveTag(): String = tag ?: entries.firstOrNull { it.id == Lang.code }?.tag ?: "en-US"

    companion object {
        fun fromId(id: String?): DictationLanguage =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

fun Library.audioFormat(): AudioFormatOption =
    AudioFormatOption.fromId(settings.getString(KEY_AUDIO_FORMAT, AudioFormatOption.M4A.id))

fun Library.setAudioFormat(format: AudioFormatOption) {
    settings.edit().putString(KEY_AUDIO_FORMAT, format.id).apply()
}

fun Library.audioNoiseSuppression(): Boolean =
    settings.getBoolean(KEY_AUDIO_NOISE_SUPPRESSION, true)

fun Library.setAudioNoiseSuppression(enabled: Boolean) {
    settings.edit().putBoolean(KEY_AUDIO_NOISE_SUPPRESSION, enabled).apply()
}

fun Library.audioOfflineDictation(): Boolean =
    settings.getBoolean(KEY_AUDIO_OFFLINE_DICTATION, true)

fun Library.setAudioOfflineDictation(enabled: Boolean) {
    settings.edit().putBoolean(KEY_AUDIO_OFFLINE_DICTATION, enabled).apply()
}

fun Library.audioDictationLanguage(): DictationLanguage =
    DictationLanguage.fromId(settings.getString(KEY_AUDIO_DICTATION_LANG, DictationLanguage.AUTO.id))

fun Library.setAudioDictationLanguage(lang: DictationLanguage) {
    settings.edit().putString(KEY_AUDIO_DICTATION_LANG, lang.id).apply()
}

fun Library.audioPlaybackSpeed(): Float =
    settings.getFloat(KEY_AUDIO_PLAYBACK_SPEED, 1.0f).coerceIn(0.75f, 2.0f)

fun Library.setAudioPlaybackSpeed(speed: Float) {
    settings.edit().putFloat(KEY_AUDIO_PLAYBACK_SPEED, speed.coerceIn(0.75f, 2.0f)).apply()
}

internal fun findAudioEncoder(mimeType: String): String? = runCatching {
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .firstOrNull { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
        }?.name
}.getOrNull()

internal fun newAudioFileName(format: AudioFormatOption): String {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val suffix = UUID.randomUUID().toString().take(6)
    return "audio_${stamp}_${suffix}.${format.extension}"
}

data class AudioClipMeta(
    val fileName: String,
    val format: AudioFormatOption,
    val durationMs: Long,
    val sizeBytes: Long,
    val exists: Boolean
)

internal fun readAudioClipMeta(context: Context, fileName: String): AudioClipMeta {
    val file = File(context.filesDir, fileName)
    val format = AudioFormatOption.fromFileName(fileName)
    if (!file.exists()) {
        return AudioClipMeta(fileName, format, 0L, 0L, false)
    }
    val duration = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrDefault(0L)
    return AudioClipMeta(
        fileName = fileName,
        format = format,
        durationMs = duration,
        sizeBytes = file.length(),
        exists = true
    )
}

internal fun formatByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}

internal interface PcmSink {
    fun write(pcm: ByteArray, length: Int)
    fun finish(totalSamples: Long)
    fun abort()
}

private class WavPcmSink(private val file: File, private val sampleRate: Int) : PcmSink {
    private val raf = RandomAccessFile(file, "rw")
    private var dataBytes = 0L

    init {
        raf.setLength(0L)
        writeHeader(0L)
    }

    override fun write(pcm: ByteArray, length: Int) {
        if (length <= 0) return
        raf.write(pcm, 0, length)
        dataBytes += length
    }

    override fun finish(totalSamples: Long) {
        try {
            raf.seek(0L)
            writeHeader(dataBytes)
        } finally {
            runCatching { raf.close() }
        }
    }

    override fun abort() {
        runCatching { raf.close() }
        runCatching { file.delete() }
    }

    private fun writeHeader(dataSize: Long) {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val chunkSize = (36L + dataSize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val subChunk2Size = dataSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        putLeInt(header, 4, chunkSize)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        putLeInt(header, 16, 16)
        putLeShort(header, 20, 1)
        putLeShort(header, 22, channels)
        putLeInt(header, 24, sampleRate)
        putLeInt(header, 28, byteRate)
        putLeShort(header, 32, blockAlign)
        putLeShort(header, 34, bitsPerSample)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        putLeInt(header, 40, subChunk2Size)
        raf.write(header)
    }

    private fun putLeShort(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun putLeInt(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        dst[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}

private class AacM4aPcmSink(private val file: File, private val sampleRate: Int) : PcmSink {
    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex = -1
    private var muxerStarted = false
    private var samplesSubmitted = 0L

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoderName = findAudioEncoder(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec = if (encoderName != null) MediaCodec.createByCodecName(encoderName)
        else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    override fun write(pcm: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val inputIdx = codec.dequeueInputBuffer(10_000L)
            if (inputIdx >= 0) {
                val inputBuf = codec.getInputBuffer(inputIdx) ?: break
                inputBuf.clear()
                val chunk = minOf(length - offset, inputBuf.remaining())
                inputBuf.put(pcm, offset, chunk)
                val ptsUs = (samplesSubmitted * 1_000_000L) / sampleRate
                codec.queueInputBuffer(inputIdx, 0, chunk, ptsUs, 0)
                samplesSubmitted += chunk / 2
                offset += chunk
            }
            drain(endOfStream = false)
        }
    }

    override fun finish(totalSamples: Long) {
        try {
            val inputIdx = codec.dequeueInputBuffer(100_000L)
            if (inputIdx >= 0) {
                val ptsUs = (samplesSubmitted * 1_000_000L) / sampleRate
                codec.queueInputBuffer(inputIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drain(endOfStream = true)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    override fun abort() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        if (muxerStarted) runCatching { muxer.stop() }
        runCatching { muxer.release() }
        runCatching { file.delete() }
    }

    private fun drain(endOfStream: Boolean) {
        var idleRounds = 0
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++idleRounds > 50) return
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIdx >= 0 -> {
                    idleRounds = 0
                    val encoded: ByteBuffer? = codec.getOutputBuffer(outIdx)
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (encoded != null && !isConfig && bufferInfo.size > 0 && muxerStarted) {
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                    }
                    val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (eos) return
                }
            }
        }
    }
}

private class RawCodecPcmSink(
    private val file: File,
    private val sampleRate: Int,
    private val mimeType: String,
    private val encoderName: String,
    private val isFlac: Boolean
) : PcmSink {
    private val codec: MediaCodec
    private val out = BufferedOutputStream(FileOutputStream(file))
    private val bufferInfo = MediaCodec.BufferInfo()
    private var samplesSubmitted = 0L

    init {
        val format = MediaFormat.createAudioFormat(mimeType, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            if (isFlac) {
                setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
                setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            } else {
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
            }
        }
        codec = MediaCodec.createByCodecName(encoderName)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }

    override fun write(pcm: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val inputIdx = codec.dequeueInputBuffer(10_000L)
            if (inputIdx >= 0) {
                val inputBuf = codec.getInputBuffer(inputIdx) ?: break
                inputBuf.clear()
                val chunk = minOf(length - offset, inputBuf.remaining())
                inputBuf.put(pcm, offset, chunk)
                val ptsUs = (samplesSubmitted * 1_000_000L) / sampleRate
                codec.queueInputBuffer(inputIdx, 0, chunk, ptsUs, 0)
                samplesSubmitted += chunk / 2
                offset += chunk
            }
            drain(endOfStream = false)
        }
    }

    override fun finish(totalSamples: Long) {
        try {
            val inputIdx = codec.dequeueInputBuffer(100_000L)
            if (inputIdx >= 0) {
                val ptsUs = (samplesSubmitted * 1_000_000L) / sampleRate
                codec.queueInputBuffer(inputIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drain(endOfStream = true)
            out.flush()
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { out.close() }
        }
        if (isFlac && totalSamples > 0L) {
            patchFlacTotalSamples(file, totalSamples)
        }
    }

    override fun abort() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { out.close() }
        runCatching { file.delete() }
    }

    private fun drain(endOfStream: Boolean) {
        var idleRounds = 0
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++idleRounds > 50) return
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                outIdx >= 0 -> {
                    idleRounds = 0
                    val encoded = codec.getOutputBuffer(outIdx)
                    if (encoded != null && bufferInfo.size > 0) {
                        val bytes = ByteArray(bufferInfo.size)
                        encoded.position(bufferInfo.offset)
                        encoded.get(bytes)
                        out.write(bytes)
                    }
                    val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (eos) return
                }
            }
        }
    }

    private fun patchFlacTotalSamples(target: File, totalSamples: Long) = runCatching {
        if (target.length() < 42L) return@runCatching
        RandomAccessFile(target, "rw").use { raf ->
            val magic = ByteArray(5)
            raf.readFully(magic)
            val isFlacMagic = magic[0] == 'f'.code.toByte() &&
                magic[1] == 'L'.code.toByte() &&
                magic[2] == 'a'.code.toByte() &&
                magic[3] == 'C'.code.toByte()
            val isStreamInfo = (magic[4].toInt() and 0x7F) == 0
            if (!isFlacMagic || !isStreamInfo) return@use
            raf.seek(21L)
            val existing = raf.read()
            if (existing < 0) return@use
            val highNibble = (existing and 0xF0) or ((totalSamples ushr 32).toInt() and 0x0F)
            val patch = byteArrayOf(
                highNibble.toByte(),
                ((totalSamples ushr 24) and 0xFF).toByte(),
                ((totalSamples ushr 16) and 0xFF).toByte(),
                ((totalSamples ushr 8) and 0xFF).toByte(),
                (totalSamples and 0xFF).toByte()
            )
            raf.seek(21L)
            raf.write(patch)
        }
    }
}

data class RecordingResult(
    val fileName: String,
    val format: AudioFormatOption,
    val durationMs: Long,
    val sampleRate: Int,
    val fellBackFrom: AudioFormatOption? = null
)

class StudioAudioRecorder(private val context: Context) {
    var recording by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set
    var amplitude by mutableFloatStateOf(0f)
        private set
    var waveform by mutableStateOf(List(36) { 0.08f })
        private set
    var activeFormat by mutableStateOf(AudioFormatOption.M4A)
        private set
    var fellBackFrom by mutableStateOf<AudioFormatOption?>(null)
        private set
    var activeSampleRate by mutableIntStateOf(AUDIO_SAMPLE_RATE)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private val running = AtomicBoolean(false)
    private val recordingScope=CoroutineScope(kotlinx.coroutines.SupervisorJob()+Dispatchers.IO)
    private val pausedFlag = AtomicBoolean(false)
    private val cancelFlag = AtomicBoolean(false)
    private var job: Job? = null
    private var activeFile: File? = null
    private var activeFileName: String = ""
    private var recordedSamples: Long = 0L

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        requestedFormat: AudioFormatOption,
        noiseSuppression: Boolean,
        en: Boolean,
        onError: (String) -> Unit = {}
    ): Boolean {
        if (recording) return false
        error = null

        val (resolvedFormat, fallback) = resolveFormat(requestedFormat)
        val fileName = newAudioFileName(resolvedFormat)
        val outputFile = File(context.filesDir, fileName)

        val rate = selectSampleRate()
        val minBuf = AudioRecord.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            val msg = tx("Mikrofon başlatılamadı","Microphone initialization failed")
            error = msg
            onError(msg)
            return false
        }

        val bufferSize = maxOf(minBuf * 2, 4096) and 0x7FFFFFFE
        val source = if (noiseSuppression) MediaRecorder.AudioSource.VOICE_RECOGNITION
        else MediaRecorder.AudioSource.MIC

        val audioRecord = runCatching {
            AudioRecord(
                source,
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        }.getOrNull()

        if (audioRecord == null || audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { audioRecord?.release() }
            val msg = tx("Mikrofon kullanılamıyor","Microphone is unavailable")
            error = msg
            onError(msg)
            return false
        }

        val sink = runCatching { createSink(outputFile, resolvedFormat, rate) }.getOrNull()
        if (sink == null) {
            runCatching { audioRecord.release() }
            runCatching { outputFile.delete() }
            val msg = tx("Ses kodlayıcı başlatılamadı","Audio encoder could not be started")
            error = msg
            onError(msg)
            return false
        }

        val suppressor = if (noiseSuppression && NoiseSuppressor.isAvailable()) {
            runCatching {
                NoiseSuppressor.create(audioRecord.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        } else null

        activeFile = outputFile
        activeFileName = fileName
        activeFormat = resolvedFormat
        fellBackFrom = fallback
        activeSampleRate = rate
        recordedSamples = 0L
        elapsedMs = 0L
        amplitude = 0f
        waveform = List(36) { 0.08f }
        paused = false
        pausedFlag.set(false)
        cancelFlag.set(false)
        running.set(true)
        recording = true

        job = recordingScope.launch {
            val pcm = ByteArray(bufferSize)
            val bars = ArrayDeque<Float>(36).apply { repeat(36) { addLast(0.08f) } }
            var lastUiPush = 0L
            try {
                audioRecord.startRecording()
                while (running.get() && isActive) {
                    val read = audioRecord.read(pcm, 0, pcm.size)
                    if (read > 0) {
                        val validBytes = read and 0x7FFFFFFE
                        if (!pausedFlag.get() && validBytes > 0) {
                            sink.write(pcm, validBytes)
                            recordedSamples += validBytes / 2
                            val level = computeRmsLevel(pcm, validBytes)
                            val now = System.currentTimeMillis()
                            if (now - lastUiPush >= 65L) {
                                lastUiPush = now
                                bars.removeFirst()
                                bars.addLast(level.coerceAtLeast(0.08f))
                                val snapBars = bars.toList()
                                val ms = (recordedSamples * 1000L) / rate
                                withContext(Dispatchers.Main) {
                                    amplitude = level
                                    waveform = snapBars
                                    elapsedMs = ms
                                }
                            }
                        } else {
                            val now = System.currentTimeMillis()
                            if (now - lastUiPush >= 120L) {
                                lastUiPush = now
                                withContext(Dispatchers.Main) { amplitude = 0f }
                            }
                        }
                    } else if (read < 0) {
                        break
                    }
                }
            } catch (e: CancellationException) {
                cancelFlag.set(true)
                throw e
            } catch (e: Exception) {
                cancelFlag.set(true)
                withContext(Dispatchers.Main) {
                    error = e.localizedMessage
                        ?: tx("Kayıt sırasında hata oluştu","Recording failed")
                }
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { suppressor?.release() }
                runCatching { audioRecord.release() }
                if (cancelFlag.get() || recordedSamples <= 0L) {
                    sink.abort()
                } else {
                    runCatching { sink.finish(recordedSamples) }.onFailure { sink.abort() }
                }
            }
        }
        return true
    }

    fun togglePause() {
        if (!recording) return
        val next = !pausedFlag.get()
        pausedFlag.set(next)
        paused = next
        if (next) amplitude = 0f
    }

    suspend fun stopAndSave(): RecordingResult? {
        val current=job ?: return null
        job=null
        running.set(false)
        current.join()
        val file = activeFile
        val fileName = activeFileName
        val format = activeFormat
        val fallback = fellBackFrom
        val rate = activeSampleRate
        val duration = (recordedSamples * 1000L) / rate
        recording = false
        paused = false
        amplitude = 0f
        activeFile = null
        if (cancelFlag.get() || file == null || !file.exists() || file.length() == 0L || recordedSamples <= 0L) {
            runCatching { file?.delete() }
            return null
        }
        return RecordingResult(
            fileName = fileName,
            format = format,
            durationMs = duration,
            sampleRate = rate,
            fellBackFrom = fallback
        )
    }

    fun cancelAndRelease() {
        cancelFlag.set(true)
        running.set(false)
        job?.cancel()
        job = null
        recording = false
        paused = false
        amplitude = 0f
        elapsedMs = 0L
        activeFile = null
    }

    private fun resolveFormat(requested: AudioFormatOption): Pair<AudioFormatOption, AudioFormatOption?> {
        if (requested.isEncoderAvailable()) return requested to null
        val fallback = when (requested) {
            AudioFormatOption.FLAC -> AudioFormatOption.WAV
            AudioFormatOption.MP3 -> if (AudioFormatOption.M4A.isEncoderAvailable()) AudioFormatOption.M4A else AudioFormatOption.WAV
            AudioFormatOption.M4A -> AudioFormatOption.WAV
            AudioFormatOption.WAV -> AudioFormatOption.WAV
            AudioFormatOption.ARW -> AudioFormatOption.ARW
        }
        return fallback to requested
    }

    private fun createSink(file: File, format: AudioFormatOption, sampleRate: Int): PcmSink = when (format) {
        AudioFormatOption.WAV, AudioFormatOption.ARW -> WavPcmSink(file, sampleRate)
        AudioFormatOption.M4A -> AacM4aPcmSink(file, sampleRate)
        AudioFormatOption.FLAC -> {
            val encoder = requireNotNull(findAudioEncoder(MediaFormat.MIMETYPE_AUDIO_FLAC))
            RawCodecPcmSink(file, sampleRate, MediaFormat.MIMETYPE_AUDIO_FLAC, encoder, isFlac = true)
        }
        AudioFormatOption.MP3 -> {
            Mp3Sink(file.outputStream().buffered(),sampleRate)
        }
    }

    private fun selectSampleRate(): Int {
        val preferred = AudioRecord.getMinBufferSize(
            AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        return if (preferred > 0) AUDIO_SAMPLE_RATE else AUDIO_FALLBACK_RATE
    }

    private fun computeRmsLevel(pcm: ByteArray, length: Int): Float {
        var sumSq = 0.0
        val count = length / 2
        if (count <= 0) return 0f
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample.toDouble() * sample.toDouble()
            i += 2
        }
        val rms = sqrt(sumSq / count)
        return (rms / 10_000.0).coerceIn(0.0, 1.0).toFloat()
    }
}
