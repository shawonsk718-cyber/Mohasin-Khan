package com.example.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioPlaybackState
import com.example.audio.MusicPlayerEngine
import com.example.data.DevicePrefs
import com.example.data.PortalRepository
import com.example.model.AppTab
import com.example.model.BroadcastNotification
import com.example.model.FloatingSizePreset
import com.example.model.MusicTrack
import com.example.model.PortalConfig
import com.example.model.UserSession
import com.example.overlay.FloatingOverlayBus
import com.example.overlay.FloatingOverlayService
import com.example.util.NotificationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PortalUiState(
    val selectedTab: AppTab = AppTab.PORTAL,
    val portalConfig: PortalConfig = PortalConfig(),
    val users: List<UserSession> = emptyList(),
    val notifications: List<BroadcastNotification> = emptyList(),
    val musicTracks: List<MusicTrack> = emptyList(),
    val audioState: AudioPlaybackState = AudioPlaybackState(),
    val isInAppFloatingVisible: Boolean = false,
    val isInAppFloatingMinimized: Boolean = false,
    val floatingPreset: FloatingSizePreset = FloatingSizePreset.MEDIUM,
    val isSystemOverlayRunning: Boolean = false,
    val unreadAlertCount: Int = 0,
    val latestPopupAlert: BroadcastNotification? = null,
    val isAdminUnlocked: Boolean = false,
    val showAdminPinDialog: Boolean = false,
    val adminPinError: String? = null,
    val actionFeedback: String? = null,
    val isSubmittingAction: Boolean = false
) {
    val activeTracks: List<MusicTrack> get() = musicTracks.filter { it.active }
    val onlineUserCount: Int get() = users.count { it.online }
    val totalUserCount: Int get() = users.size
    val floatingActiveCount: Int get() = users.count { it.online && it.floatingActive }
}

class PortalViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PortalRepository()
    private val prefs = DevicePrefs(application)

    private val _selectedTab = MutableStateFlow(AppTab.PORTAL)
    private val _isInAppFloatingVisible = MutableStateFlow(false)
    private val _isInAppFloatingMinimized = MutableStateFlow(false)
    private val _isAdminUnlocked = MutableStateFlow(false)
    private val _showAdminPinDialog = MutableStateFlow(false)
    private val _adminPinError = MutableStateFlow<String?>(null)
    private val _actionFeedback = MutableStateFlow<String?>(null)
    private val _isSubmitting = MutableStateFlow(false)
    private val _latestPopupAlert = MutableStateFlow<BroadcastNotification?>(null)

    private var deviceId: String = ""
    private var lastHandledAlertTs: Long = 0L
    private var initializedAlerts = false

    val uiState: StateFlow<PortalUiState> = combine(
        _selectedTab,
        repository.observePortalConfig(),
        repository.observeUsers(),
        repository.observeNotifications(),
        repository.observeMusicTracks(),
        MusicPlayerEngine.state,
        _isInAppFloatingVisible,
        _isInAppFloatingMinimized,
        prefs.preferredFloatingPreset,
        FloatingOverlayBus.isSystemOverlayRunning,
        prefs.lastSeenAlertTimestamp,
        _isAdminUnlocked,
        _showAdminPinDialog,
        _adminPinError,
        _actionFeedback,
        _isSubmitting,
        _latestPopupAlert
    ) { values ->
        val tab = values[0] as AppTab
        val config = values[1] as PortalConfig
        @Suppress("UNCHECKED_CAST")
        val users = values[2] as List<UserSession>
        @Suppress("UNCHECKED_CAST")
        val notifications = values[3] as List<BroadcastNotification>
        @Suppress("UNCHECKED_CAST")
        val tracks = values[4] as List<MusicTrack>
        val audio = values[5] as AudioPlaybackState
        val inAppFloating = values[6] as Boolean
        val inAppMinimized = values[7] as Boolean
        val preset = values[8] as FloatingSizePreset
        val sysOverlay = values[9] as Boolean
        val seenTs = values[10] as Long
        val adminUnlocked = values[11] as Boolean
        val pinDialog = values[12] as Boolean
        val pinError = values[13] as String?
        val feedback = values[14] as String?
        val submitting = values[15] as Boolean
        val popupAlert = values[16] as BroadcastNotification?

        val unread = notifications.count { it.createdAt > seenTs }
        PortalUiState(
            selectedTab = tab,
            portalConfig = config,
            users = users,
            notifications = notifications,
            musicTracks = tracks,
            audioState = audio,
            isInAppFloatingVisible = inAppFloating,
            isInAppFloatingMinimized = inAppMinimized,
            floatingPreset = preset,
            isSystemOverlayRunning = sysOverlay,
            unreadAlertCount = unread,
            latestPopupAlert = popupAlert,
            isAdminUnlocked = adminUnlocked,
            showAdminPinDialog = pinDialog,
            adminPinError = pinError,
            actionFeedback = feedback,
            isSubmittingAction = submitting
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PortalUiState()
    )

    init {
        NotificationHelper.ensureChannels(application)
        viewModelScope.launch {
            deviceId = prefs.getOrCreateDeviceId()
            lastHandledAlertTs = prefs.lastSeenAlertTimestamp.first()
            repository.ensureInitialConfigIfMissing()
            syncPresence(online = true)
        }

        viewModelScope.launch {
            repository.observeMusicTracks().collect { tracks ->
                MusicPlayerEngine.updatePlaylist(tracks)
            }
        }

        viewModelScope.launch {
            repository.observeNotifications().collect { alerts ->
                val newest = alerts.firstOrNull()
                if (!initializedAlerts) {
                    initializedAlerts = true
                    if (newest != null && lastHandledAlertTs == 0L) {
                        lastHandledAlertTs = newest.createdAt
                        prefs.setLastSeenAlertTimestamp(newest.createdAt)
                    }
                } else if (newest != null && newest.createdAt > lastHandledAlertTs) {
                    lastHandledAlertTs = newest.createdAt
                    _latestPopupAlert.value = newest
                    NotificationHelper.showBroadcastNotification(getApplication(), newest)
                }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(25_000L)
                if (deviceId.isNotBlank()) {
                    syncPresence(online = true)
                }
            }
        }
    }

    fun onForeground() {
        viewModelScope.launch {
            if (deviceId.isBlank()) deviceId = prefs.getOrCreateDeviceId()
            syncPresence(online = true)
        }
    }

    fun onBackground() {
        viewModelScope.launch {
            if (deviceId.isNotBlank() && !FloatingOverlayBus.isSystemOverlayRunning.value) {
                repository.updatePresenceState(
                    deviceId = deviceId,
                    online = false,
                    floatingActive = false,
                    currentMode = "background"
                )
            }
        }
    }

    private suspend fun syncPresence(online: Boolean) {
        if (deviceId.isBlank()) return
        val floatingActive = _isInAppFloatingVisible.value || FloatingOverlayBus.isSystemOverlayRunning.value
        val mode = when {
            FloatingOverlayBus.isSystemOverlayRunning.value -> "system_floating"
            _isInAppFloatingVisible.value -> "floating"
            _selectedTab.value == AppTab.MUSIC -> "music"
            _selectedTab.value == AppTab.ADMIN -> "admin"
            else -> "portal"
        }
        repository.registerPresence(
            deviceId = deviceId,
            floatingActive = floatingActive,
            currentMode = mode
        )
    }

    fun selectTab(tab: AppTab) {
        if (tab == AppTab.ADMIN && !_isAdminUnlocked.value) {
            _adminPinError.value = null
            _showAdminPinDialog.value = true
            return
        }
        _selectedTab.value = tab
        if (tab == AppTab.ALERTS) {
            markAlertsAsRead()
        }
        viewModelScope.launch { syncPresence(online = true) }
    }

    fun verifyAdminPin(pinInput: String) {
        val expected = uiState.value.portalConfig.adminPin.ifBlank { "1234" }
        if (pinInput.trim() == expected) {
            _isAdminUnlocked.value = true
            _showAdminPinDialog.value = false
            _adminPinError.value = null
            _selectedTab.value = AppTab.ADMIN
            viewModelScope.launch { syncPresence(online = true) }
        } else {
            _adminPinError.value = "Incorrect PIN. Please try again."
        }
    }

    fun dismissAdminPinDialog() {
        _showAdminPinDialog.value = false
        _adminPinError.value = null
    }

    fun lockAdmin() {
        _isAdminUnlocked.value = false
        if (_selectedTab.value == AppTab.ADMIN) {
            _selectedTab.value = AppTab.PORTAL
        }
    }

    fun toggleInAppFloating(open: Boolean? = null) {
        if (!uiState.value.portalConfig.floatingEnabled && (open != false)) {
            _actionFeedback.value = "Floating mode is currently paused by Admin."
            return
        }
        val next = open ?: !_isInAppFloatingVisible.value
        _isInAppFloatingVisible.value = next
        if (!next) {
            _isInAppFloatingMinimized.value = false
        }
        viewModelScope.launch { syncPresence(online = true) }
    }

    fun setInAppFloatingMinimized(minimized: Boolean) {
        _isInAppFloatingMinimized.value = minimized
    }

    fun setFloatingPreset(preset: FloatingSizePreset) {
        viewModelScope.launch {
            prefs.setPreferredFloatingPreset(preset)
        }
    }

    fun canDrawOverlays(): Boolean {
        return Settings.canDrawOverlays(getApplication())
    }

    fun startSystemOverlay(): Boolean {
        val ctx = getApplication<Application>()
        if (!uiState.value.portalConfig.floatingEnabled) {
            _actionFeedback.value = "Floating mode is currently paused by Admin."
            return false
        }
        if (!Settings.canDrawOverlays(ctx)) {
            return false
        }
        val intent = Intent(ctx, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_START
            putExtra(FloatingOverlayService.EXTRA_URL, uiState.value.portalConfig.portalUrl)
            putExtra(FloatingOverlayService.EXTRA_TITLE, uiState.value.portalConfig.portalTitle)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(intent)
        } else {
            ctx.startService(intent)
        }
        _isInAppFloatingVisible.value = false
        viewModelScope.launch { syncPresence(online = true) }
        return true
    }

    fun stopSystemOverlay() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_STOP
        }
        ctx.startService(intent)
        viewModelScope.launch { syncPresence(online = true) }
    }

    fun dismissPopupAlert() {
        _latestPopupAlert.value = null
        markAlertsAsRead()
    }

    fun markAlertsAsRead() {
        val newest = uiState.value.notifications.firstOrNull()?.createdAt ?: return
        viewModelScope.launch {
            lastHandledAlertTs = newest
            prefs.setLastSeenAlertTimestamp(newest)
        }
    }

    fun playTrack(track: MusicTrack) {
        MusicPlayerEngine.playTrack(track, uiState.value.activeTracks)
    }

    fun togglePlayPause() = MusicPlayerEngine.togglePlayPause()
    fun playNext() = MusicPlayerEngine.playNext()
    fun playPrevious() = MusicPlayerEngine.playPrevious()
    fun seekTo(ms: Long) = MusicPlayerEngine.seekTo(ms)
    fun toggleLoop() = MusicPlayerEngine.toggleLoop()

    fun sendBroadcast(title: String, message: String, priority: String) {
        if (title.isBlank() || message.isBlank()) {
            _actionFeedback.value = "Please enter both a title and message."
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.sendBroadcastNotification(title, message, priority)
                .onSuccess {
                    _actionFeedback.value = "Broadcast sent to all connected users."
                }
                .onFailure { e ->
                    _actionFeedback.value = e.localizedMessage ?: "Failed to send notification."
                }
            _isSubmitting.value = false
        }
    }

    fun deleteNotification(id: String) {
        viewModelScope.launch {
            repository.deleteNotification(id)
                .onFailure { _actionFeedback.value = "Could not remove notification." }
        }
    }

    fun addMusicTrack(title: String, artist: String, streamUrl: String, durationLabel: String) {
        if (title.isBlank() || streamUrl.isBlank()) {
            _actionFeedback.value = "Track title and audio stream URL are required."
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.addMusicTrack(title, artist, streamUrl, durationLabel)
                .onSuccess {
                    _actionFeedback.value = "Music track added for all users."
                }
                .onFailure { e ->
                    _actionFeedback.value = e.localizedMessage ?: "Failed to add music track."
                }
            _isSubmitting.value = false
        }
    }

    fun toggleMusicTrackActive(track: MusicTrack) {
        viewModelScope.launch {
            repository.toggleMusicTrackActive(track.id, !track.active)
                .onFailure { _actionFeedback.value = "Failed to update track visibility." }
        }
    }

    fun deleteMusicTrack(trackId: String) {
        viewModelScope.launch {
            if (uiState.value.audioState.currentTrack?.id == trackId) {
                MusicPlayerEngine.stop()
            }
            repository.deleteMusicTrack(trackId)
                .onFailure { _actionFeedback.value = "Failed to delete track." }
        }
    }

    fun savePortalSettings(
        portalUrl: String,
        portalTitle: String,
        floatingEnabled: Boolean,
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        adminPin: String
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val updated = uiState.value.portalConfig.copy(
                portalUrl = portalUrl.ifBlank { PortalConfig.DEFAULT_PORTAL_URL },
                portalTitle = portalTitle.ifBlank { "AeroX Live" },
                floatingEnabled = floatingEnabled,
                maintenanceMode = maintenanceMode,
                maintenanceMessage = maintenanceMessage.ifBlank {
                    "Scheduled maintenance in progress. Please check back shortly."
                },
                adminPin = adminPin.trim().ifBlank { "1234" }
            )
            repository.updatePortalConfig(updated)
                .onSuccess {
                    if (!floatingEnabled) {
                        _isInAppFloatingVisible.value = false
                        stopSystemOverlay()
                    }
                    _actionFeedback.value = "Portal & security settings synced."
                }
                .onFailure { e ->
                    _actionFeedback.value = e.localizedMessage ?: "Failed to update portal settings."
                }
            _isSubmitting.value = false
        }
    }

    fun triggerGlobalReload() {
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.triggerGlobalReload(uiState.value.portalConfig.reloadNonce)
                .onSuccess { _actionFeedback.value = "Reload signal pushed to all devices." }
                .onFailure { _actionFeedback.value = "Failed to push reload signal." }
            _isSubmitting.value = false
        }
    }

    fun clearFeedback() {
        _actionFeedback.value = null
    }
}
