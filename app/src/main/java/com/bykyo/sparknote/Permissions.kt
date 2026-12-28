package com.bykyo.sparknote

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

enum class Need(val icon: ImageVector, val guide: List<GuideTopic> = emptyList()) {
    ASSISTANT(Icons.Rounded.AutoAwesome, listOf(GuideTopic.POWER)),
    OVERLAY(Icons.Rounded.Layers, listOf(GuideTopic.RESTRICTED)),
    USAGE(Icons.Rounded.Visibility, listOf(GuideTopic.RESTRICTED)),
    NOTIFICATIONS(Icons.Rounded.NotificationsActive),
    BATTERY(Icons.Rounded.BatteryChargingFull, listOf(GuideTopic.BATTERY)),
    MICROPHONE(Icons.Rounded.Mic),
    NEARBY(Icons.Rounded.Bluetooth)
}

fun needsFor(mode: AppMode): List<Need> = when (mode) {
    AppMode.KIVILCIM -> listOf(Need.OVERLAY, Need.USAGE, Need.BATTERY)
    AppMode.KAVSAK -> listOf(Need.ASSISTANT, Need.BATTERY)
    AppMode.NOTICE, AppMode.NOTES -> emptyList()
} + listOf(Need.NOTIFICATIONS, Need.MICROPHONE, Need.NEARBY)

private fun granted(ctx: Context, permission: String) =
    ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

fun isNeedMet(ctx: Context, need: Need): Boolean = when (need) {
    Need.ASSISTANT -> AssistantSessionBridge.isDefaultAssistant(ctx)
    Need.OVERLAY -> hasOverlayPermission(ctx)
    Need.USAGE -> hasUsageStatsAccess(ctx)
    Need.NOTIFICATIONS -> NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    Need.BATTERY -> ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    Need.MICROPHONE -> granted(ctx, Manifest.permission.RECORD_AUDIO)
    Need.NEARBY -> PeerBluetooth.hasPermissions(ctx)
}

private fun needTitle(need: Need) = when (need) {
    Need.ASSISTANT -> tx("Dijital asistan", "Digital assistant")
    Need.OVERLAY -> tx("Üstte gösterme", "Display over other apps")
    Need.USAGE -> tx("Kullanım erişimi", "Usage access")
    Need.NOTIFICATIONS -> tx("Bildirimler", "Notifications")
    Need.BATTERY -> tx("Sınırsız pil kullanımı", "Unrestricted battery")
    Need.MICROPHONE -> tx("Mikrofon", "Microphone")
    Need.NEARBY -> tx("Yakındaki cihazlar", "Nearby devices")
}

private fun needReason(need: Need) = when (need) {
    Need.ASSISTANT -> tx("Android, güç tuşuna basılı tutunca tek bir uygulama açar. SparkNote'un açılması için onu asistan olarak seçmen gerekir. Not alırken o anki ekran görüntüsü de bu yolla gelir.",
        "Android opens a single app when you hold the power button. Choose SparkNote as the assistant so that it opens. The screenshot for your note also arrives this way.")
    Need.OVERLAY -> tx("✦ düğmesini AI asistanının üzerine çizmek için kullanılır. Başka hiçbir şey çizilmez.",
        "Used to draw the ✦ button above your AI assistant. Nothing else is drawn.")
    Need.USAGE -> tx("Hangi uygulamanın önde olduğunu söyler, SparkNote da ✦ düğmesini AI açılınca çıkarır. Ekranda yazanları okuyamaz ve bu bilgi telefondan çıkmaz.",
        "Tells SparkNote which app is in front, so the ✦ button appears when the AI opens. It cannot read the screen, and this information never leaves the phone.")
    Need.NOTIFICATIONS -> tx("Kurduğun hatırlatıcılar, bildirime sabitlediğin notlar ve hızlı not satırı bildirim olarak gösterilir.",
        "Reminders, notes you pin and the quick note row are shown as notifications.")
    Need.BATTERY -> tx("Bazı telefonlar arka plandaki uygulamaları kapatır. Bu ayar düğmenin ve güç tuşunun çalışmaya devam etmesini sağlar.",
        "Some phones close apps in the background. This setting keeps the button and the power key working.")
    Need.MICROPHONE -> tx("Yalnızca sen kayda veya dikteye basınca kullanılır.", "Used only when you press record or dictate.")
    Need.NEARBY -> tx("Notu yakındaki telefonuna veya tabletine Bluetooth ile gönderirken cihazı bulmak için kullanılır. Konum bilgin alınmaz.",
        "Used to find your phone or tablet when you send a note over Bluetooth. Your location is not collected.")
}

private fun needLoss(need: Need) = when (need) {
    Need.ASSISTANT -> tx("SparkNote asistan olarak seçilmediği için güç tuşuna basılı tutunca açılmaz.",
        "SparkNote is not the assistant, so holding the power button does not open it.")
    Need.OVERLAY -> tx("Üstte gösterme izni kapalı olduğu için ✦ düğmesi görünmez.",
        "Display over other apps is off, so the ✦ button does not appear.")
    Need.USAGE -> tx("Kullanım erişimi kapalı olduğu için SparkNote AI'ın açıldığını anlayamaz, ✦ düğmesi çıkmaz.",
        "Usage access is off, so SparkNote cannot tell when the AI opens and the ✦ button does not appear.")
    Need.NOTIFICATIONS -> tx("Bildirim izni kapalı olduğu için hatırlatıcılar ve sabitlenen notlar görünmez.",
        "Notifications are off, so reminders and pinned notes are not shown.")
    Need.BATTERY -> tx("Pil kısıtlaması açık olduğu için telefon SparkNote'u arka planda kapatabilir.",
        "Battery restrictions are on, so the phone may close SparkNote in the background.")
    Need.MICROPHONE -> tx("Mikrofon izni kapalı olduğu için ses kaydı ve dikte çalışmaz.",
        "Microphone access is off, so voice notes and dictation do not work.")
    Need.NEARBY -> tx("Yakındaki cihazlar izni kapalı olduğu için Bluetooth ile not paylaşımı çalışmaz.",
        "Nearby devices access is off, so sharing notes over Bluetooth does not work.")
}

/** Rereads permission state whenever the user comes back from a settings screen. */
@Composable
internal fun rememberResumeTick(): MutableIntState {
    val owner = LocalContext.current as ComponentActivity
    val tick = remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) tick.intValue++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return tick
}

@Composable
internal fun Library.rememberNeedRequester(onChange: () -> Unit): (Need) -> Unit {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // After a permanent refusal Android answers without a dialog. Send the user to the settings page.
        val blocked = result.any { !it.value && !ActivityCompat.shouldShowRequestPermissionRationale(activity, it.key) }
        val asked = settings.getStringSet("asked", emptySet()).orEmpty()
        if (blocked && result.keys.all { it in asked }) openAppInfo(ctx)
        settings.edit().putStringSet("asked", asked + result.keys).apply()
        onChange()
        syncAppMode(ctx)
    }
    return { need ->
        when (need) {
            Need.ASSISTANT -> runCatching { ctx.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                .onFailure { toast(t("Ayarlar açılamadı", "Could not open settings")) }
            Need.OVERLAY -> openOverlaySettings(ctx)
            Need.USAGE -> openUsageAccessSettings(ctx)
            Need.BATTERY -> openAppInfo(ctx)
            Need.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33 && !granted(ctx, Manifest.permission.POST_NOTIFICATIONS))
                launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            else runCatching {
                ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }.onFailure { openAppInfo(ctx) }
            Need.MICROPHONE -> launcher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            Need.NEARBY -> launcher.launch(PeerBluetooth.requiredPermissions())
        }
    }
}

@Composable
internal fun NeedCard(need: Need, met: Boolean, showLoss: Boolean, onGuide: () -> Unit, onHide: (() -> Unit)? = null, onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(Round).background(CardBg).border(1.dp, if (met) Gold.copy(alpha = .45f) else Line, Round).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (met) Icons.Rounded.CheckCircle else need.icon, null, Modifier.size(24.dp), if (met) Gold else Paper)
            Text(needTitle(need), Modifier.weight(1f).padding(horizontal = 12.dp), style = Body.copy(fontWeight = FontWeight.Bold), color = Paper)
            if (need.guide.isNotEmpty() && !met) Action(Icons.Rounded.Info, tx("Nasıl açılır?", "How to turn it on"), Gold, onGuide)
        }
        Text(if (showLoss) needLoss(need) else needReason(need), style = Body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = Meta)
        if (met) Text(tx("Açık", "On"), style = Small, color = Gold)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onRequest, shape = CircleShape) {
                Text(if (need == Need.ASSISTANT) tx("Asistanı seç", "Choose assistant") else tx("İzni aç", "Turn on"))
            }
            if (onHide != null) TextButton(onHide) { Text(tx("Gerek yok", "Not needed"), color = Meta) }
        }
    }
}

private const val PREF_HIDDEN = "hidden_needs"

/** Yellow mark in the top bar. It is absent when nothing is missing. */
@Composable
internal fun Library.MissingPermissions() {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var hidden by remember { mutableStateOf(settings.getStringSet(PREF_HIDDEN, emptySet()).orEmpty().toSet()) }
    var open by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf<List<GuideTopic>?>(null) }
    val missing = remember(tick.intValue, hidden, modeChanges.intValue) {
        needsFor(appMode(ctx)).filter { it.name !in hidden && !isNeedMet(ctx, it) }
    }
    val request = rememberNeedRequester { tick.intValue++ }
    if (missing.isEmpty()) {
        SideEffect { open = false }
        return
    }
    val hint = tx("{0} izin kapalı", "Permissions off: {0}", missing.size)
    IconButton({ open = true }, Modifier.size(48.dp).semantics { contentDescription = hint }) {
        Box(Modifier.size(24.dp).background(Warning, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PriorityHigh, null, Modifier.size(17.dp), SheetInk)
        }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(tx("Çalışmayan özellikler", "Features that are off")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                missing.forEach { need ->
                    NeedCard(need, met = false, showLoss = true, onGuide = { guide = need.guide }, onHide = {
                        hidden = hidden + need.name
                        settings.edit().putStringSet(PREF_HIDDEN, hidden).apply()
                    }) { request(need) }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text(tx("Kapat", "Close")) } }
    )
    guide?.let { GuideDialog(it) { guide = null } }
}
