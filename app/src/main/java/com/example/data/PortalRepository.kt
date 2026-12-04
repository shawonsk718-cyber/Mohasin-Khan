package com.example.data

import android.os.Build
import android.util.Log
import com.example.model.BroadcastNotification
import com.example.model.MusicTrack
import com.example.model.PortalConfig
import com.example.model.UserSession
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class PortalRepository {

    companion object {
        private const val TAG = "PortalRepository"
        private const val RTDB_URL =
            "https://bd-tr-a3615-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    private val database: FirebaseDatabase by lazy {
        FirebaseDatabase.getInstance(RTDB_URL)
    }

    private val configRef get() = database.getReference("app_config")
    private val usersRef get() = database.getReference("users")
    private val notificationsRef get() = database.getReference("notifications")
    private val musicRef get() = database.getReference("music_tracks")

    fun observePortalConfig(): Flow<PortalConfig> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val config = snapshot.getValue(PortalConfig::class.java)
                val resolved = if (config == null || config.portalUrl.isBlank()) {
                    PortalConfig()
                } else {
                    config.copy(portalUrl = normalizeUrl(config.portalUrl))
                }
                trySend(resolved)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "observePortalConfig cancelled: ${error.message}")
                trySend(PortalConfig())
            }
        }
        configRef.addValueEventListener(listener)
        awaitClose { configRef.removeEventListener(listener) }
    }

    fun observeUsers(): Flow<List<UserSession>> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    child.getValue(UserSession::class.java)?.let { session ->
                        if (session.deviceId.isBlank()) session.copy(deviceId = child.key.orEmpty())
                        else session
                    }
                }.sortedWith(
                    compareByDescending<UserSession> { it.online }
                        .thenByDescending { it.lastSeen }
                )
                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "observeUsers cancelled: ${error.message}")
                trySend(emptyList())
            }
        }
        usersRef.addValueEventListener(listener)
        awaitClose { usersRef.removeEventListener(listener) }
    }

    fun observeNotifications(): Flow<List<BroadcastNotification>> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val items = snapshot.children.mapNotNull { child ->
                    child.getValue(BroadcastNotification::class.java)?.let { item ->
                        if (item.id.isBlank()) item.copy(id = child.key.orEmpty()) else item
                    }
                }.sortedByDescending { it.createdAt }
                trySend(items)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "observeNotifications cancelled: ${error.message}")
                trySend(emptyList())
            }
        }
        notificationsRef.addValueEventListener(listener)
        awaitClose { notificationsRef.removeEventListener(listener) }
    }

    fun observeMusicTracks(): Flow<List<MusicTrack>> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val tracks = snapshot.children.mapNotNull { child ->
                    child.getValue(MusicTrack::class.java)?.let { track ->
                        if (track.id.isBlank()) track.copy(id = child.key.orEmpty()) else track
                    }
                }.sortedByDescending { it.addedAt }
                trySend(tracks)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "observeMusicTracks cancelled: ${error.message}")
                trySend(emptyList())
            }
        }
        musicRef.addValueEventListener(listener)
        awaitClose { musicRef.removeEventListener(listener) }
    }

    suspend fun registerPresence(
        deviceId: String,
        floatingActive: Boolean,
        currentMode: String
    ): Result<Unit> = runCatching {
        val ref = usersRef.child(deviceId)
        val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        val updates = mapOf(
            "deviceId" to deviceId,
            "deviceName" to deviceName,
            "online" to true,
            "floatingActive" to floatingActive,
            "currentMode" to currentMode,
            "appVersion" to "1.0",
            "lastSeen" to ServerValue.TIMESTAMP
        )
        ref.onDisconnect().updateChildren(
            mapOf(
                "online" to false,
                "floatingActive" to false,
                "lastSeen" to ServerValue.TIMESTAMP
            )
        )
        ref.updateChildren(updates).await()
        val snap = ref.child("firstSeen").get().await()
        if (!snap.exists()) {
            ref.child("firstSeen").setValue(ServerValue.TIMESTAMP).await()
        }
    }

    suspend fun updatePresenceState(
        deviceId: String,
        online: Boolean,
        floatingActive: Boolean,
        currentMode: String
    ): Result<Unit> = runCatching {
        usersRef.child(deviceId).updateChildren(
            mapOf(
                "online" to online,
                "floatingActive" to floatingActive,
                "currentMode" to currentMode,
                "lastSeen" to ServerValue.TIMESTAMP
            )
        ).await()
    }

    suspend fun ensureInitialConfigIfMissing(): Result<Unit> = runCatching {
        val snapshot = configRef.get().await()
        if (!snapshot.exists()) {
            configRef.setValue(PortalConfig()).await()
        }
    }

    suspend fun updatePortalConfig(config: PortalConfig): Result<Unit> = runCatching {
        val sanitized = config.copy(portalUrl = normalizeUrl(config.portalUrl))
        configRef.setValue(sanitized).await()
    }

    suspend fun triggerGlobalReload(currentNonce: Long): Result<Unit> = runCatching {
        configRef.child("reloadNonce").setValue(currentNonce + 1L).await()
    }

    suspend fun sendBroadcastNotification(
        title: String,
        message: String,
        priority: String
    ): Result<Unit> = runCatching {
        val key = notificationsRef.push().key
            ?: error("Unable to generate notification ID")
        val payload = mapOf(
            "id" to key,
            "title" to title.trim(),
            "message" to message.trim(),
            "priority" to priority,
            "createdAt" to ServerValue.TIMESTAMP,
            "senderLabel" to "Admin"
        )
        notificationsRef.child(key).setValue(payload).await()
    }

    suspend fun deleteNotification(id: String): Result<Unit> = runCatching {
        notificationsRef.child(id).removeValue().await()
    }

    suspend fun addMusicTrack(
        title: String,
        artist: String,
        streamUrl: String,
        durationLabel: String
    ): Result<Unit> = runCatching {
        val key = musicRef.push().key
            ?: error("Unable to generate track ID")
        val payload = mapOf(
            "id" to key,
            "title" to title.trim(),
            "artist" to artist.trim().ifBlank { "AeroX Audio" },
            "streamUrl" to normalizeUrl(streamUrl),
            "durationLabel" to durationLabel.trim(),
            "active" to true,
            "addedAt" to ServerValue.TIMESTAMP
        )
        musicRef.child(key).setValue(payload).await()
    }

    suspend fun toggleMusicTrackActive(trackId: String, active: Boolean): Result<Unit> = runCatching {
        musicRef.child(trackId).child("active").setValue(active).await()
    }

    suspend fun deleteMusicTrack(trackId: String): Result<Unit> = runCatching {
        musicRef.child(trackId).removeValue().await()
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return PortalConfig.DEFAULT_PORTAL_URL
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}
