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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import me.proton.core.accountmanager.presentation.compose.viewmodel.AccountSettingsViewState
import me.proton.core.domain.entity.UserId
import javax.inject.Inject

/**
 * Feeds the existing Settings "Account" section (the same UI Proton uses) from the SyncVPN session:
 *  - guest (no login): the section shows the "Sign up / Sign in" buttons (Core's "credential-less" state),
 *  - signed in: shows the user's initials, name and email, with the sign-out action.
 */
@HiltViewModel
class SyncVpnAccountStateViewModel @Inject constructor(
    session: SyncVpnSession,
) : ViewModel() {

    val state: StateFlow<AccountSettingsViewState> =
        combine(session.loggedIn, session.user) { loggedIn, user ->
            if (!loggedIn) {
                AccountSettingsViewState.CredentialLess(UserId(GUEST_ID))
            } else {
                val name = user?.name?.takeIf { it.isNotBlank() } ?: user?.email.orEmpty()
                AccountSettingsViewState.LoggedIn(
                    userId = UserId(user?.purchaseAccountToken ?: user?.email ?: GUEST_ID),
                    initials = name.trim().firstOrNull()?.uppercase().orEmpty(),
                    displayName = name,
                    email = user?.email.orEmpty(),
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = if (session.loggedIn.value) {
                AccountSettingsViewState.LoggedIn(
                    userId = UserId(GUEST_ID), initials = "", displayName = "", email = ""
                )
            } else {
                AccountSettingsViewState.CredentialLess(UserId(GUEST_ID))
            },
        )

    private companion object {
        const val GUEST_ID = "syncvpn-guest"
    }
}
