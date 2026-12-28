package com.bykyo.sparknote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class PhoneBrand(val label: String, private val makers: List<String>) {
    XIAOMI("Xiaomi · Redmi · POCO", listOf("xiaomi", "redmi", "poco")),
    SAMSUNG("Samsung", listOf("samsung")),
    PIXEL("Google Pixel", listOf("google")),
    OPPO("OPPO · realme · OnePlus", listOf("oppo", "realme", "oneplus")),
    VIVO("vivo · iQOO", listOf("vivo", "iqoo")),
    HUAWEI("Huawei · Honor", listOf("huawei", "honor")),
    MOTOROLA("Motorola", listOf("motorola", "lenovo")),
    TECNO("TECNO · Infinix · itel", listOf("tecno", "infinix", "itel", "transsion")),
    OTHER("", emptyList());

    companion object {
        fun detect(maker: String = Build.MANUFACTURER, brand: String = Build.BRAND): PhoneBrand {
            val names = listOf(brand.lowercase(), maker.lowercase())
            return names.firstNotNullOfOrNull { name -> entries.find { b -> b.makers.any { it in name } } } ?: OTHER
        }
    }
}

enum class GuideTopic { RESTRICTED, POWER, BATTERY }

fun openAppInfo(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun restrictedSteps(brand: PhoneBrand): List<String> = listOf(
    tx("Önce izin ekranında SparkNote anahtarını açmayı dene. “Kısıtlanmış ayar” uyarısı çıkarsa kapat. Bu denemeyi yapmadan aşağıdaki seçenek görünmez.",
        "First try to turn on the SparkNote switch on the permission screen. If a “Restricted setting” message appears, close it. The option below stays hidden until you try."),
    tx("Aşağıdaki düğmeyle uygulama bilgisi sayfasını aç.", "Open the app info page with the button below."),
    when (brand) {
        PhoneBrand.XIAOMI -> tx("Sayfayı en alta kaydır. “Kısıtlanmış ayarlara izin ver” orada yoksa sağ üstteki ⋮ menüsüne bak.",
            "Scroll to the bottom of the page. If “Allow restricted settings” is not there, look in the ⋮ menu at the top right.")
        PhoneBrand.SAMSUNG -> tx("Sağ üstteki ⋮ menüsünden “Kısıtlanmış ayarlara izin ver”i seç. ⋮ yoksa seçenek sayfanın altındadır.",
            "Choose “Allow restricted settings” in the ⋮ menu at the top right. If there is no ⋮, the option is at the bottom of the page.")
        else -> tx("Sağ üstteki ⋮ menüsünden “Kısıtlanmış ayarlara izin ver”i seç.",
            "Choose “Allow restricted settings” in the ⋮ menu at the top right.")
    },
    tx("PIN veya parmak izinle onayla.", "Confirm with your PIN or fingerprint."),
    tx("SparkNote'a dön ve izni yeniden aç. Artık anahtar çalışır.", "Return to SparkNote and turn the permission on again. The switch now works.")
)

private fun powerSteps(brand: PhoneBrand): List<String> = listOf(
    tx("“Asistanı seç” düğmesine dokun, “Dijital asistan uygulaması” satırında SparkNote'u seç.",
        "Tap “Choose assistant”, then select SparkNote under “Digital assistant app”."),
    when (brand) {
        PhoneBrand.XIAOMI -> tx("Ayarlar > Ek ayarlar > Hareket kısayolları bölümünde güç tuşuna uzun basmayı asistana ata.",
            "In Settings > Additional settings > Gesture shortcuts, assign the long press of the power button to the assistant.")
        PhoneBrand.SAMSUNG -> tx("Ayarlar > Gelişmiş özellikler > Yan düğme > Uzun bas bölümünde dijital asistanı seç.",
            "In Settings > Advanced features > Side button > Long press, choose the digital assistant.")
        PhoneBrand.PIXEL -> tx("Ayarlar > Sistem > Hareketler > Güç düğmesini basılı tut bölümünde dijital asistanı seç.",
            "In Settings > System > Gestures > Press and hold power button, choose the digital assistant.")
        PhoneBrand.OPPO -> tx("Ayarlar'da “Düğmeler ve hareketler” bölümünü aç, güç düğmesini basılı tutunca sesli asistan açılsın.",
            "In Settings, open “Buttons & gestures” and set press and hold of the power button to the voice assistant.")
        else -> tx("Ayarlar'daki arama kutusuna “güç düğmesi” yaz ve basılı tutma işlemini dijital asistana ata.",
            "Type “power button” in the Settings search box and assign press and hold to the digital assistant.")
    },
    tx("Güç tuşunu yarım saniye basılı tutup dene.", "Hold the power button for half a second to test it.")
)

private fun batterySteps(brand: PhoneBrand): List<String> = listOf(
    tx("Aşağıdaki düğmeyle uygulama bilgisi sayfasını aç.", "Open the app info page with the button below."),
    when (brand) {
        PhoneBrand.XIAOMI -> tx("“Otomatik başlat”ı aç. “Pil tasarrufu” satırında “Kısıtlama yok”u seç.",
            "Turn on “Autostart”. Under “Battery saver”, choose “No restrictions”.")
        PhoneBrand.SAMSUNG -> tx("“Pil” satırında “Sınırsız”ı seç. SparkNote “Derin uykudaki uygulamalar” listesindeyse çıkar.",
            "Under “Battery”, choose “Unrestricted”. Remove SparkNote from “Deep sleeping apps” if it is listed.")
        PhoneBrand.OPPO -> tx("“Pil kullanımı” bölümünde arka plan etkinliğine ve otomatik başlatmaya izin ver.",
            "Under “Battery usage”, allow background activity and auto launch.")
        PhoneBrand.VIVO -> tx("“Pil” bölümünde arka planda yüksek güç kullanımına izin ver, “Otomatik başlatma”yı aç.",
            "Under “Battery”, allow high background power use and turn on “Autostart”.")
        PhoneBrand.HUAWEI -> tx("“Uygulama başlatma” bölümünde otomatik yönetimi kapat ve üç anahtarı da aç.",
            "Under “App launch”, turn off automatic management and turn on all three switches.")
        PhoneBrand.TECNO -> tx("“Pil” bölümünde kısıtlamayı kaldır. Phone Master uygulamasında otomatik başlatmaya izin ver.",
            "Remove the restriction under “Battery”. Allow auto-start in the Phone Master app.")
        else -> tx("“Pil” veya “Uygulama pil kullanımı” satırında “Kısıtlanmamış”ı seç.",
            "Under “Battery” or “App battery usage”, choose “Unrestricted”.")
    }
)

private fun topicTitle(topic: GuideTopic) = when (topic) {
    GuideTopic.RESTRICTED -> tx("Anahtar açılmıyorsa", "If the switch will not turn on")
    GuideTopic.POWER -> tx("Güç tuşunu ayarlama", "Setting up the power button")
    GuideTopic.BATTERY -> tx("Arka planda kapanmaması için", "To keep it running in the background")
}

/** Steps for the detected phone brand. Another brand can be picked by hand. */
@Composable
internal fun GuideDialog(topics: List<GuideTopic>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var brand by remember { mutableStateOf(PhoneBrand.detect()) }
    var menu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tx("Telefonuna göre adımlar", "Steps for your phone")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box {
                    fun name(b: PhoneBrand) = b.label.ifEmpty { tx("Diğer telefonlar", "Other phones") }
                    OutlinedButton({ menu = true }, shape = CircleShape) { Text(name(brand), color = Gold) }
                    DropdownMenu(menu, { menu = false }) {
                        PhoneBrand.entries.forEach { b ->
                            DropdownMenuItem({ Text(name(b), color = if (b == brand) Gold else Paper) }, { brand = b; menu = false })
                        }
                    }
                }
                topics.forEach { topic ->
                    Text(topicTitle(topic), style = Body.copy(fontWeight = FontWeight.Bold), color = Paper)
                    val steps = when (topic) {
                        GuideTopic.RESTRICTED -> restrictedSteps(brand)
                        GuideTopic.POWER -> powerSteps(brand)
                        GuideTopic.BATTERY -> batterySteps(brand)
                    }
                    steps.forEachIndexed { i, step ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(Gold), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", style = Small.copy(fontWeight = FontWeight.Bold), color = OnGold)
                            }
                            Text(step, Modifier.padding(start = 10.dp).weight(1f), style = Body.copy(fontSize = 14.sp, lineHeight = 20.sp))
                        }
                    }
                }
                Text(tx("Menü adları Android sürümüne göre biraz değişebilir.", "Menu names can differ slightly between Android versions."),
                    style = Small, color = Meta)
            }
        },
        confirmButton = { TextButton({ openAppInfo(ctx) }) { Text(tx("Uygulama bilgisini aç", "Open app info")) } },
        dismissButton = { TextButton(onDismiss) { Text(tx("Kapat", "Close")) } }
    )
}
