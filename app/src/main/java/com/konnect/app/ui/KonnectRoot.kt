package com.konnect.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Badge
import androidx.compose.material3.IconButton
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState
import com.konnect.app.ui.screens.HomeScreen
import com.konnect.app.ui.screens.MessagesScreen
import com.konnect.app.ui.screens.NotificationsScreen
import com.konnect.app.ui.screens.PairingDialog
import com.konnect.app.ui.screens.RemoteScreen
import com.konnect.app.ui.screens.SettingsScreen

private enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Devices("Devices", Icons.Outlined.Devices, Icons.Rounded.Devices),
    Messages("Messages", Icons.AutoMirrored.Outlined.Chat, Icons.AutoMirrored.Rounded.Chat),
    Alerts("Notifications", Icons.Outlined.Notifications, Icons.Rounded.Notifications),
    Remote("Remote", Icons.Outlined.SettingsRemote, Icons.Rounded.SettingsRemote),
    Settings("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun KonnectRoot() {
    val app = KonnectApp.instance
    val state by app.connection.state.collectAsStateWithLifecycle()
    val notifications by app.connection.remoteNotifications.collectAsStateWithLifecycle()
    val remoteStatus by app.connection.remoteStatus.collectAsStateWithLifecycle()
    val unreadTexts by app.smsViewer.unread.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Devices) }
    // Messages only makes sense when the other device is a phone running Konnect 3.1+.
    val showMessages = (state as? LinkState.Connected)?.let { it.revision >= 3 } == true &&
        remoteStatus?.caps?.telephony == true
    val tabs = Tab.entries.filter { it != Tab.Messages || showMessages }
    LaunchedEffect(showMessages) { if (!showMessages && tab == Tab.Messages) tab = Tab.Devices }
    fun badgeFor(t: Tab) = when (t) {
        Tab.Alerts -> notifications.size
        Tab.Messages -> unreadTexts
        else -> 0
    }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        app.connection.messages.collect { snackbar.showSnackbar(it) }
    }
    // Notifications can ask to open a specific tab.
    val navRequest by MainActivity.navRequests.collectAsStateWithLifecycle()
    LaunchedEffect(navRequest) {
        when (navRequest) {
            "devices" -> tab = Tab.Devices
            "messages" -> tab = Tab.Messages
            "notifications" -> tab = Tab.Alerts
            "remote" -> tab = Tab.Remote
            "settings" -> tab = Tab.Settings
        }
        MainActivity.navRequests.value = null
    }

    // Chromebook windows and tablets get a navigation rail, phones a bottom bar.
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    val motion = MaterialTheme.motionScheme
    val enterFade = motion.defaultEffectsSpec<Float>()
    val enterSlide = motion.defaultSpatialSpec<IntOffset>()
    val exitSlide = motion.fastSpatialSpec<IntOffset>()
    val exitFade = motion.fastEffectsSpec<Float>()
    val content: @Composable (Modifier) -> Unit = { modifier ->
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                // Slide in the direction of travel along the navigation order, cross-fading.
                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                (fadeIn(enterFade) + slideInHorizontally(enterSlide) { dir * it / 8 }) togetherWith
                    (fadeOut(exitFade) + slideOutHorizontally(exitSlide) { -dir * it / 8 })
            },
            modifier = modifier,
            label = "tab",
        ) { t ->
            when (t) {
                Tab.Devices -> HomeScreen(onOpenSettings = { tab = Tab.Settings })
                Tab.Messages -> MessagesScreen()
                Tab.Alerts -> NotificationsScreen()
                Tab.Remote -> RemoteScreen()
                Tab.Settings -> SettingsScreen()
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (!wide) {
                ShortNavigationBar {
                    tabs.forEach { t ->
                        ShortNavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { TabIcon(t, tab == t, badgeFor(t)) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (wide) {
            Row(Modifier.fillMaxSize().padding(padding)) {
                val railState = rememberWideNavigationRailState()
                val scope = rememberCoroutineScope()
                val expanded = railState.targetValue == WideNavigationRailValue.Expanded
                WideNavigationRail(
                    state = railState,
                    header = {
                        IconButton(
                            onClick = { scope.launch { railState.toggle() } },
                            modifier = Modifier.padding(start = 24.dp),
                        ) {
                            Icon(
                                if (expanded) Icons.AutoMirrored.Rounded.MenuOpen else Icons.Rounded.Menu,
                                contentDescription = if (expanded) "Collapse navigation" else "Expand navigation",
                            )
                        }
                    },
                ) {
                    tabs.forEach { t ->
                        WideNavigationRailItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { TabIcon(t, tab == t, badgeFor(t)) },
                            label = { Text(t.label) },
                            railExpanded = expanded,
                        )
                    }
                }
                content(Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Box(Modifier.fillMaxSize().padding(padding)) { content(Modifier.fillMaxSize()) }
        }
    }

    (state as? LinkState.Pairing)?.let { PairingDialog(it) }
}

@Composable
private fun TabIcon(tab: Tab, selected: Boolean, badge: Int) {
    BadgedBox(
        badge = {
            if (badge > 0) Badge(Modifier.semantics { contentDescription = "$badge new" }) {
                Text(if (badge > 99) "99+" else "$badge")
            }
        },
    ) {
        Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = tab.label)
    }
}
