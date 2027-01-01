package com.protonvpn.android.redesign.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.settings.data.CurrentUserLocalSettingsManager
import com.protonvpn.android.settings.data.LocalUserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs the settings of the Advanced page that are plain local settings: MTU, crash reports and reset. */
@HiltViewModel
class AdvancedExtrasViewModel @Inject constructor(
    private val settings: CurrentUserLocalSettingsManager,
) : ViewModel() {

    data class State(val mtuSize: Int, val crashReports: Boolean)

    val state = settings.rawCurrentUserSettingsFlow
        .map { State(it.mtuSize, it.telemetry) }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            LocalUserSettings.Default.let { State(it.mtuSize, it.telemetry) },
        )

    fun setCrashReports(enabled: Boolean) {
        viewModelScope.launch { settings.updateTelemetry(enabled) }
    }

    fun setMtu(size: Int) {
        viewModelScope.launch { settings.updateMtuSize(size) }
    }

    /** Restores the settings shown on the Advanced page to their defaults. */
    fun resetToDefaults() {
        val defaults = LocalUserSettings.Default
        viewModelScope.launch {
            settings.update { current ->
                current.copy(
                    lanConnections = defaults.lanConnections,
                    ipV6Enabled = defaults.ipV6Enabled,
                    mtuSize = defaults.mtuSize,
                    telemetry = defaults.telemetry,
                    customDns = defaults.customDns,
                )
            }
        }
    }
}
