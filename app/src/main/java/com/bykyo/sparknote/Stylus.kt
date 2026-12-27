package com.bykyo.sparknote

import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class StylusModel(
    val id: String,
    val labelTr: String,
    val labelEn: String,
    val buttonCount: Int,
    val btn1Tr: String,
    val btn1En: String,
    val btn2Tr: String,
    val btn2En: String,
    val bodyTop: Color,
    val bodyBottom: Color,
    val tipColor: Color,
    val accent: Color
) {
    XIAOMI_SMART_PEN(
        id = "xiaomi_smart",
        labelTr = "Xiaomi Smart Pen (2. Nesil)",
        labelEn = "Xiaomi Smart Pen (Gen 2)",
        buttonCount = 2,
        btn1Tr = "Birincil tuş (Yazma)",
        btn1En = "Primary button (Write)",
        btn2Tr = "İkincil tuş (Ekran)",
        btn2En = "Secondary button (Screen)",
        bodyTop = Color(0xFFF3F4F8),
        bodyBottom = Color(0xFFD5D8E2),
        tipColor = Color(0xFF282A33),
        accent = Gold
    ),
    XIAOMI_FOCUS_PEN(
        id = "xiaomi_focus",
        labelTr = "Xiaomi Focus Pen",
        labelEn = "Xiaomi Focus Pen",
        buttonCount = 2,
        btn1Tr = "Yazma tuşu",
        btn1En = "Write button",
        btn2Tr = "Odak / Ekran tuşu",
        btn2En = "Focus / Screen button",
        bodyTop = Color(0xFF2C2E38),
        bodyBottom = Color(0xFF181920),
        tipColor = Color(0xFFD0D4E0),
        accent = Gold
    ),
    SAMSUNG_SPEN(
        id = "samsung_spen",
        labelTr = "Samsung S Pen",
        labelEn = "Samsung S Pen",
        buttonCount = 1,
        btn1Tr = "Yan tuş (Air Action)",
        btn1En = "Side button (Air Action)",
        btn2Tr = "",
        btn2En = "",
        bodyTop = Color(0xFF343642),
        bodyBottom = Color(0xFF1D1E26),
        tipColor = Color(0xFF565968),
        accent = Color(0xFF8EB6FF)
    ),
    HUAWEI_MPENCIL(
        id = "huawei_mpencil",
        labelTr = "Huawei M-Pencil",
        labelEn = "Huawei M-Pencil",
        buttonCount = 1,
        btn1Tr = "Çift dokunuş (Gövde)",
        btn1En = "Double-tap (Barrel)",
        btn2Tr = "",
        btn2En = "",
        bodyTop = Color(0xFFE2E6EE),
        bodyBottom = Color(0xFFC2C7D4),
        tipColor = Color(0xFF353844),
        accent = Gold
    ),
    LENOVO_PEN(
        id = "lenovo_pen",
        labelTr = "Lenovo Precision Pen",
        labelEn = "Lenovo Precision Pen",
        buttonCount = 2,
        btn1Tr = "Üst tuş",
        btn1En = "Upper button",
        btn2Tr = "Alt tuş",
        btn2En = "Lower button",
        bodyTop = Color(0xFF383C48),
        bodyBottom = Color(0xFF20222A),
        tipColor = Color(0xFF181920),
        accent = Gold
    ),
    GENERIC(
        id = "generic",
        labelTr = "Genel Aktif Kalem",
        labelEn = "Generic Active Stylus",
        buttonCount = 2,
        btn1Tr = "Tuş 1",
        btn1En = "Button 1",
        btn2Tr = "Tuş 2",
        btn2En = "Button 2",
        bodyTop = Color(0xFF31313D),
        bodyBottom = Color(0xFF1D1D25),
        tipColor = Color(0xFFA0A0AE),
        accent = Gold
    );

    companion object {
        fun byId(id: String?): StylusModel? = entries.firstOrNull { it.id == id }
    }
}

data class DetectedStylus(
    val model: StylusModel,
    val rawName: String?,
    val liveConnected: Boolean
)

object StylusDetector {
    private fun matchName(name: String): StylusModel? {
        val n = name.lowercase()
        return when {
            "focus pen" in n -> StylusModel.XIAOMI_FOCUS_PEN
            "xiaomi" in n || "smart pen" in n || "mi pen" in n || "redmi" in n -> StylusModel.XIAOMI_SMART_PEN
            "s pen" in n || "spen" in n || "samsung" in n || "sec_e-pen" in n || "wacom" in n -> StylusModel.SAMSUNG_SPEN
            "m-pencil" in n || "mpencil" in n || "huawei" in n -> StylusModel.HUAWEI_MPENCIL
            "lenovo" in n || "precision pen" in n || "tab pen" in n -> StylusModel.LENOVO_PEN
            "stylus" in n || "pencil" in n || "pen" in n -> StylusModel.GENERIC
            else -> null
        }
    }

    @Suppress("MissingPermission")
    fun detect(context: Context): DetectedStylus {
        // 1. Check active InputManager stylus devices
        val im = context.getSystemService(InputManager::class.java)
        if (im != null) {
            for (id in im.inputDeviceIds) {
                val dev = im.getInputDevice(id) ?: continue
                val isStylus = (dev.sources and InputDevice.SOURCE_STYLUS) == InputDevice.SOURCE_STYLUS ||
                    (dev.sources and InputDevice.SOURCE_BLUETOOTH_STYLUS) == InputDevice.SOURCE_BLUETOOTH_STYLUS
                if (isStylus) {
                    val matched = matchName(dev.name.orEmpty())
                    if (matched != null) {
                        return DetectedStylus(matched, dev.name, liveConnected = true)
                    }
                    // Fallback to device manufacturer if generic kernel stylus driver name
                    val mfgMatch = matchName("${Build.MANUFACTURER} ${Build.MODEL}") ?: StylusModel.GENERIC
                    return DetectedStylus(mfgMatch, dev.name, liveConnected = true)
                }
            }
        }

        // 2. Check paired Bluetooth styluses if permission granted
        if (PeerBluetooth.hasPermissions(context)) {
            val bm = context.getSystemService(BluetoothManager::class.java)
            val bonded = runCatching { bm?.adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            for (dev in bonded) {
                val name = runCatching { dev.name }.getOrNull().orEmpty()
                val n = name.lowercase()
                if ("pen" in n || "pencil" in n || "stylus" in n) {
                    val matched = matchName(name) ?: StylusModel.GENERIC
                    return DetectedStylus(matched, name, liveConnected = true)
                }
            }
        }

        // 3. Fallback to device manufacturer profile
        val mfg = "${Build.MANUFACTURER} ${Build.MODEL}".lowercase()
        val inferred = when {
            "xiaomi" in mfg || "redmi" in mfg || "poco" in mfg -> StylusModel.XIAOMI_SMART_PEN
            "samsung" in mfg -> StylusModel.SAMSUNG_SPEN
            "huawei" in mfg || "honor" in mfg -> StylusModel.HUAWEI_MPENCIL
            "lenovo" in mfg -> StylusModel.LENOVO_PEN
            else -> StylusModel.GENERIC
        }
        return DetectedStylus(inferred, null, liveConnected = false)
    }
}

abstract class PenActivity : ComponentActivity() {
    internal var keyListener: ((Int) -> Unit)? = null
    internal var onPen: ((Int) -> Unit)? = null
    internal var hover: ((MotionEvent) -> Unit)? = null
    internal var lastStylusDevice: String? = null
    private var buttons = 0

    private fun pointer(e: MotionEvent) {
        if (e.pointerCount == 0 || e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) return
        if (lastStylusDevice == null) {
            e.device?.name?.let { lastStylusDevice = it }
        }
        hover?.invoke(e)
        val pressed = e.buttonState and buttons.inv()
        buttons = e.buttonState
        if (pressed and MotionEvent.BUTTON_STYLUS_PRIMARY != 0) onPen?.invoke(1)
        if (pressed and MotionEvent.BUTTON_STYLUS_SECONDARY != 0) onPen?.invoke(2)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        pointer(ev)
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        pointer(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_HOME && code != KeyEvent.KEYCODE_POWER &&
            !event.isPrintingKey && code != KeyEvent.KEYCODE_UNKNOWN
        ) {
            if (keyListener != null && event.action == KeyEvent.ACTION_DOWN) {
                keyListener?.invoke(code)
                return true
            }
            if (onPen != null) {
                val settings = getSharedPreferences("settings", 0)
                val index = when (code) {
                    settings.getInt("key1", KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY) -> 1
                    settings.getInt("key2", KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY) -> 2
                    else -> 0
                }
                if (index != 0) {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) onPen?.invoke(index)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
internal fun Library.StylusSettings() {
    val activity = LocalContext.current as PenActivity
    var refreshTick by remember { mutableIntStateOf(0) }
    val detected = remember(refreshTick) { StylusDetector.detect(context) }
    var manualModelId by remember { mutableStateOf(settings.getString("stylus_model", null)) }
    val activeModel = remember(manualModelId, detected) {
        StylusModel.byId(manualModelId) ?: detected.model
    }
    var modelMenu by remember { mutableStateOf(false) }
    var listen by remember { mutableIntStateOf(0) }
    var activeEditButton by remember { mutableIntStateOf(0) } // 1 or 2 for quick popup

    val options = listOf(
        t("Silgi", "Eraser"),
        t("Geri al", "Undo"),
        t("Renk değiştir", "Cycle color"),
        t("Yinele", "Redo"),
        t("Çizim modu", "Drawing mode"),
        t("Kement", "Lasso"),
        t("Akıllı şekil", "Smart shapes"),
        t("Kaydırma (El)", "Pan / Hand"),
        t("El yazısı ara", "Handwriting search")
    )

    var action1 by remember { mutableIntStateOf(settings.getInt("pen1", 0).coerceIn(0, options.lastIndex)) }
    var action2 by remember { mutableIntStateOf(settings.getInt("pen2", 1).coerceIn(0, options.lastIndex)) }
    var key1 by remember { mutableIntStateOf(settings.getInt("key1", 0)) }
    var key2 by remember { mutableIntStateOf(settings.getInt("key2", 0)) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Header row: Detected model badge + refresh + manual model selector
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(Lift)
                        .clickable { modelMenu = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Edit, null, tint = Gold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (en) activeModel.labelEn else activeModel.labelTr,
                        style = Small.copy(fontWeight = FontWeight.Bold),
                        color = Paper,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Meta, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(modelMenu, { modelMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(t("Otomatik algıla", "Auto-detect"), color = Gold) },
                        onClick = {
                            manualModelId = null
                            settings.edit().remove("stylus_model").apply()
                            modelMenu = false
                            refreshTick++
                        }
                    )
                    StylusModel.entries.forEach { m ->
                        DropdownMenuItem(
                            text = { Text(if (en) m.labelEn else m.labelTr) },
                            onClick = {
                                manualModelId = m.id
                                settings.edit().putString("stylus_model", m.id).apply()
                                modelMenu = false
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Action(Icons.Rounded.Refresh, t("Kalemi yeniden tara", "Re-scan stylus"), Meta) { refreshTick++ }
        }

        // Status subtitle
        Text(
            when {
                manualModelId != null -> t("Manuel seçili kalem profili", "Manually selected stylus profile")
                detected.liveConnected -> t(
                    "Bağlı kalem algılandı ✓" + (detected.rawName?.let { " ($it)" } ?: ""),
                    "Connected stylus detected ✓" + (detected.rawName?.let { " ($it)" } ?: "")
                )
                else -> t(
                    "Cihaz profiliyle eşleştirildi · Kalemi bağlayınca otomatik tanınır",
                    "Matched to device profile · Auto-updates when pen connects"
                )
            },
            style = Small,
            color = if (detected.liveConnected && manualModelId == null) Gold else Meta
        )

        // Interactive Visual Stylus Showcase Card
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Ink)
                .border(1.dp, Line, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StylusGraphic(
                model = activeModel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
            )

            // Interactive callout pills directly below the graphic
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StylusCalloutPill(
                    badge = "1",
                    buttonName = if (en) activeModel.btn1En else activeModel.btn1Tr,
                    actionName = options[action1],
                    keyCode = key1,
                    modifier = Modifier.weight(1f),
                    onClick = { activeEditButton = 1 }
                )
                if (activeModel.buttonCount >= 2) {
                    StylusCalloutPill(
                        badge = "2",
                        buttonName = if (en) activeModel.btn2En else activeModel.btn2Tr,
                        actionName = options[action2],
                        keyCode = key2,
                        modifier = Modifier.weight(1f),
                        onClick = { activeEditButton = 2 }
                    )
                }
            }
        }
    }

    // Action + hardware key binding dialog when user taps a button callout
    if (activeEditButton in 1..2) {
        val idx = activeEditButton
        val currentAction = if (idx == 1) action1 else action2
        val currentKey = if (idx == 1) key1 else key2
        val btnTitle = if (idx == 1) (if (en) activeModel.btn1En else activeModel.btn1Tr)
        else (if (en) activeModel.btn2En else activeModel.btn2Tr)

        AlertDialog(
            onDismissRequest = { activeEditButton = 0 },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tune, null, tint = Gold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(btnTitle, style = Body.copy(fontWeight = FontWeight.Bold))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("Bu tuşa basınca ne yapsın?", "Action when pressed:"), style = Small, color = Meta)
                    options.forEachIndexed { optIdx, label ->
                        val selected = optIdx == currentAction
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Gold.copy(alpha = 0.18f) else Lift)
                                .clickable {
                                    if (idx == 1) action1 = optIdx else action2 = optIdx
                                    settings.edit().putInt("pen$idx", optIdx).apply()
                                    activeEditButton = 0
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                label,
                                style = Body.copy(fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
                                color = if (selected) Gold else Paper,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) Text("✓", color = Gold, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            activeEditButton = 0
                            listen = idx
                        }
                    ) {
                        Text(
                            if (currentKey == 0) t("Donanım tuş kodunu algıla", "Bind hardware key code")
                            else t("Tuş kodu: #$currentKey (Değiştir)", "Key code: #$currentKey (Change)"),
                            color = Gold
                        )
                    }
                }
            },
            confirmButton = {
                TextButton({ activeEditButton = 0 }) { Text(t("Kapat", "Close")) }
            }
        )
    }

    if (listen in 1..2) {
        val idx = listen
        DisposableEffect(idx) {
            activity.keyListener = { code ->
                if (idx == 1) key1 = code else key2 = code
                settings.edit().putInt("key$idx", code).apply()
                listen = 0
                toast(t("Kalem tuşu kaydedildi (#$code)", "Pen button bound (#$code)"))
            }
            onDispose { activity.keyListener = null }
        }
        AlertDialog(
            onDismissRequest = { listen = 0 },
            title = { Text(t("Kalem tuşuna bas", "Press the pen button")) },
            text = { Text(t("Kalemindeki fiziksel tuşa bir kez bas. Android tuş kodunu iletirse otomatik tanınır.", "Press the physical button on your stylus once. It will be captured automatically.")) },
            confirmButton = {
                TextButton({
                    if (idx == 1) key1 = 0 else key2 = 0
                    settings.edit().remove("key$idx").apply()
                    listen = 0
                }) { Text(t("Varsayılana dön", "Reset")) }
            },
            dismissButton = {
                TextButton({ listen = 0 }) { Text(t("İptal", "Cancel")) }
            }
        )
    }
}

@Composable
private fun StylusCalloutPill(
    badge: String,
    buttonName: String,
    actionName: String,
    keyCode: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Lift)
            .border(1.dp, Gold.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Gold),
            contentAlignment = Alignment.Center
        ) {
            Text(badge, style = Small.copy(fontWeight = FontWeight.Bold), color = Ink)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(buttonName, style = Small, color = Meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                actionName + if (keyCode != 0) " · #$keyCode" else "",
                style = Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StylusGraphic(model: StylusModel, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cy = h * 0.56f

        // Subtle architectural grid dots
        val dotStep = 18.dp.toPx()
        var gx = dotStep
        while (gx < w) {
            var gy = dotStep
            while (gy < h) {
                drawCircle(Color(0xFF202028), 1.dp.toPx(), Offset(gx, gy))
                gy += dotStep
            }
            gx += dotStep
        }

        val penLeft = w * 0.10f
        val coneEnd = w * 0.24f
        val penRight = w * 0.90f
        val halfThick = 11.dp.toPx()

        // Nib tip
        val tipPath = Path().apply {
            moveTo(penLeft, cy)
            lineTo(penLeft + 14.dp.toPx(), cy - 3.dp.toPx())
            lineTo(penLeft + 14.dp.toPx(), cy + 3.dp.toPx())
            close()
        }
        drawPath(tipPath, model.tipColor)

        // Tapered cone
        val conePath = Path().apply {
            moveTo(penLeft + 13.dp.toPx(), cy - 3.dp.toPx())
            lineTo(coneEnd, cy - halfThick)
            lineTo(coneEnd, cy + halfThick)
            lineTo(penLeft + 13.dp.toPx(), cy + 3.dp.toPx())
            close()
        }
        drawPath(
            conePath,
            Brush.verticalGradient(listOf(model.bodyTop, model.bodyBottom), cy - halfThick, cy + halfThick)
        )

        // Main cylindrical barrel
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(model.bodyTop, model.bodyBottom), cy - halfThick, cy + halfThick),
            topLeft = Offset(coneEnd - 2.dp.toPx(), cy - halfThick),
            size = Size(penRight - coneEnd + 2.dp.toPx(), halfThick * 2f),
            cornerRadius = CornerRadius(halfThick, halfThick)
        )

        // Subtle metallic collar ring
        drawLine(
            color = Color(0xFF707585).copy(alpha = 0.5f),
            start = Offset(coneEnd, cy - halfThick + 1.dp.toPx()),
            end = Offset(coneEnd, cy + halfThick - 1.dp.toPx()),
            strokeWidth = 1.5.dp.toPx()
        )

        // Tail cap accent (S Pen clicker or Xiaomi magnetic flat edge)
        if (model == StylusModel.SAMSUNG_SPEN) {
            drawRoundRect(
                color = Color(0xFF5A5E6E),
                topLeft = Offset(penRight - 14.dp.toPx(), cy - halfThick * 0.72f),
                size = Size(16.dp.toPx(), halfThick * 1.44f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
        }

        // Physical Button 1 (Primary)
        val btn1X = w * 0.36f
        val btnW = 28.dp.toPx()
        val btnH = 5.5.dp.toPx()
        drawRoundRect(
            color = model.accent,
            topLeft = Offset(btn1X - btnW / 2f, cy - halfThick - 3.dp.toPx()),
            size = Size(btnW, btnH),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )
        // Callout line + dot for Button 1
        drawLine(
            color = Gold,
            start = Offset(btn1X, cy - halfThick - 5.dp.toPx()),
            end = Offset(btn1X, h * 0.14f),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(Gold, 4.dp.toPx(), Offset(btn1X, h * 0.14f))

        // Physical Button 2 (Secondary, if model has 2 buttons)
        if (model.buttonCount >= 2) {
            val btn2X = w * 0.50f
            drawRoundRect(
                color = model.accent,
                topLeft = Offset(btn2X - btnW / 2f, cy - halfThick - 3.dp.toPx()),
                size = Size(btnW, btnH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawLine(
                color = Gold,
                start = Offset(btn2X, cy - halfThick - 5.dp.toPx()),
                end = Offset(btn2X, h * 0.14f),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(Gold, 4.dp.toPx(), Offset(btn2X, h * 0.14f))
        }
    }
}
