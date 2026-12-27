package com.bykyo.sparknote

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.UserManager
import org.json.JSONObject

/**
 * SparkNote Faz 1 bildirim sabitleme ve hızlı hatırlatıcı altyapısı.
 * minSdk 26 / compileSdk 36 — inexact AlarmManager, erteleme/tamamlama ve reboot desteği.
 */
object Alerts {

    const val EXTRA_NOTE_ID = "noteId"

    internal const val ACTION_REMIND = "com.bykyo.sparknote.action.REMIND"
    internal const val ACTION_SNOOZE = "com.bykyo.sparknote.action.SNOOZE"
    internal const val ACTION_COMPLETE = "com.bykyo.sparknote.action.COMPLETE"
    internal const val ACTION_UNPIN = "com.bykyo.sparknote.action.UNPIN"

    internal const val EXTRA_TITLE = "noteTitle"

    private const val CHANNEL_PINNED = "sparknote_pinned"
    private const val CHANNEL_REMINDERS = "sparknote_reminders"

    private const val TAG_PIN = "pin"
    private const val TAG_REMINDER = "reminder"

    private const val PREFS_ALERTS = "sparknote_alerts"
    private const val PREFS_SETTINGS = "settings"
    private const val KEY_EN = "en"
    private const val KEY_PINNED = "pinned_notes"
    private const val KEY_REMINDERS = "scheduled_reminders"

    private const val ACCENT_YELLOW = 0xFFFFDD00.toInt()
    private const val SNOOZE_ONE_HOUR_MS = 60L * 60L * 1000L

    private const val REQ_OPEN_PIN = 1
    private const val REQ_OPEN_REMINDER = 2
    private const val REQ_ALARM = 3
    private const val REQ_SNOOZE = 4
    private const val REQ_COMPLETE = 5
    private const val REQ_UNPIN = 6

    private val storeLock = Any()

    /**
     * Bir notu bildirim çubuğuna kalıcı olarak sabitler veya sabitlemeyi kaldırır.
     */
    fun pin(context: Context, id: Long, title: String, enabled: Boolean) {
        val appContext = context.applicationContext
        if (enabled) {
            val cleanTitle = title.trim()
            savePinned(appContext, id, cleanTitle)
            showPinnedNotification(appContext, id, cleanTitle)
        } else {
            removePinned(appContext, id)
            appContext.notificationManager()?.cancel(TAG_PIN, stableId(id))
        }
    }

    /**
     * Belirtilen zaman (epoch ms) için inexact AlarmManager ile hatırlatıcı planlar.
     */
    fun remind(context: Context, id: Long, title: String, atMillis: Long) {
        val appContext = context.applicationContext
        val cleanTitle = title.trim()
        val now = System.currentTimeMillis()
        val triggerAt = maxOf(atMillis, now + 1_000L)

        saveReminder(appContext, id, cleanTitle, triggerAt)
        scheduleInexactAlarm(appContext, id, cleanTitle, triggerAt)
    }

    /**
     * Notla ilişkili tüm sabitlenmiş bildirim, aktif hatırlatıcı bildirimi ve bekleyen alarmları iptal eder.
     */
    fun cancel(context: Context, id: Long) {
        val appContext = context.applicationContext
        removePinned(appContext, id)
        removeReminder(appContext, id)

        cancelAlarm(appContext, id)

        val nm = appContext.notificationManager()
        val nid = stableId(id)
        nm?.cancel(TAG_PIN, nid)
        nm?.cancel(TAG_REMINDER, nid)
    }

    internal fun onAlarmTriggered(context: Context, id: Long, title: String) {
        val appContext = context.applicationContext
        removeReminder(appContext, id)
        showReminderNotification(appContext, id, title)
    }

    internal fun onSnooze(context: Context, id: Long, title: String) {
        val appContext = context.applicationContext
        appContext.notificationManager()?.cancel(TAG_REMINDER, stableId(id))
        val nextAt = System.currentTimeMillis() + SNOOZE_ONE_HOUR_MS
        remind(appContext, id, title, nextAt)
    }

    internal fun onComplete(context: Context, id: Long) {
        val appContext = context.applicationContext
        removeReminder(appContext, id)
        cancelAlarm(appContext, id)
        appContext.notificationManager()?.cancel(TAG_REMINDER, stableId(id))
    }

    internal fun restoreAll(context: Context) {
        val appContext = context.applicationContext
        val userManager = appContext.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return
        }

        val pinned = loadPinned(appContext)
        for ((id, title) in pinned) {
            showPinnedNotification(appContext, id, title)
        }

        val now = System.currentTimeMillis()
        val reminders = loadReminders(appContext)
        for ((id, entry) in reminders) {
            if (entry.atMillis <= now) {
                removeReminder(appContext, id)
                showReminderNotification(appContext, id, entry.title)
            } else {
                scheduleInexactAlarm(appContext, id, entry.title, entry.atMillis)
            }
        }
    }

    private fun scheduleInexactAlarm(context: Context, id: Long, title: String, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = alarmPendingIntent(context, id, title, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
    }

    private fun cancelAlarm(context: Context, id: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val existing = alarmPendingIntent(context, id, "", PendingIntent.FLAG_NO_CREATE) ?: return
        alarmManager.cancel(existing)
        existing.cancel()
    }

    private fun showPinnedNotification(context: Context, id: Long, title: String) {
        if (!canPostNotifications(context)) return
        val nm = context.notificationManager() ?: return
        ensureChannels(context, nm)

        val en = isEnglish(context)
        val displayTitle = title.ifBlank { if (en) "Untitled Note" else "Başlıksız Not" }
        val subtitle = if (en) "Pinned note — tap to open" else "Sabitlenen not — açmak için dokun"
        val unpinLabel = if (en) "Unpin" else "Sabitlemeyi kaldır"

        val openIntent = openNotePendingIntent(context, id, REQ_OPEN_PIN)
        val unpinIntent = receiverActionPendingIntent(context, ACTION_UNPIN, id, displayTitle, REQ_UNPIN)

        val unpinAction = Notification.Action.Builder(null as Icon?, unpinLabel, unpinIntent).build()

        val notification = Notification.Builder(context, CHANNEL_PINNED)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setSmallIcon(R.drawable.ic_spark)
            .setColor(ACCENT_YELLOW)
            .setContentTitle(displayTitle)
            .setContentText(subtitle)
            .setStyle(Notification.BigTextStyle().bigText(displayTitle))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .addAction(unpinAction)
            .build()

        try {
            nm.notify(TAG_PIN, stableId(id), notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS izni henüz verilmediyse sessizce atla
        }
    }

    private fun showReminderNotification(context: Context, id: Long, title: String) {
        if (!canPostNotifications(context)) return
        val nm = context.notificationManager() ?: return
        ensureChannels(context, nm)

        val en = isEnglish(context)
        val displayTitle = title.ifBlank { if (en) "Untitled Note" else "Başlıksız Not" }
        val header = if (en) "Note Reminder" else "Not Hatırlatıcısı"
        val snoozeLabel = if (en) "Snooze 1h" else "1 saat ertele"
        val doneLabel = if (en) "Done" else "Tamamlandı"

        val openIntent = openNotePendingIntent(context, id, REQ_OPEN_REMINDER)
        val snoozeIntent = receiverActionPendingIntent(context, ACTION_SNOOZE, id, displayTitle, REQ_SNOOZE)
        val completeIntent = receiverActionPendingIntent(context, ACTION_COMPLETE, id, displayTitle, REQ_COMPLETE)

        val snoozeAction = Notification.Action.Builder(null as Icon?, snoozeLabel, snoozeIntent).build()
        val doneAction = Notification.Action.Builder(null as Icon?, doneLabel, completeIntent).build()

        val notification = Notification.Builder(context, CHANNEL_REMINDERS)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setSmallIcon(R.drawable.ic_spark)
            .setColor(ACCENT_YELLOW)
            .setContentTitle(displayTitle)
            .setContentText(header)
            .setStyle(Notification.BigTextStyle().bigText(displayTitle))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .addAction(doneAction)
            .addAction(snoozeAction)
            .build()

        try {
            nm.notify(TAG_REMINDER, stableId(id), notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS izni henüz verilmediyse sessizce atla
        }
    }

    private fun ensureChannels(context: Context, nm: NotificationManager) {
        val en = isEnglish(context)

        val pinnedChannel = NotificationChannel(
            CHANNEL_PINNED,
            if (en) "Pinned Notes" else "Sabitlenen Notlar",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = if (en) {
                "Persistent notifications for pinned notes"
            } else {
                "Bildirim çubuğuna sabitlenen notlar"
            }
            setShowBadge(false)
        }

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            if (en) "Note Reminders" else "Not Hatırlatıcıları",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = if (en) {
                "Quick reminder alerts for your notes"
            } else {
                "Notlar için hızlı hatırlatıcı bildirimleri"
            }
            enableVibration(true)
        }

        nm.createNotificationChannel(pinnedChannel)
        nm.createNotificationChannel(reminderChannel)
    }

    private fun openNotePendingIntent(context: Context, id: Long, slot: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_NOTE_ID, id)
            data = Uri.parse("sparknote://note/$id/$slot")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode(id, slot),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun alarmPendingIntent(context: Context, id: Long, title: String, flag: Int): PendingIntent? {
        val intent = Intent(context, AlertReceiver::class.java).apply {
            action = ACTION_REMIND
            data = Uri.parse("sparknote://alert/remind/$id")
            putExtra(EXTRA_NOTE_ID, id)
            putExtra(EXTRA_TITLE, title)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(id, REQ_ALARM),
            intent,
            flag or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun receiverActionPendingIntent(
        context: Context,
        actionName: String,
        id: Long,
        title: String,
        slot: Int
    ): PendingIntent {
        val intent = Intent(context, AlertReceiver::class.java).apply {
            action = actionName
            data = Uri.parse("sparknote://alert/$slot/$id")
            putExtra(EXTRA_NOTE_ID, id)
            putExtra(EXTRA_TITLE, title)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(id, slot),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    private fun isEnglish(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_SETTINGS, 0).getBoolean(KEY_EN, false)
    }

    private fun Context.notificationManager(): NotificationManager? {
        return getSystemService(NotificationManager::class.java)
    }

    private fun stableId(id: Long): Int {
        return (id xor (id ushr 32)).toInt()
    }

    private fun requestCode(id: Long, slot: Int): Int {
        return stableId(id) * 31 + slot
    }

    // --- SharedPreferences Persistence (Reboot Desteği) ---

    private data class ReminderEntry(val title: String, val atMillis: Long)

    private fun savePinned(context: Context, id: Long, title: String) = synchronized(storeLock) {
        val prefs = context.getSharedPreferences(PREFS_ALERTS, Context.MODE_PRIVATE)
        val obj = parseJson(prefs.getString(KEY_PINNED, null))
        obj.put(id.toString(), Vault.encode(title))
        prefs.edit().putString(KEY_PINNED, obj.toString()).apply()
    }

    private fun removePinned(context: Context, id: Long) = synchronized(storeLock) {
        val prefs = context.getSharedPreferences(PREFS_ALERTS, Context.MODE_PRIVATE)
        val obj = parseJson(prefs.getString(KEY_PINNED, null))
        if (obj.has(id.toString())) {
            obj.remove(id.toString())
            prefs.edit().putString(KEY_PINNED, obj.toString()).apply()
        }
    }

    internal fun loadPinned(context: Context): Map<Long, String> = synchronized(storeLock) {
        val prefs = context.getSharedPreferences(PREFS_ALERTS, Context.MODE_PRIVATE)
        val obj = parseJson(prefs.getString(KEY_PINNED, null))
        val result = LinkedHashMap<Long, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val id = key.toLongOrNull() ?: continue
            result[id] = runCatching {Vault.decode(obj.optString(key, ""))}.getOrDefault("SparkNote")
        }
        result
    }

    private fun saveReminder(context: Context, id: Long, title: String, atMillis: Long) = synchronized(storeLock) {
        val prefs = context.getSharedPreferences(PREFS_ALERTS, Context.MODE_PRIVATE)
        val obj = parseJson(prefs.getString(KEY_REMINDERS, null))
        val entry = JSONObject().apply {
            put("title", Vault.encode(title))
            put("at", atMillis)
        }
        obj.put(id.toString(), entry)
        prefs.edit().putString(KEY_REMINDERS, obj.toString()).apply()
    }

    private fun removeReminder(context: Context, id: Long) = synchronized(storeLock) {
        val prefs = context.getSharedPreferences(PREFS_ALERTS, Context.MODE_PRIVATE)
        val obj = parseJson(prefs.getString(KEY_REMINDERS, null))
        if (obj.has(id.toString())) {
            obj.remove(id.toString())
            prefs.edit().putString(KEY_REMINDERS, obj.toString()).apply()
        }
    }

    private fun loadReminders(context: Context): Map<Long, ReminderEntry> = synchronized(storeLock) {
        val prefs = context.getSharedPreferences(PREFS_ALERTS, Context.MODE_PRIVATE)
        val obj = parseJson(prefs.getString(KEY_REMINDERS, null))
        val result = LinkedHashMap<Long, ReminderEntry>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val id = key.toLongOrNull() ?: continue
            val entryObj = obj.optJSONObject(key) ?: continue
            val title = runCatching {Vault.decode(entryObj.optString("title", ""))}.getOrDefault("SparkNote")
            val at = entryObj.optLong("at", 0L)
            if (at > 0L) {
                result[id] = ReminderEntry(title = title, atMillis = at)
            }
        }
        result
    }

    private fun parseJson(raw: String?): JSONObject {
        if (raw.isNullOrBlank()) return JSONObject()
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
    }
}

/**
 * Hatırlatıcı alarmları, bildirim aksiyonları (1 saat ertele / tamamlandı / sabitlemeyi kaldır)
 * ve cihaz yeniden başlatma (BOOT_COMPLETED) olaylarını karşılar.
 */
class AlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                Alerts.restoreAll(context)
            }

            Alerts.ACTION_REMIND -> {
                val id = intent.getLongExtra(Alerts.EXTRA_NOTE_ID, NO_ID)
                if (id == NO_ID) return
                val title = intent.getStringExtra(Alerts.EXTRA_TITLE).orEmpty()
                Alerts.onAlarmTriggered(context, id, title)
            }

            Alerts.ACTION_SNOOZE -> {
                val id = intent.getLongExtra(Alerts.EXTRA_NOTE_ID, NO_ID)
                if (id == NO_ID) return
                val title = intent.getStringExtra(Alerts.EXTRA_TITLE).orEmpty()
                Alerts.onSnooze(context, id, title)
            }

            Alerts.ACTION_COMPLETE -> {
                val id = intent.getLongExtra(Alerts.EXTRA_NOTE_ID, NO_ID)
                if (id == NO_ID) return
                Alerts.onComplete(context, id)
            }

            Alerts.ACTION_UNPIN -> {
                val id = intent.getLongExtra(Alerts.EXTRA_NOTE_ID, NO_ID)
                if (id == NO_ID) return
                Alerts.pin(context, id, "", enabled = false)
            }
        }
    }

    private companion object {
        const val NO_ID = Long.MIN_VALUE
    }
}
