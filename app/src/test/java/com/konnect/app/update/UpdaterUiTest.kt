package com.konnect.app.update

import androidx.compose.ui.test.junit4.createComposeRule
import com.konnect.app.KonnectApp
import com.konnect.app.ui.KonnectRoot
import com.konnect.app.ui.MainActivity
import com.konnect.app.ui.theme.KonnectTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Settings → Updates card must survive the download finishing (Downloading → Available). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h2200dp-xxhdpi")
class UpdaterUiTest {
    @get:Rule val compose = createComposeRule()

    @Suppress("UNCHECKED_CAST")
    private val state: MutableStateFlow<Updater.State>
        get() = Updater::class.java.getDeclaredField("_state").let {
            it.isAccessible = true
            it.get(KonnectApp.instance.updater) as MutableStateFlow<Updater.State>
        }

    @Test
    fun downloadFinishingDoesNotCrash() {
        MainActivity.navRequests.value = "settings"
        compose.setContent { KonnectTheme { KonnectRoot() } }
        for (i in 1..20) {
            state.value = Updater.State.Downloading(i / 20f)
            compose.mainClock.advanceTimeBy(50)
        }
        state.value = Updater.State.Available("3.0.0", "Notes", "/nonexistent.apk")
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        state.value = Updater.State.Installing
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
    }
}
