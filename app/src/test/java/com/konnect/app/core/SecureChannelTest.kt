package com.konnect.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SecureChannelTest {
    private val phone = SelfIdentity("aaaa-phone", "Pixel", DeviceKind.PHONE)
    private val chromebook = SelfIdentity("bbbb-cb", "Chromebook", DeviceKind.CHROMEBOOK)

    /** Two channels connected over a real localhost TCP connection. */
    private fun pipePair(): Pair<SecureChannel, SecureChannel> {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val client = Socket(InetAddress.getLoopbackAddress(), server.localPort)
            val accepted = server.accept()
            return SecureChannel(client.getInputStream(), client.getOutputStream(), client) to
                SecureChannel(accepted.getInputStream(), accepted.getOutputStream(), accepted)
        }
    }

    private fun <T> both(fa: () -> T, fb: () -> T): Pair<T, T> {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val x = pool.submit(Callable { fa() })
            val y = pool.submit(Callable { fb() })
            return x.get(10, TimeUnit.SECONDS) to y.get(10, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun newPairing_bothSidesShowSameCode_andDeriveSameKey() {
        val (a, b) = pipePair()
        val (ha, hb) = both({ a.handshake(phone) { null } }, { b.handshake(chromebook) { null } })
        assertNotNull(ha.verificationCode)
        assertEquals(6, ha.verificationCode!!.length)
        assertEquals(ha.verificationCode, hb.verificationCode)
        assertArrayEquals(ha.newLongTermKey, hb.newLongTermKey)
        assertEquals("Chromebook", ha.peer.name)
        assertEquals(DeviceKind.PHONE, hb.peer.kind)

        a.send(Packet.Clipboard("hello from phone", 1))
        val got = b.receive() as Packet.Clipboard
        assertEquals("hello from phone", got.text)
        b.send(Packet.Command(7, Action.WIFI_SET, 0f))
        val cmd = a.receive() as Packet.Command
        assertEquals(Action.WIFI_SET, cmd.action)
        assertEquals(0f, cmd.value)
    }

    @Test
    fun pairedDevices_reconnectWithoutCode() {
        val key = Crypto.randomBytes(32)
        val (a, b) = pipePair()
        val (ha, hb) = both(
            { a.handshake(phone) { if (it == chromebook.deviceId) key else null } },
            { b.handshake(chromebook) { if (it == phone.deviceId) key else null } },
        )
        assertNull(ha.verificationCode)
        assertNull(hb.verificationCode)
        val status = DeviceStatus(name = "Pixel", batteryPercent = 81, charging = true)
        a.send(Packet.Status(status))
        assertEquals(status, (b.receive() as Packet.Status).status)
    }

    @Test
    fun wrongStoredKey_isRejected() {
        val (a, b) = pipePair()
        both(
            { a.handshake(phone) { Crypto.randomBytes(32) } },
            { b.handshake(chromebook) { Crypto.randomBytes(32) } },
        )
        a.send(Packet.Ping(1))
        try {
            b.receive()
            fail("Expected a key mismatch")
        } catch (e: KeyMismatchException) {
            assertTrue(e.message!!.contains("pair again"))
        }
    }

    @Test
    fun onlyOneSideRemembers_fallsBackToPairing() {
        val (a, b) = pipePair()
        val (ha, hb) = both({ a.handshake(phone) { Crypto.randomBytes(32) } }, { b.handshake(chromebook) { null } })
        assertNotNull(ha.verificationCode)
        assertEquals(ha.verificationCode, hb.verificationCode)
    }

    @Test
    fun hkdf_matchesRfc5869TestCase3() {
        // RFC 5869 A.3: SHA-256, zero-length salt and info.
        val okm = Crypto.hkdf(ByteArray(22) { 0x0b }, ByteArray(0), "", 42)
        val expected = "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8"
        assertEquals(expected, okm.joinToString("") { "%02x".format(it) })
    }
}
