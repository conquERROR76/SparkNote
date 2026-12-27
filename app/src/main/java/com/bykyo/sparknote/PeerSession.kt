package com.bykyo.sparknote

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

internal data class PeerRecord(
    val peerId: String,
    val deviceName: String,
    val fingerprintHex: String,
    val revoked: Boolean,
    val lastSeen: Long
)

internal data class PeerNoteGrant(
    val noteId: Long,
    val noteTitle: String,
    val peerId: String,
    val peerDevice: String,
    val permission: PeerPermission,
    val grantedAt: Long,
    val revoked: Boolean
)

internal class PeerStore(context: Context) {
    private val prefs = context.getSharedPreferences("peer_share", Context.MODE_PRIVATE)

    var deviceName: String
        get() = prefs.getString("device_name", null)?.takeIf { it.isNotBlank() }
            ?: PeerTransfer.sanitizeDeviceName(Build.MODEL ?: "Android")
        set(value) {
            prefs.edit().putString("device_name", PeerTransfer.sanitizeDeviceName(value)).apply()
        }

    fun peers(): List<PeerRecord> {
        val raw = prefs.getString("peers_json", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PeerRecord(
                peerId = o.getString("peerId"),
                deviceName = o.optString("deviceName", "Peer"),
                fingerprintHex = o.optString("fp", ""),
                revoked = o.optBoolean("revoked", false),
                lastSeen = o.optLong("lastSeen", 0L)
            )
        }.sortedByDescending { it.lastSeen }
    }

    fun upsertPeer(peerId: String, deviceName: String, fingerprintHex: String) {
        val existing = peers().associateBy { it.peerId }.toMutableMap()
        val prev = existing[peerId]
        existing[peerId] = PeerRecord(
            peerId = peerId,
            deviceName = PeerTransfer.sanitizeDeviceName(deviceName),
            fingerprintHex = fingerprintHex.lowercase(),
            revoked = prev?.revoked ?: false,
            lastSeen = System.currentTimeMillis()
        )
        savePeers(existing.values.toList())
    }

    fun setPeerRevoked(peerId: String, revoked: Boolean) {
        val updated = peers().map { if (it.peerId == peerId) it.copy(revoked = revoked) else it }
        savePeers(updated)
    }

    fun isPeerRevoked(peerId: String): Boolean = peers().any { it.peerId == peerId && it.revoked }

    private fun savePeers(list: List<PeerRecord>) {
        val arr = JSONArray()
        list.take(50).forEach { p ->
            arr.put(
                JSONObject()
                    .put("peerId", p.peerId)
                    .put("deviceName", p.deviceName)
                    .put("fp", p.fingerprintHex)
                    .put("revoked", p.revoked)
                    .put("lastSeen", p.lastSeen)
            )
        }
        prefs.edit().putString("peers_json", arr.toString()).apply()
    }

    fun grants(noteId: Long? = null): List<PeerNoteGrant> {
        val raw = prefs.getString("grants_json", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val all = List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PeerNoteGrant(
                noteId = o.getLong("noteId"),
                noteTitle = o.optString("noteTitle", ""),
                peerId = o.getString("peerId"),
                peerDevice = o.optString("peerDevice", "Peer"),
                permission = runCatching { PeerPermission.valueOf(o.getString("perm")) }
                    .getOrDefault(PeerPermission.READ_ONLY),
                grantedAt = o.optLong("grantedAt", 0L),
                revoked = o.optBoolean("revoked", false)
            )
        }
        return (if (noteId == null) all else all.filter { it.noteId == noteId })
            .sortedByDescending { it.grantedAt }
    }

    fun recordGrant(
        noteId: Long,
        noteTitle: String,
        peerId: String,
        peerDevice: String,
        permission: PeerPermission
    ) {
        val list = grants().filterNot { it.noteId == noteId && it.peerId == peerId }.toMutableList()
        list.add(
            PeerNoteGrant(
                noteId = noteId,
                noteTitle = noteTitle.take(80),
                peerId = peerId,
                peerDevice = PeerTransfer.sanitizeDeviceName(peerDevice),
                permission = permission,
                grantedAt = System.currentTimeMillis(),
                revoked = false
            )
        )
        saveGrants(list)
    }

    fun setGrantRevoked(noteId: Long, peerId: String, revoked: Boolean) {
        val updated = grants().map {
            if (it.noteId == noteId && it.peerId == peerId) it.copy(revoked = revoked) else it
        }
        saveGrants(updated)
    }

    fun isNoteGrantRevoked(noteId: Long, peerId: String): Boolean =
        grants(noteId).any { it.peerId == peerId && it.revoked }

    private fun saveGrants(list: List<PeerNoteGrant>) {
        val arr = JSONArray()
        list.take(100).forEach { g ->
            arr.put(
                JSONObject()
                    .put("noteId", g.noteId)
                    .put("noteTitle", g.noteTitle)
                    .put("peerId", g.peerId)
                    .put("peerDevice", g.peerDevice)
                    .put("perm", g.permission.name)
                    .put("grantedAt", g.grantedAt)
                    .put("revoked", g.revoked)
            )
        }
        prefs.edit().putString("grants_json", arr.toString()).apply()
    }

    fun provenances(): List<PeerProvenance> {
        val raw = prefs.getString("prov_json", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PeerProvenance(
                copyNoteId = o.getLong("copyNoteId"),
                sourceNoteId = o.getLong("sourceNoteId"),
                sourceVersion = o.getLong("sourceVersion"),
                senderPeerId = o.optString("senderPeerId", ""),
                senderDevice = o.optString("senderDevice", "Peer"),
                permission = runCatching { PeerPermission.valueOf(o.getString("perm")) }
                    .getOrDefault(PeerPermission.READ_ONLY),
                receivedAt = o.optLong("receivedAt", 0L),
                folderName = o.optString("folderName", "")
            )
        }.sortedByDescending { it.receivedAt }
    }

    fun recordProvenance(p: PeerProvenance) {
        val list = (listOf(p) + provenances()).take(50)
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject()
                    .put("copyNoteId", item.copyNoteId)
                    .put("sourceNoteId", item.sourceNoteId)
                    .put("sourceVersion", item.sourceVersion)
                    .put("senderPeerId", item.senderPeerId)
                    .put("senderDevice", item.senderDevice)
                    .put("perm", item.permission.name)
                    .put("receivedAt", item.receivedAt)
                    .put("folderName", item.folderName)
            )
        }
        prefs.edit().putString("prov_json", arr.toString()).apply()
    }
}

internal object PeerBluetooth {
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            emptyArray()
        }

    fun hasPermissions(context: Context): Boolean =
        requiredPermissions().all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    @Suppress("DEPRECATION")
    fun adapter(context: Context): BluetoothAdapter? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        } else {
            BluetoothAdapter.getDefaultAdapter()
        }
    }.getOrNull()

    @SuppressLint("MissingPermission")
    fun bondedDevices(context: Context): List<Pair<String, String>> {
        if (!hasPermissions(context)) return emptyList()
        val adapter = adapter(context) ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { dev ->
                (dev.name?.takeIf { it.isNotBlank() } ?: dev.address) to dev.address
            }.sortedBy { it.first.lowercase() }
        }.getOrDefault(emptyList())
    }
}

internal sealed class PeerState {
    data object Idle : PeerState()
    data class Listening(
        val transport: PeerTransport,
        val host: String?,
        val port: Int,
        val pairingCode: String,
        val pairingUri: String?,
        val qrBitmap: Bitmap?,
        val localFingerprintShort: String
    ) : PeerState()

    data class Connecting(
        val transport: PeerTransport,
        val targetLabel: String
    ) : PeerState()

    data class AwaitingApproval(
        val isSender: Boolean,
        val transport: PeerTransport,
        val remoteDevice: String,
        val remotePeerId: String,
        val remoteFingerprintShort: String,
        val sasCode: String,
        val offer: PeerOffer,
        val localDecided: Boolean = false
    ) : PeerState()

    data class Transferring(
        val isSender: Boolean,
        val remoteDevice: String,
        val progress: Float
    ) : PeerState()

    data class Completed(
        val isSender: Boolean,
        val remoteDevice: String,
        val noteTitle: String,
        val folderName: String? = null
    ) : PeerState()

    data class Cancelled(val message: String) : PeerState()
    data class Error(val message: String) : PeerState()
}

internal class PeerController(
    private val library: Library,
    val store: PeerStore = PeerStore(library.context)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private val cancelled = AtomicBoolean(false)
    private val closeables = mutableListOf<Closeable>()
    private var stopNsd: (() -> Unit)? = null

    var state by mutableStateOf<PeerState>(PeerState.Idle)
        private set

    private fun track(c: Closeable) {
        synchronized(closeables) { closeables.add(c) }
    }

    private fun closeAll() {
        val toClose = synchronized(closeables) {
            val copy = closeables.toList()
            closeables.clear()
            copy
        }
        toClose.forEach { runCatching { it.close() } }
        stopNsd?.invoke()
        stopNsd = null
    }

    fun approve() {
        val current = state
        if (current is PeerState.AwaitingApproval && !current.localDecided) {
            state = current.copy(localDecided = true)
            approvalDeferred?.complete(true)
        }
    }

    fun reject() {
        approvalDeferred?.complete(false)
    }

    fun cancel(silent: Boolean = false) {
        cancelled.set(true)
        approvalDeferred?.complete(false)
        approvalDeferred = null
        activeJob?.cancel()
        activeJob = null
        closeAll()
        state = if (silent) {
            PeerState.Idle
        } else {
            PeerState.Cancelled(library.t("Aktarım iptal edildi.", "Transfer cancelled."))
        }
    }

    fun reset() {
        cancel(silent = true)
    }

    fun startSender(note: Note, permission: PeerPermission, transport: PeerTransport) {
        cancel(silent = true)
        cancelled.set(false)
        activeJob = scope.launch {
            try {
                val offer = withContext(Dispatchers.IO) {
                    PeerTransfer.buildOffer(library.context, note, permission)
                }
                val identity = withContext(Dispatchers.IO) { PeerCrypto.ensureIdentity() }
                val pairingCode = PeerCrypto.generatePairingCode()
                val localDevice = store.deviceName

                when (transport) {
                    PeerTransport.WIFI_TLS -> runWifiSender(identity, localDevice, note, offer, pairingCode)
                    PeerTransport.BLUETOOTH_TLS -> runBluetoothSender(identity, localDevice, note, offer, pairingCode)
                }
            } catch (e: CancellationException) {
                if (state !is PeerState.Cancelled && state !is PeerState.Idle) {
                    state = PeerState.Cancelled(library.t("Paylaşım iptal edildi.", "Sharing cancelled."))
                }
            } catch (e: PeerProtocolException) {
                state = mapProtocolError(e)
            } catch (e: Exception) {
                state = PeerState.Error(
                    e.message?.take(140) ?: library.t("Bağlantı hatası oluştu.", "Connection error occurred.")
                )
            } finally {
                closeAll()
                approvalDeferred = null
            }
        }
    }

    private suspend fun runWifiSender(
        identity: PeerIdentity,
        localDevice: String,
        note: Note,
        offer: PeerOffer,
        pairingCode: String
    ) = withContext(Dispatchers.IO) {
        val ip = PeerNetwork.localWifiIpv4()
            ?: throw PeerProtocolException("NO_WIFI", library.t("Yerel Wi-Fi adresi bulunamadı.", "No local Wi-Fi IP found."))
        val sslCtx = PeerCrypto.createSslContext(identity, expectedPeerFingerprintHex = null)
        val server = sslCtx.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        track(server)
        server.needClientAuth = true
        server.enabledProtocols = PeerCrypto.preferredProtocols(server.supportedProtocols)
        server.soTimeout = PeerLimits.APPROVAL_TIMEOUT_MS * 3
        val port = server.localPort
        val uri = PeerPairingUri(ip, port, pairingCode, identity.fingerprintHex, localDevice).encode()
        val qr = PeerQr.generateBitmap(uri, 512)
        stopNsd = PeerNetwork.registerNsd(library.context, localDevice, port)

        withContext(Dispatchers.Main) {
            state = PeerState.Listening(
                transport = PeerTransport.WIFI_TLS,
                host = ip,
                port = port,
                pairingCode = pairingCode,
                pairingUri = uri,
                qrBitmap = qr,
                localFingerprintShort = identity.shortFingerprint
            )
        }

        val client = server.accept() as SSLSocket
        track(client)
        client.soTimeout = PeerLimits.HANDSHAKE_TIMEOUT_MS
        client.enabledProtocols = PeerCrypto.preferredProtocols(client.supportedProtocols)
        client.startHandshake()
        val peerCert = client.session.peerCertificates.firstOrNull() as? X509Certificate
            ?: throw PeerProtocolException("NO_CERT", "Peer certificate missing")
        client.soTimeout = PeerLimits.IO_TIMEOUT_MS
        runSenderProtocol(
            transport = PeerTransport.WIFI_TLS,
            identity = identity,
            localDevice = localDevice,
            note = note,
            offer = offer,
            pairingCode = pairingCode,
            peerCert = peerCert,
            input = client.inputStream,
            output = client.outputStream,
            setTimeout = { client.soTimeout = it }
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun runBluetoothSender(
        identity: PeerIdentity,
        localDevice: String,
        note: Note,
        offer: PeerOffer,
        pairingCode: String
    ) = withContext(Dispatchers.IO) {
        if (!PeerBluetooth.hasPermissions(library.context)) {
            throw PeerProtocolException("BT_PERM", library.t("Bluetooth izni gerekli.", "Bluetooth permission required."))
        }
        val adapter = PeerBluetooth.adapter(library.context)
            ?: throw PeerProtocolException("NO_BT", library.t("Bluetooth desteklenmiyor.", "Bluetooth not supported."))
        if (!adapter.isEnabled) {
            throw PeerProtocolException("BT_OFF", library.t("Bluetooth kapalı.", "Bluetooth is turned off."))
        }
        val server = adapter.listenUsingRfcommWithServiceRecord("SparkNotePeer", PeerLimits.BLUETOOTH_UUID)
        track(server)

        withContext(Dispatchers.Main) {
            state = PeerState.Listening(
                transport = PeerTransport.BLUETOOTH_TLS,
                host = null,
                port = 0,
                pairingCode = pairingCode,
                pairingUri = null,
                qrBitmap = null,
                localFingerprintShort = identity.shortFingerprint
            )
        }

        val btSocket = server.accept(PeerLimits.APPROVAL_TIMEOUT_MS * 3)
        track(btSocket)
        val sslCtx = PeerCrypto.createSslContext(identity, expectedPeerFingerprintHex = null)
        val engine = sslCtx.createSSLEngine().apply {
            useClientMode = false
            needClientAuth = true
            enabledProtocols = PeerCrypto.preferredProtocols(supportedProtocols)
        }
        val tls = PeerTlsStream(btSocket.inputStream, btSocket.outputStream, engine)
        track(tls)
        tls.handshake()
        runSenderProtocol(
            transport = PeerTransport.BLUETOOTH_TLS,
            identity = identity,
            localDevice = localDevice,
            note = note,
            offer = offer,
            pairingCode = pairingCode,
            peerCert = tls.peerCertificate,
            input = tls.inputStream,
            output = tls.outputStream,
            setTimeout = {}
        )
    }

    private suspend fun runSenderProtocol(
        transport: PeerTransport,
        identity: PeerIdentity,
        localDevice: String,
        note: Note,
        offer: PeerOffer,
        pairingCode: String,
        peerCert: X509Certificate,
        input: InputStream,
        output: OutputStream,
        setTimeout: (Int) -> Unit
    ) {
        val channel = PeerChannel(input, output)
        val remoteFp = PeerCrypto.certFingerprintHex(peerCert)
        val remotePeerId = remoteFp.take(16)

        if (store.isPeerRevoked(remotePeerId) || store.isNoteGrantRevoked(note.id, remotePeerId)) {
            channel.sendCancelOrError("REVOKED", "Access revoked by owner")
            throw PeerProtocolException("REVOKED", library.t("Bu cihazın erişimi geri alınmış.", "Access for this device was revoked."))
        }

        val senderNonce = PeerCrypto.generateNonce()
        channel.sendJson(
            PeerFrameType.HELLO,
            JSONObject()
                .put("proto", PeerLimits.PROTOCOL_VERSION)
                .put("peerId", identity.peerId)
                .put("device", localDevice)
                .put("role", "SENDER")
                .put("nonce", PeerCrypto.encodeBase64(senderNonce))
        )

        val remoteHello = channel.receiveExpected(PeerFrameType.HELLO).asJson()
        if (remoteHello.optInt("proto", -1) != PeerLimits.PROTOCOL_VERSION) {
            channel.sendCancelOrError("BAD_PROTO", "Unsupported protocol version")
            throw PeerProtocolException("BAD_PROTO", "Unsupported protocol version")
        }
        val remoteDevice = PeerTransfer.sanitizeDeviceName(remoteHello.optString("device", "Peer"))
        val receiverNonce = PeerCrypto.decodeBase64(remoteHello.getString("nonce"))
        if (receiverNonce.size != 16) {
            channel.sendCancelOrError("BAD_NONCE", "Invalid nonce")
            throw PeerProtocolException("BAD_NONCE", "Invalid nonce")
        }

        // Channel-bound mutual HMAC authentication tied to TLS cert fingerprints + pairing code
        val senderProof = PeerCrypto.computeAuthProof(
            pairingCode, identity.fingerprintHex, remoteFp, senderNonce, receiverNonce, "SENDER"
        )
        channel.sendJson(
            PeerFrameType.AUTH,
            JSONObject().put("proof", PeerCrypto.encodeBase64(senderProof))
        )
        val receiverAuth = channel.receiveExpected(PeerFrameType.AUTH).asJson()
        val expectedReceiverProof = PeerCrypto.computeAuthProof(
            pairingCode, identity.fingerprintHex, remoteFp, senderNonce, receiverNonce, "RECEIVER"
        )
        val gotReceiverProof = PeerCrypto.decodeBase64(receiverAuth.getString("proof"))
        if (!PeerCrypto.constantTimeEquals(expectedReceiverProof, gotReceiverProof)) {
            channel.sendCancelOrError("AUTH_FAILED", "Pairing code mismatch")
            throw PeerProtocolException("AUTH_FAILED", library.t("Eşleşme kodu doğrulanamadı.", "Pairing code verification failed."))
        }

        // Send offer metadata ONLY (no note content until BOTH sides approve!)
        channel.sendJson(
            PeerFrameType.OFFER,
            JSONObject()
                .put("noteId", offer.sourceNoteId)
                .put("version", offer.sourceVersion)
                .put("title", offer.titlePreview)
                .put("perm", offer.permission.name)
                .put("strokes", offer.strokeCount)
                .put("images", offer.imageCount)
                .put("bytes", offer.totalBytes)
        )

        val sasCode = PeerCrypto.deriveSasCode(identity.fingerprintHex, remoteFp, senderNonce, receiverNonce)
        val localDecision = CompletableDeferred<Boolean>()
        approvalDeferred = localDecision
        withContext(Dispatchers.Main) {
            state = PeerState.AwaitingApproval(
                isSender = true,
                transport = transport,
                remoteDevice = remoteDevice,
                remotePeerId = remotePeerId,
                remoteFingerprintShort = formatShortFingerprint(remoteFp),
                sasCode = sasCode,
                offer = offer
            )
        }

        setTimeout(PeerLimits.APPROVAL_TIMEOUT_MS + 10_000)
        val approvedLocally = withTimeoutOrNull(PeerLimits.APPROVAL_TIMEOUT_MS.toLong()) {
            localDecision.await()
        } ?: false
        channel.sendJson(
            PeerFrameType.APPROVAL,
            JSONObject().put("approved", approvedLocally)
        )
        if (!approvedLocally) {
            throw PeerProtocolException("REJECTED_LOCAL", library.t("Paylaşım reddedildi.", "Share declined."))
        }

        val remoteApproval = channel.receiveExpected(PeerFrameType.APPROVAL).asJson()
        if (!remoteApproval.optBoolean("approved", false)) {
            throw PeerProtocolException("REJECTED_REMOTE", library.t("Alıcı paylaşımı reddetti.", "Receiver declined the share."))
        }
        setTimeout(PeerLimits.IO_TIMEOUT_MS)

        withContext(Dispatchers.Main) {
            state = PeerState.Transferring(isSender = true, remoteDevice = remoteDevice, progress = 0f)
        }
        PeerTransfer.sendSingleNote(
            context = library.context,
            channel = channel,
            note = note,
            permission = offer.permission,
            onProgress = { p ->
                scope.launch {
                    val cur = state
                    if (cur is PeerState.Transferring) state = cur.copy(progress = p)
                }
            },
            isCancelled = { cancelled.get() }
        )

        store.upsertPeer(remotePeerId, remoteDevice, remoteFp)
        store.recordGrant(note.id, "", remotePeerId, remoteDevice, offer.permission)
        withContext(Dispatchers.Main) {
            state = PeerState.Completed(
                isSender = true,
                remoteDevice = remoteDevice,
                noteTitle = library.label(note)
            )
        }
    }

    fun startReceiverWifi(
        host: String,
        port: Int,
        pairingCode: String,
        expectedFingerprintHex: String? = null
    ) {
        cancel(silent = true)
        cancelled.set(false)
        activeJob = scope.launch {
            try {
                val identity = withContext(Dispatchers.IO) { PeerCrypto.ensureIdentity() }
                val localDevice = store.deviceName
                state = PeerState.Connecting(PeerTransport.WIFI_TLS, "$host:$port")

                withContext(Dispatchers.IO) {
                    val sslCtx = PeerCrypto.createSslContext(identity, expectedFingerprintHex)
                    val address=java.net.InetAddress.getByName(host.trim())
                    require(address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress)
                    val socket = sslCtx.socketFactory.createSocket() as SSLSocket
                    track(socket)
                    socket.connect(InetSocketAddress(address, port), PeerLimits.CONNECT_TIMEOUT_MS)
                    socket.soTimeout = PeerLimits.HANDSHAKE_TIMEOUT_MS
                    socket.enabledProtocols = PeerCrypto.preferredProtocols(socket.supportedProtocols)
                    socket.startHandshake()
                    val peerCert = socket.session.peerCertificates.firstOrNull() as? X509Certificate
                        ?: throw PeerProtocolException("NO_CERT", "Sender certificate missing")
                    socket.soTimeout = PeerLimits.IO_TIMEOUT_MS
                    runReceiverProtocol(
                        transport = PeerTransport.WIFI_TLS,
                        identity = identity,
                        localDevice = localDevice,
                        pairingCode = pairingCode,
                        peerCert = peerCert,
                        input = socket.inputStream,
                        output = socket.outputStream,
                        setTimeout = { socket.soTimeout = it }
                    )
                }
            } catch (e: CancellationException) {
                if (state !is PeerState.Cancelled && state !is PeerState.Idle) {
                    state = PeerState.Cancelled(library.t("Alım iptal edildi.", "Receive cancelled."))
                }
            } catch (e: PeerProtocolException) {
                state = mapProtocolError(e)
            } catch (e: Exception) {
                state = PeerState.Error(
                    e.message?.take(140) ?: library.t("Bağlantı kurulamadı.", "Could not connect.")
                )
            } finally {
                closeAll()
                approvalDeferred = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startReceiverBluetooth(deviceName: String, deviceAddress: String, pairingCode: String) {
        cancel(silent = true)
        cancelled.set(false)
        activeJob = scope.launch {
            try {
                if (!PeerBluetooth.hasPermissions(library.context)) {
                    throw PeerProtocolException("BT_PERM", library.t("Bluetooth izni gerekli.", "Bluetooth permission required."))
                }
                val adapter = PeerBluetooth.adapter(library.context)
                    ?: throw PeerProtocolException("NO_BT", library.t("Bluetooth desteklenmiyor.", "Bluetooth not supported."))
                if (!adapter.isEnabled) {
                    throw PeerProtocolException("BT_OFF", library.t("Bluetooth kapalı.", "Bluetooth is turned off."))
                }
                val identity = withContext(Dispatchers.IO) { PeerCrypto.ensureIdentity() }
                val localDevice = store.deviceName
                state = PeerState.Connecting(PeerTransport.BLUETOOTH_TLS, deviceName)

                withContext(Dispatchers.IO) {
                    val device = adapter.getRemoteDevice(deviceAddress)
                    val btSocket = device.createRfcommSocketToServiceRecord(PeerLimits.BLUETOOTH_UUID)
                    track(btSocket)
                    runCatching { adapter.cancelDiscovery() }
                    btSocket.connect()
                    val sslCtx = PeerCrypto.createSslContext(identity, expectedPeerFingerprintHex = null)
                    val engine = sslCtx.createSSLEngine().apply {
                        useClientMode = true
                        enabledProtocols = PeerCrypto.preferredProtocols(supportedProtocols)
                    }
                    val tls = PeerTlsStream(btSocket.inputStream, btSocket.outputStream, engine)
                    track(tls)
                    tls.handshake()
                    runReceiverProtocol(
                        transport = PeerTransport.BLUETOOTH_TLS,
                        identity = identity,
                        localDevice = localDevice,
                        pairingCode = pairingCode,
                        peerCert = tls.peerCertificate,
                        input = tls.inputStream,
                        output = tls.outputStream,
                        setTimeout = {}
                    )
                }
            } catch (e: CancellationException) {
                if (state !is PeerState.Cancelled && state !is PeerState.Idle) {
                    state = PeerState.Cancelled(library.t("Alım iptal edildi.", "Receive cancelled."))
                }
            } catch (e: PeerProtocolException) {
                state = mapProtocolError(e)
            } catch (e: Exception) {
                state = PeerState.Error(
                    e.message?.take(140) ?: library.t("Bluetooth bağlantısı kurulamadı.", "Bluetooth connection failed.")
                )
            } finally {
                closeAll()
                approvalDeferred = null
            }
        }
    }

    private suspend fun runReceiverProtocol(
        transport: PeerTransport,
        identity: PeerIdentity,
        localDevice: String,
        pairingCode: String,
        peerCert: X509Certificate,
        input: InputStream,
        output: OutputStream,
        setTimeout: (Int) -> Unit
    ) {
        val channel = PeerChannel(input, output)
        val senderFp = PeerCrypto.certFingerprintHex(peerCert)
        val senderPeerId = senderFp.take(16)

        if (store.isPeerRevoked(senderPeerId)) {
            channel.sendCancelOrError("REVOKED", "Sender is blocked locally")
            throw PeerProtocolException("REVOKED", library.t("Bu cihaz engellenmiş/iptal edilmiş.", "This device is revoked locally."))
        }

        val senderHello = channel.receiveExpected(PeerFrameType.HELLO).asJson()
        if (senderHello.optInt("proto", -1) != PeerLimits.PROTOCOL_VERSION) {
            channel.sendCancelOrError("BAD_PROTO", "Unsupported protocol version")
            throw PeerProtocolException("BAD_PROTO", "Unsupported protocol version")
        }
        val senderDevice = PeerTransfer.sanitizeDeviceName(senderHello.optString("device", "Peer"))
        val senderNonce = PeerCrypto.decodeBase64(senderHello.getString("nonce"))
        if (senderNonce.size != 16) {
            channel.sendCancelOrError("BAD_NONCE", "Invalid nonce")
            throw PeerProtocolException("BAD_NONCE", "Invalid nonce")
        }

        val receiverNonce = PeerCrypto.generateNonce()
        channel.sendJson(
            PeerFrameType.HELLO,
            JSONObject()
                .put("proto", PeerLimits.PROTOCOL_VERSION)
                .put("peerId", identity.peerId)
                .put("device", localDevice)
                .put("role", "RECEIVER")
                .put("nonce", PeerCrypto.encodeBase64(receiverNonce))
        )

        val senderAuth = channel.receiveExpected(PeerFrameType.AUTH).asJson()
        val expectedSenderProof = PeerCrypto.computeAuthProof(
            pairingCode, senderFp, identity.fingerprintHex, senderNonce, receiverNonce, "SENDER"
        )
        val gotSenderProof = PeerCrypto.decodeBase64(senderAuth.getString("proof"))
        if (!PeerCrypto.constantTimeEquals(expectedSenderProof, gotSenderProof)) {
            channel.sendCancelOrError("AUTH_FAILED", "Pairing code mismatch")
            throw PeerProtocolException("AUTH_FAILED", library.t("Eşleşme kodu doğrulanamadı.", "Pairing code verification failed."))
        }

        val receiverProof = PeerCrypto.computeAuthProof(
            pairingCode, senderFp, identity.fingerprintHex, senderNonce, receiverNonce, "RECEIVER"
        )
        channel.sendJson(
            PeerFrameType.AUTH,
            JSONObject().put("proof", PeerCrypto.encodeBase64(receiverProof))
        )

        val offerJson = channel.receiveExpected(PeerFrameType.OFFER).asJson()
        val offer = PeerOffer(
            sourceNoteId = offerJson.getLong("noteId"),
            sourceVersion = offerJson.getLong("version"),
            titlePreview = offerJson.optString("title", ""),
            permission = runCatching { PeerPermission.valueOf(offerJson.getString("perm")) }
                .getOrDefault(PeerPermission.READ_ONLY),
            strokeCount = offerJson.optInt("strokes", 0),
            imageCount = offerJson.optInt("images", 0),
            totalBytes = offerJson.optLong("bytes", 0L)
        )
        if (offer.totalBytes < 0 || offer.totalBytes > PeerLimits.MAX_TOTAL_TRANSFER_BYTES) {
            channel.sendCancelOrError("TRANSFER_LIMIT", "Offer exceeds memory limit")
            throw PeerProtocolException("TRANSFER_LIMIT", library.t("Not boyutu bellek sınırını aşıyor.", "Note exceeds memory limit."))
        }

        val sasCode = PeerCrypto.deriveSasCode(senderFp, identity.fingerprintHex, senderNonce, receiverNonce)
        val localDecision = CompletableDeferred<Boolean>()
        approvalDeferred = localDecision
        withContext(Dispatchers.Main) {
            state = PeerState.AwaitingApproval(
                isSender = false,
                transport = transport,
                remoteDevice = senderDevice,
                remotePeerId = senderPeerId,
                remoteFingerprintShort = formatShortFingerprint(senderFp),
                sasCode = sasCode,
                offer = offer
            )
        }

        setTimeout(PeerLimits.APPROVAL_TIMEOUT_MS + 10_000)
        val approvedLocally = withTimeoutOrNull(PeerLimits.APPROVAL_TIMEOUT_MS.toLong()) {
            localDecision.await()
        } ?: false
        channel.sendJson(
            PeerFrameType.APPROVAL,
            JSONObject().put("approved", approvedLocally)
        )
        if (!approvedLocally) {
            throw PeerProtocolException("REJECTED_LOCAL", library.t("Kopya alımı reddedildi.", "Copy declined."))
        }
        val senderApproval = channel.receiveExpected(PeerFrameType.APPROVAL).asJson()
        if (!senderApproval.optBoolean("approved", false)) {
            throw PeerProtocolException("REJECTED_REMOTE", library.t("Gönderici paylaşımı reddetti.", "Sender declined the share."))
        }
        setTimeout(PeerLimits.IO_TIMEOUT_MS)

        withContext(Dispatchers.Main) {
            state = PeerState.Transferring(isSender = false, remoteDevice = senderDevice, progress = 0f)
        }

        val (savedCopy, provenance) = PeerTransfer.receiveSingleNote(
            library = library,
            channel = channel,
            offer = offer,
            senderPeerId = senderPeerId,
            senderDevice = senderDevice,
            onProgress = { p ->
                scope.launch {
                    val cur = state
                    if (cur is PeerState.Transferring) state = cur.copy(progress = p)
                }
            },
            isCancelled = { cancelled.get() }
        )

        store.upsertPeer(senderPeerId, senderDevice, senderFp)
        store.recordProvenance(provenance)
        withContext(Dispatchers.Main) {
            state = PeerState.Completed(
                isSender = false,
                remoteDevice = senderDevice,
                noteTitle = library.label(savedCopy),
                folderName = provenance.folderName
            )
        }
    }

    private fun mapProtocolError(e: PeerProtocolException): PeerState = when (e.code) {
        "CANCELLED", "REJECTED_LOCAL", "REJECTED_REMOTE" -> PeerState.Cancelled(e.message ?: library.t("İptal edildi.", "Cancelled."))
        "REVOKED" -> PeerState.Error(library.t("Erişim geri alınmış. Yeni aktarım engellendi.", "Access revoked. New transfer blocked."))
        "AUTH_FAILED" -> PeerState.Error(library.t("Eşleşme kodu eşleşmedi.", "Pairing code did not match."))
        "TRANSFER_LIMIT", "TRANSFER_TOO_LARGE", "NOTE_TOO_LARGE", "IMAGE_TOO_LARGE",
        "TOO_MANY_IMAGES", "TOO_MANY_STROKES", "TOO_MANY_POINTS" ->
            PeerState.Error(library.t("Bellek/boyut sınırı aşıldı (en fazla 16 MB).", "Memory/size limit exceeded (max 16 MB)."))
        else -> PeerState.Error(e.message ?: library.t("Aktarım başarısız.", "Transfer failed."))
    }
}
