package com.konnect.app.telephony

import androidx.test.core.app.ApplicationProvider
import com.konnect.app.core.Packet
import com.konnect.app.core.Sms
import com.konnect.app.core.SmsThread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmsViewerTest {
    private val sent = mutableListOf<Packet>()
    private var now = 10_000L
    private lateinit var viewer: SmsViewer

    @Before
    fun setUp() {
        viewer = SmsViewer(ApplicationProvider.getApplicationContext(), { sent += it }, { now })
    }

    private fun sms(id: Long, thread: Long, body: String, date: Long, outgoing: Boolean = false, address: String = "+15550101111") =
        Sms(id, thread, address, body, date, outgoing, read = outgoing)

    private fun threads(vararg t: SmsThread) = viewer.onPacket(Packet.SmsThreads(t.toList()), "Pixel")

    @Test
    fun incomingMessage_movesThreadToTop_andCountsUnread() {
        threads(
            SmsThread(1, "+15550101111", "Alex", "hi", 100, false),
            SmsThread(2, "+15550102222", "Sam", "yo", 200, false),
        )
        assertEquals(listOf(2L, 1L), viewer.threads.value.map { it.threadId })
        assertEquals(0, viewer.unread.value)

        viewer.onPacket(Packet.SmsReceived(sms(9, 1, "new!", 300)), "Pixel")
        val top = viewer.threads.value.first()
        assertEquals(1L, top.threadId)
        assertEquals("new!", top.snippet)
        assertEquals("Alex", top.name)
        assertTrue(top.unread)
        assertEquals(1, viewer.unread.value)
    }

    @Test
    fun message_inOpenThread_isNotUnread() {
        threads(SmsThread(1, "+15550101111", "Alex", "hi", 100, true))
        assertEquals(1, viewer.unread.value)
        viewer.openThread(1)
        assertEquals(0, viewer.unread.value)
        assertTrue(sent.last() is Packet.SmsMessagesRequest)

        viewer.onPacket(Packet.SmsMessages(1, listOf(sms(1, 1, "hi", 100))), "Pixel")
        viewer.onPacket(Packet.SmsReceived(sms(2, 1, "again", 200)), "Pixel")
        assertEquals(0, viewer.unread.value)
        assertEquals(listOf("hi", "again"), viewer.messages.value[1]!!.map { it.body })
    }

    @Test
    fun threadsRefresh_keepsLocallyReadState() {
        threads(SmsThread(1, "+15550101111", "Alex", "hi", 100, true))
        viewer.openThread(1)
        viewer.closeThread()
        threads(SmsThread(1, "+15550101111", "Alex", "hi", 100, true))
        assertEquals(0, viewer.unread.value)
        threads(SmsThread(1, "+15550101111", "Alex", "newer", 150, true))
        assertEquals(1, viewer.unread.value)
    }

    @Test
    fun send_isOptimistic_thenConfirmedAndReplacedByTheRealMessage() {
        threads(SmsThread(1, "+15550101111", "Alex", "hi", 100, false))
        viewer.openThread(1)
        viewer.onPacket(Packet.SmsMessages(1, listOf(sms(1, 1, "hi", 100))), "Pixel")

        assertEquals(1L, viewer.send("+15550101111", "  on my way "))
        val send = sent.last() as Packet.SmsSend
        assertEquals("on my way", send.body)
        val bubble = viewer.messages.value[1]!!.last()
        assertTrue(bubble.id < 0 && bubble.outgoing)
        assertEquals(SendState.SENDING, viewer.sending.value[send.id]?.state)

        viewer.onPacket(Packet.SmsSendResult(send.id, true), "Pixel")
        assertEquals(SendState.SENT, viewer.sending.value[send.id]?.state)

        viewer.onPacket(Packet.SmsReceived(sms(7, 1, "on my way", now + 500, outgoing = true)), "Pixel")
        val list = viewer.messages.value[1]!!
        assertEquals(listOf(1L, 7L), list.map { it.id })
        assertTrue(viewer.sending.value.isEmpty())
        assertEquals("on my way", viewer.threads.value.first().snippet)
    }

    @Test
    fun failedSend_isMarkedFailed_andCanBeRetried() {
        threads(SmsThread(1, "+15550101111", "Alex", "hi", 100, false))
        viewer.openThread(1)
        viewer.send("+15550101111", "x")
        val id = (sent.last() as Packet.SmsSend).id
        viewer.onPacket(Packet.SmsSendResult(id, false, "No mobile service"), "Pixel")
        assertEquals(SendInfo(SendState.FAILED, "No mobile service"), viewer.sending.value[id])
        viewer.retry(id)
        assertEquals(SendState.SENDING, viewer.sending.value[id]?.state)
    }

    @Test
    fun newConversation_isReusedForKnownNumbers_andMergedWhenThePhoneKnowsIt() {
        threads(SmsThread(1, "+1 (555) 010-1111", "Alex", "hi", 100, false))
        assertEquals(1L, viewer.newConversation("5550101111"))

        val local = viewer.newConversation("5550109999")
        assertTrue(local < 0)
        viewer.send("5550109999", "hello you")
        assertEquals(local, viewer.threads.value.first().threadId)

        // The phone now has a real thread for that number.
        viewer.onPacket(Packet.SmsReceived(sms(20, 77, "hello you", now + 100, outgoing = true, address = "+15550109999")), "Pixel")
        assertFalse(viewer.threads.value.any { it.threadId == local })
        assertEquals(77L, viewer.threads.value.first().threadId)
    }

    @Test
    fun disconnect_clearsEverything() {
        threads(SmsThread(1, "+15550101111", "Alex", "hi", 100, true))
        viewer.onDisconnected()
        assertTrue(viewer.threads.value.isEmpty())
        assertEquals(0, viewer.unread.value)
        assertFalse(viewer.loaded.value)
    }
}
