package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppTab
import com.example.ui.PortalViewModel
import com.example.ui.components.FloatingWebWindowOverlay
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.MiniMusicPlayerBar
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.PortalScreen
import com.example.ui.theme.AeroXTheme

class MainActivity : ComponentActivity() {

    private var portalViewModel: PortalViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AeroXTheme {
                val vm: PortalViewModel = viewModel()
                portalViewModel = vm
                AeroXRootScreen(viewModel = vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        portalViewModel?.onForeground()
    }

    override fun onStop() {
        super.onStop()
        portalViewModel?.onBackground()
    }
}

@Composable
fun AeroXRootScreen(viewModel: PortalViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showOverlayPermissionDialog by remember { mutableStateOf(false) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = {
            if (Settings.canDrawOverlays(context)) {
                viewModel.startSystemOverlay()
            }
        }
    )

    LaunchedEffect(uiState.actionFeedback) {
        val msg = uiState.actionFeedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    if (uiState.selectedTab != AppTab.PORTAL) {
        BackHandler {
            viewModel.selectTab(AppTab.PORTAL)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (uiState.audioState.currentTrack != null && uiState.selectedTab != AppTab.MUSIC) {
                            MiniMusicPlayerBar(
                                audioState = uiState.audioState,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::playNext,
                                onOpenMusicTab = { viewModel.selectTab(AppTab.MUSIC) }
                            )
                        }
                        AeroXBottomBar(
                            selectedTab = uiState.selectedTab,
                            unreadAlerts = uiState.unreadAlertCount,
                            onSelectTab = viewModel::selectTab
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail) {
                        AeroXNavRail(
                            selectedTab = uiState.selectedTab,
                            unreadAlerts = uiState.unreadAlertCount,
                            onSelectTab = viewModel::selectTab
                        )
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (useRail && uiState.audioState.currentTrack != null && uiState.selectedTab != AppTab.MUSIC) {
                            MiniMusicPlayerBar(
                                audioState = uiState.audioState,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::playNext,
                                onOpenMusicTab = { viewModel.selectTab(AppTab.MUSIC) }
                            )
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (uiState.selectedTab) {
                                AppTab.PORTAL -> PortalScreen(
                                    config = uiState.portalConfig,
                                    isInAppFloatingVisible = uiState.isInAppFloatingVisible,
                                    isSystemOverlayRunning = uiState.isSystemOverlayRunning,
                                    onToggleInAppFloating = { viewModel.toggleInAppFloating() },
                                    onToggleSystemFloating = {
                                        if (uiState.isSystemOverlayRunning) {
                                            viewModel.stopSystemOverlay()
                                        } else if (viewModel.canDrawOverlays()) {
                                            viewModel.startSystemOverlay()
                                        } else {
                                            showOverlayPermissionDialog = true
                                        }
                                    }
                                )

                                AppTab.MUSIC -> MusicScreen(
                                    tracks = uiState.activeTracks,
                                    audioState = uiState.audioState,
                                    onPlayTrack = viewModel::playTrack,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onNext = viewModel::playNext,
                                    onPrevious = viewModel::playPrevious,
                                    onSeekTo = viewModel::seekTo,
                                    onToggleLoop = viewModel::toggleLoop
                                )

                                AppTab.ALERTS -> AlertsScreen(
                                    notifications = uiState.notifications
                                )

                                AppTab.ADMIN -> AdminScreen(
                                    uiState = uiState,
                                    onSendBroadcast = viewModel::sendBroadcast,
                                    onDeleteNotification = viewModel::deleteNotification,
                                    onAddMusicTrack = viewModel::addMusicTrack,
                                    onToggleTrackActive = viewModel::toggleMusicTrackActive,
                                    onDeleteTrack = viewModel::deleteMusicTrack,
                                    onSavePortalSettings = viewModel::savePortalSettings,
                                    onTriggerGlobalReload = viewModel::triggerGlobalReload,
                                    onLockAdmin = viewModel::lockAdmin
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.isInAppFloatingVisible && uiState.portalConfig.floatingEnabled,
                    enter = fadeIn() + scaleIn(initialScale = 0.9f),
                    exit = fadeOut() + scaleOut(targetScale = 0.9f),
                    modifier = Modifier.fillMaxSize()
                ) {
                    FloatingWebWindowOverlay(
                        portalUrl = uiState.portalConfig.portalUrl,
                        portalTitle = uiState.portalConfig.portalTitle,
                        preset = uiState.floatingPreset,
                        isMinimized = uiState.isInAppFloatingMinimized,
                        audioState = uiState.audioState,
                        reloadSignal = uiState.portalConfig.reloadNonce,
                        onPresetSelected = viewModel::setFloatingPreset,
                        onMinimizeToggle = viewModel::setInAppFloatingMinimized,
                        onToggleAudio = viewModel::togglePlayPause,
                        onClose = { viewModel.toggleInAppFloating(false) }
                    )
                }
            }
        }
    }

    if (showOverlayPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermissionDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Enable Phone-Wide Floating") },
            text = {
                Text(
                    "To float the portal window across your phone screen and over other apps, allow \"Display over other apps\" for AeroX. You can resize, minimize, or turn it off anytime."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayPermissionDialog = false
                        val pkgIntent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        try {
                            overlaySettingsLauncher.launch(pkgIntent)
                        } catch (_: Exception) {
                            overlaySettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                        }
                    }
                ) {
                    Text("Allow Overlay")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermissionDialog = false }) {
                    Text("Not Now")
                }
            }
        )
    }

    if (uiState.showAdminPinDialog) {
        AdminPinDialog(
            errorMessage = uiState.adminPinError,
            onVerify = viewModel::verifyAdminPin,
            onDismiss = viewModel::dismissAdminPinDialog
        )
    }

    uiState.latestPopupAlert?.let { popup ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPopupAlert,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Campaign,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(popup.title) },
            text = { Text(popup.message) },
            confirmButton = {
                Button(onClick = viewModel::dismissPopupAlert) {
                    Text("Got It")
                }
            }
        )
    }
}

@Composable
private fun AeroXBottomBar(
    selectedTab: AppTab,
    unreadAlerts: Int,
    onSelectTab: (AppTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        AppTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    TabIconWithBadge(
                        tab = tab,
                        selected = selected,
                        unreadAlerts = unreadAlerts
                    )
                },
                label = { Text(tabLabel(tab)) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun AeroXNavRail(
    selectedTab: AppTab,
    unreadAlerts: Int,
    onSelectTab: (AppTab) -> Unit
) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        Spacer(modifier = Modifier.height(12.dp))
        AppTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    TabIconWithBadge(
                        tab = tab,
                        selected = selected,
                        unreadAlerts = unreadAlerts
                    )
                },
                label = { Text(tabLabel(tab)) },
                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: AppTab,
    selected: Boolean,
    unreadAlerts: Int
) {
    val icon = when (tab) {
        AppTab.PORTAL -> if (selected) Icons.Rounded.Public else Icons.Outlined.Public
        AppTab.MUSIC -> if (selected) Icons.Rounded.MusicNote else Icons.Outlined.MusicNote
        AppTab.ALERTS -> if (selected) Icons.Rounded.Notifications else Icons.Outlined.Notifications
        AppTab.ADMIN -> if (selected) Icons.Rounded.AdminPanelSettings else Icons.Outlined.AdminPanelSettings
    }
    if (tab == AppTab.ALERTS && unreadAlerts > 0) {
        BadgedBox(
            badge = {
                Badge { Text(unreadAlerts.coerceAtMost(99).toString()) }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tabLabel(tab))
        }
    } else {
        Icon(imageVector = icon, contentDescription = tabLabel(tab))
    }
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.PORTAL -> "Portal"
    AppTab.MUSIC -> "Music"
    AppTab.ALERTS -> "Alerts"
    AppTab.ADMIN -> "Admin"
}

@Composable
private fun AdminPinDialog(
    errorMessage: String?,
    onVerify: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = { Text("Admin Access") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your Admin PIN to open analytics, broadcast notifications, music manager, and portal controls. (Default: 1234)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("Admin PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = errorMessage != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_pin_input")
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onVerify(pin) },
                modifier = Modifier.testTag("admin_pin_unlock_button")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
