package com.bykyo.sparknote

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private fun isNotificationGranted(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun isMicGranted(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun isBatteryUnrestricted(ctx: Context): Boolean {
    val pm = ctx.getSystemService(PowerManager::class.java) ?: return false
    return pm.isIgnoringBatteryOptimizations(ctx.packageName)
}

@Composable
fun Library.OnboardingOverlay(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }

    DisposableEffect(ctx) {
        val owner = ctx as ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    val assistantReady = remember(tick) { AssistantSessionBridge.isDefaultAssistant(ctx) }
    val notifReady = remember(tick) { isNotificationGranted(ctx) }
    val batteryReady = remember(tick) { isBatteryUnrestricted(ctx) }
    val micReady = remember(tick) { isMicGranted(ctx) }
    val btReady = remember(tick) { PeerBluetooth.hasPermissions(ctx) }

    val completedCount = listOf(assistantReady, notifReady, batteryReady, micReady, btReady).count { it }
    val progress = completedCount / 5f

    fun openSafe(intent: Intent) {
        runCatching { ctx.startActivity(intent) }
            .onFailure { toast(t("Ayar ekranı açılamadı", "Could not open settings")) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Brand()
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    toggle("en", !en)
                }) {
                    Text(if (en) "TR" else "EN", color = Gold, fontWeight = FontWeight.Bold)
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    t("Hoş geldin! Hadi SparkNote'u uçuralım ⚡", "Welcome! Let's power up SparkNote ⚡"),
                    style = Heading.copy(fontSize = 20.sp, lineHeight = 26.sp),
                    color = Paper
                )
                Text(
                    t(
                        "Güç tuşuna bastığın an not alabilmek, ekran görüntüsünü otomatik yakalamak ve cihazlar arası anında paylaşmak için aşağıdaki küçük izinleri açmanı öneririz. Her şey cihazında kalır, internet gerektirmez.",
                        "To capture notes the instant you hold the power button, attach screenshots automatically, and share across devices seamlessly, enable these quick settings below. Everything stays 100% on-device."
                    ),
                    style = Body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = Meta
                )
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        t("Hazırlık durumu", "Setup progress"),
                        style = Small,
                        color = Gold
                    )
                    Text("$completedCount / 5", style = Small, color = Paper)
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = Gold,
                    trackColor = Lift
                )
            }

            OnboardingStepCard(
                icon = Icons.Rounded.AutoAwesome,
                title = t("Varsayılan Dijital Asistan Yap", "Set as Default Digital Assistant"),
                subtitle = t(
                    "Güç tuşuna basılı tuttuğunda başka hiçbir şeye basmadan SparkNote anında açılsın ve ekran görüntüsünü yakalasın.",
                    "Hold the power button anywhere to launch SparkNote instantly and capture the screen."
                ),
                done = assistantReady,
                actionLabel = t("Asistanı Seç", "Select Assistant"),
                onClick = { openSafe(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
            )

            OnboardingStepCard(
                icon = Icons.Rounded.NotificationsActive,
                title = t("Bildirimlere İzin Ver", "Allow Notifications"),
                subtitle = t(
                    "Notlarını bildirim çubuğuna sabitlemek ve kurduğun hatırlatıcıları zamanında görmek için gerekli.",
                    "Needed to pin notes to your notification shade and show reminders on time."
                ),
                done = notifReady,
                actionLabel = t("İzin Ver", "Allow"),
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else tick++
                }
            )

            OnboardingStepCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = t("Arka Plan & Pil Kısıtlamasını Kaldır", "Unrestrict Background & Battery"),
                subtitle = t(
                    "Özellikle Xiaomi / HyperOS cihazlarda asistanın hiç teklemeden ve anında açılması için pil tasarrufunu 'Kısıtlama yok' yap.",
                    "Especially on Xiaomi / HyperOS, set battery to 'No restrictions' and enable background pop-up so quick capture never stutters."
                ),
                done = batteryReady,
                actionLabel = t("Uygulama Ayarları", "App Settings"),
                onClick = {
                    openSafe(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${ctx.packageName}")
                        )
                    )
                }
            )

            OnboardingStepCard(
                icon = Icons.Rounded.Mic,
                title = t("Mikrofon (Sesli Not & Dikte)", "Microphone (Voice Notes & Dictation)"),
                subtitle = t(
                    "İstersen sesli not kaydetmek ve çevrimdışı konuşarak yazı yazdırmak için açabilirsin.",
                    "Optional: record voice notes and dictate offline directly into your pages."
                ),
                done = micReady,
                actionLabel = t("Mikrofonu Aç", "Enable Mic"),
                onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            )

            OnboardingStepCard(
                icon = Icons.Rounded.Bluetooth,
                title = t("Yakındaki Cihazlar (Bluetooth)", "Nearby Devices (Bluetooth)"),
                subtitle = t(
                    "Telefonunla tabletin arasında Wi-Fi ve Bluetooth üzerinden şifreli not paylaşmak için açabilirsin.",
                    "Optional: discover and share encrypted note copies between your phone and tablet."
                ),
                done = btReady,
                actionLabel = t("İzin Ver", "Allow"),
                onClick = { btLauncher.launch(PeerBluetooth.requiredPermissions()) }
            )

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    settings.edit().putBoolean("onboarding_done", true).apply()
                    onFinish()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
            ) {
                Text(
                    if (completedCount >= 3) t("Harika, SparkNote'a Başla!", "Awesome, Start SparkNote!")
                    else t("Şimdilik Geç ve Başla", "Skip for Now & Start"),
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Library.OnboardingStepCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    done: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Round)
            .background(CardBg)
            .border(1.dp, if (done) Gold.copy(alpha = 0.45f) else Line, Round)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (done) Gold.copy(alpha = 0.16f) else Lift),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (done) Icons.Rounded.CheckCircle else icon,
                null,
                tint = if (done) Gold else Paper,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), color = Paper)
            Text(subtitle, style = Small.copy(lineHeight = 17.sp), color = Meta)
        }
        Spacer(Modifier.width(8.dp))
        if (done) {
            Text(t("Hazır ✓", "Ready ✓"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
        } else {
            OutlinedButton(
                onClick = onClick,
                shape = CircleShape
            ) {
                Text(actionLabel, style = Small.copy(fontWeight = FontWeight.Bold), color = Gold, maxLines = 1)
            }
        }
    }
}
