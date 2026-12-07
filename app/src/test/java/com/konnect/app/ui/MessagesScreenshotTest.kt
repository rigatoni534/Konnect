package com.konnect.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.core.Sms
import com.konnect.app.core.SmsThread
import com.konnect.app.telephony.SendInfo
import com.konnect.app.telephony.SendState
import com.konnect.app.ui.screens.messages.Blocker
import com.konnect.app.ui.screens.messages.MessagesActions
import com.konnect.app.ui.screens.messages.MessagesContent
import com.konnect.app.ui.screens.messages.MessagesUi
import com.konnect.app.ui.theme.KonnectTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime

/** Renders the Messages screen from fake state. Output: app/build/outputs/roborazzi/ */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MessagesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val zone = ZoneId.systemDefault()
    private val now = ZonedDateTime.now(zone).withHour(14).withMinute(30).toInstant().toEpochMilli()
    private fun ago(hours: Double) = now - (hours * 3_600_000).toLong()

    private val threads = listOf(
        SmsThread(1, "+15550101111", "Mom", "Dinner at 7? I'm making lasagna", ago(0.2), true),
        SmsThread(2, "+15550102222", "Alex Rivera", "Sounds good, see you then", ago(3.0), false),
        SmsThread(3, "+15550103333", "", "Your code is 482913", ago(26.0), true),
        SmsThread(4, "+15550104444", "Dr. Patel's office", "Reminder: appointment tomorrow at 9:15", ago(60.0), false),
        SmsThread(5, "Bank", "", "Your statement is ready to view", ago(24.0 * 9), false),
    )

    private fun sms(id: Long, date: Long, out: Boolean, body: String) =
        Sms(id, 1, "+15550101111", body, date, out, name = "Mom")

    private val conversation = listOf(
        sms(1, ago(27.0), false, "Are you coming to dinner on Sunday?"),
        sms(2, ago(26.98), false, "I'm making lasagna"),
        sms(3, ago(26.5), true, "Yes! What time?"),
        sms(4, ago(26.48), true, "Can I bring anything?"),
        sms(5, ago(26.0), false, "Just yourself. Seven o'clock works for everybody."),
        sms(6, ago(1.0), true, "Running a little late, start without me"),
        sms(7, ago(0.5), false, "No worries, we'll save you a plate"),
        sms(-1001, ago(0.0), true, "Thanks, leaving now!"),
    )

    private val ui = MessagesUi(
        peerName = "Pixel 9",
        threads = threads,
        messages = mapOf(1L to conversation),
        sending = mapOf(1001L to SendInfo(SendState.SENDING)),
        now = now,
    )

    private fun shoot(name: String, selected: Long? = null, state: MessagesUi = ui) {
        compose.setContent {
            KonnectTheme { MessagesContent(state, MessagesActions(), initialSelected = selected) }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun threadList() = shoot("10_messages_threads")

    @Test
    fun conversation() = shoot("11_messages_conversation", selected = 1)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    fun twoPane() = shoot("12_messages_two_pane", selected = 1)

    @Test
    fun waitingForPermission() = shoot(
        "13_messages_waiting",
        state = ui.copy(
            threads = emptyList(),
            blocker = Blocker("Waiting for permission", "Waiting for permission. Tap Allow on Pixel 9, then try again.", true),
        ),
    )

    @Test
    fun loading() = shoot("14_messages_loading", state = ui.copy(threads = emptyList(), loadingList = true))

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun threadListDark() = shoot("15_messages_threads_dark")

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun conversationDark() = shoot("16_messages_conversation_dark", selected = 1)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    fun twoPanePickAConversation() = shoot("17_messages_two_pane_empty")

    @Test
    fun notConnected() = shoot(
        "18_messages_not_connected",
        state = ui.copy(threads = emptyList(), blocker = Blocker("Not connected", "Connect to your phone to read and send texts.", false)),
    )
}
