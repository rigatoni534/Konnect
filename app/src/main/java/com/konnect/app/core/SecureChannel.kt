package com.konnect.app.core

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val MAX_FRAME = 4 * 1024 * 1024

fun ByteArray.b64(): String = java.util.Base64.getEncoder().encodeToString(this)
fun String.unb64(): ByteArray = java.util.Base64.getDecoder().decode(this)

object Crypto {
    private val random = SecureRandom()

    fun randomBytes(n: Int) = ByteArray(n).also(random::nextBytes)

    fun hmac(key: ByteArray, vararg data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        data.forEach(mac::update)
        return mac.doFinal()
    }

    /** RFC 5869 HKDF-SHA256. */
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: String, length: Int = 32): ByteArray {
        val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, ikm) // RFC 5869: empty salt = HashLen zeros
        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            t = hmac(prk, t, info.toByteArray(), byteArrayOf(counter.toByte()))
            val n = minOf(t.size, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n
            counter++
        }
        return out
    }

    fun sha256(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach(md::update)
        return md.digest()
    }
}

/** Result of a completed handshake. */
class Handshake(
    val peer: Hello,
    /** Non-null while the devices still need to confirm a new pairing. */
    val verificationCode: String?,
    /** Long-term key to store once both users accept the pairing. */
    val newLongTermKey: ByteArray?,
)

/**
 * Wraps a raw byte stream (TCP socket or Bluetooth RFCOMM) with:
 *  - an unauthenticated ECDH (P-256) key exchange,
 *  - either authentication via a stored long-term pairing key, or a 6-digit code that both
 *    users compare on screen (like Bluetooth numeric comparison) to defeat a man in the middle,
 *  - AES-256-GCM framing with direction-specific keys and counter nonces (no replay/reflection).
 */
class SecureChannel(
    input: InputStream,
    output: OutputStream,
    private val closeable: Closeable,
) : Closeable {
    private val input = DataInputStream(input.buffered())
    private val output = DataOutputStream(output.buffered())

    private lateinit var sendKey: SecretKeySpec
    private lateinit var recvKey: SecretKeySpec
    private var sendCounter = 0L
    private var recvCounter = 0L
    private val writeLock = Any()

    /**
     * @param lookupKey returns the stored long-term key for a peer device id, or null.
     */
    fun handshake(self: SelfIdentity, lookupKey: (String) -> ByteArray?): Handshake {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val myNonce = Crypto.randomBytes(16)
        val hello = Hello(
            deviceId = self.deviceId,
            name = self.name,
            kind = self.kind,
            publicKey = kp.public.encoded.b64(),
            nonce = myNonce.b64(),
            revision = PROTOCOL_REVISION,
        )
        writeRaw(KonnectJson.encodeToString(Hello.serializer(), hello).toByteArray())
        val peer = KonnectJson.decodeFromString(Hello.serializer(), String(readRaw()))
        if (peer.protocol != PROTOCOL_VERSION) {
            throw IOException(
                if (peer.protocol < PROTOCOL_VERSION) "Update Konnect on ${peer.name} to connect"
                else "Update Konnect on this device to connect to ${peer.name}"
            )
        }
        if (peer.deviceId == self.deviceId) throw IOException("Can't connect to yourself")

        val peerPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peer.publicKey.unb64()))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(kp.private)
        ka.doPhase(peerPub, true)
        val shared = ka.generateSecret()

        // Canonical ordering so both sides derive identical values.
        val iAmA = self.deviceId < peer.deviceId
        val (a, b) = if (iAmA) hello to peer else peer to hello
        val transcript = Crypto.sha256(
            a.publicKey.unb64(), b.publicKey.unb64(), a.nonce.unb64(), b.nonce.unb64(),
            a.deviceId.toByteArray(), b.deviceId.toByteArray(),
        )

        // Tell each other whether we already trust one another.
        val stored = lookupKey(peer.deviceId)
        writeRaw(byteArrayOf(if (stored != null) 1 else 0))
        val peerHasKey = readRaw().firstOrNull() == 1.toByte()
        val paired = stored != null && peerHasKey

        val ikm = if (paired) shared + stored!! else shared
        val aToB = Crypto.hkdf(ikm, transcript, "konnect a->b")
        val bToA = Crypto.hkdf(ikm, transcript, "konnect b->a")
        sendKey = SecretKeySpec(if (iAmA) aToB else bToA, "AES")
        recvKey = SecretKeySpec(if (iAmA) bToA else aToB, "AES")

        return if (paired) {
            Handshake(peer, null, null)
        } else {
            val codeBytes = Crypto.hmac(shared, transcript, "konnect code".toByteArray())
            val code = (ByteBuffer.wrap(codeBytes).int.toLong() and 0xffffffffL) % 1_000_000
            Handshake(
                peer = peer,
                verificationCode = "%06d".format(code),
                newLongTermKey = Crypto.hkdf(shared, transcript, "konnect long-term"),
            )
        }
    }

    fun send(packet: Packet) {
        val plain = KonnectJson.encodeToString(Packet.serializer(), packet).toByteArray()
        synchronized(writeLock) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, sendKey, GCMParameterSpec(128, nonce(sendCounter++)))
            writeRaw(cipher.doFinal(plain))
        }
    }

    /**
     * Blocks until the next packet arrives. Throws on tampering, wrong key or disconnect. Returns
     * null for a packet this version doesn't understand (sent by a newer Konnect), so the link
     * stays up.
     */
    fun receive(): Packet? {
        val data = readRaw()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, recvKey, GCMParameterSpec(128, nonce(recvCounter++)))
        val plain = try {
            cipher.doFinal(data)
        } catch (e: Exception) {
            throw KeyMismatchException()
        }
        return decodePacket(String(plain))
    }

    private fun nonce(counter: Long) = ByteBuffer.allocate(12).putInt(0).putLong(counter).array()

    private fun writeRaw(bytes: ByteArray) {
        synchronized(writeLock) {
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    private fun readRaw(): ByteArray {
        val len = input.readInt()
        if (len !in 0..MAX_FRAME) throw IOException("Bad frame size $len")
        return ByteArray(len).also(input::readFully)
    }

    override fun close() {
        runCatching { closeable.close() }
    }
}

class KeyMismatchException : IOException("Security keys don't match. Forget the device and pair again.")

data class SelfIdentity(val deviceId: String, val name: String, val kind: DeviceKind)
