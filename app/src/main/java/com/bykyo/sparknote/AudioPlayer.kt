package com.bykyo.sparknote

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class StudioAudioPlayer(private val context: Context, initialSpeed: Float = 1.0f) {
    var activeFileName by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var speed by mutableFloatStateOf(initialSpeed.coerceIn(0.75f, 2.0f))
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var player: MediaPlayer? = null
    private var ticker: Job? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            pause()
        }
    }

    fun togglePlay(scope: CoroutineScope, fileName: String, en: Boolean) {
        if (activeFileName == fileName && player != null) {
            if (playing) pause() else resume(scope)
        } else {
            seekAndPlay(scope, fileName, 0L, en)
        }
    }

    fun seekAndPlay(scope: CoroutineScope, fileName: String, targetMs: Long, en: Boolean) {
        error = null
        val file = File(context.filesDir, fileName)
        if (!file.exists()) {
            error = if (en) "Audio file not found" else "Ses dosyası bulunamadı"
            return
        }

        if (activeFileName == fileName && player != null) {
            val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(targetMs))
            runCatching {
                player?.seekTo(clamped.toInt())
                positionMs = clamped
            }
            if (!playing) resume(scope)
            return
        }

        releasePlayerOnly()
        if (!requestFocus()) {
            error = if (en) "Audio output is busy" else "Ses çıkışı meşgul"
            return
        }

        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            val total = mp.duration.toLong().coerceAtLeast(0L)
            val clamped = targetMs.coerceIn(0L, total)
            if (clamped > 0L) mp.seekTo(clamped.toInt())
            mp.setOnCompletionListener {
                playing = false
                positionMs = durationMs
                ticker?.cancel()
                abandonFocus()
            }
            mp.setOnErrorListener { _, _, _ ->
                playing = false
                ticker?.cancel()
                error = if (en) "Playback error" else "Oynatma hatası"
                abandonFocus()
                true
            }
            mp.start()
            if (speed != 1.0f) applySpeed(mp, speed)
            player = mp
            activeFileName = fileName
            durationMs = total
            positionMs = clamped
            playing = true
            startTicker(scope)
        } catch (e: Exception) {
            runCatching { mp.release() }
            abandonFocus()
            activeFileName = null
            playing = false
            error = e.localizedMessage ?: if (en) "Could not play audio" else "Ses oynatılamadı"
        }
    }

    fun pause() {
        val mp = player ?: return
        if (playing) {
            runCatching { mp.pause() }
            playing = false
            ticker?.cancel()
            abandonFocus()
        }
    }

    private fun resume(scope: CoroutineScope) {
        val mp = player ?: return
        if (!requestFocus()) return
        runCatching {
            if (durationMs > 0L && positionMs >= durationMs - 150L) {
                mp.seekTo(0)
                positionMs = 0L
            }
            applySpeed(mp, speed)
            mp.start()
            playing = true
            startTicker(scope)
        }
    }

    fun seekTo(targetMs: Long) {
        val mp = player ?: return
        val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        runCatching {
            mp.seekTo(clamped.toInt())
            positionMs = clamped
        }
    }

    fun skipBy(deltaMs: Long) {
        seekTo(positionMs + deltaMs)
    }

    fun updateSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.75f, 2.0f)
        speed = clamped
        val mp = player ?: return
        if (playing) applySpeed(mp, clamped)
    }

    fun stopIfPlaying(fileName: String) {
        if (activeFileName == fileName) release()
    }

    fun release() {
        releasePlayerOnly()
        activeFileName = null
        positionMs = 0L
        durationMs = 0L
    }

    private fun releasePlayerOnly() {
        ticker?.cancel()
        ticker = null
        playing = false
        player?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        player = null
        abandonFocus()
    }

    private fun startTicker(scope: CoroutineScope) {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && playing) {
                val mp = player ?: break
                runCatching { positionMs = mp.currentPosition.toLong().coerceAtLeast(0L) }
                delay(100L)
            }
        }
    }

    private fun applySpeed(mp: MediaPlayer, value: Float) {
        runCatching {
            val params: PlaybackParams = mp.playbackParams
            params.speed = value
            mp.playbackParams = params
        }
    }

    private fun requestFocus(): Boolean {
        val am = audioManager ?: return true
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = req
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        runCatching { am.abandonAudioFocusRequest(req) }
        focusRequest = null
    }
}
