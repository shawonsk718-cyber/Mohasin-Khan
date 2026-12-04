package com.example.model

import androidx.annotation.Keep

@Keep
data class PortalConfig(
    val portalUrl: String = DEFAULT_PORTAL_URL,
    val portalTitle: String = "AeroX Live",
    val floatingEnabled: Boolean = true,
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "Scheduled maintenance in progress. Please check back shortly.",
    val adminPin: String = "1234",
    val reloadNonce: Long = 0L
) {
    companion object {
        const val DEFAULT_PORTAL_URL = "https://msn-level.up.railway.app"
    }
}

@Keep
data class UserSession(
    val deviceId: String = "",
    val deviceName: String = "",
    val online: Boolean = false,
    val floatingActive: Boolean = false,
    val currentMode: String = "portal",
    val appVersion: String = "1.0",
    val lastSeen: Long = 0L,
    val firstSeen: Long = 0L
)

@Keep
data class BroadcastNotification(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val priority: String = "info",
    val createdAt: Long = 0L,
    val senderLabel: String = "Admin"
)

@Keep
data class MusicTrack(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val streamUrl: String = "",
    val durationLabel: String = "",
    val active: Boolean = true,
    val addedAt: Long = 0L
)

enum class FloatingSizePreset(val label: String, val widthFraction: Float, val heightFraction: Float) {
    SMALL("Small", 0.60f, 0.36f),
    MEDIUM("Medium", 0.80f, 0.54f),
    LARGE("Large", 0.94f, 0.74f)
}

enum class AppTab {
    PORTAL,
    MUSIC,
    ALERTS,
    ADMIN
}
