package com.bykyo.sparknote

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Library.ShareNotePeerDialog(note: Note, onDismiss: () -> Unit) {
    val controller = remember(note.id) { PeerController(this) }
    DisposableEffect(note.id) {
        onDispose { controller.reset() }
    }
    PeerSenderDialog(
        note = note,
        controller = controller,
        onDismiss = {
            controller.reset()
            onDismiss()
        }
    )
}

@Suppress("DEPRECATION")
@Composable
fun Library.NearbyPeerDialog(
    initialPairingRaw: String? = null,
    onDismiss: () -> Unit
) {
    val controller = remember { PeerController(this) }
    val clipboard = LocalClipboardManager.current
    val uiScope = rememberCoroutineScope()
    val activity = androidx.compose.ui.platform.LocalContext.current
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var pinnedFp by remember { mutableStateOf<String?>(null) }
    var selectedBtAddress by remember { mutableStateOf("") }
    var selectedBtName by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    val discovered = remember { mutableStateListOf<DiscoveredPeer>() }
    var manualOpen by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { controller.reset() }
    }

    // Simultaneous Wi-Fi NSD discovery
    DisposableEffect(Unit) {
        discovered.clear()
        val stopDiscovery = PeerNetwork.discoverNsd(
            context = context,
            onFound = { peer ->
                uiScope.launch {
                    if (discovered.none { it.host == peer.host && it.port == peer.port }) {
                        discovered.add(peer)
                    }
                }
            },
            onLost = { name ->
                uiScope.launch {
                    discovered.removeAll { it.serviceName == name }
                }
            }
        )
        onDispose { stopDiscovery?.invoke() }
    }

    // Auto-connect if launched from QR / Deep link
    LaunchedEffect(initialPairingRaw) {
        val raw = initialPairingRaw ?: return@LaunchedEffect
        val parsed = PeerPairingUri.parse(raw)
        if (parsed != null) {
            host = parsed.host
            portText = parsed.port.toString()
            pairingCode = parsed.code
            pinnedFp = parsed.fingerprintHex
            controller.startReceiverWifi(parsed.host, parsed.port, parsed.code, parsed.fingerprintHex)
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) refreshTick++
        else toast(t("Bluetooth izni reddedildi.", "Bluetooth permission denied."))
    }

    val bonded = remember(refreshTick) {
        if (PeerBluetooth.hasPermissions(context)) PeerBluetooth.bondedDevices(context) else emptyList()
    }

    val infinite = rememberInfiniteTransition(label = "radar")
    val pulse by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Restart),
        label = "pulse"
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(Round)
                .background(CardBg)
                .border(1.dp, Line, Round)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.WifiTethering, null, tint = Gold, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("Yakındaki Cihazlar", "Nearby Devices"), style = Heading.copy(fontSize = 18.sp))
                    Text(t("Wi-Fi & Bluetooth Radar · TLS", "Wi-Fi & Bluetooth Radar · TLS"), style = Small, color = Meta)
                }
                Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
            }

            when (val st = controller.state) {
                is PeerState.Connecting -> PeerConnectingCard(st.targetLabel) { controller.cancel() }
                is PeerState.AwaitingApproval -> PeerApprovalCard(
                    state = st,
                    onApprove = { controller.approve() },
                    onReject = { controller.reject() }
                )
                is PeerState.Transferring -> PeerTransferCard(st) { controller.cancel() }
                else -> {
                    PeerStatusBanner(st)

                    // Animated dual-radio radar header
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Ink)
                            .border(1.dp, Line, RoundedCornerShape(14.dp))
                            .padding(vertical = 16.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                                Canvas(Modifier.size(72.dp)) {
                                    drawCircle(Gold.copy(alpha = (1f - pulse) * 0.45f), radius = size.minDimension / 2f * pulse)
                                    drawCircle(Gold.copy(alpha = 0.18f), radius = size.minDimension * 0.34f)
                                }
                                Icon(Icons.Rounded.Devices, null, tint = Gold, modifier = Modifier.size(28.dp))
                            }
                            Text(
                                t(
                                    "Aynı Wi-Fi ve Bluetooth cihazları taranıyor…",
                                    "Scanning Wi-Fi and Bluetooth devices…"
                                ),
                                style = Small,
                                color = Paper
                            )
                            Text(
                                t(
                                    "Karşı cihazda nottan 'İzinli kopya paylaş' açıp QR okutabilir veya aşağıdan seçebilirsin.",
                                    "Open 'Authorized copy share' on the other device to scan QR or pick it below."
                                ),
                                style = Small,
                                color = Meta,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }

                    // Prominent 1-tap QR Scanner (auto-connects on scan!)
                    Button(
                        onClick = {
                            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(activity)
                                .startScan().addOnSuccessListener { barcode ->
                                    val parsed = PeerPairingUri.parse(barcode.rawValue.orEmpty())
                                    if (parsed != null) {
                                        host = parsed.host
                                        portText = parsed.port.toString()
                                        pairingCode = parsed.code
                                        pinnedFp = parsed.fingerprintHex
                                        controller.startReceiverWifi(parsed.host, parsed.port, parsed.code, parsed.fingerprintHex)
                                    } else {
                                        toast(t("Geçersiz SparkNote QR kodu", "Invalid SparkNote QR code"))
                                    }
                                }.addOnFailureListener {
                                    toast(t("QR okuyucu hazır değil", "QR scanner unavailable"))
                                }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(t("QR Tara ve Otomatik Bağlan", "Scan QR & Auto-Connect"), fontWeight = FontWeight.Bold)
                    }

                    // Discovered Wi-Fi peers
                    Text(t("Wi-Fi Üzerinde Bulunanlar", "Found on Wi-Fi"), style = Small, color = Gold)
                    if (discovered.isEmpty()) {
                        Text(
                            t("Henüz paylaşım açan Wi-Fi cihazı görünmedi.", "No sharing Wi-Fi devices seen yet."),
                            style = Small,
                            color = Meta
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            discovered.forEach { d ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Lift)
                                        .clickable {
                                            host = d.host
                                            portText = d.port.toString()
                                            pinnedFp = null
                                            manualOpen = true
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Wifi, null, tint = Gold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(d.serviceName, style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold))
                                        Text("${d.host}:${d.port}", style = Small, color = Meta)
                                    }
                                    Text(t("Seç", "Pick"), style = Small, color = Gold)
                                }
                            }
                        }
                    }

                    // Bluetooth peers
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Bluetooth Cihazları", "Bluetooth Devices"), style = Small, color = Gold, modifier = Modifier.weight(1f))
                        Action(Icons.Rounded.Refresh, t("Yenile", "Refresh"), Meta) { refreshTick++ }
                    }
                    if (!PeerBluetooth.hasPermissions(context)) {
                        OutlinedButton(
                            onClick = { btPermissionLauncher.launch(PeerBluetooth.requiredPermissions()) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Bluetooth, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("Bluetooth araması için izin ver", "Grant Bluetooth permission"))
                        }
                    } else if (bonded.isEmpty()) {
                        Text(
                            t("Eşleşmiş Bluetooth cihazı yok veya Bluetooth kapalı.", "No paired Bluetooth devices or Bluetooth is off."),
                            style = Small,
                            color = Meta
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            bonded.take(6).forEach { (name, addr) ->
                                val chosen = selectedBtAddress == addr
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (chosen) Gold.copy(alpha = 0.2f) else Lift)
                                        .clickable {
                                            selectedBtName = name
                                            selectedBtAddress = addr
                                            manualOpen = true
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Bluetooth, null, tint = if (chosen) Gold else Meta, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(name, style = Body.copy(fontSize = 14.sp), color = if (chosen) Gold else Paper, modifier = Modifier.weight(1f))
                                    Text(t("Seç", "Pick"), style = Small, color = Gold)
                                }
                            }
                        }
                    }

                    // Clipboard paste + Manual code section
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val raw = clipboard.getText()?.text.orEmpty()
                                val parsed = PeerPairingUri.parse(raw)
                                if (parsed != null) {
                                    host = parsed.host
                                    portText = parsed.port.toString()
                                    pairingCode = parsed.code
                                    pinnedFp = parsed.fingerprintHex
                                    controller.startReceiverWifi(parsed.host, parsed.port, parsed.code, parsed.fingerprintHex)
                                } else {
                                    toast(t("Panoda SparkNote bağlantısı yok", "No SparkNote link in clipboard"))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentPaste, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("Yapıştır", "Paste"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { manualOpen = !manualOpen },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (manualOpen) t("Kodu gizle", "Hide manual") else t("Kod ile bağlan", "Enter code"), maxLines = 1)
                        }
                    }

                    if (manualOpen || host.isNotBlank() || selectedBtAddress.isNotBlank()) {
                        OutlinedTextField(
                            value = pairingCode,
                            onValueChange = { pairingCode = it.filter(Char::isDigit).take(6) },
                            label = { Text(t("6 haneli eşleşme kodu", "6-digit pairing code")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (selectedBtAddress.isNotBlank()) {
                            Button(
                                onClick = {
                                    if (pairingCode.length != 6) toast(t("6 haneli kodu girin", "Enter 6-digit code"))
                                    else controller.startReceiverBluetooth(selectedBtName, selectedBtAddress, pairingCode)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Text(t("Bluetooth ile Bağlan ($selectedBtName)", "Connect via Bluetooth ($selectedBtName)"), fontWeight = FontWeight.Bold)
                            }
                        }
                        if (host.isNotBlank() || selectedBtAddress.isBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = host,
                                    onValueChange = { host = it.trim(); pinnedFp = null },
                                    label = { Text(t("IP adresi", "IP address")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.5f)
                                )
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                    label = { Text("Port") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(
                                onClick = {
                                    val port = portText.toIntOrNull()
                                    if (host.isBlank() || port == null || port !in 1..65535) {
                                        toast(t("Geçerli IP ve port girin.", "Enter valid IP and port."))
                                    } else if (pairingCode.length != 6) {
                                        toast(t("6 haneli kodu girin.", "Enter 6-digit code."))
                                    } else {
                                        controller.startReceiverWifi(host, port, pairingCode, pinnedFp)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Text(t("Wi-Fi ile Bağlan", "Connect via Wi-Fi"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Library.PeerControls(note: Note?) {
    if (note != null) {
        PeerSenderControl(note)
    } else {
        PeerReceiverSection()
    }
}

@Composable
private fun Library.PeerSenderControl(note: Note) {
    var open by remember { mutableStateOf(false) }
    val controller = remember { PeerController(this) }
    DisposableEffect(Unit) {
        onDispose { controller.reset() }
    }

    Action(Icons.Rounded.Share, t("İzinli kopya paylaş", "Authorized copy share"), Paper) {
        if (note.kind != Kind.PAGE) {
            toast(t("Yalnız tekil not sayfası paylaşılabilir.", "Only a single note page can be shared."))
        } else {
            open = true
        }
    }

    if (open) {
        PeerSenderDialog(
            note = note,
            controller = controller,
            onDismiss = {
                controller.reset()
                open = false
            }
        )
    }
}

@Suppress("DEPRECATION")
@Composable
private fun Library.PeerSenderDialog(
    note: Note,
    controller: PeerController,
    onDismiss: () -> Unit
) {
    var permission by remember { mutableStateOf(PeerPermission.READ_ONLY) }
    var transport by remember { mutableStateOf(PeerTransport.WIFI_TLS) }
    var refreshTick by remember { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current
    val grants = remember(refreshTick, controller.state) { controller.store.grants(note.id) }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            controller.startSender(note, permission, PeerTransport.BLUETOOTH_TLS)
        } else {
            toast(t("Bluetooth izni reddedildi.", "Bluetooth permission denied."))
        }
    }

    fun startSharing() {
        if (transport == PeerTransport.BLUETOOTH_TLS && !PeerBluetooth.hasPermissions(context)) {
            btPermissionLauncher.launch(PeerBluetooth.requiredPermissions())
            return
        }
        controller.startSender(note, permission, transport)
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(Round)
                .background(CardBg)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = Gold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    t("İzinli kopya paylaş", "Authorized copy share"),
                    style = Heading.copy(fontSize = 18.sp),
                    modifier = Modifier.weight(1f)
                )
                Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Lift, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(label(note), style = Body.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    t(
                        "Yalnız bu notun şifreli kopyası gönderilir. Özgün not sende değişmeden kalır.",
                        "Only an encrypted copy of this note is sent. Your original stays unchanged."
                    ),
                    style = Small,
                    color = Meta
                )
            }

            when (val st = controller.state) {
                is PeerState.Idle, is PeerState.Completed, is PeerState.Cancelled, is PeerState.Error -> {
                    PeerStatusBanner(st)

                    Text(t("Erişim izni", "Access permission"), style = Small, color = Gold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PeerChip(
                            label = t("Okuma (RO)", "Read-only"),
                            selected = permission == PeerPermission.READ_ONLY,
                            onClick = { permission = PeerPermission.READ_ONLY }
                        )
                        PeerChip(
                            label = t("Kopyada düzenle", "Edit copy"),
                            selected = permission == PeerPermission.EDIT_COPY,
                            onClick = { permission = PeerPermission.EDIT_COPY }
                        )
                    }

                    Text(t("Bağlantı yolu (TLS)", "Transport (TLS)"), style = Small, color = Gold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PeerChip(
                            label = "Wi-Fi TLS",
                            selected = transport == PeerTransport.WIFI_TLS,
                            onClick = { transport = PeerTransport.WIFI_TLS }
                        )
                        PeerChip(
                            label = "Bluetooth TLS",
                            selected = transport == PeerTransport.BLUETOOTH_TLS,
                            onClick = { transport = PeerTransport.BLUETOOTH_TLS }
                        )
                    }

                    Button(
                        onClick = { startSharing() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                    ) {
                        Text(t("Paylaşımı başlat", "Start sharing"), fontWeight = FontWeight.Bold)
                    }
                }

                is PeerState.Listening -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Lift, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (st.transport == PeerTransport.WIFI_TLS) {
                                t("Aynı Wi-Fi'da alıcı bekleniyor (TLS)…", "Waiting for receiver on Wi-Fi (TLS)…")
                            } else {
                                t("Bluetooth eşleşmeli alıcı bekleniyor (TLS)…", "Waiting for Bluetooth peer (TLS)…")
                            },
                            style = Small,
                            color = Gold
                        )
                        st.qrBitmap?.let { bmp ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .padding(10.dp)
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = t("Eşleşme QR kodu", "Pairing QR code"),
                                    modifier = Modifier.size(188.dp)
                                )
                            }
                        }
                        Text(
                            t("Eşleşme kodu: ", "Pairing code: ") + st.pairingCode,
                            style = Heading.copy(fontSize = 22.sp),
                            color = Gold
                        )
                        if (st.host != null && st.port > 0) {
                            Text("${st.host}:${st.port}", style = Body, color = Paper)
                        }
                        Text(
                            "TLS: ${st.localFingerprintShort}",
                            style = Small,
                            color = Meta
                        )
                        st.pairingUri?.let { uri ->
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(uri))
                                    toast(t("Eşleşme bağlantısı kopyalandı", "Pairing link copied"))
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(t("Bağlantıyı kopyala", "Copy link"))
                            }
                        }
                        TextButton(onClick = { controller.cancel() }) {
                            Text(t("İptal", "Cancel"), color = Danger)
                        }
                    }
                }

                is PeerState.Connecting -> {
                    PeerConnectingCard(st.targetLabel) { controller.cancel() }
                }

                is PeerState.AwaitingApproval -> {
                    PeerApprovalCard(
                        state = st,
                        onApprove = { controller.approve() },
                        onReject = { controller.reject() }
                    )
                }

                is PeerState.Transferring -> {
                    PeerTransferCard(st) { controller.cancel() }
                }
            }

            if (grants.isNotEmpty()) {
                HorizontalDivider(color = Line)
                Text(t("Bu notun paylaşılan izinleri", "Permissions for this note"), style = Small, color = Gold)
                grants.forEach { grant ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Lift, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(grant.peerDevice, style = Body.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (grant.permission == PeerPermission.READ_ONLY) t("Okuma", "Read-only") else t("Kopyada düzenle", "Edit copy")) +
                                    if (grant.revoked) " · " + t("Geri alındı", "Revoked") else "",
                                style = Small,
                                color = if (grant.revoked) Danger else Meta
                            )
                        }
                        TextButton(
                            onClick = {
                                controller.store.setGrantRevoked(grant.noteId, grant.peerId, !grant.revoked)
                                refreshTick++
                            }
                        ) {
                            Text(
                                if (grant.revoked) t("İzin ver", "Allow") else t("Geri al", "Revoke"),
                                color = if (grant.revoked) Gold else Danger
                            )
                        }
                    }
                }
                Text(
                    t(
                        "Erişimi geri almak yeni aktarımları durdurur; önceki kopyalar silinmez.",
                        "Revoking stops future access; previously received copies are not deleted."
                    ),
                    style = Small,
                    color = Meta
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun Library.PeerReceiverSection() {
    val controller = remember { PeerController(this) }
    val clipboard = LocalClipboardManager.current
    val uiScope = rememberCoroutineScope()
    var deviceName by remember { mutableStateOf(controller.store.deviceName) }
    var transport by remember { mutableStateOf(PeerTransport.WIFI_TLS) }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("") }
    val activity=androidx.compose.ui.platform.LocalContext.current
    var pairingCode by remember { mutableStateOf("") }
    var pinnedFp by remember { mutableStateOf<String?>(null) }
    var selectedBtAddress by remember { mutableStateOf("") }
    var selectedBtName by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var localFingerprint by remember { mutableStateOf("…") }
    val discovered = remember { mutableStateListOf<DiscoveredPeer>() }

    LaunchedEffect(Unit) {
        localFingerprint = withContext(Dispatchers.IO) {
            runCatching { PeerCrypto.ensureIdentity().shortFingerprint }.getOrDefault("—")
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.reset() }
    }

    DisposableEffect(transport) {
        discovered.clear()
        val stopDiscovery = if (transport == PeerTransport.WIFI_TLS) {
            PeerNetwork.discoverNsd(
                context = context,
                onFound = { peer ->
                    uiScope.launch {
                        if (discovered.none { it.host == peer.host && it.port == peer.port }) {
                            discovered.add(peer)
                        }
                    }
                },
                onLost = { name ->
                    uiScope.launch {
                        discovered.removeAll { it.serviceName == name }
                    }
                }
            )
        } else null
        onDispose { stopDiscovery?.invoke() }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            refreshTick++
        } else {
            toast(t("Bluetooth izni reddedildi.", "Bluetooth permission denied."))
        }
    }

    val bonded = remember(transport, refreshTick) {
        if (transport == PeerTransport.BLUETOOTH_TLS) PeerBluetooth.bondedDevices(context) else emptyList()
    }
    val peers = remember(refreshTick, controller.state) { controller.store.peers() }
    val provenances = remember(refreshTick, controller.state) { controller.store.provenances().take(5) }

    Column(
        Modifier
            .fillMaxWidth()
            .background(CardBg, Round)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Devices, null, tint = Gold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                t("Cihazlar arası izinli paylaşım", "Authorized peer sharing"),
                style = MaterialTheme.typography.labelLarge,
                color = Gold
            )
        }
        Text(
            t(
                "Aynı Wi-Fi (TLS) veya Bluetooth üzerinden karşılıklı onayla tekil not kopyası al. Kopyalar gönderen cihazın adıyla ayrı klasöre kaydedilir.",
                "Receive a single note copy over local Wi-Fi (TLS) or Bluetooth with mutual approval. Copies are saved in a separate folder named after the sender device."
            ),
            style = Small,
            color = Meta
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = deviceName,
                onValueChange = { deviceName = it.take(40) },
                label = { Text(t("Bu cihazın adı", "This device name")) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    controller.store.deviceName = deviceName
                    deviceName = controller.store.deviceName
                    toast(t("Cihaz adı kaydedildi", "Device name saved"))
                }
            ) {
                Text(t("Kaydet", "Save"), color = Gold)
            }
        }
        Text("TLS: $localFingerprint", style = Small, color = Meta)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PeerChip(
                label = "Wi-Fi TLS",
                selected = transport == PeerTransport.WIFI_TLS,
                onClick = { transport = PeerTransport.WIFI_TLS }
            )
            PeerChip(
                label = "Bluetooth TLS",
                selected = transport == PeerTransport.BLUETOOTH_TLS,
                onClick = { transport = PeerTransport.BLUETOOTH_TLS }
            )
        }

        when (val st = controller.state) {
            is PeerState.Connecting -> PeerConnectingCard(st.targetLabel) { controller.cancel() }
            is PeerState.AwaitingApproval -> PeerApprovalCard(
                state = st,
                onApprove = { controller.approve() },
                onReject = { controller.reject() }
            )
            is PeerState.Transferring -> PeerTransferCard(st) { controller.cancel() }
            else -> {
                PeerStatusBanner(st)

                if (transport == PeerTransport.WIFI_TLS) {
                    if (discovered.isNotEmpty()) {
                        Text(t("Yakındaki SparkNote cihazları", "Nearby SparkNote devices"), style = Small, color = Gold)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            discovered.forEach { d ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Lift)
                                        .clickable {
                                            host = d.host
                                            portText = d.port.toString()
                                            pinnedFp = null
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Wifi, null, tint = Gold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("${d.serviceName} (${d.host}:${d.port})", style = Small, color = Paper)
                                }
                            }
                        }
                    }

                    OutlinedButton(onClick={
                        com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(activity)
                            .startScan().addOnSuccessListener { barcode ->
                                val parsed=PeerPairingUri.parse(barcode.rawValue.orEmpty())
                                if(parsed!=null) {
                                    host=parsed.host
                                    portText=parsed.port.toString()
                                    pairingCode=parsed.code
                                    pinnedFp=parsed.fingerprintHex
                                } else toast(t("Geçersiz eşleşme kodu","Invalid pairing code"))
                            }.addOnFailureListener { toast(t("QR okuyucu hazır değil","QR scanner unavailable")) }
                    }, modifier=Modifier.fillMaxWidth()) { Text(t("QR kodunu tara","Scan QR code")) }
                    OutlinedButton(
                        onClick = {
                            val raw = clipboard.getText()?.text.orEmpty()
                            val parsed = PeerPairingUri.parse(raw)
                            if (parsed != null) {
                                host = parsed.host
                                portText = parsed.port.toString()
                                pairingCode = parsed.code
                                pinnedFp = parsed.fingerprintHex
                                toast(t("QR / eşleşme bağlantısı uygulandı", "QR / pairing link applied"))
                            } else {
                                toast(t("Panoda geçerli SparkNote bağlantısı yok", "No valid SparkNote link in clipboard"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentPaste, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("QR / Eşleşme bağlantısını yapıştır", "Paste QR / Pairing link"))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it.trim(); pinnedFp = null },
                            label = { Text(t("IP adresi", "IP address")) },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f)
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = pairingCode,
                        onValueChange = { pairingCode = it.filter(Char::isDigit).take(6) },
                        label = { Text(t("6 haneli eşleşme kodu", "6-digit pairing code")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    pinnedFp?.let { fp ->
                        Text(
                            t("Sabitlenen TLS parmak izi: ", "Pinned TLS fingerprint: ") + formatShortFingerprint(fp),
                            style = Small,
                            color = Gold
                        )
                    }

                    Button(
                        onClick = {
                            val port = portText.toIntOrNull()
                            if (host.isBlank() || port == null || port !in 1..65535) {
                                toast(t("Geçerli IP ve port girin.", "Enter valid IP and port."))
                            } else if (pairingCode.length != 6) {
                                toast(t("6 haneli eşleşme kodunu girin.", "Enter the 6-digit pairing code."))
                            } else {
                                controller.startReceiverWifi(host, port, pairingCode, pinnedFp)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                    ) {
                        Text(t("Bağlan ve kopya al", "Connect & receive copy"), fontWeight = FontWeight.Bold)
                    }
                } else {
                    if (!PeerBluetooth.hasPermissions(context)) {
                        OutlinedButton(
                            onClick = { btPermissionLauncher.launch(PeerBluetooth.requiredPermissions()) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Bluetooth, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("Bluetooth izni ver", "Grant Bluetooth permission"))
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                t("Eşleşmiş Bluetooth cihazları", "Paired Bluetooth devices"),
                                style = Small,
                                color = Gold,
                                modifier = Modifier.weight(1f)
                            )
                            Action(Icons.Rounded.Refresh, t("Yenile", "Refresh"), Meta) { refreshTick++ }
                        }
                        if (bonded.isEmpty()) {
                            Text(
                                t("Eşleşmiş Bluetooth cihazı bulunamadı veya Bluetooth kapalı.", "No paired Bluetooth devices found or Bluetooth is off."),
                                style = Small,
                                color = Meta
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                bonded.forEach { (name, addr) ->
                                    val chosen = selectedBtAddress == addr
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (chosen) Gold.copy(alpha = 0.2f) else Lift)
                                            .clickable {
                                                selectedBtName = name
                                                selectedBtAddress = addr
                                            }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Bluetooth, null, tint = if (chosen) Gold else Meta, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(name, style = Small, color = if (chosen) Gold else Paper)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = pairingCode,
                            onValueChange = { pairingCode = it.filter(Char::isDigit).take(6) },
                            label = { Text(t("6 haneli eşleşme kodu", "6-digit pairing code")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (selectedBtAddress.isBlank()) {
                                    toast(t("Bir Bluetooth cihazı seçin.", "Select a Bluetooth device."))
                                } else if (pairingCode.length != 6) {
                                    toast(t("6 haneli eşleşme kodunu girin.", "Enter the 6-digit pairing code."))
                                } else {
                                    controller.startReceiverBluetooth(selectedBtName, selectedBtAddress, pairingCode)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                        ) {
                            Text(t("Bluetooth ile al (TLS)", "Receive over Bluetooth (TLS)"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (peers.isNotEmpty()) {
            HorizontalDivider(color = Line)
            Text(t("Eşleşmiş cihazlar", "Paired devices"), style = Small, color = Gold)
            peers.forEach { p ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Lift, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.deviceName, style = Body.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            formatShortFingerprint(p.fingerprintHex) +
                                if (p.revoked) " · " + t("Erişim iptal", "Revoked") else "",
                            style = Small,
                            color = if (p.revoked) Danger else Meta
                        )
                    }
                    TextButton(
                        onClick = {
                            controller.store.setPeerRevoked(p.peerId, !p.revoked)
                            refreshTick++
                        }
                    ) {
                        Text(
                            if (p.revoked) t("İzin ver", "Allow") else t("Geri al", "Revoke"),
                            color = if (p.revoked) Gold else Danger
                        )
                    }
                }
            }
        }

        if (provenances.isNotEmpty()) {
            HorizontalDivider(color = Line)
            Text(t("Son alınan kopyalar", "Recent received copies"), style = Small, color = Gold)
            provenances.forEach { item ->
                Text(
                    "${item.folderName} · ${item.senderDevice} · v${item.sourceVersion} · " +
                        if (item.permission == PeerPermission.READ_ONLY) t("Okuma", "Read-only") else t("Kopyada düzenle", "Edit copy"),
                    style = Small,
                    color = Meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PeerChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) Gold else Lift)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = Small.copy(fontWeight = FontWeight.Bold),
            color = if (selected) Ink else Paper
        )
    }
}

@Composable
private fun Library.PeerConnectingCard(target: String, onCancel: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Lift, RoundedCornerShape(12.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(color = Gold, modifier = Modifier.size(28.dp))
        Text(t("TLS bağlantısı kuruluyor: ", "Establishing TLS: ") + target, style = Small, color = Paper)
        TextButton(onClick = onCancel) { Text(t("İptal", "Cancel"), color = Danger) }
    }
}

@Composable
private fun Library.PeerApprovalCard(
    state: PeerState.AwaitingApproval,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Lift, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            if (state.isSender) t("Karşılıklı onay · Gönderim", "Mutual approval · Sending")
            else t("Karşılıklı onay · Kopya alımı", "Mutual approval · Receiving"),
            style = Body.copy(fontWeight = FontWeight.Bold),
            color = Gold
        )
        Text(t("Cihaz: ", "Device: ") + state.remoteDevice, style = Body.copy(fontSize = 14.sp))
        Text(t("Not: ", "Note: ") + state.offer.titlePreview.ifBlank { t("Başlıksız", "Untitled") }, style = Small, color = Paper)
        Text(
            t("İzin: ", "Permission: ") +
                if (state.offer.permission == PeerPermission.READ_ONLY) t("Okuma (salt okunur kopya)", "Read-only copy")
                else t("Kopya üzerinde düzenleme", "Edit on copy"),
            style = Small,
            color = Meta
        )
        Text(
            "${state.offer.strokeCount} ${t("çizim", "strokes")} · ${state.offer.imageCount} ${t("ek", "attachments")} · ${(state.offer.totalBytes / 1024).coerceAtLeast(1)} KB",
            style = Small,
            color = Meta
        )
        Text(t("Doğrulama (SAS): ", "Verify (SAS): ") + state.sasCode, style = Body.copy(fontWeight = FontWeight.Bold), color = Gold)
        Text("TLS: ${state.remoteFingerprintShort}", style = Small, color = Meta)

        if (state.localDecided) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = Gold, modifier = Modifier.size(18.dp))
                Text(t("Karşı cihazın onayı bekleniyor…", "Waiting for peer approval…"), style = Small, color = Meta)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f)) {
                    Text(t("Reddet", "Decline"), color = Danger)
                }
                Button(
                    onClick = onApprove,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                ) {
                    Text(
                        if (state.isSender) t("Onayla ve gönder", "Approve & send") else t("Kabul et", "Accept"),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun Library.PeerTransferCard(state: PeerState.Transferring, onCancel: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Lift, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            (if (state.isSender) t("Şifreli gönderiliyor: ", "Sending encrypted: ") else t("Şifreli alınıyor: ", "Receiving encrypted: ")) + state.remoteDevice,
            style = Small,
            color = Paper
        )
        LinearProgressIndicator(
            progress = { state.progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            color = Gold,
            trackColor = Line
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${(state.progress * 100).toInt()}%", style = Small, color = Gold)
            TextButton(onClick = onCancel) { Text(t("İptal", "Cancel"), color = Danger) }
        }
    }
}

@Composable
private fun Library.PeerStatusBanner(state: PeerState) {
    when (state) {
        is PeerState.Completed -> {
            val msg = if (state.isSender) {
                t("Kopya gönderildi: ", "Copy sent: ") + "${state.noteTitle} → ${state.remoteDevice}"
            } else {
                t("Ayrı kopya kaydedildi: ", "Separate copy saved: ") +
                    "${state.noteTitle} (${state.folderName ?: state.remoteDevice})"
            }
            Text(msg, style = Small, color = Gold)
        }
        is PeerState.Cancelled -> Text(state.message, style = Small, color = Meta)
        is PeerState.Error -> Text(state.message, style = Small, color = Danger)
        else -> Unit
    }
}
