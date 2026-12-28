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
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat

class SparkBubbleService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(WindowManager::class.java) }
    private val usage by lazy { getSystemService(UsageStatsManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }

    private var bubble: TextView? = null
    private var activePkg: String? = null
    private var activeCls: String? = null
    private var lastQueryEnd: Long = 0L
    private var polling = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    hideBubble()
                    stopPolling()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    lastQueryEnd = System.currentTimeMillis() - 1500L
                    startPolling()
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
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        lastQueryEnd = System.currentTimeMillis() - 4000L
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
        val begin = (lastQueryEnd - 500L).coerceAtLeast(now - 10_000L)
        val events = usage.queryEvents(begin, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val cls = event.className.orEmpty()
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    activePkg = pkg
                    activeCls = cls
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (pkg == activePkg && (cls.isEmpty() || cls == activeCls)) {
                        activePkg = null
                        activeCls = null
                    }
                }
            }
        }
        lastQueryEnd = now

        val pkg = activePkg
        val cls = activeCls.orEmpty()
        if (pkg == null || pkg == packageName) {
            hideBubble()
            return
        }

        val target = preferredKivilcimTarget(this)
        val watched = watchedPackagesFor(this, target)
        val matched = pkg in watched && isMatchingAiActivity(pkg, cls)
        if (matched) showBubble() else hideBubble()
    }

    private fun isMatchingAiActivity(pkg: String, cls: String): Boolean {
        // For the Google App (com.google.android.googlequicksearchbox), only trigger on Gemini / Assistant
        // surfaces (e.g. FloatyActivity, robin, assistant, voice, opa) so regular Google Search doesn't pop it.
        if (pkg == "com.google.android.googlequicksearchbox") {
            val lower = cls.lowercase()
            if (lower.isEmpty()) return true
            return lower.contains("robin") ||
                lower.contains("assistant") ||
                lower.contains("floaty") ||
                lower.contains("voice") ||
                lower.contains("opa") ||
                lower.contains("bard")
        }
        return true
    }

    private fun showBubble() {
        if (bubble != null) return
        val density = resources.displayMetrics.density
        val size = (54 * density).toInt()
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = (10 * density).toInt()
        }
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
            setOnLongClickListener { capture(true); true }
        }
        runCatching { manager.addView(button, params) }.onSuccess { bubble = button }
    }

    private fun hideBubble() {
        val view = bubble ?: return
        bubble = null
        runCatching { manager.removeView(view) }
    }

    private fun capture(voice: Boolean) {
        if (keyguard.isKeyguardLocked) return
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
            description = tx("AI açılınca ✦ düğmesini gösteren arka plan hizmeti", "Background service that shows the ✦ button when the AI opens")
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
        const val ACTION_STOP = "com.bykyo.sparknote.BUBBLE_STOP"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
