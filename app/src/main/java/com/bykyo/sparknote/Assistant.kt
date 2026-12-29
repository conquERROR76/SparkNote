package com.bykyo.sparknote

import android.app.KeyguardManager
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-local snapshot of the active assistant capture session.
 * Never serialized over Binder/Intent to keep screenshots and assist text in-process.
 */
data class AssistantSessionState(
    val sessionId: Long = 0L,
    val timestampMs: Long = 0L,
    val isLocked: Boolean = false,
    val isBlindMode: Boolean = false,
    val screenshot: Bitmap? = null,
    val screenshotReceived: Boolean = false,
    val assistText: String? = null,
    val webUri: String? = null,
    val sourcePackage: String? = null,
    val sourceLabel: String? = null,
    val sourceTitle: String? = null,
    val assistReceived: Boolean = false
)

/**
 * Safe in-process bridge between [SparkAssistantSession] and `CaptureActivity`.
 */
object AssistantSessionBridge {

    const val PREFS_NAME = "settings"
    const val PREF_BLIND = "blind"
    const val PREF_SCREENSHOT = "screenshot"
    const val CAPTURE_ACTIVITY_CLASS = "com.bykyo.sparknote.CaptureActivity"
    const val EXTRA_SESSION_ID = "com.bykyo.sparknote.extra.SESSION_ID"
    const val EXTRA_BLIND_MODE = "com.bykyo.sparknote.extra.BLIND_MODE"
    internal const val EXTRA_FROM_KEYGUARD = "com.bykyo.sparknote.extra.FROM_KEYGUARD"

    private val sessionIdGenerator = AtomicLong(0L)
    private val _state = MutableStateFlow(AssistantSessionState())
    val state: StateFlow<AssistantSessionState> = _state.asStateFlow()

    @Volatile
    private var activeServiceRef: WeakReference<SparkAssistantService>? = null

    @Volatile
    private var activeSessionRef: WeakReference<SparkAssistantSession>? = null

    internal fun attachService(service: SparkAssistantService) {
        activeServiceRef = WeakReference(service)
    }

    internal fun detachService(service: SparkAssistantService) {
        if (activeServiceRef?.get() === service) {
            activeServiceRef = null
        }
    }

    internal fun attachSession(session: SparkAssistantSession) {
        activeSessionRef = WeakReference(session)
    }

    internal fun detachSession(session: SparkAssistantSession) {
        if (activeSessionRef?.get() === session) {
            activeSessionRef = null
        }
    }

    internal fun beginSession(isLocked: Boolean, isBlindMode: Boolean): Long {
        val nextId = sessionIdGenerator.incrementAndGet()
        _state.value = AssistantSessionState(
            sessionId = nextId,
            timestampMs = System.currentTimeMillis(),
            isLocked = isLocked,
            isBlindMode = isBlindMode
        )
        return nextId
    }

    internal fun updateScreenshot(sessionId: Long, bitmap: Bitmap?) {
        _state.update { current ->
            if (current.sessionId != sessionId || current.isLocked) {
                current
            } else {
                current.copy(
                    screenshot = bitmap,
                    screenshotReceived = true
                )
            }
        }
    }

    internal fun updateAssist(
        sessionId: Long,
        assistText: String?,
        webUri: String?,
        sourcePackage: String?,
        sourceLabel: String?,
        sourceTitle: String?
    ) {
        _state.update { current ->
            if (current.sessionId != sessionId || current.isLocked) {
                current
            } else {
                current.copy(
                    assistText = assistText ?: current.assistText,
                    webUri = webUri ?: current.webUri,
                    sourcePackage = sourcePackage ?: current.sourcePackage,
                    sourceLabel = sourceLabel ?: current.sourceLabel,
                    sourceTitle = sourceTitle ?: current.sourceTitle,
                    assistReceived = true
                )
            }
        }
    }

    /**
     * Clears the screenshot from memory after CaptureActivity attaches or discards it.
     */
    fun clearScreenshot() {
        _state.update { it.copy(screenshot = null) }
    }

    /**
     * Clears all sensitive session data (call when CaptureActivity finishes or discards).
     */
    fun clearSession() {
        _state.value = AssistantSessionState()
    }

    /**
     * Finishes the underlying VoiceInteractionSession if still alive.
     */
    fun finishActiveSession() {
        activeSessionRef?.get()?.let { session ->
            runCatching { session.hide() }
        }
    }

    /**
     * Optionally triggers a fresh assistant capture via the active [SparkAssistantService].
     * Returns false if SparkNote is not currently the active system assistant.
     */
    fun requestFreshCapture(includeScreenshot: Boolean = true, includeAssist: Boolean = true): Boolean {
        val service = activeServiceRef?.get() ?: return false
        val screenshotAllowed = service.getSharedPreferences(PREFS_NAME, 0)
            .getBoolean(PREF_SCREENSHOT, true)
        var flags = 0
        if (includeAssist) flags = flags or VoiceInteractionSession.SHOW_WITH_ASSIST
        if (includeScreenshot && screenshotAllowed) flags = flags or VoiceInteractionSession.SHOW_WITH_SCREENSHOT
        return runCatching {
            service.showSession(Bundle(), flags)
            true
        }.getOrDefault(false)
    }

    /**
     * Checks whether SparkNote is currently selected as the system default digital assistant.
     */
    fun isDefaultAssistant(context: Context): Boolean {
        return VoiceInteractionService.isActiveService(
            context,
            ComponentName(context, SparkAssistantService::class.java)
        )
    }

    /**
     * Opens Android's Default Digital Assistant settings screen.
     */
    fun openAssistantSettings(context: Context) {
        val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

/**
 * System-bound [VoiceInteractionService] that registers SparkNote as a Digital Assistant.
 */
class SparkRecognitionService : android.speech.RecognitionService() {
    // API 26–28 requires a recognition component even for a text-only assistant.
    // Do not acquire the microphone or send audio to an external service.
    override fun onStartListening(intent: Intent, listener: Callback) {
        listener.error(android.speech.SpeechRecognizer.ERROR_CLIENT)
    }
    override fun onCancel(listener: Callback) = Unit
    override fun onStopListening(listener: Callback) = Unit
}

class SparkAssistantService : VoiceInteractionService() {

    override fun onReady() {
        super.onReady()
        AssistantSessionBridge.attachService(this)
    }

    override fun onShutdown() {
        AssistantSessionBridge.detachService(this)
        super.onShutdown()
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        val blindEnabled = getSharedPreferences(AssistantSessionBridge.PREFS_NAME, 0)
            .getBoolean(AssistantSessionBridge.PREF_BLIND, false)
        if (!blindEnabled) {
            return
        }
        // Pass flags = 0 on keyguard so the system does not collect assist data or screenshots.
        val args = Bundle().apply {
            putBoolean(AssistantSessionBridge.EXTRA_FROM_KEYGUARD, true)
        }
        showSession(args, 0)
    }
}

/**
 * Factory service that creates [SparkAssistantSession] instances on demand.
 */
class SparkAssistantSessionService : VoiceInteractionSessionService() {

    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return SparkAssistantSession(this)
    }
}

/**
 * Headless [VoiceInteractionSession] that receives screenshot & assist context,
 * publishes them to [AssistantSessionBridge.state], and launches `CaptureActivity`.
 */
class SparkAssistantSession(context: Context) : VoiceInteractionSession(context) {

    private var currentSessionId: Long = 0L
    private var currentSessionLocked: Boolean = false

    override fun onCreate() {
        super.onCreate()
        // Keep session window disabled so CaptureActivity gets immediate focus & IME.
        if (Build.VERSION.SDK_INT >= 29) setUiEnabled(false)
        AssistantSessionBridge.attachSession(this)
    }

    override fun onDestroy() {
        AssistantSessionBridge.detachSession(this)
        super.onDestroy()
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        if (Build.VERSION.SDK_INT < 29) {
            window?.window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        }


        val fromKeyguardArg = args?.getBoolean(AssistantSessionBridge.EXTRA_FROM_KEYGUARD, false) == true
        val locked = fromKeyguardArg || isDeviceLocked()
        val blindEnabled = context.getSharedPreferences(AssistantSessionBridge.PREFS_NAME, 0)
            .getBoolean(AssistantSessionBridge.PREF_BLIND, false)

        currentSessionLocked = locked

        if (locked && !blindEnabled) {
            // Device is locked and Blind Quick Capture is disabled: do not capture or open UI.
            currentSessionId = 0L
            AssistantSessionBridge.clearSession()
            hide()
            return
        }

        val isBlindMode = locked && blindEnabled
        currentSessionId = AssistantSessionBridge.beginSession(
            isLocked = locked,
            isBlindMode = isBlindMode
        )

        launchCaptureActivity(
            sessionId = currentSessionId,
            isBlindMode = isBlindMode
        )
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        outInsets.contentInsets.set(0, 0, 0, 0)
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.setEmpty()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        if (currentSessionId == 0L || currentSessionLocked || isDeviceLocked()) {
            return
        }
        val screenshotEnabled = context.getSharedPreferences(AssistantSessionBridge.PREFS_NAME, 0)
            .getBoolean(AssistantSessionBridge.PREF_SCREENSHOT, true)
        if (!screenshotEnabled) {
            return
        }
        val safeBitmap = screenshot?.toSoftwareBitmapIfHardware()
        AssistantSessionBridge.updateScreenshot(currentSessionId, safeBitmap)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onHandleAssist(state: AssistState) {
        if (state.index != 0) return
        processAssist(
            structure = state.assistStructure,
            content = state.assistContent
        )
    }

    @Suppress("DEPRECATION")
    override fun onHandleAssist(
        data: Bundle?,
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        processAssist(
            structure = structure,
            content = content
        )
    }

    private fun processAssist(
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        if (currentSessionId == 0L || currentSessionLocked || isDeviceLocked()) {
            return
        }

        val sourcePackage = structure?.activityComponent?.packageName
            ?: content?.intent?.`package`
            ?: content?.intent?.component?.packageName

        val sourceLabel = sourcePackage?.let { resolveAppLabel(it) }

        var sourceTitle: String? = null
        var fallbackDomain: String? = null
        val textLines = ArrayList<String>(32)
        val totalChars = intArrayOf(0)

        if (structure != null) {
            val windowCount = structure.windowNodeCount
            for (i in 0 until windowCount) {
                val windowNode = structure.getWindowNodeAt(i) ?: continue
                if (sourceTitle.isNullOrBlank()) {
                    sourceTitle = windowNode.title?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                }
                val root = windowNode.rootViewNode ?: continue
                extractViewNode(
                    node = root,
                    depth = 0,
                    outLines = textLines,
                    totalChars = totalChars,
                    onWebDomain = { domain ->
                        if (fallbackDomain == null) fallbackDomain = domain
                    }
                )
            }
        }

        val webUri = content?.webUri?.toString()?.takeIf { it.isNotBlank() }
            ?: fallbackDomain?.let { domain ->
                if (domain.startsWith("http://") || domain.startsWith("https://")) {
                    domain
                } else {
                    "https://$domain"
                }
            }

        val assistText = textLines
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = "\n")

        AssistantSessionBridge.updateAssist(
            sessionId = currentSessionId,
            assistText = assistText,
            webUri = webUri,
            sourcePackage = sourcePackage,
            sourceLabel = sourceLabel,
            sourceTitle = sourceTitle
        )
    }

    private fun extractViewNode(
        node: AssistStructure.ViewNode,
        depth: Int,
        outLines: MutableList<String>,
        totalChars: IntArray,
        onWebDomain: (String) -> Unit
    ) {
        if (depth > MAX_TREE_DEPTH || totalChars[0] >= MAX_ASSIST_TEXT_CHARS) return
        if (node.visibility != View.VISIBLE) return

        node.webDomain?.trim()?.takeIf { it.isNotEmpty() }?.let(onWebDomain)

        if (!isSensitiveInputType(node.inputType)) {
            val raw = node.text?.toString()?.trim()
            if (!raw.isNullOrEmpty() && outLines.lastOrNull() != raw) {
                val remaining = MAX_ASSIST_TEXT_CHARS - totalChars[0]
                if (remaining > 0) {
                    val clipped = if (raw.length > remaining) raw.substring(0, remaining) else raw
                    outLines.add(clipped)
                    totalChars[0] += clipped.length + 1
                }
            }
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (totalChars[0] >= MAX_ASSIST_TEXT_CHARS) break
            val child = node.getChildAt(i) ?: continue
            extractViewNode(child, depth + 1, outLines, totalChars, onWebDomain)
        }
    }

    private fun isSensitiveInputType(inputType: Int): Boolean {
        val klass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (klass) {
            InputType.TYPE_CLASS_TEXT -> {
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            }
            InputType.TYPE_CLASS_NUMBER -> {
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            else -> false
        }
    }

    private fun resolveAppLabel(packageName: String): String? {
        return runCatching {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun isDeviceLocked(): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return false
        return km.isKeyguardLocked || km.isDeviceLocked
    }

    private fun launchCaptureActivity(sessionId: Long, isBlindMode: Boolean) {
        val intent = Intent().apply {
            component = ComponentName(
                context.packageName,
                AssistantSessionBridge.CAPTURE_ACTIVITY_CLASS
            )
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            putExtra(AssistantSessionBridge.EXTRA_SESSION_ID, sessionId)
            putExtra(AssistantSessionBridge.EXTRA_BLIND_MODE, isBlindMode)
        }
        val launched = runCatching {
            startAssistantActivity(intent)
            true
        }.getOrElse { e ->
            Log.w(TAG, "startAssistantActivity fallback to context.startActivity", e)
            false
        }
        if (!launched) {
            try {
                context.startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch CaptureActivity", e)
            }
        }
    }

    private fun Bitmap.toSoftwareBitmapIfHardware(): Bitmap {
        if (config != Bitmap.Config.HARDWARE) return this
        return copy(Bitmap.Config.ARGB_8888, false) ?: this
    }

    private companion object {
        const val TAG = "SparkAssistantSession"
        const val MAX_TREE_DEPTH = 64
        const val MAX_ASSIST_TEXT_CHARS = 16_000
    }
}