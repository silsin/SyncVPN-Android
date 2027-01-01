/*
 * Copyright (c) 2021 Proton AG
 *
 * This file is part of ProtonVPN.
 *
 * ProtonVPN is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * ProtonVPN is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with ProtonVPN.  If not, see <https://www.gnu.org/licenses/>.
 */


// Modified for SyncVPN: signing out ends the SyncVPN device session and returns the app to guest mode
// (free servers, no account) instead of closing a Proton account.
package com.protonvpn.android.auth.usecase

import com.protonvpn.android.syncvpn.SyncVpnApi
import com.protonvpn.android.utils.ServerManager
import com.protonvpn.android.vpn.DisconnectTrigger
import com.protonvpn.android.vpn.VpnConnectionManager
import dagger.Reusable
import javax.inject.Inject

@Reusable
class Logout @Inject constructor(
    private val syncVpnApi: SyncVpnApi,
    private val vpnConnectionManager: dagger.Lazy<VpnConnectionManager>,
    private val serverManager: ServerManager,
    private val currentUser: CurrentUser,
) {
    suspend operator fun invoke() {
        vpnConnectionManager.get().disconnectAndWait(DisconnectTrigger.Logout)
        // Clear the (paid) list first; the server list updater reloads the guest catalog when the session ends.
        serverManager.clearCache()
        syncVpnApi.logout() // clears the local token even if the server call fails
        currentUser.invalidateCache()
    }
}
