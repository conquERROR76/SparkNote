package com.bykyo.sparknote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** How SparkNote is reached from outside the app. Exactly one mode is active. */
enum class AppMode(val id: String) { KIVILCIM("kivilcim"), KAVSAK("kavsak"), NOTICE("notice"), NOTES("notes") }

private const val PREF_MODE = "app_mode"

/** Bumped on every mode change so that open screens reread what the mode needs. */
val modeChanges = mutableIntStateOf(0)

fun appMode(context: Context): AppMode {
    val saved = context.getSharedPreferences(AI_PREFS_NAME, 0).getString(PREF_MODE, null)
    return AppMode.entries.find { it.id == saved } ?: AppMode.KIVILCIM
}

fun setAppMode(context: Context, mode: AppMode) {
    context.getSharedPreferences(AI_PREFS_NAME, 0).edit().putString(PREF_MODE, mode.id).apply()
    modeChanges.intValue++
    syncAppMode(context)
}

/** People updating from 0.0.5 keep the behaviour they had. */
fun migrateAppMode(context: Context) {
    val prefs = context.getSharedPreferences(AI_PREFS_NAME, 0)
    if (prefs.contains(PREF_MODE)) return
    if (!context.getSharedPreferences("settings", 0).getBoolean("onboarding_done", false)) return
    val assistant = runCatching { AssistantSessionBridge.isDefaultAssistant(context) }.getOrDefault(false)
    prefs.edit().putString(PREF_MODE, (if (assistant) AppMode.KAVSAK else AppMode.NOTES).id).apply()
}

/** Starts or stops what the active mode needs. Safe to call repeatedly. */
fun syncAppMode(context: Context) {
    val mode = appMode(context)
    val bubble = Intent(context, SparkBubbleService::class.java)
    if (mode == AppMode.KIVILCIM && isKivilcimReady(context)) {
        runCatching { ContextCompat.startForegroundService(context, bubble) }
    } else {
        runCatching { context.stopService(bubble) }
    }
    if (mode == AppMode.NOTICE) QuickNotice.show(context) else QuickNotice.hide(context)
}

/** The permanent "write a note" notification of the notification mode. */
object QuickNotice {
    private const val CHANNEL = "spark_quick_notice"
    private const val ID = 9413

    private fun entry(context: Context, dictate: Boolean) = PendingIntent.getActivity(
        context, if (dictate) 2 else 1,
        Intent(context, NoticeEntry::class.java).putExtra("dictate", dictate).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun show(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, tx("Hızlı not bildirimi", "Quick note notification"), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        val open = PendingIntent.getActivity(context, 3,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_spark)
            .setContentTitle(tx("Not yaz", "Write a note"))
            .setContentText(tx("Dokun, boş not kartı açılsın", "Tap to open an empty note"))
            .setContentIntent(entry(context, false))
            .addAction(0, tx("Konuşarak yaz", "Dictate"), entry(context, true))
            .addAction(0, tx("Notlarım", "My notes"), open)
            .setOngoing(true).setSilent(true).setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        runCatching { manager.notify(ID, notification) }
    }

    fun hide(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }
}

private fun modeTitle(mode: AppMode) = when (mode) {
    AppMode.KIVILCIM -> tx("Kıvılcım", "Kıvılcım")
    AppMode.KAVSAK -> tx("Kavşak", "Kavşak")
    AppMode.NOTICE -> tx("Yalnızca bildirim", "Notification only")
    AppMode.NOTES -> tx("Yalnızca not uygulaması", "Notes app only")
}

private fun modeText(mode: AppMode) = when (mode) {
    AppMode.KIVILCIM -> tx("Güç tuşu AI asistanını açmaya devam eder. AI açılınca kenarda ✦ düğmesi çıkar, dokununca not kartı açılır.",
        "The power button keeps opening your AI assistant. A ✦ button appears at the edge when the AI opens. Tap it for a note card.")
    AppMode.KAVSAK -> tx("Güç tuşu SparkNote'u açar. Yazdığını “AI'a sor” düğmesiyle seçtiğin AI uygulamasına gönderirsin.",
        "The power button opens SparkNote. The “Ask AI” button sends what you wrote to the AI app you choose.")
    AppMode.NOTICE -> tx("Bildirim çubuğunda sabit bir “Not yaz” satırı durur. Güç tuşuna ve AI uygulamalarına karışmaz.",
        "A fixed “Write a note” row stays in the notification shade. It leaves the power button and AI apps alone.")
    AppMode.NOTES -> tx("SparkNote yalnızca sen açınca çalışır. Baloncuk, bildirim ve güç tuşu kullanılmaz.",
        "SparkNote runs only when you open it. No bubble, notification or power button.")
}

@Composable
fun ModePicker(selected: AppMode, onSelect: (AppMode) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppMode.entries.forEach { mode ->
            val active = mode == selected
            Row(
                Modifier.fillMaxWidth().clip(Round).background(if (active) Lift else CardBg)
                    .border(1.dp, if (active) Gold else Line, Round)
                    .selectable(active, role = Role.RadioButton) { onSelect(mode) }.padding(end = 14.dp, top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                RadioButton(active, null, Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(modeTitle(mode), style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), color = Paper)
                    Text(modeText(mode), style = Small.copy(lineHeight = 17.sp), color = Meta)
                }
            }
        }
    }
}

/** Settings for the active mode only. */
@Composable
internal fun Library.ModeOptions(mode: AppMode) {
    val ctx = LocalContext.current
    when (mode) {
        AppMode.KIVILCIM -> {
            var target by remember { mutableStateOf(preferredKivilcimTarget(ctx)) }
            AiTargetRow(tx("Hangi AI açılınca görünsün", "Show it when this AI opens"), target, watching = true) {
                target = it
                setPreferredKivilcimTarget(ctx, it)
            }
        }
        AppMode.KAVSAK -> {
            var target by remember { mutableStateOf(preferredKavsakAi(ctx)) }
            var button by remember { mutableStateOf(settings.getBoolean("aiButton", true)) }
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tx("Not kartında “AI'a sor” düğmesi", "“Ask AI” button on the note card"), Modifier.weight(1f).padding(end = 12.dp))
                Switch(button, { button = it; settings.edit().putBoolean("aiButton", it).apply() })
            }
            if (button) AiTargetRow(tx("Sorulacak AI", "AI to ask"), target, watching = false) {
                target = it
                setPreferredKavsakAi(ctx, it)
            }
        }
        else -> Unit
    }
}
