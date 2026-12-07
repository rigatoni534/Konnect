package com.konnect.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.core.MediaInfo
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.NotifAction
import com.konnect.app.ui.components.NowPlayingCard
import com.konnect.app.ui.screens.NotificationsContent
import com.konnect.app.ui.theme.KonnectTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NowPlayingScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val info = MediaInfo(
        title = "Blinding Lights", artist = "The Weeknd", album = "After Hours", app = "Spotify",
        durationMs = 200_000, positionMs = 83_000, playing = true, canSeek = true,
    )

    private fun fakeArt(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 256f, 256f, 0xFFE91E63.toInt(), 0xFF3F51B5.toInt(), Shader.TileMode.CLAMP)
        }
        Canvas(b).drawRect(0f, 0f, 256f, 256f, paint)
        return b
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun card(info: MediaInfo, withArt: Boolean) = compose.setContent {
        KonnectTheme {
            Surface {
                Box(Modifier.padding(16.dp)) {
                    NowPlayingCard(
                        info = info, art = if (withArt) fakeArt().asImageBitmap() else null,
                        position = { it.positionMs }, onPlayPause = {}, onPrevious = {}, onNext = {}, onSeek = {},
                    )
                }
            }
        }
    }

    @Test @Config(qualifiers = "w411dp-h360dp-xxhdpi")
    fun cardWithArt() { card(info, true); shoot("10_now_playing_art") }

    @Test @Config(qualifiers = "w411dp-h360dp-xxhdpi")
    fun cardWithoutArtPaused() { card(info.copy(playing = false, canSeek = false), false); shoot("11_now_playing_noart_paused") }

    @Test
    fun notificationsWithActionsAndReply() {
        val items = listOf(
            MirroredNotification(
                "k1", "com.example.chat", "Messages", "Mom", "Dinner at 7?", 0,
                actions = listOf(NotifAction(0, "Reply", true), NotifAction(1, "Mark as read")),
            ),
            MirroredNotification(
                "k2", "com.example.mail", "Gmail", "Ms. Rivera", "Field trip forms are due Friday", 0,
                actions = listOf(NotifAction(0, "Archive"), NotifAction(1, "Reply", true)),
            ),
            MirroredNotification("k3", "com.example.cal", "Calendar", "Robotics club", "Starts in 15 minutes", 0),
        )
        compose.setContent {
            KonnectTheme {
                NotificationsContent(
                    items = items, peerName = "Pixel 9", showAccessCard = false, canAct = true,
                    replying = "k1", onReplyingChange = {}, onAction = { _, _, _ -> }, onDismiss = {},
                    onAllowAccess = {}, draft = "Sounds good, see you then",
                )
            }
        }
        shoot("12_notifications_reply")
    }
}
