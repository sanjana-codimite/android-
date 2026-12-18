package com.crispstatus.app.cloud

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.crispstatus.app.diag.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.cloudStore by preferencesDataStore(name = "cloud")

/**
 * Cloud settings in their own DataStore (app-private and excluded from backups). The token is
 * stored only encrypted by [TokenVault]; it is decrypted just before a request.
 */
class CloudSettingsRepo(
    private val context: Context,
    scope: CoroutineScope,
    private val vault: TokenVault = TokenVault(),
) {
    private val data: Flow<Preferences> = context.cloudStore.data.catch { e ->
        if (e !is IOException) throw e
        AppLog.e("Cloud settings could not be read", e)
        emit(emptyPreferences())
    }

    val settings: StateFlow<CloudSettings> =
        data.map { it.toSettings() }.stateIn(scope, SharingStarted.Eagerly, CloudSettings())

    /** Cloud delivery is set up and tested: show "Send via Cloud" and cap part sizes. */
    val ready: StateFlow<Boolean> = settings.map { it.ready }.stateIn(scope, SharingStarted.Eagerly, false)

    /** The stored settings, once loaded. */
    suspend fun current(): CloudSettings = data.first().toSettings()

    /** The settings with the decrypted token, for a request. */
    suspend fun config(): CloudConfig = withContext(Dispatchers.IO) {
        val prefs = data.first()
        val settings = prefs.toSettings()
        val stored = prefs[TOKEN]
        if (!settings.isComplete || stored == null) {
            throw CloudSetupException("Cloud delivery isn't set up. Fill in all of Cloud settings first.")
        }
        val token = try {
            vault.decrypt(stored)
        } catch (e: Exception) {
            // Keystore, Base64 or GCM failure: the key was lost or the data damaged.
            throw CloudSetupException("The saved access token can't be read any more. Enter it again in Cloud settings.", e)
        }
        CloudConfig(settings.phoneNumberId, token, settings.businessNumber, settings.ownerNumber)
    }

    /**
     * Saves the settings. [newToken] null keeps the saved token. Any change means Test connection
     * has to work again before Cloud delivery shows.
     */
    suspend fun save(phoneNumberId: String, businessNumber: String, ownerNumber: String, newToken: String?) {
        val sealed = newToken?.let { withContext(Dispatchers.IO) { vault.encrypt(it) } }
        context.cloudStore.edit { prefs ->
            val changed = sealed != null ||
                prefs[PHONE_NUMBER_ID] != phoneNumberId ||
                prefs[BUSINESS_NUMBER] != businessNumber ||
                prefs[OWNER_NUMBER] != ownerNumber
            prefs[PHONE_NUMBER_ID] = phoneNumberId
            prefs[BUSINESS_NUMBER] = businessNumber
            prefs[OWNER_NUMBER] = ownerNumber
            if (sealed != null) prefs[TOKEN] = sealed
            if (changed) prefs[VERIFIED] = false
        }
        AppLog.i("Cloud settings saved (token ${if (sealed != null) "replaced" else "kept"})")
    }

    /** True once the owner confirmed the test message arrived; false when Meta blocks sending. */
    suspend fun setVerified(verified: Boolean) {
        context.cloudStore.edit { it[VERIFIED] = verified }
        AppLog.i(if (verified) "Cloud delivery turned on (test message arrived)" else "Cloud delivery turned off")
    }

    suspend fun markActivated(atMillis: Long) {
        context.cloudStore.edit { it[ACTIVATED_AT] = atMillis }
    }

    /** Forgets all Cloud settings and deletes the token key. */
    suspend fun clear() {
        context.cloudStore.edit { it.clear() }
        withContext(Dispatchers.IO) {
            try {
                vault.deleteKey()
            } catch (e: Exception) {
                AppLog.w("Could not delete the token key", e)
            }
        }
        AppLog.i("Cloud settings removed")
    }

    private fun Preferences.toSettings() = CloudSettings(
        phoneNumberId = this[PHONE_NUMBER_ID].orEmpty(),
        businessNumber = this[BUSINESS_NUMBER].orEmpty(),
        ownerNumber = this[OWNER_NUMBER].orEmpty(),
        hasToken = this[TOKEN] != null,
        verified = this[VERIFIED] ?: false,
        activatedAtMillis = this[ACTIVATED_AT],
    )

    private companion object {
        val PHONE_NUMBER_ID = stringPreferencesKey("phone_number_id")
        val BUSINESS_NUMBER = stringPreferencesKey("business_number")
        val OWNER_NUMBER = stringPreferencesKey("owner_number")
        val TOKEN = stringPreferencesKey("token_encrypted")
        val VERIFIED = booleanPreferencesKey("verified")
        val ACTIVATED_AT = longPreferencesKey("activated_at")
    }
}
