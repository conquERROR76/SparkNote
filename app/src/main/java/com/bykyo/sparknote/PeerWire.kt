package com.bykyo.sparknote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal object PeerLimits {
    const val PROTOCOL_VERSION = 1
    const val MAX_FRAME_BYTES = 64 * 1024
    const val CHUNK_BYTES = 16 * 1024
    const val MAX_NOTE_JSON_BYTES = 1000000
    const val MAX_STROKES = 10_000
    const val MAX_TOTAL_POINTS = 250_000
    const val MAX_SINGLE_STROKE_BYTES = 512 * 1024
    const val MAX_IMAGES = 12
    const val MAX_IMAGE_BYTES = 4 * 1024 * 1024
    const val MAX_TOTAL_TRANSFER_BYTES = 16 * 1024 * 1024
    const val CONNECT_TIMEOUT_MS = 10_000
    const val HANDSHAKE_TIMEOUT_MS = 15_000
    const val APPROVAL_TIMEOUT_MS = 60_000
    const val IO_TIMEOUT_MS = 20_000
    val BLUETOOTH_UUID: UUID = UUID.fromString("8f4c2d10-7b6a-4e91-9c3d-5a1f8e2b4d70")
    const val NSD_SERVICE_TYPE = "_sparknote._tcp."
}

internal enum class PeerPermission {
    READ_ONLY,
    EDIT_COPY
}

internal enum class PeerTransport {
    WIFI_TLS,
    BLUETOOTH_TLS
}

internal data class PeerOffer(
    val sourceNoteId: Long,
    val sourceVersion: Long,
    val titlePreview: String,
    val permission: PeerPermission,
    val strokeCount: Int,
    val imageCount: Int,
    val totalBytes: Long
)

internal data class PeerProvenance(
    val copyNoteId: Long,
    val sourceNoteId: Long,
    val sourceVersion: Long,
    val senderPeerId: String,
    val senderDevice: String,
    val permission: PeerPermission,
    val receivedAt: Long,
    val folderName: String
)

internal object PeerFrameType {
    const val HELLO: Byte = 0x01
    const val AUTH: Byte = 0x02
    const val OFFER: Byte = 0x03
    const val APPROVAL: Byte = 0x04
    const val NOTE_CHUNK: Byte = 0x05
    const val NOTE_END: Byte = 0x06
    const val STROKE_CHUNK: Byte = 0x07
    const val STROKE_END: Byte = 0x08
    const val IMAGE_META: Byte = 0x09
    const val IMAGE_CHUNK: Byte = 0x0A
    const val IMAGE_END: Byte = 0x0B
    const val DONE: Byte = 0x0C
    const val ACK: Byte = 0x0D
    const val CANCEL_OR_ERROR: Byte = 0x0F
}

internal data class PeerFrame(val type: Byte, val payload: ByteArray) {
    fun asJson(): JSONObject = JSONObject(String(payload, Charsets.UTF_8))
}

internal class PeerProtocolException(val code: String, message: String) : IOException(message)

internal class PeerChannel(
    input: InputStream,
    output: OutputStream,
    private val maxTotalBytes: Long = PeerLimits.MAX_TOTAL_TRANSFER_BYTES.toLong()
) {
    private val dataIn = DataInputStream(input)
    private val dataOut = DataOutputStream(output)
    private var totalReadBytes = 0L

    fun send(type: Byte, payload: ByteArray) {
        if (payload.size > PeerLimits.MAX_FRAME_BYTES) {
            throw PeerProtocolException("FRAME_TOO_LARGE", "Frame exceeds ${PeerLimits.MAX_FRAME_BYTES} bytes")
        }
        dataOut.writeByte(type.toInt())
        dataOut.writeInt(payload.size)
        if (payload.isNotEmpty()) dataOut.write(payload)
        dataOut.flush()
    }

    fun sendJson(type: Byte, json: JSONObject) {
        send(type, json.toString().toByteArray(Charsets.UTF_8))
    }

    fun sendCancelOrError(code: String, message: String) {
        runCatching {
            sendJson(
                PeerFrameType.CANCEL_OR_ERROR,
                JSONObject().put("code", code).put("message", message.take(200))
            )
        }
    }

    fun receive(): PeerFrame {
        val type = dataIn.readByte()
        val length = dataIn.readInt()
        if (length < 0 || length > PeerLimits.MAX_FRAME_BYTES) {
            throw PeerProtocolException("FRAME_LIMIT", "Invalid frame length: $length")
        }
        totalReadBytes += length.toLong() + 5L
        if (totalReadBytes > maxTotalBytes + 256_000L) {
            throw PeerProtocolException("TRANSFER_LIMIT", "Transfer exceeded memory limit")
        }
        val payload = ByteArray(length)
        if (length > 0) dataIn.readFully(payload)
        if (type == PeerFrameType.CANCEL_OR_ERROR) {
            val obj = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull()
            val code = obj?.optString("code", "CANCELLED") ?: "CANCELLED"
            val msg = obj?.optString("message", "Peer cancelled") ?: "Peer cancelled"
            throw PeerProtocolException(code, msg)
        }
        return PeerFrame(type, payload)
    }

    fun receiveExpected(expectedType: Byte): PeerFrame {
        val frame = receive()
        if (frame.type != expectedType) {
            throw PeerProtocolException(
                "UNEXPECTED_FRAME",
                "Expected frame $expectedType, got ${frame.type}"
            )
        }
        return frame
    }
}

internal object PeerTransfer {
    fun buildOffer(context: Context, note: Note, permission: PeerPermission): PeerOffer {
        require(note.kind == Kind.PAGE) { "Only a single page note can be shared" }
        val images = validImageFiles(context, note.images+note.audio)
        require(images.size==note.images.size+note.audio.size)
        if (images.size > PeerLimits.MAX_IMAGES) {
            throw PeerProtocolException("TOO_MANY_IMAGES", "Too many images (${images.size})")
        }
        val strokes = note.sheet.lines
        if (strokes.size > PeerLimits.MAX_STROKES) {
            throw PeerProtocolException("TOO_MANY_STROKES", "Too many strokes (${strokes.size})")
        }
        val totalPoints = strokes.sumOf { it.points.size }
        if (totalPoints > PeerLimits.MAX_TOTAL_POINTS) {
            throw PeerProtocolException("TOO_MANY_POINTS", "Too many ink points ($totalPoints)")
        }
        val noteJsonBytes = encodeNoteMeta(note).toByteArray(Charsets.UTF_8).size.toLong()
        if (noteJsonBytes > PeerLimits.MAX_NOTE_JSON_BYTES) {
            throw PeerProtocolException("NOTE_TOO_LARGE", "Note text exceeds limit")
        }
        val strokesBytes = strokes.sumOf { 12L + 8L + it.points.size * 12L }
        val imagesBytes = images.sumOf { file ->
            val len = file.length()
            if (len > PeerLimits.MAX_IMAGE_BYTES) {
                throw PeerProtocolException("IMAGE_TOO_LARGE", "Image exceeds 4 MB limit")
            }
            len
        }
        val total = noteJsonBytes + strokesBytes + imagesBytes
        if (total > PeerLimits.MAX_TOTAL_TRANSFER_BYTES) {
            throw PeerProtocolException("TRANSFER_TOO_LARGE", "Total transfer exceeds 16 MB limit")
        }
        return PeerOffer(
            sourceNoteId = note.id,
            sourceVersion = note.modified,
            titlePreview = note.title.take(120),
            permission = permission,
            strokeCount = strokes.size,
            imageCount = images.size,
            totalBytes = total
        )
    }

    fun sendSingleNote(
        context: Context,
        channel: PeerChannel,
        note: Note,
        permission: PeerPermission,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val offer = buildOffer(context, note, permission)
        val totalBytes = offer.totalBytes.coerceAtLeast(1L)
        var sentBytes = 0L
        val overallDigest = MessageDigest.getInstance("SHA-256")

        fun checkCancel() {
            if (isCancelled()) {
                channel.sendCancelOrError("CANCELLED", "Cancelled by sender")
                throw PeerProtocolException("CANCELLED", "Cancelled by sender")
            }
        }

        // 1. Stream note text + sheet settings JSON
        val noteBytes = encodeNoteMeta(note).toByteArray(Charsets.UTF_8)
        overallDigest.update(noteBytes)
        var offset = 0
        while (offset < noteBytes.size) {
            checkCancel()
            val end = minOf(offset + PeerLimits.CHUNK_BYTES, noteBytes.size)
            channel.send(PeerFrameType.NOTE_CHUNK, noteBytes.copyOfRange(offset, end))
            sentBytes += (end - offset)
            offset = end
            onProgress((sentBytes.toFloat() / totalBytes).coerceIn(0f, 0.98f))
        }
        channel.send(PeerFrameType.NOTE_END, ByteArray(0))

        // 2. Stream ink strokes in binary chunks
        for (stroke in note.sheet.lines) {
            checkCancel()
            val encoded = stroke.encode()
            if (encoded.size > PeerLimits.MAX_SINGLE_STROKE_BYTES) {
                throw PeerProtocolException("STROKE_TOO_LARGE", "Stroke exceeds size limit")
            }
            val packet = ByteArrayOutputStream(12 + encoded.size).apply {
                DataOutputStream(this).use { out ->
                    out.writeLong(stroke.uid)
                    out.writeInt(encoded.size)
                    out.write(encoded)
                }
            }.toByteArray()
            overallDigest.update(packet)
            var sOff = 0
            while (sOff < packet.size) {
                checkCancel()
                val sEnd = minOf(sOff + PeerLimits.CHUNK_BYTES, packet.size)
                channel.send(PeerFrameType.STROKE_CHUNK, packet.copyOfRange(sOff, sEnd))
                sentBytes += (sEnd - sOff)
                sOff = sEnd
                onProgress((sentBytes.toFloat() / totalBytes).coerceIn(0f, 0.98f))
            }
            channel.send(PeerFrameType.STROKE_END, ByteArray(0))
        }

        // 3. Stream image files (bounded chunks)
        val images = validImageFiles(context, note.images+note.audio)
        images.forEachIndexed { idx, file ->
            checkCancel()
            val imgDigest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(PeerLimits.CHUNK_BYTES)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    imgDigest.update(buf, 0, n)
                }
            }
            val meta = JSONObject()
                .put("index", idx)
                .put("total", images.size)
                .put("size", file.length())
                .put("sha256", imgDigest.digest().toHexLower())
            channel.sendJson(PeerFrameType.IMAGE_META, meta)

            file.inputStream().use { input ->
                val buf = ByteArray(PeerLimits.CHUNK_BYTES)
                while (true) {
                    checkCancel()
                    val n = input.read(buf)
                    if (n <= 0) break
                    val slice = if (n == buf.size) buf else buf.copyOf(n)
                    overallDigest.update(slice)
                    channel.send(PeerFrameType.IMAGE_CHUNK, slice)
                    sentBytes += n
                    onProgress((sentBytes.toFloat() / totalBytes).coerceIn(0f, 0.98f))
                }
            }
            channel.send(PeerFrameType.IMAGE_END, ByteArray(0))
        }

        // 4. Final integrity hash & wait for ACK
        channel.sendJson(
            PeerFrameType.DONE,
            JSONObject().put("sha256", overallDigest.digest().toHexLower())
        )
        val ack = channel.receiveExpected(PeerFrameType.ACK).asJson()
        if (!ack.optBoolean("saved", false)) {
            throw PeerProtocolException("SAVE_REJECTED", "Receiver could not save copy")
        }
        onProgress(1f)
    }

    suspend fun receiveSingleNote(
        library: Library,
        channel: PeerChannel,
        offer: PeerOffer,
        senderPeerId: String,
        senderDevice: String,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ): Pair<Note, PeerProvenance> {
        val totalExpected = offer.totalBytes.coerceAtLeast(1L)
        var receivedBytes = 0L
        val overallDigest = MessageDigest.getInstance("SHA-256")
        val noteJsonOut = ByteArrayOutputStream()
        val strokes = mutableListOf<Stroke>()
        var totalPoints = 0
        val receivedImageBuffers = mutableListOf<ByteArray>()

        fun checkCancel() {
            if (isCancelled()) {
                channel.sendCancelOrError("CANCELLED", "Cancelled by receiver")
                throw PeerProtocolException("CANCELLED", "Cancelled by receiver")
            }
        }

        // 1. Read note JSON chunks
        while (true) {
            checkCancel()
            val frame = channel.receive()
            when (frame.type) {
                PeerFrameType.NOTE_CHUNK -> {
                    if (noteJsonOut.size() + frame.payload.size > PeerLimits.MAX_NOTE_JSON_BYTES) {
                        throw PeerProtocolException("NOTE_TOO_LARGE", "Note text exceeded memory limit")
                    }
                    noteJsonOut.write(frame.payload)
                    overallDigest.update(frame.payload)
                    receivedBytes += frame.payload.size
                    onProgress((receivedBytes.toFloat() / totalExpected).coerceIn(0f, 0.96f))
                }
                PeerFrameType.NOTE_END -> break
                else -> throw PeerProtocolException("BAD_STATE", "Unexpected frame during note text")
            }
        }

        val noteMeta = JSONObject(String(noteJsonOut.toByteArray(), Charsets.UTF_8))
        require(noteMeta.optString("body").toByteArray().size<=1000000)
        require(noteMeta.optString("title").length<=4096)

        // 2. Read strokes and images until DONE
        var currentStrokeBuf: ByteArrayOutputStream? = null
        var currentImageBuf: ByteArrayOutputStream? = null
        var currentImageExpectedSize = 0L
        var currentImageExpectedHash = ""
        var currentImageDigest: MessageDigest? = null

        var finalHash = ""
        while (true) {
            checkCancel()
            val frame = channel.receive()
            when (frame.type) {
                PeerFrameType.STROKE_CHUNK -> {
                    val buf = currentStrokeBuf ?: ByteArrayOutputStream().also { currentStrokeBuf = it }
                    if (buf.size() + frame.payload.size > PeerLimits.MAX_SINGLE_STROKE_BYTES + 16) {
                        throw PeerProtocolException("STROKE_TOO_LARGE", "Stroke exceeded memory limit")
                    }
                    buf.write(frame.payload)
                    overallDigest.update(frame.payload)
                    receivedBytes += frame.payload.size
                    onProgress((receivedBytes.toFloat() / totalExpected).coerceIn(0f, 0.96f))
                }
                PeerFrameType.STROKE_END -> {
                    val buf = currentStrokeBuf ?: throw PeerProtocolException("BAD_STROKE", "Empty stroke")
                    currentStrokeBuf = null
                    if (strokes.size >= PeerLimits.MAX_STROKES) {
                        throw PeerProtocolException("TOO_MANY_STROKES", "Stroke count limit exceeded")
                    }
                    val stroke = DataInputStream(ByteArrayInputStream(buf.toByteArray())).use { din ->
                        val uid = din.readLong()
                        val len = din.readInt()
                        if (len < 20 || len > PeerLimits.MAX_SINGLE_STROKE_BYTES) {
                            throw PeerProtocolException("BAD_STROKE", "Invalid stroke length")
                        }
                        val data = ByteArray(len)
                        din.readFully(data)
                        Stroke.decode(uid, data).also { line ->
                            require(line.width in 0.1f..50f && line.tone in 0..2)
                            require(line.points.all { p -> p.x in 0f..4096f && p.y in 0f..32000f && p.pressure in 0f..4f })
                        }
                    }
                    totalPoints += stroke.points.size
                    if (totalPoints > PeerLimits.MAX_TOTAL_POINTS) {
                        throw PeerProtocolException("TOO_MANY_POINTS", "Ink point limit exceeded")
                    }
                    strokes.add(stroke)
                }
                PeerFrameType.IMAGE_META -> {
                    if (receivedImageBuffers.size >= PeerLimits.MAX_IMAGES) {
                        throw PeerProtocolException("TOO_MANY_IMAGES", "Image count limit exceeded")
                    }
                    val meta = frame.asJson()
                    currentImageExpectedSize = meta.getLong("size")
                    if (currentImageExpectedSize < 0 || currentImageExpectedSize > PeerLimits.MAX_IMAGE_BYTES) {
                        throw PeerProtocolException("IMAGE_TOO_LARGE", "Image exceeded 4 MB limit")
                    }
                    currentImageExpectedHash = meta.getString("sha256")
                    currentImageBuf = ByteArrayOutputStream(currentImageExpectedSize.toInt().coerceAtMost(65_536))
                    currentImageDigest = MessageDigest.getInstance("SHA-256")
                }
                PeerFrameType.IMAGE_CHUNK -> {
                    val buf = currentImageBuf ?: throw PeerProtocolException("BAD_IMAGE", "Missing image metadata")
                    if (buf.size().toLong() + frame.payload.size > PeerLimits.MAX_IMAGE_BYTES) {
                        throw PeerProtocolException("IMAGE_TOO_LARGE", "Image exceeded memory limit")
                    }
                    buf.write(frame.payload)
                    currentImageDigest?.update(frame.payload)
                    overallDigest.update(frame.payload)
                    receivedBytes += frame.payload.size
                    onProgress((receivedBytes.toFloat() / totalExpected).coerceIn(0f, 0.96f))
                }
                PeerFrameType.IMAGE_END -> {
                    val buf = currentImageBuf ?: throw PeerProtocolException("BAD_IMAGE", "Missing image buffer")
                    val digestHex = currentImageDigest?.digest()?.toHexLower().orEmpty()
                    if (buf.size().toLong() != currentImageExpectedSize || digestHex != currentImageExpectedHash) {
                        throw PeerProtocolException("IMAGE_CORRUPT", "Image integrity check failed")
                    }
                    receivedImageBuffers.add(buf.toByteArray())
                    currentImageBuf = null
                    currentImageDigest = null
                }
                PeerFrameType.DONE -> {
                    finalHash = frame.asJson().getString("sha256")
                    break
                }
                else -> throw PeerProtocolException("BAD_STATE", "Unexpected frame ${frame.type}")
            }
        }

        // 3. Verify overall integrity BEFORE writing anything to disk or DB
        val computedHash = overallDigest.digest().toHexLower()
        if (!PeerCrypto.constantTimeEquals(computedHash.toByteArray(), finalHash.toByteArray())) {
            throw PeerProtocolException("DIGEST_MISMATCH", "Transfer integrity check failed")
        }

        // 4. Write verified images to new unique filenames in filesDir
        val extensions=noteMeta.optJSONArray("media")
        require(extensions==null || extensions.length()==receivedImageBuffers.size)
        val savedAudioNames=mutableListOf<String>()
        val savedImageNames = mutableListOf<String>()
        try {
            for ((index,imgBytes) in receivedImageBuffers.withIndex()) {
                val extension=extensions?.getString(index) ?: "jpg"
                require(extension in setOf("jpg","png","jpeg","mp3","flac","m4a","wav"))
                val fileName = "${UUID.randomUUID()}.$extension"
                File(library.context.filesDir, fileName).outputStream().use { it.write(imgBytes) }
                if(extension in setOf("jpg","jpeg","png")) savedImageNames.add(fileName) else savedAudioNames.add(fileName)
            }
        } catch (e: IOException) {
            savedImageNames.forEach { File(library.context.filesDir, it).delete() }
            throw PeerProtocolException("DISK_ERROR", "Could not save image copy")
        }

        // 5. Find or create device-named folder on receiver (never overwrite existing notes)
        val safeDeviceName = sanitizeDeviceName(senderDevice)
        val receivedAt = System.currentTimeMillis()
        val timeLabel = Instant.ofEpochMilli(receivedAt)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        val permTag = if (offer.permission == PeerPermission.READ_ONLY) "RO" else "COPY"
        val provenanceLine = "Peer:$safeDeviceName · src:${offer.sourceNoteId} · v${offer.sourceVersion} · $permTag · $timeLabel"

        val baseTitle = noteMeta.optString("title", "").ifBlank { library.t("Paylaşılan not", "Shared note") }
        val finalTitle = if (offer.permission == PeerPermission.READ_ONLY) "$baseTitle [RO]" else baseTitle
        val sheet = Sheet(
            light = noteMeta.optBoolean("light", false),
            pattern = noteMeta.optInt("pattern", 0),
            pageWidth = noteMeta.optDouble("pageWidth", 0.0).toFloat().also { require(it in 0f..4096f) },
            lines = strokes
        )
        val (copyNote, folderName) = withContext(Dispatchers.Main) {
            val existingFolder = library.notes.firstOrNull {
                it.trash == 0L && it.kind == Kind.FOLDER && it.parent == 0L &&
                    it.title.equals(safeDeviceName, ignoreCase = true)
            }
            val folder = existingFolder ?: Note(
                kind = Kind.FOLDER,
                parent = 0L,
                title = safeDeviceName
            ).also { library.save(it) }

            // Always assign a fresh Note ID so original & prior copies are never overwritten.
            val copy = Note(
                kind = Kind.PAGE,
                parent = folder.id,
                title = finalTitle,
                body = noteMeta.optString("body", ""),
                inbox = false,
                trash = 0L,
                source = provenanceLine,
                images = savedImageNames,
                audio = savedAudioNames,
                modified = receivedAt,
                sheet = sheet
            )
            library.save(copy)
            copy to folder.title
        }

        val provenance = PeerProvenance(
            copyNoteId = copyNote.id,
            sourceNoteId = offer.sourceNoteId,
            sourceVersion = offer.sourceVersion,
            senderPeerId = senderPeerId,
            senderDevice = safeDeviceName,
            permission = offer.permission,
            receivedAt = receivedAt,
            folderName = folderName
        )
        check(library.full(copyNote.id)?.body==copyNote.body)
        channel.sendJson(PeerFrameType.ACK, JSONObject().put("saved", true))
        onProgress(1f)
        return copyNote to provenance
    }

    private fun encodeNoteMeta(note: Note): String = JSONObject()
        .put("title", note.title)
        .put("body", note.body)
        .put("media",org.json.JSONArray((note.images+note.audio).map {it.substringAfterLast('.').lowercase()}))
        .put("light", note.sheet.light)
        .put("pattern", note.sheet.pattern)
        .put("pageWidth", note.sheet.pageWidth.toDouble())
        .toString()

    private fun validImageFiles(context: Context, names: List<String>): List<File> {
        val base = context.filesDir.canonicalFile
        return names.mapNotNull { name ->
            if (name.contains('/') || name.contains('\\') || name.contains("..")) return@mapNotNull null
            val f = File(base, name).canonicalFile
            if (f.parentFile == base && f.exists() && f.isFile) f else null
        }
    }

    fun sanitizeDeviceName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\r\\n\\t]"), " ").take(40)
        return cleaned.ifBlank { "SparkNote Peer" }
    }
}

internal data class DiscoveredPeer(
    val serviceName: String,
    val host: String,
    val port: Int
)

internal object PeerNetwork {
    fun localWifiIpv4(): String? = runCatching {
        val candidates = mutableListOf<Pair<Int, String>>()
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (iface in ifaces.toList()) {
            if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
            val name = iface.name.lowercase()
            for (addr in iface.inetAddresses.toList()) {
                val v4 = addr as? Inet4Address ?: continue
                if (v4.isLoopbackAddress || v4.isLinkLocalAddress) continue
                val ip = v4.hostAddress ?: continue
                val priority = when {
                    name.startsWith("wlan") || name.startsWith("ap") -> 0
                    ip.startsWith("192.168.") -> 1
                    ip.startsWith("10.") -> 2
                    ip.startsWith("172.") -> 3
                    else -> 4
                }
                candidates.add(priority to ip)
            }
        }
        candidates.minByOrNull { it.first }?.second
    }.getOrNull()

    fun registerNsd(
        context: Context,
        deviceName: String,
        port: Int
    ): (() -> Unit)? = runCatching {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
        val info = NsdServiceInfo().apply {
            serviceName = "SparkNote-${PeerTransfer.sanitizeDeviceName(deviceName).take(20)}"
            serviceType = PeerLimits.NSD_SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) = Unit
        }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        val stop: () -> Unit = { runCatching { nsd.unregisterService(listener) } }
        stop
    }.getOrNull()

    @Suppress("DEPRECATION")
    fun discoverNsd(
        context: Context,
        onFound: (DiscoveredPeer) -> Unit,
        onLost: (String) -> Unit
    ): (() -> Unit)? = runCatching {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) = Unit
            override fun onServiceFound(service: NsdServiceInfo?) {
                if (service == null) return
                runCatching {
                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                            val host = serviceInfo?.host?.hostAddress ?: return
                            val port = serviceInfo.port
                            if (port in 1..65535) {
                                onFound(DiscoveredPeer(serviceInfo.serviceName, host, port))
                            }
                        }
                    })
                }
            }
            override fun onServiceLost(service: NsdServiceInfo?) {
                service?.serviceName?.let(onLost)
            }
            override fun onDiscoveryStopped(serviceType: String?) = Unit
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
        }
        nsd.discoverServices(PeerLimits.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        val stop: () -> Unit = { runCatching { nsd.stopServiceDiscovery(listener) } }
        stop
    }.getOrNull()
}
