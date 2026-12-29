package com.bykyo.sparknote

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import java.util.Locale
import kotlin.math.abs

internal data class ActivityState(
    val packageName: String,
    val className: String,
    val lastTimestamp: Long
)

internal data class TrackedUsageEvent(
    val packageName: String,
    val className: String,
    val eventType: Int,
    val timeStamp: Long
)

/**
 * Pure-Kotlin foreground activity tracker that resists:
 * - out-of-order splash/launcher ACTIVITY_STOPPED events,
 * - overlapping UsageEvents query windows replaying stale pauses/stops,
 * - transient IME / SystemUI / permission-sheet overlays,
 * - Gemini / Assistant overlays that fire USER_INTERACTION without ACTIVITY_RESUMED,
 * - post-CaptureActivity returns where the AI overlay stayed alive underneath,
 * - cold starts or missed events via wide-window reconstruction.
 */
internal class ForegroundTracker(
    private val ownPackage: String,
    private val hideDebounceMs: Long = DEFAULT_HIDE_DEBOUNCE_MS,
    private val captureRecoveryWindowMs: Long = DEFAULT_CAPTURE_RECOVERY_MS
) {
    private val activeActivities = LinkedHashMap<String, ActivityState>()
    private val lastBoundaryKeys = LinkedHashSet<String>()

    var lastProcessedTimestamp: Long = 0L
        private set

    private var lastMatchedAi: ActivityState? = null
    private var currentlyShowingAi: Boolean = false
    private var hidePendingSinceMs: Long? = null
    private var wasAiActiveBeforeOwnApp: Boolean = false
    private var ownAppResumedAtMs: Long = 0L
    private var ownAppPausedAtMs: Long = 0L

    fun reset() {
        activeActivities.clear()
        lastBoundaryKeys.clear()
        lastProcessedTimestamp = 0L
        lastMatchedAi = null
        currentlyShowingAi = false
        hidePendingSinceMs = null
        wasAiActiveBeforeOwnApp = false
        ownAppResumedAtMs = 0L
        ownAppPausedAtMs = 0L
    }

    fun needsWideRecovery(): Boolean =
        activeActivities.isEmpty() && !wasAiActiveBeforeOwnApp

    fun notifyCaptureLaunched(nowMs: Long) {
        val top = currentTopActivity()
        if (currentlyShowingAi || (top != null && top.packageName != ownPackage && lastMatchedAi != null)) {
            wasAiActiveBeforeOwnApp = true
            ownAppResumedAtMs = nowMs
            ownAppPausedAtMs = 0L
        }
        hidePendingSinceMs = null
        currentlyShowingAi = false
    }

    fun currentTopActivity(): ActivityState? {
        var best: ActivityState? = null
        for (state in activeActivities.values) {
            if (best == null || state.lastTimestamp >= best.lastTimestamp) {
                best = state
            }
        }
        return best
    }

    fun processEvents(
        events: List<TrackedUsageEvent>,
        watchedPackages: Set<String>,
        nowMs: Long
    ): Boolean {
        if (events.isNotEmpty()) {
            val ordered = if (isMonotonic(events)) events else events.sortedBy { it.timeStamp }
            for (ev in ordered) {
                if (ev.timeStamp < lastProcessedTimestamp) continue
                val boundaryKey = "${ev.eventType}|${ev.packageName}|${ev.className}"
                if (ev.timeStamp == lastProcessedTimestamp) {
                    if (!lastBoundaryKeys.add(boundaryKey)) continue
                } else {
                    lastProcessedTimestamp = ev.timeStamp
                    lastBoundaryKeys.clear()
                    lastBoundaryKeys.add(boundaryKey)
                }
                applyEvent(ev, watchedPackages)
            }
        }
        return shouldShowBubble(watchedPackages, nowMs)
    }

    fun reconstructFromWideWindow(
        events: List<TrackedUsageEvent>,
        watchedPackages: Set<String>,
        nowMs: Long
    ): Boolean {
        val ordered = if (isMonotonic(events)) events else events.sortedBy { it.timeStamp }
        val rebuilt = LinkedHashMap<String, ActivityState>()
        var latestAiInteraction: ActivityState? = null
        var latestNonAiResumeTs = 0L
        var maxTs = lastProcessedTimestamp

        for (ev in ordered) {
            if (ev.timeStamp > maxTs) maxTs = ev.timeStamp
            val pkg = ev.packageName
            val cls = ev.className
            if (pkg.isBlank() || isTransientPackage(pkg)) continue
            val key = activityKey(pkg, cls)
            when (ev.eventType) {
                EVENT_ACTIVITY_RESUMED -> {
                    rebuilt.remove(key)
                    val state = ActivityState(pkg, cls, ev.timeStamp)
                    rebuilt[key] = state
                    if (pkg != ownPackage) {
                        if (pkg in watchedPackages && isMatchingAiActivity(pkg, cls)) {
                            latestAiInteraction = state
                        } else {
                            latestNonAiResumeTs = ev.timeStamp
                        }
                    }
                }
                EVENT_ACTIVITY_PAUSED, EVENT_ACTIVITY_STOPPED -> {
                    removeActivity(rebuilt, pkg, cls, ev.timeStamp)
                }
                EVENT_USER_INTERACTION, EVENT_SHORTCUT_INVOCATION -> {
                    if (pkg in watchedPackages && isMatchingAiActivity(pkg, cls)) {
                        val state = ActivityState(pkg, cls, ev.timeStamp)
                        latestAiInteraction = state
                        if (nowMs - ev.timeStamp <= RECENT_INTERACTION_RECOVERY_MS) {
                            rebuilt.remove(key)
                            rebuilt[key] = state
                        }
                    }
                }
            }
        }

        activeActivities.clear()
        activeActivities.putAll(rebuilt)
        if (activeActivities.isEmpty() &&
            latestAiInteraction != null &&
            latestAiInteraction.lastTimestamp >= latestNonAiResumeTs &&
            nowMs - latestAiInteraction.lastTimestamp <= RECENT_INTERACTION_RECOVERY_MS
        ) {
            val key = activityKey(latestAiInteraction.packageName, latestAiInteraction.className)
            activeActivities[key] = latestAiInteraction
        }

        if (maxTs > lastProcessedTimestamp) {
            lastProcessedTimestamp = maxTs
            lastBoundaryKeys.clear()
            for (ev in ordered) {
                if (ev.timeStamp == maxTs) {
                    lastBoundaryKeys.add("${ev.eventType}|${ev.packageName}|${ev.className}")
                }
            }
        }

        return shouldShowBubble(watchedPackages, nowMs)
    }

    fun shouldShowBubble(watchedPackages: Set<String>, nowMs: Long): Boolean {
        val top = currentTopActivity()
        if (top != null) {
            if (top.packageName == ownPackage) {
                hidePendingSinceMs = null
                currentlyShowingAi = false
                return false
            }
            val isWatchedAi = top.packageName in watchedPackages &&
                isMatchingAiActivity(top.packageName, top.className)
            if (isWatchedAi) {
                lastMatchedAi = top
                hidePendingSinceMs = null
                wasAiActiveBeforeOwnApp = false
                currentlyShowingAi = true
                return true
            }
            // A definite non-AI app took foreground -> hide immediately.
            lastMatchedAi = null
            hidePendingSinceMs = null
            wasAiActiveBeforeOwnApp = false
            currentlyShowingAi = false
            return false
        }

        // No active activity currently tracked.
        // 1. Post-CaptureActivity recovery: CaptureActivity closed and no non-AI app took foreground.
        val prevAi = lastMatchedAi
        if (wasAiActiveBeforeOwnApp &&
            prevAi != null &&
            ownAppPausedAtMs > 0L &&
            nowMs - ownAppPausedAtMs <= captureRecoveryWindowMs &&
            prevAi.packageName in watchedPackages &&
            isMatchingAiActivity(prevAi.packageName, prevAi.className)
        ) {
            val recovered = prevAi.copy(lastTimestamp = ownAppPausedAtMs)
            activeActivities[activityKey(recovered.packageName, recovered.className)] = recovered
            wasAiActiveBeforeOwnApp = false
            hidePendingSinceMs = null
            currentlyShowingAi = true
            return true
        }

        // 2. Hide debounce when an AI activity pauses/stops without another app resuming yet.
        if (currentlyShowingAi) {
            val pendingSince = hidePendingSinceMs ?: nowMs.also { hidePendingSinceMs = it }
            if (nowMs - pendingSince < hideDebounceMs) {
                return true
            }
            currentlyShowingAi = false
            hidePendingSinceMs = null
        }

        return false
    }

    private fun applyEvent(ev: TrackedUsageEvent, watchedPackages: Set<String>) {
        val pkg = ev.packageName
        val cls = ev.className
        if (pkg.isBlank() || isTransientPackage(pkg)) return
        val key = activityKey(pkg, cls)

        when (ev.eventType) {
            EVENT_ACTIVITY_RESUMED -> {
                if (pkg == ownPackage) {
                    val top = currentTopActivity()
                    val aiCurrentlyActive = currentlyShowingAi ||
                        (top != null && top.packageName in watchedPackages && isMatchingAiActivity(top.packageName, top.className))
                    if (aiCurrentlyActive && lastMatchedAi != null) {
                        wasAiActiveBeforeOwnApp = true
                    }
                    ownAppResumedAtMs = ev.timeStamp
                    ownAppPausedAtMs = 0L
                    hidePendingSinceMs = null
                    activeActivities.remove(key)
                    activeActivities[key] = ActivityState(pkg, cls, ev.timeStamp)
                } else {
                    activeActivities.remove(key)
                    val state = ActivityState(pkg, cls, ev.timeStamp)
                    activeActivities[key] = state
                    if (pkg in watchedPackages && isMatchingAiActivity(pkg, cls)) {
                        lastMatchedAi = state
                        hidePendingSinceMs = null
                        wasAiActiveBeforeOwnApp = false
                    } else {
                        // Non-AI app resumed -> clear AI/recovery state immediately.
                        lastMatchedAi = null
                        hidePendingSinceMs = null
                        wasAiActiveBeforeOwnApp = false
                    }
                }
            }
            EVENT_ACTIVITY_PAUSED, EVENT_ACTIVITY_STOPPED -> {
                removeActivity(activeActivities, pkg, cls, ev.timeStamp)
                if (pkg == ownPackage) {
                    ownAppPausedAtMs = ev.timeStamp
                }
            }
            EVENT_USER_INTERACTION, EVENT_SHORTCUT_INVOCATION -> {
                if (pkg in watchedPackages && isMatchingAiActivity(pkg, cls)) {
                    val existing = activeActivities[key]
                    if (existing == null || ev.timeStamp >= existing.lastTimestamp) {
                        activeActivities.remove(key)
                        val state = ActivityState(pkg, cls, ev.timeStamp)
                        activeActivities[key] = state
                        lastMatchedAi = state
                        hidePendingSinceMs = null
                        wasAiActiveBeforeOwnApp = false
                    }
                }
            }
        }
    }

    private fun removeActivity(
        map: LinkedHashMap<String, ActivityState>,
        pkg: String,
        cls: String,
        eventTs: Long
    ) {
        if (cls.isNotEmpty()) {
            val key = activityKey(pkg, cls)
            val existing = map[key]
            if (existing != null && existing.lastTimestamp <= eventTs) {
                map.remove(key)
            }
        } else {
            val it = map.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (entry.value.packageName == pkg && entry.value.lastTimestamp <= eventTs) {
                    it.remove()
                }
            }
        }
    }

    private fun isMonotonic(events: List<TrackedUsageEvent>): Boolean {
        for (i in 1 until events.size) {
            if (events[i].timeStamp < events[i - 1].timeStamp) return false
        }
        return true
    }

    private fun activityKey(pkg: String, cls: String): String = "$pkg/$cls"

    companion object {
        const val EVENT_ACTIVITY_RESUMED = 1
        const val EVENT_ACTIVITY_PAUSED = 2
        const val EVENT_USER_INTERACTION = 7
        const val EVENT_SHORTCUT_INVOCATION = 8
        const val EVENT_ACTIVITY_STOPPED = 23

        const val DEFAULT_HIDE_DEBOUNCE_MS = 500L
        const val DEFAULT_CAPTURE_RECOVERY_MS = 4_000L
        const val WIDE_RECOVERY_WINDOW_MS = 120_000L
        private const val RECENT_INTERACTION_RECOVERY_MS = 20_000L

        private val TRANSIENT_PACKAGES = setOf(
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.intentresolver",
            "android"
        )

        private val GOOGLE_GEMINI_TOKENS = listOf(
            "robin",
            "assistant",
            "floaty",
            "voice",
            "opa",
            "bard",
            "gemini",
            "nga",
            "live",
            "omni",
            "digitalassistant",
            "morris",
            "overlay"
        )

        fun isTransientPackage(pkg: String): Boolean {
            if (pkg in TRANSIENT_PACKAGES) return true
            val lower = pkg.lowercase(Locale.ROOT)
            return lower.contains("inputmethod") || lower.contains("keyboard")
        }

        fun isMatchingAiActivity(pkg: String, cls: String): Boolean {
            // For the Google App (com.google.android.googlequicksearchbox), only trigger on Gemini / Assistant
            // surfaces so regular Google Search doesn't pop the floating button.
            if (pkg == "com.google.android.googlequicksearchbox") {
                val lower = cls.lowercase(Locale.ROOT)
                if (lower.isEmpty()) return true
                return GOOGLE_GEMINI_TOKENS.any { token -> lower.contains(token) }
            }
            return true
        }
    }
}

class SparkBubbleService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(WindowManager::class.java) }
    private val usage by lazy { getSystemService(UsageStatsManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val tracker by lazy { ForegroundTracker(packageName) }

    private var bubble: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var pendingLongPress: Runnable? = null
    private var lastQueryEnd: Long = 0L
    private var lastWideRecoveryAt: Long = 0L
    private var polling = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    hideBubble()
                    tracker.reset()
                    stopPolling()
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_USER_UNLOCKED -> {
                    lastQueryEnd = System.currentTimeMillis() - 1500L
                    lastWideRecoveryAt = 0L
                    if (power.isInteractive) startPolling()
                }
            }
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling) return
            runCatching { tick() }
            if (polling) handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        lastQueryEnd = System.currentTimeMillis() - 4000L
        lastWideRecoveryAt = 0L
        if (power.isInteractive) startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this) || !hasUsageStatsAccess(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        // A repeated start refreshes the text after a language change.
        createChannel()
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification())
        if (power.isInteractive && !polling) startPolling()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = bubble ?: return
        if (!view.isAttachedToWindow) {
            hideBubble()
            return
        }
        val params = bubbleParams ?: return
        val clampedY = clampBubbleY(params.y)
        if (clampedY != params.y) {
            params.y = clampedY
            runCatching { manager.updateViewLayout(view, params) }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val appCtx = applicationContext
        if (appMode(appCtx) == AppMode.KIVILCIM && isKivilcimReady(appCtx)) {
            syncAppMode(appCtx)
        }
    }

    private fun startPolling() {
        if (polling) return
        polling = true
        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
    }

    private fun stopPolling() {
        polling = false
        handler.removeCallbacks(pollRunnable)
    }

    private fun tick() {
        if (keyguard.isKeyguardLocked || !power.isInteractive) {
            hideBubble()
            return
        }
        if (!Settings.canDrawOverlays(this) || !hasUsageStatsAccess(this)) {
            hideBubble()
            return
        }

        val now = System.currentTimeMillis()
        val target = preferredKivilcimTarget(this)
        val watched = watchedPackagesFor(this, target)

        val begin = (lastQueryEnd - 500L).coerceAtLeast(now - 10_000L)
        val recentEvents = queryTrackedEvents(begin, now)
        lastQueryEnd = now

        var shouldShow = tracker.processEvents(recentEvents, watched, now)

        // Cold / missed-event recovery: reconstruct foreground activity from a wider window.
        if (!shouldShow && tracker.needsWideRecovery() && now - lastWideRecoveryAt >= WIDE_RECOVERY_COOLDOWN_MS) {
            lastWideRecoveryAt = now
            val wideEvents = queryTrackedEvents(
                (now - ForegroundTracker.WIDE_RECOVERY_WINDOW_MS).coerceAtLeast(0L),
                now
            )
            shouldShow = tracker.reconstructFromWideWindow(wideEvents, watched, now)
        }

        if (shouldShow) showBubble() else hideBubble()
    }

    private fun queryTrackedEvents(begin: Long, end: Long): List<TrackedUsageEvent> {
        if (end <= begin) return emptyList()
        val events = runCatching { usage.queryEvents(begin, end) }.getOrNull() ?: return emptyList()
        val out = ArrayList<TrackedUsageEvent>(32)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val type = event.eventType
            if (type == UsageEvents.Event.ACTIVITY_RESUMED ||
                type == UsageEvents.Event.ACTIVITY_PAUSED ||
                type == UsageEvents.Event.ACTIVITY_STOPPED ||
                type == UsageEvents.Event.USER_INTERACTION ||
                type == UsageEvents.Event.SHORTCUT_INVOCATION
            ) {
                out.add(
                    TrackedUsageEvent(
                        packageName = pkg,
                        className = event.className.orEmpty(),
                        eventType = type,
                        timeStamp = event.timeStamp
                    )
                )
            }
        }
        return out
    }

    private fun showBubble() {
        val existing = bubble
        if (existing != null) {
            if (existing.isAttachedToWindow) return
            hideBubble()
        }
        val density = resources.displayMetrics.density
        val size = (54 * density).toInt()
        val savedY = clampBubbleY(
            getSharedPreferences(AI_PREFS_NAME, MODE_PRIVATE).getInt(PREF_BUBBLE_Y_OFFSET, 0)
        )
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = (10 * density).toInt()
            y = savedY
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong().coerceAtLeast(400L)

        val button = TextView(this).apply {
            text = "✦"
            textSize = 26f
            gravity = Gravity.CENTER
            contentDescription = tx("Not al. Dikte için basılı tut.", "Take a note. Hold to dictate.")
            setTextColor(OnGold.toArgb())
            elevation = 8 * density
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Gold.toArgb())
                setStroke((2 * density).toInt(), OnGold.toArgb())
            }
            setOnClickListener { capture(false) }

            var downRawX = 0f
            var downRawY = 0f
            var startY = 0
            var dragging = false
            var longPressTriggered = false

            val longPressRunnable = Runnable {
                pendingLongPress = null
                if (!dragging && bubble == this) {
                    longPressTriggered = true
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    capture(true)
                }
            }

            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startY = params.y
                        dragging = false
                        longPressTriggered = false
                        handler.removeCallbacks(longPressRunnable)
                        pendingLongPress = longPressRunnable
                        handler.postDelayed(longPressRunnable, longPressTimeout)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                            dragging = true
                            handler.removeCallbacks(longPressRunnable)
                            if (pendingLongPress == longPressRunnable) pendingLongPress = null
                        }
                        if (dragging) {
                            params.y = clampBubbleY((startY + dy).toInt())
                            runCatching { manager.updateViewLayout(v, params) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        handler.removeCallbacks(longPressRunnable)
                        if (pendingLongPress == longPressRunnable) pendingLongPress = null
                        if (dragging) {
                            getSharedPreferences(AI_PREFS_NAME, MODE_PRIVATE)
                                .edit()
                                .putInt(PREF_BUBBLE_Y_OFFSET, params.y)
                                .apply()
                        } else if (!longPressTriggered) {
                            v.performClick()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        handler.removeCallbacks(longPressRunnable)
                        if (pendingLongPress == longPressRunnable) pendingLongPress = null
                        dragging = false
                        true
                    }
                    else -> false
                }
            }
        }
        runCatching { manager.addView(button, params) }.onSuccess {
            bubble = button
            bubbleParams = params
        }
    }

    private fun clampBubbleY(yOffset: Int): Int {
        val heightPx = resources.displayMetrics.heightPixels
        val marginPx = (72 * resources.displayMetrics.density).toInt()
        val maxOffset = ((heightPx / 2) - marginPx).coerceAtLeast(0)
        return yOffset.coerceIn(-maxOffset, maxOffset)
    }

    private fun hideBubble() {
        pendingLongPress?.let { handler.removeCallbacks(it) }
        pendingLongPress = null
        val view = bubble ?: return
        bubble = null
        bubbleParams = null
        runCatching { manager.removeView(view) }
    }

    private fun capture(voice: Boolean) {
        if (keyguard.isKeyguardLocked) return
        tracker.notifyCaptureLaunched(System.currentTimeMillis())
        val id = AssistantSessionBridge.beginSession(false, false)
        startActivity(Intent(this, CaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("entryId", id)
            putExtra("dictate", voice)
        })
        // Android only lets us open the card while the overlay is still visible.
        hideBubble()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            tx("Kıvılcım düğmesi", "Kıvılcım button"),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
            description = tx(
                "AI açılınca ✦ düğmesini gösteren arka plan hizmeti",
                "Background service that shows the ✦ button when the AI opens"
            )
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_spark)
            .setContentTitle(tx("Kıvılcım hazır", "Kıvılcım is ready"))
            .setContentText(tx("AI açılınca kenarda ✦ çıkar", "✦ appears at the edge when the AI opens"))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        stopPolling()
        hideBubble()
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "spark_kivilcim_bubble"
        private const val NOTIF_ID = 9412
        private const val POLL_INTERVAL_MS = 250L
        private const val WIDE_RECOVERY_COOLDOWN_MS = 3_000L
        private const val PREF_BUBBLE_Y_OFFSET = "bubble_y_offset"
        const val ACTION_STOP = "com.bykyo.sparknote.BUBBLE_STOP"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
