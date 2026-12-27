package com.bykyo.sparknote

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class OfflineDictator(private val context: Context) {
    var listening by mutableStateOf(false)
        private set
    var partialText by mutableStateOf("")
        private set
    var committedText by mutableStateOf("")
        private set
    var rmsLevel by mutableFloatStateOf(0f)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var usingOnDevice by mutableStateOf(false)
        private set
    var continuous by mutableStateOf(true)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var userStopped = false
    private var retriedStandard = false
    private var lastLangTag = "tr-TR"
    private var lastPreferOffline = true
    private var lastEn = false

    fun isOnDeviceSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)

    fun isAnyRecognizerAvailable(): Boolean =
        isOnDeviceSupported() || runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun start(languageTag: String, preferOffline: Boolean, en: Boolean) {
        mainHandler.post {
            userStopped = false
            retriedStandard = false
            lastLangTag = languageTag
            lastPreferOffline = preferOffline
            lastEn = en
            errorMessage = null
            partialText = ""
            startInternal(forceStandard = false)
        }
    }

    fun stop() {
        mainHandler.post {
            userStopped = true
            mainHandler.removeCallbacksAndMessages(null)
            commitPartialIfNeeded()
            runCatching { recognizer?.stopListening() }
            listening = false
            rmsLevel = 0f
        }
    }

    fun clear() {
        committedText = ""
        partialText = ""
        errorMessage = null
    }

    fun combinedText(): String = buildString {
        if (committedText.isNotBlank()) append(committedText.trim())
        if (partialText.isNotBlank()) {
            if (isNotEmpty()) append(' ')
            append(partialText.trim())
        }
    }

    fun release() {
        mainHandler.post {
            userStopped = true
            mainHandler.removeCallbacksAndMessages(null)
            destroyRecognizer()
            listening = false
            rmsLevel = 0f
        }
    }

    private fun startInternal(forceStandard: Boolean) {
        destroyRecognizer()
        val tryOnDevice = !forceStandard && lastPreferOffline && isOnDeviceSupported()
        if(lastPreferOffline && !tryOnDevice) {
            listening=false
            errorMessage=if(lastEn) "On-device recognition is unavailable. Check your language pack or turn off offline mode." else "Cihaz içi tanıma kullanılamıyor. Dil paketini kontrol et veya çevrimdışı modu kapat."
            return
        }
        val instance = runCatching {
            if (tryOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()

        if (instance == null) {
            errorMessage = if (lastEn) {
                "Speech recognition service is unavailable on this device"
            } else {
                "Bu cihazda konuşma tanıma servisi kullanılamıyor"
            }
            listening = false
            return
        }

        usingOnDevice = tryOnDevice
        recognizer = instance
        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                listening = true
                errorMessage = null
            }

            override fun onBeginningOfSpeech() {
                listening = true
            }

            override fun onRmsChanged(rmsdB: Float) {
                rmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                rmsLevel = 0f
            }

            override fun onError(error: Int) {
                rmsLevel = 0f
                if (userStopped) {
                    listening = false
                    return
                }
                commitPartialIfNeeded()
                listening = false
                errorMessage = mapError(error, lastEn, lastPreferOffline)
            }

            override fun onResults(results: Bundle?) {
                rmsLevel = 0f
                val best = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (best.isNotEmpty()) {
                    committedText = appendDictatedText(committedText, best)
                }
                partialText = ""
                if (continuous && !userStopped) {
                    mainHandler.postDelayed({
                        if (!userStopped) startInternal(forceStandard = retriedStandard)
                    }, 220L)
                } else {
                    listening = false
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    partialText = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lastLangTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lastLangTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, lastPreferOffline)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        runCatching {
            instance.startListening(intent)
            listening = true
        }.onFailure {
            destroyRecognizer()
            listening = false
            errorMessage = if (lastEn) "Could not start dictation" else "Dikte başlatılamadı"
        }
    }

    private fun commitPartialIfNeeded() {
        val text = partialText.trim()
        if (text.isNotEmpty()) {
            committedText = appendDictatedText(committedText, text)
            partialText = ""
        }
    }

    private fun destroyRecognizer() {
        recognizer?.let { rec ->
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
        recognizer = null
    }

    private fun shouldFallbackFromOnDevice(error: Int): Boolean =
        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
            error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
            error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
            error == SpeechRecognizer.ERROR_CLIENT

    private fun mapError(error: Int, en: Boolean, offline: Boolean): String = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            if (en) "Microphone permission is required" else "Mikrofon izni gerekli"
        SpeechRecognizer.ERROR_AUDIO ->
            if (en) "Audio capture error" else "Ses yakalama hatası"
        SpeechRecognizer.ERROR_NO_MATCH ->
            if (en) "No speech recognized. Try again." else "Konuşma anlaşılamadı. Tekrar dene."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            if (en) "Listening timed out" else "Dinleme zaman aşımına uğradı"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            if (en) "Network unavailable. Install an offline speech pack in system settings."
            else "Ağ yok. Sistem ayarlarından çevrimdışı konuşma paketi indir."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            if (en) {
                if (offline) "Offline language pack not installed for this language"
                else "Selected language is not available"
            } else {
                if (offline) "Bu dil için çevrimdışı konuşma paketi yüklü değil"
                else "Seçilen dil kullanılamıyor"
            }
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            if (en) "Speech recognizer is busy" else "Konuşma tanıyıcı meşgul"
        else ->
            if (en) "Dictation stopped (code $error)" else "Dikte durduruldu (kod $error)"
    }
}
