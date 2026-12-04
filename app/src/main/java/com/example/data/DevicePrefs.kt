package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FloatingSizePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "aerox_prefs")

class DevicePrefs(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val LAST_SEEN_ALERT_TS = longPreferencesKey("last_seen_alert_ts")
        val FLOATING_PRESET = stringPreferencesKey("floating_preset")
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.dataStore.data.map { it[Keys.DEVICE_ID] }.first()
        if (!current.isNullOrBlank()) return current
        val created = "dev_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        context.dataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = created
        }
        return created
    }

    val lastSeenAlertTimestamp: Flow<Long> = context.dataStore.data.map {
        it[Keys.LAST_SEEN_ALERT_TS] ?: 0L
    }

    suspend fun setLastSeenAlertTimestamp(timestamp: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_SEEN_ALERT_TS] = timestamp
        }
    }

    val preferredFloatingPreset: Flow<FloatingSizePreset> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.FLOATING_PRESET]
        FloatingSizePreset.entries.firstOrNull { it.name == raw } ?: FloatingSizePreset.MEDIUM
    }

    suspend fun setPreferredFloatingPreset(preset: FloatingSizePreset) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FLOATING_PRESET] = preset.name
        }
    }
}
