package com.konnect.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.core.GalleryItem
import com.konnect.app.core.b64
import com.konnect.app.transfer.Transfer
import com.konnect.app.transfer.TransferDirection
import com.konnect.app.transfer.TransferState
import com.konnect.app.ui.components.TransfersCardContent
import com.konnect.app.ui.screens.PhotosContent
import com.konnect.app.ui.screens.PhotosStatus
import com.konnect.app.ui.theme.KonnectTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** Renders the file-transfer card and photo gallery. Output: app/build/outputs/roborazzi/ */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FilesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun swatch(color: Int, label: String): String {
        val bmp = Bitmap.createBitmap(200, 150, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(color)
        val p = Paint().apply { this.color = Color.argb(90, 255, 255, 255); isAntiAlias = true }
        c.drawCircle(60f, 50f, 30f, p)
        c.drawRect(90f, 80f, 180f, 140f, p)
        p.color = Color.WHITE; p.textSize = 22f
        c.drawText(label, 12f, 140f, p)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return out.toByteArray().b64()
    }

    private val colors = listOf(0xFF3F51B5, 0xFF2E7D32, 0xFFC62828, 0xFFEF6C00, 0xFF6A1B9A, 0xFF00838F, 0xFF4E342E, 0xFF558B2F, 0xFFAD1457, 0xFF283593, 0xFF00695C, 0xFFF9A825)
    private val photos by lazy {
        colors.mapIndexed { i, c ->
            GalleryItem(
                id = 100L + i, name = "IMG_${2040 + i}.jpg", date = 1_765_000_000_000L - (i / 4) * 86_400_000L,
                width = 4000, height = 3000, size = 3_200_000L + i * 10_000, thumb = swatch(c.toInt(), "IMG_${2040 + i}"),
            )
        }
    }

    @Test
    fun transfersCard() {
        val list = listOf(
            Transfer(1, "Holiday-video.mp4", 48_000_000, 19_500_000, TransferDirection.OUT, TransferState.ACTIVE, peer = "Pixel 9"),
            Transfer(2, "Invoice March.pdf", 412_000, 412_000, TransferDirection.IN, TransferState.DONE,
                uri = android.net.Uri.parse("content://x/1"), peer = "Pixel 9", mime = "application/pdf"),
            Transfer(3, "backup.zip", 9_000_000, 2_000_000, TransferDirection.IN, TransferState.FAILED, peer = "Pixel 9", error = "Connection lost"),
        )
        compose.setContent {
            KonnectTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(16.dp)) { TransfersCardContent(list) }
                }
            }
        }
        shoot("files_01_transfers_card")
    }

    @Test
    fun photosGrid() {
        compose.setContent {
            KonnectTheme {
                PhotosContent(
                    "Pixel 9", photos, 240, false, setOf(103L), PhotosStatus.Ready,
                    onBack = {}, onLoadMore = {}, onRefresh = {}, onDownload = {},
                )
            }
        }
        shoot("files_02_photos")
    }

    @Test
    fun photosSelection() {
        compose.setContent {
            KonnectTheme {
                PhotosContent(
                    "Pixel 9", photos, 240, true, setOf(103L), PhotosStatus.Ready,
                    onBack = {}, onLoadMore = {}, onRefresh = {}, onDownload = {},
                    initialSelection = setOf(100L, 102L, 105L),
                )
            }
        }
        shoot("files_03_photos_selecting")
    }

    @Test
    fun photosWaiting() {
        compose.setContent {
            KonnectTheme {
                PhotosContent(
                    "Pixel 9", emptyList(), 0, false, emptySet(),
                    PhotosStatus.Waiting("Waiting for permission on Pixel 9. Tap Allow there, then try again."),
                    onBack = {}, onLoadMore = {}, onRefresh = {}, onDownload = {},
                )
            }
        }
        shoot("files_04_photos_waiting")
    }
}
