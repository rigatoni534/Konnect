package com.konnect.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.core.GalleryItem
import com.konnect.app.core.b64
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

/** Dark-theme photo screens. Output: app/build/outputs/roborazzi/ */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-night-xxhdpi")
class PhotosPolishScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun swatch(color: Int): String {
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return out.toByteArray().b64()
    }

    private val colors = listOf(0xFF3F51B5, 0xFF2E7D32, 0xFFC62828, 0xFFEF6C00, 0xFF6A1B9A, 0xFF00838F, 0xFF4E342E, 0xFF558B2F, 0xFFAD1457)
    private val photos by lazy {
        colors.mapIndexed { i, c ->
            GalleryItem(
                id = 100L + i, name = "IMG_${2040 + i}.jpg", date = System.currentTimeMillis() - (i / 3) * 86_400_000L,
                width = 4000, height = 3000, size = 3_200_000L, thumb = swatch(c.toInt()),
            )
        }
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun selectionDark() {
        compose.setContent {
            KonnectTheme {
                PhotosContent(
                    "Pixel 9", photos, 240, false, setOf(103L), PhotosStatus.Ready,
                    onBack = {}, onLoadMore = {}, onRefresh = {}, onDownload = {},
                    initialSelection = setOf(100L, 102L, 105L),
                )
            }
        }
        shoot("files_05_photos_selecting_dark")
    }

    @Test
    fun waitingDark() {
        compose.setContent {
            KonnectTheme {
                PhotosContent(
                    "Pixel 9", emptyList(), 0, false, emptySet(),
                    PhotosStatus.Waiting("Waiting for permission on Pixel 9. Tap Allow there, then try again."),
                    onBack = {}, onLoadMore = {}, onRefresh = {}, onDownload = {},
                )
            }
        }
        shoot("files_06_photos_waiting_dark")
    }
}
