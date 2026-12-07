package com.konnect.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.NotifAction
import com.konnect.app.ui.screens.NotificationsContent
import com.konnect.app.ui.theme.KonnectTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Grouped, dark and empty notification states. Output: app/build/outputs/roborazzi/ */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NotificationsPolishScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val now = 1_765_000_000_000L
    private val items = listOf(
        MirroredNotification(
            "k1", "com.example.chat", "Messages", "Mom", "Dinner at 7?", now - 120_000,
            actions = listOf(NotifAction(0, "Reply", true), NotifAction(1, "Mark as read")),
        ),
        MirroredNotification("k2", "com.example.chat", "Messages", "Alex Rivera", "Sounds good, see you then", now - 900_000),
        MirroredNotification("k3", "com.example.chat", "Messages", "Group: Robotics", "Bring the soldering iron", now - 3_600_000),
        MirroredNotification(
            "k4", "com.example.mail", "Gmail", "Ms. Rivera", "Field trip forms are due Friday", now - 7_200_000,
            actions = listOf(NotifAction(0, "Archive"), NotifAction(1, "Reply", true)),
        ),
        MirroredNotification("k5", "com.example.cal", "Calendar", "Robotics club", "Starts in 15 minutes", now - 86_400_000),
    )

    private fun shoot(
        name: String,
        list: List<MirroredNotification> = items,
        replying: String? = null,
        access: Boolean = false,
        collapsed: Set<String> = emptySet(),
    ) {
        compose.setContent {
            KonnectTheme {
                NotificationsContent(
                    items = list, peerName = "Pixel 9", showAccessCard = access, canAct = true,
                    replying = replying, onReplyingChange = {}, onAction = { _, _, _ -> }, onDismiss = {},
                    onAllowAccess = {}, draft = "On my way!", collapsedApps = collapsed, now = now,
                )
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun grouped() = shoot("20_notifications_grouped", replying = "k1")

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun groupedDark() = shoot("21_notifications_grouped_dark", replying = "k4", access = true)

    @Test fun collapsed() = shoot("22_notifications_collapsed", collapsed = setOf("com.example.chat"))

    @Test fun empty() = shoot("23_notifications_empty", list = emptyList())
}
