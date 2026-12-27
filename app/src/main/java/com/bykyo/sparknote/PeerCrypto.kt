package com.bykyo.sparknote

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Date
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLException
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

internal data class PeerIdentity(
    val alias: String,
    val privateKey: PrivateKey,
    val chain: Array<X509Certificate>,
    val fingerprintHex: String
) {
    val peerId: String get() = fingerprintHex.take(16)
    val shortFingerprint: String get() = formatShortFingerprint(fingerprintHex)
}

internal object PeerCrypto {
    private const val KEYSTORE_TYPE = "AndroidKeyStore"
    private const val KEY_ALIAS = "sparknote_peer_tls_v1"
    private val secureRandom = SecureRandom()

    @Synchronized
    fun ensureIdentity(): PeerIdentity {
        val ks = KeyStore.getInstance(KEYSTORE_TYPE).apply { load(null) }
        val existingKey = runCatching { ks.getKey(KEY_ALIAS, null) as? PrivateKey }.getOrNull()
        val existingChain = runCatching { ks.getCertificateChain(KEY_ALIAS) }.getOrNull()
            ?.filterIsInstance<X509Certificate>()
            ?.toTypedArray()

        val validExisting = existingKey != null && !existingChain.isNullOrEmpty() &&
            runCatching { existingChain[0].checkValidity(); true }.getOrDefault(false)

        if (!validExisting) {
            if (ks.containsAlias(KEY_ALIAS)) {
                runCatching { ks.deleteEntry(KEY_ALIAS) }
            }
            val now = System.currentTimeMillis()
            val notBefore = Date(now - 86_400_000L)
            val notAfter = Date(now + 3L * 365L * 86_400_000L)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(
                    KeyProperties.DIGEST_NONE,
                    KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384,
                    KeyProperties.DIGEST_SHA512
                )
                .setCertificateSubject(X500Principal("CN=SparkNote-Peer"))
                .setCertificateSerialNumber(BigInteger(63, secureRandom).abs().add(BigInteger.ONE))
                .setCertificateNotBefore(notBefore)
                .setCertificateNotAfter(notAfter)
                .build()
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_TYPE)
            kpg.initialize(spec)
            kpg.generateKeyPair()
        }

        val key = ks.getKey(KEY_ALIAS, null) as PrivateKey
        val chain = ks.getCertificateChain(KEY_ALIAS)
            .filterIsInstance<X509Certificate>()
            .toTypedArray()
        require(chain.isNotEmpty()) { "Missing peer TLS certificate chain" }
        val fp = certFingerprintHex(chain[0])
        return PeerIdentity(KEY_ALIAS, key, chain, fp)
    }

    fun certFingerprintHex(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.toHexLower()
    }

    fun createSslContext(
        identity: PeerIdentity,
        expectedPeerFingerprintHex: String? = null
    ): SSLContext {
        val keyManager = object : X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> =
                arrayOf(identity.alias)

            override fun chooseClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out Principal>?,
                socket: Socket?
            ): String = identity.alias

            override fun chooseEngineClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out Principal>?,
                engine: SSLEngine?
            ): String = identity.alias

            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> =
                arrayOf(identity.alias)

            override fun chooseServerAlias(
                keyType: String?,
                issuers: Array<out Principal>?,
                socket: Socket?
            ): String = identity.alias

            override fun chooseEngineServerAlias(
                keyType: String?,
                issuers: Array<out Principal>?,
                engine: SSLEngine?
            ): String = identity.alias

            override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
                if (alias == identity.alias) identity.chain else null

            override fun getPrivateKey(alias: String?): PrivateKey? =
                if (alias == identity.alias) identity.privateKey else null
        }

        val normalizedExpected = expectedPeerFingerprintHex?.trim()?.lowercase()?.ifEmpty { null }
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                verifyPeerChain(chain, normalizedExpected)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                verifyPeerChain(chain, normalizedExpected)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        return SSLContext.getInstance("TLS").apply {
            init(arrayOf(keyManager), arrayOf(trustManager), secureRandom)
        }
    }

    private fun verifyPeerChain(chain: Array<out X509Certificate>?, expectedFp: String?) {
        if (chain.isNullOrEmpty()) throw CertificateException("Peer presented no certificate")
        val leaf = chain[0]
        leaf.checkValidity()
        if (expectedFp != null) {
            val actual = certFingerprintHex(leaf)
            if (!constantTimeEquals(actual.toByteArray(), expectedFp.toByteArray())) {
                throw CertificateException("TLS certificate fingerprint mismatch")
            }
        }
    }

    fun preferredProtocols(supported: Array<String>): Array<String> {
        val wanted = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
        return if (wanted.isNotEmpty()) wanted.toTypedArray() else supported
    }

    fun generatePairingCode(): String = "%06d".format(secureRandom.nextInt(1_000_000))

    fun generateNonce(): ByteArray = ByteArray(16).also { secureRandom.nextBytes(it) }

    fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decodeBase64(text: String): ByteArray = Base64.getDecoder().decode(text)

    fun computeAuthProof(
        pairingCode: String,
        senderFpHex: String,
        receiverFpHex: String,
        senderNonce: ByteArray,
        receiverNonce: ByteArray,
        roleTag: String
    ): ByteArray {
        val keyMaterial = MessageDigest.getInstance("SHA-256")
            .digest("sparknote-pair-v1:${pairingCode.trim()}".toByteArray(Charsets.UTF_8))
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyMaterial, "HmacSHA256"))
        val ordered = listOf(senderFpHex.lowercase(), receiverFpHex.lowercase()).sorted()
        mac.update(ordered[0].toByteArray(Charsets.UTF_8))
        mac.update(0)
        mac.update(ordered[1].toByteArray(Charsets.UTF_8))
        mac.update(0)
        mac.update(senderNonce)
        mac.update(receiverNonce)
        mac.update(roleTag.toByteArray(Charsets.UTF_8))
        return mac.doFinal()
    }

    fun deriveSasCode(
        senderFpHex: String,
        receiverFpHex: String,
        senderNonce: ByteArray,
        receiverNonce: ByteArray
    ): String {
        val md = MessageDigest.getInstance("SHA-256")
        val ordered = listOf(senderFpHex.lowercase(), receiverFpHex.lowercase()).sorted()
        md.update("sparknote-sas-v1:".toByteArray(Charsets.UTF_8))
        md.update(ordered[0].toByteArray(Charsets.UTF_8))
        md.update(ordered[1].toByteArray(Charsets.UTF_8))
        md.update(senderNonce)
        md.update(receiverNonce)
        val digest = md.digest()
        val num = ((digest[0].toInt() and 0x7F) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        val six = "%06d".format(num % 1_000_000)
        return "${six.substring(0, 3)}-${six.substring(3, 6)}"
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)
}

internal fun ByteArray.toHexLower(): String = joinToString("") { "%02x".format(it) }

internal fun formatShortFingerprint(hex: String): String {
    val clean = hex.uppercase().take(16)
    return clean.chunked(4).joinToString("-")
}

internal data class PeerPairingUri(
    val host: String,
    val port: Int,
    val code: String,
    val fingerprintHex: String,
    val deviceName: String
) {
    fun encode(): String = Uri.Builder()
        .scheme("https")
        .authority("bykyo.github.io")
        .appendPath("SparkNote")
        .appendPath("peer")
        .appendQueryParameter("v", "1")
        .appendQueryParameter("h", host)
        .appendQueryParameter("p", port.toString())
        .appendQueryParameter("c", code)
        .appendQueryParameter("f", fingerprintHex)
        .appendQueryParameter("d", deviceName.take(40))
        .build()
        .toString()

    companion object {
        fun parse(raw: String): PeerPairingUri? {
            val trimmed = raw.trim()
            val validPrefix = trimmed.startsWith("sparknote://peer") ||
                trimmed.startsWith("https://bykyo.github.io/SparkNote/peer") ||
                trimmed.startsWith("http://bykyo.github.io/SparkNote/peer")
            if (!validPrefix) return null
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
            val host = uri.getQueryParameter("h")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val port = uri.getQueryParameter("p")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val code = uri.getQueryParameter("c")?.trim()?.takeIf { it.length == 6 && it.all(Char::isDigit) } ?: return null
            val fp = uri.getQueryParameter("f")?.trim()?.lowercase()
                ?.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } } ?: return null
            val device = uri.getQueryParameter("d")?.trim().orEmpty()
            return PeerPairingUri(host, port, code, fp, device)
        }
    }
}

internal object PeerQr {
    fun generateBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
            }
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }.getOrNull()
}

/**
 * Standard-library SSLEngine TLS wrapper over any raw InputStream/OutputStream
 * (used to run full mutual-TLS 1.2/1.3 over Bluetooth RFCOMM sockets without plaintext).
 */
internal class PeerTlsStream(
    private val rawIn: InputStream,
    private val rawOut: OutputStream,
    private val engine: SSLEngine
) : Closeable {
    private var netIn = ByteBuffer.allocate(engine.session.packetBufferSize.coerceAtLeast(32_768))
    private var netOut = ByteBuffer.allocate(engine.session.packetBufferSize.coerceAtLeast(32_768))
    private var appIn = ByteBuffer.allocate(engine.session.applicationBufferSize.coerceAtLeast(32_768))
    private val pendingRead = ByteArrayOutputStream()
    private var pendingOffset = 0
    private var pendingBytes = ByteArray(0)
    @Volatile
    private var closed = false

    val peerCertificate: X509Certificate
        get() = engine.session.peerCertificates.firstOrNull() as? X509Certificate
            ?: throw SSLException("Missing peer certificate after TLS handshake")

    fun handshake() {
        engine.beginHandshake()
        val empty = ByteBuffer.allocate(0)
        var status = engine.handshakeStatus
        while (status != SSLEngineResult.HandshakeStatus.FINISHED &&
            status != SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING
        ) {
            when (status) {
                SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                    var task = engine.delegatedTask
                    while (task != null) {
                        task.run()
                        task = engine.delegatedTask
                    }
                    status = engine.handshakeStatus
                }
                SSLEngineResult.HandshakeStatus.NEED_WRAP -> {
                    netOut.clear()
                    val res = engine.wrap(empty, netOut)
                    when (res.status) {
                        SSLEngineResult.Status.OK -> {
                            netOut.flip()
                            flushNetOut()
                        }
                        SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                            netOut = ByteBuffer.allocate(engine.session.packetBufferSize.coerceAtLeast(netOut.capacity() * 2))
                        }
                        SSLEngineResult.Status.CLOSED -> throw SSLException("TLS closed during wrap handshake")
                        else -> Unit
                    }
                    status = res.handshakeStatus
                }
                SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> {
                    netIn.flip()
                    val res = engine.unwrap(netIn, appIn)
                    netIn.compact()
                    when (res.status) {
                        SSLEngineResult.Status.OK -> {
                            drainAppIn()
                        }
                        SSLEngineResult.Status.BUFFER_UNDERFLOW -> {
                            readMoreNetIn()
                        }
                        SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                            appIn = ByteBuffer.allocate(engine.session.applicationBufferSize.coerceAtLeast(appIn.capacity() * 2))
                        }
                        SSLEngineResult.Status.CLOSED -> throw SSLException("TLS closed during unwrap handshake")
                    }
                    status = res.handshakeStatus
                }
                else -> break
            }
        }
    }

    val inputStream: InputStream = object : InputStream() {
        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n < 0) -1 else single[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pendingOffset >= pendingBytes.size) {
                if (closed) return -1
                if (!fillDecrypted()) return -1
            }
            val avail = minOf(len, pendingBytes.size - pendingOffset)
            System.arraycopy(pendingBytes, pendingOffset, b, off, avail)
            pendingOffset += avail
            return avail
        }
    }

    val outputStream: OutputStream = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (closed) throw IOException("TLS stream closed")
            val src = ByteBuffer.wrap(b, off, len)
            while (src.hasRemaining()) {
                netOut.clear()
                val res = engine.wrap(src, netOut)
                when (res.status) {
                    SSLEngineResult.Status.OK -> {
                        netOut.flip()
                        flushNetOut()
                    }
                    SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                        netOut = ByteBuffer.allocate(engine.session.packetBufferSize.coerceAtLeast(netOut.capacity() * 2))
                    }
                    SSLEngineResult.Status.CLOSED -> throw IOException("TLS stream closed")
                    else -> throw IOException("Unexpected TLS wrap status: ${res.status}")
                }
            }
        }

        override fun flush() {
            rawOut.flush()
        }
    }

    private fun fillDecrypted(): Boolean {
        if (pendingRead.size() > 0) {
            pendingBytes = pendingRead.toByteArray()
            pendingRead.reset()
            pendingOffset = 0
            return true
        }
        while (true) {
            netIn.flip()
            val res = engine.unwrap(netIn, appIn)
            netIn.compact()
            when (res.status) {
                SSLEngineResult.Status.OK -> {
                    drainAppIn()
                    if (pendingRead.size() > 0) {
                        pendingBytes = pendingRead.toByteArray()
                        pendingRead.reset()
                        pendingOffset = 0
                        return true
                    }
                }
                SSLEngineResult.Status.BUFFER_UNDERFLOW -> {
                    val got = readMoreNetInOrEof()
                    if (!got) return false
                }
                SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                    appIn = ByteBuffer.allocate(engine.session.applicationBufferSize.coerceAtLeast(appIn.capacity() * 2))
                }
                SSLEngineResult.Status.CLOSED -> {
                    drainAppIn()
                    if (pendingRead.size() > 0) {
                        pendingBytes = pendingRead.toByteArray()
                        pendingRead.reset()
                        pendingOffset = 0
                        return true
                    }
                    return false
                }
            }
        }
    }

    private fun drainAppIn() {
        appIn.flip()
        if (appIn.hasRemaining()) {
            val chunk = ByteArray(appIn.remaining())
            appIn.get(chunk)
            pendingRead.write(chunk)
        }
        appIn.clear()
    }

    private fun readMoreNetIn() {
        if (!readMoreNetInOrEof()) throw EOFException("Unexpected EOF during TLS handshake")
    }

    private fun readMoreNetInOrEof(): Boolean {
        if (!netIn.hasRemaining()) {
            val bigger = ByteBuffer.allocate(netIn.capacity() * 2)
            netIn.flip()
            bigger.put(netIn)
            netIn = bigger
        }
        val tmp = ByteArray(netIn.remaining().coerceAtMost(16_384))
        val read = rawIn.read(tmp)
        if (read < 0) return false
        netIn.put(tmp, 0, read)
        return true
    }

    private fun flushNetOut() {
        if (!netOut.hasRemaining()) return
        val bytes = ByteArray(netOut.remaining())
        netOut.get(bytes)
        rawOut.write(bytes)
        rawOut.flush()
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { engine.closeOutbound() }
        runCatching { rawIn.close() }
        runCatching { rawOut.close() }
    }
}
