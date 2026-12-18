package com.crispstatus.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.LabSettings
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Overrides
import com.crispstatus.app.domain.PresetId
import com.crispstatus.app.domain.VideoDefaults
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

    private val prefs: Flow<Preferences> = context.settingsStore.data
        .catch { e ->
            if (e !is IOException) throw e
            AppLog.e("Settings could not be read; using defaults", e)
            emit(emptyPreferences())
        }

    val overrides: Flow<Overrides> = prefs.map { it.toOverrides() }

    /** The limits in effect: defaults with the overrides applied. */
    val limits: StateFlow<Limits> = overrides.map(Limits::from).stateIn(scope, SharingStarted.Eagerly, Limits())

    /** How the Video screen starts. Stored apart from [overrides], so saving one never resets the other. */
    val videoDefaults: StateFlow<VideoDefaults> =
        prefs.map { it.toVideoDefaults() }.stateIn(scope, SharingStarted.Eagerly, VideoDefaults())

    val labSettings: StateFlow<LabSettings> =
        prefs.map { it.toLabSettings() }.stateIn(scope, SharingStarted.Eagerly, LabSettings())

    suspend fun saveVideoDefaults(defaults: VideoDefaults) {
        context.settingsStore.edit { prefs ->
            prefs[DEFAULT_PRESET] = defaults.presetId.name
            prefs[DEFAULT_FRAME] = defaults.frameMode.name
            prefs[DEFAULT_DENOISE] = defaults.denoise
            prefs[DEFAULT_SPLIT_30] = defaults.split30
        }
        AppLog.i("Video defaults saved: $defaults")
    }

    suspend fun saveLabSettings(settings: LabSettings) {
        context.settingsStore.edit { prefs ->
            prefs[LAB_BITRATES] = settings.bitratesKbps.joinToString(",")
            prefs[LAB_CLIP_SECONDS] = settings.clipSeconds
            prefs[LAB_LENGTH_KBPS] = settings.lengthTestKbps
            prefs[LAB_LENGTH_SECONDS] = settings.lengthTestSeconds.joinToString(",")
            prefs[LAB_FPS] = settings.fps
            prefs[LAB_DENOISE] = settings.denoise
            prefs[LAB_EXACT] = settings.exactFrame
        }
        AppLog.i("Lab settings saved: $settings")
    }

    /** Clears only the lab settings (the lab screen's own "Reset"). */
    suspend fun resetLabSettings() {
        context.settingsStore.edit { prefs -> LAB_KEYS.forEach { prefs.remove(it) } }
    }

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

    private fun Preferences.toVideoDefaults() = VideoDefaults(
        presetId = PresetId.entries.firstOrNull { it.name == this[DEFAULT_PRESET] } ?: PresetId.SHARP,
        frameMode = FrameMode.entries.firstOrNull { it.name == this[DEFAULT_FRAME] } ?: FrameMode.KEEP_SHAPE,
        denoise = this[DEFAULT_DENOISE] ?: false,
        split30 = this[DEFAULT_SPLIT_30] ?: false,
    )

    private fun Preferences.toLabSettings(): LabSettings {
        val defaults = LabSettings()
        fun ints(text: String?) = text?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.ifEmpty { null }
        return LabSettings(
            bitratesKbps = ints(this[LAB_BITRATES]) ?: defaults.bitratesKbps,
            clipSeconds = this[LAB_CLIP_SECONDS] ?: defaults.clipSeconds,
            lengthTestKbps = this[LAB_LENGTH_KBPS] ?: defaults.lengthTestKbps,
            // An empty list is a valid choice here: no length variants.
            lengthTestSeconds = this[LAB_LENGTH_SECONDS]?.let { text -> text.split(",").mapNotNull { it.trim().toIntOrNull() } }
                ?: defaults.lengthTestSeconds,
            fps = this[LAB_FPS] ?: defaults.fps,
            denoise = this[LAB_DENOISE] ?: defaults.denoise,
            exactFrame = this[LAB_EXACT] ?: defaults.exactFrame,
        )
    }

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

        val DEFAULT_PRESET = stringPreferencesKey("default_preset")
        val DEFAULT_FRAME = stringPreferencesKey("default_frame_mode")
        val DEFAULT_DENOISE = booleanPreferencesKey("default_denoise")
        val DEFAULT_SPLIT_30 = booleanPreferencesKey("default_split_30")

        val LAB_BITRATES = stringPreferencesKey("lab_bitrates_kbps")
        val LAB_CLIP_SECONDS = intPreferencesKey("lab_clip_seconds")
        val LAB_LENGTH_KBPS = intPreferencesKey("lab_length_test_kbps")
        val LAB_LENGTH_SECONDS = stringPreferencesKey("lab_length_test_seconds")
        val LAB_FPS = intPreferencesKey("lab_fps")
        val LAB_DENOISE = booleanPreferencesKey("lab_denoise")
        val LAB_EXACT = booleanPreferencesKey("lab_exact_frame")
        val LAB_KEYS = listOf(LAB_BITRATES, LAB_CLIP_SECONDS, LAB_LENGTH_KBPS, LAB_LENGTH_SECONDS, LAB_FPS, LAB_DENOISE, LAB_EXACT)
    }
}
