package com.konnect.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The other device's photo gallery, opened from the Remote tab. [onBack] returns to the Remote
 * home. STUB — implemented by the files/gallery work.
 */
@Composable
fun PhotosScreen(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(), contentAlignment = Alignment.Center) {
        Text("Coming soon")
    }
}
