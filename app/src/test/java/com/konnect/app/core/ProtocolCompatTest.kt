package com.konnect.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolCompatTest {
    private fun roundTrip(p: Packet): Packet =
        decodePacket(KonnectJson.encodeToString(Packet.serializer(), p))!!

    @Test
    fun helloFromOlderKonnect_hasRevisionZero() {
        val json = """{"protocol":2,"deviceId":"x","name":"Old","kind":"PHONE","publicKey":"AA==","nonce":"AA=="}"""
        val hello = KonnectJson.decodeFromString(Hello.serializer(), json)
        assertEquals(0, hello.revision)
    }

    @Test
    fun unknownPacketTypes_areSkippedNotFatal() {
        assertNull(decodePacket("""{"t":"from_the_future","x":1}"""))
        assertNull(decodePacket("""{"t":"cmd","id":1,"action":"TELEPORT","value":null}"""))
        // Unknown fields on known packets are fine.
        val p = decodePacket("""{"t":"clip","text":"hi","time":5,"extra":true}""")
        assertEquals(Packet.Clipboard("hi", 5), p)
    }

    @Test
    fun revision3Packets_roundTrip_andAreGated() {
        val packets = listOf(
            Packet.NotificationAction("k", 1, "On my way"),
            Packet.SmsThreadsRequest(),
            Packet.SmsThreads(listOf(SmsThread(3, "+1555", "Sam", "hey", 10, unread = true))),
            Packet.SmsMessagesRequest(3),
            Packet.SmsMessages(3, listOf(Sms(1, 3, "+1555", "hey", 10, outgoing = false))),
            Packet.SmsSend(9, "+1555", "yo"),
            Packet.SmsSendResult(9, true),
            Packet.SmsReceived(Sms(2, 3, "+1555", "ok", 11, outgoing = true)),
            Packet.CallState(CallStateType.RINGING, "+1555", "Sam"),
            Packet.FileStart(1, "a.pdf", 10, "application/pdf"),
            Packet.FileChunk(1, 0, "AAAA"),
            Packet.FileEnd(1, "00"),
            Packet.FileCancel(1, "no"),
            Packet.NowPlaying(MediaInfo("Song", "Artist", durationMs = 1000, playing = true)),
            Packet.NowPlayingCleared,
            Packet.GalleryRequest(0, 10),
            Packet.GalleryPage(0, listOf(GalleryItem(1, "a.jpg", 1, 2, 3, 4, "AA==")), 1),
            Packet.GalleryFetch(listOf(1, 2)),
            Packet.Command(1, Action.MEDIA_SEEK, 30f),
            Packet.RemoteState(RemoteFeature.MESSAGES, false, "wait"),
        )
        for (p in packets) {
            assertEquals(p, roundTrip(p))
            assertEquals("$p should need revision 3", 3, p.minRevision())
        }
        // Old packets go to every peer.
        assertEquals(0, Packet.Clipboard("x", 1).minRevision())
        assertEquals(0, Packet.Command(1, Action.WIFI_SET, 1f).minRevision())
        assertEquals(0, Packet.RemoteState(RemoteFeature.SCREEN, true).minRevision())
        assertTrue(PROTOCOL_REVISION >= 3)
    }

    @Test
    fun notificationActions_areOptionalForOlderPeers() {
        val old = """{"t":"notif","notification":{"key":"k","packageName":"p","appName":"A","title":"T","text":"x","time":1}}"""
        val p = decodePacket(old) as Packet.NotificationPosted
        assertTrue(p.notification.actions.isEmpty())
    }
}
