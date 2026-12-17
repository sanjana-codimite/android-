package com.crispstatus.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Overrides
import com.crispstatus.app.domain.PresetId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.IOException

private val Context.settingsStore by preferencesDataStore(name = "settings")

/** The owner's overrides of the StatusSpec numbers (Settings screen), stored with DataStore. */
class SettingsRepo(private val context: Context, scope: CoroutineScope) {

    val overrides: Flow<Overrides> = context.settingsStore.data
        .catch { e ->
            if (e !is IOException) throw e
            AppLog.e("Settings could not be read; using defaults", e)
            emit(emptyPreferences())
        }
        .map { it.toOverrides() }

    /** The limits in effect: defaults with the overrides applied. */
    val limits: StateFlow<Limits> = overrides.map(Limits::from).stateIn(scope, SharingStarted.Eagerly, Limits())

    suspend fun save(overrides: Overrides) {
        context.settingsStore.edit { prefs ->
            prefs.setOrRemove(MAX_SECONDS, overrides.maxStatusSeconds)
            prefs.setOrRemove(SIZE_BUDGET, overrides.sizeBudgetBytes)
            prefs.setOrRemove(AUDIO_BPS, overrides.audioBitrateBps)
            prefs.setOrRemove(CUSTOM_SHORT_SIDE, overrides.customShortSidePx)
            prefs.setOrRemove(CUSTOM_FPS, overrides.customMaxFps)
            PresetId.entries.forEach { prefs.setOrRemove(presetBitrateKey(it), overrides.presetMaxVideoBps[it]) }
        }
        AppLog.i("Settings saved: $overrides")
    }

    suspend fun reset() {
        context.settingsStore.edit { it.clear() }
        AppLog.i("Settings reset to defaults")
    }

    private fun Preferences.toOverrides() = Overrides(
        maxStatusSeconds = this[MAX_SECONDS],
        sizeBudgetBytes = this[SIZE_BUDGET],
        audioBitrateBps = this[AUDIO_BPS],
        presetMaxVideoBps = PresetId.entries.mapNotNull { id -> this[presetBitrateKey(id)]?.let { id to it } }.toMap(),
        customShortSidePx = this[CUSTOM_SHORT_SIDE],
        customMaxFps = this[CUSTOM_FPS],
    )

    private fun <T> androidx.datastore.preferences.core.MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    private companion object {
        val MAX_SECONDS = intPreferencesKey("max_status_seconds")
        val SIZE_BUDGET = longPreferencesKey("size_budget_bytes")
        val AUDIO_BPS = intPreferencesKey("audio_bitrate_bps")
        val CUSTOM_SHORT_SIDE = intPreferencesKey("custom_short_side_px")
        val CUSTOM_FPS = intPreferencesKey("custom_max_fps")

        fun presetBitrateKey(id: PresetId) = intPreferencesKey("preset_max_video_bps_${id.name.lowercase()}")
    }
}
