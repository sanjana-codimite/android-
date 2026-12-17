package com.crispstatus.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.data.SettingsRepo
import com.crispstatus.app.domain.Overrides
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(private val repo: SettingsRepo) : ViewModel() {
    /** Field texts; null until the stored values are loaded. */
    private val _texts = MutableStateFlow<Map<SettingField, String>?>(null)
    val texts: StateFlow<Map<SettingField, String>?> = _texts.asStateFlow()

    init {
        viewModelScope.launch { _texts.value = SettingsForm.texts(repo.overrides.first()) }
    }

    fun edit(field: SettingField, text: String) = _texts.update { it?.plus(field to text) }

    /** Saves valid values. Returns false when a field is invalid. */
    fun save(onSaved: () -> Unit): Boolean {
        val overrides = SettingsForm.parse(_texts.value ?: return false) ?: return false
        viewModelScope.launch {
            repo.save(overrides)
            onSaved()
        }
        return true
    }

    fun reset(onReset: () -> Unit) {
        viewModelScope.launch {
            repo.reset()
            _texts.value = SettingsForm.texts(Overrides())
            onReset()
        }
    }
}
