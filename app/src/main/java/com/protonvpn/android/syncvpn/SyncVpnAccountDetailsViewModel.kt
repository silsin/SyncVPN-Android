/*
 * Copyright (c) 2026 SyncVPN
 *
 * This file is part of SyncVPN, a derivative work of ProtonVPN (Copyright (c) Proton AG).
 *
 * SyncVPN is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SyncVPN is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with SyncVPN.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.protonvpn.android.syncvpn

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.BuildConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs the SyncVPN Account details screen (mirrors the Windows client's Account page). */
@HiltViewModel
class SyncVpnAccountDetailsViewModel @Inject constructor(
    private val api: SyncVpnApi,
    private val session: SyncVpnSession,
    private val logout: com.protonvpn.android.auth.usecase.Logout,
) : ViewModel() {

    enum class Failure { NETWORK, VALIDATION, OTHER }

    data class DeviceInfo(
        val name: String,
        val operatingSystem: String,
        val appVersion: String,
        val architecture: String,
        val serverStatusActive: Boolean?,
    )

    private data class Transient(
        val isLoading: Boolean = false,
        val loadFailure: Failure? = null,
        val editing: Boolean = false,
        val isSaving: Boolean = false,
        val saveFailure: Failure? = null,
        val saveMessage: String? = null,
        val passwordSaving: Boolean = false,
        val passwordFailure: Failure? = null,
        val passwordMessage: String? = null,
        val passwordSuccess: Boolean = false,
        val openingWeb: Boolean = false,
        val webFailure: Boolean = false,
        val serverDevice: SyncVpnDevice? = null,
    )

    data class ViewState(
        val user: SyncVpnUser?,
        val device: DeviceInfo,
        val isLoading: Boolean,
        val loadFailure: Failure?,
        val editing: Boolean,
        val isSaving: Boolean,
        val saveFailure: Failure?,
        val saveMessage: String?,
        val passwordSaving: Boolean,
        val passwordFailure: Failure?,
        val passwordMessage: String?,
        val passwordSuccess: Boolean,
        val openingWeb: Boolean,
        val webFailure: Boolean,
    )

    private val transient = MutableStateFlow(Transient(isLoading = true))

    val state: StateFlow<ViewState> = combine(session.user, transient) { user, t ->
        ViewState(
            user = user,
            device = DeviceInfo(
                name = listOfNotNull(Build.MANUFACTURER, Build.MODEL).joinToString(" ")
                    .ifBlank { t.serverDevice?.name.orEmpty() },
                operatingSystem = "Android ${Build.VERSION.RELEASE}",
                appVersion = BuildConfig.VERSION_NAME,
                architecture = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                serverStatusActive = t.serverDevice?.status,
            ),
            isLoading = t.isLoading,
            loadFailure = t.loadFailure,
            editing = t.editing,
            isSaving = t.isSaving,
            saveFailure = t.saveFailure,
            saveMessage = t.saveMessage,
            passwordSaving = t.passwordSaving,
            passwordFailure = t.passwordFailure,
            passwordMessage = t.passwordMessage,
            passwordSuccess = t.passwordSuccess,
            openingWeb = t.openingWeb,
            webFailure = t.webFailure,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ViewState(
            user = session.user.value,
            device = DeviceInfo("", "", "", "", null),
            isLoading = true, loadFailure = null, editing = false, isSaving = false, saveFailure = null,
            saveMessage = null, passwordSaving = false, passwordFailure = null, passwordMessage = null,
            passwordSuccess = false, openingWeb = false, webFailure = false,
        ),
    )

    init {
        refresh()
    }

    fun refresh() {
        transient.update { it.copy(isLoading = true, loadFailure = null) }
        viewModelScope.launch {
            when (val result = api.me()) {
                is SyncVpnResult.Success -> transient.update {
                    it.copy(isLoading = false, serverDevice = result.value.data?.device)
                }
                is SyncVpnResult.Failure -> transient.update {
                    it.copy(isLoading = false, loadFailure = result.error.toFailure())
                }
            }
        }
    }

    fun startEditing() = transient.update { it.copy(editing = true, saveFailure = null, saveMessage = null) }

    fun cancelEditing() = transient.update { it.copy(editing = false, saveFailure = null, saveMessage = null) }

    fun saveProfile(name: String, phone: String, address: String) {
        if (name.isBlank()) {
            transient.update { it.copy(saveFailure = Failure.VALIDATION, saveMessage = null) }
            return
        }
        transient.update { it.copy(isSaving = true, saveFailure = null, saveMessage = null) }
        viewModelScope.launch {
            val request = UpdateProfileRequest(name = name.trim(), phone = phone.trim(), address = address.trim())
            when (val result = api.updateProfile(request)) {
                is SyncVpnResult.Success -> transient.update { it.copy(isSaving = false, editing = false) }
                is SyncVpnResult.Failure -> transient.update {
                    it.copy(isSaving = false, saveFailure = result.error.toFailure(), saveMessage = result.message)
                }
            }
        }
    }

    fun changePassword(current: String, new: String, confirm: String) {
        transient.update {
            it.copy(passwordSaving = true, passwordFailure = null, passwordMessage = null, passwordSuccess = false)
        }
        viewModelScope.launch {
            val needsCurrent = session.user.value?.passwordSet == true
            val request = UpdateProfileRequest(
                currentPassword = current.takeIf { needsCurrent },
                password = new,
                passwordConfirmation = confirm,
            )
            when (val result = api.updateProfile(request)) {
                is SyncVpnResult.Success -> transient.update {
                    it.copy(passwordSaving = false, passwordSuccess = true)
                }
                is SyncVpnResult.Failure -> transient.update {
                    it.copy(
                        passwordSaving = false,
                        passwordFailure = result.error.toFailure(),
                        passwordMessage = result.message,
                    )
                }
            }
        }
    }

    /** Resolves the signed-in web dashboard link; [onUrl] is called with it, or the failure flag is set. */
    fun openWebDashboard(page: String = "profile", fallbackUrl: String? = null, onUrl: (String) -> Unit) {
        transient.update { it.copy(openingWeb = true, webFailure = false) }
        viewModelScope.launch {
            val url = (api.webLoginLink(page) as? SyncVpnResult.Success)?.value?.resolveUrl() ?: fallbackUrl
            transient.update { it.copy(openingWeb = false, webFailure = url == null) }
            if (url != null) onUrl(url)
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            // Full sign-out: disconnects the VPN, drops the paid server list, ends the session and refreshes the user.
            logout()
            onDone()
        }
    }

    private fun SyncVpnError.toFailure() = when (this) {
        SyncVpnError.NETWORK -> Failure.NETWORK
        SyncVpnError.VALIDATION -> Failure.VALIDATION
        else -> Failure.OTHER
    }
}
