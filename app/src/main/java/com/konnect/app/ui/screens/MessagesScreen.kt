package com.konnect.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.konnect.app.ui.components.ScreenScaffold

/** The other phone's text messages. STUB — implemented by the SMS work. */
@Composable
fun MessagesScreen() {
    ScreenScaffold("Messages", "Texts from your phone") { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            Text("Coming soon")
        }
    }
}
