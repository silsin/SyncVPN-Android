/*
 * Copyright (c) 2025. Proton AG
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

// Modified for SyncVPN: the server list now comes from the SyncVPN API (GET /servers) instead of
// Proton's /vpn/v2/logicals + binary status. The class name and Result type are kept so that
// ServerListUpdater and the UI do not need to change.
package com.protonvpn.android.servers

import com.protonvpn.android.appconfig.periodicupdates.PeriodicActionResult
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.syncvpn.ServerGroups
import com.protonvpn.android.syncvpn.SyncVpnApi
import com.protonvpn.android.syncvpn.SyncVpnDeviceRegistrar
import com.protonvpn.android.syncvpn.SyncVpnError
import com.protonvpn.android.syncvpn.SyncVpnResult
import com.protonvpn.android.syncvpn.SyncVpnServerMapper
import com.protonvpn.android.ui.home.ServerListUpdaterPrefs
import dagger.Reusable
import kotlinx.coroutines.withContext
import me.proton.core.network.domain.ApiResult
import me.proton.core.util.kotlin.DispatcherProvider
import javax.inject.Inject

@Reusable
class UpdateServerListFromApi @Inject constructor(
    private val syncVpnApi: SyncVpnApi,
    private val deviceRegistrar: SyncVpnDeviceRegistrar,
    private val dispatcherProvider: DispatcherProvider,
    private val serversDataManager: ServersDataManager,
    private val prefs: ServerListUpdaterPrefs,
) {
    sealed interface Result {
        object Success : Result
        data class Error(val apiError: ApiResult.Error?) : Result
    }

    /** Parameters are kept for compatibility with the caller; the SyncVPN API has no netzone/If-Modified-Since. */
    @Suppress("UNUSED_PARAMETER")
    suspend operator fun invoke(
        netzone: String?,
        serverListLastModified: Long
    ): PeriodicActionResult<Result> {
        // Guests have no account but still need a registered Deviceid.
        deviceRegistrar.ensureRegistered()?.let { failure ->
            ProtonLogger.logCustom(LogCategory.APP, "SyncVPN device registration FAILED: ${failure.error} ${failure.message}")
            return PeriodicActionResult<Result>(Result.Error(null), isSuccess = false)
        }
        return when (val response = syncVpnApi.servers()) {
            is SyncVpnResult.Success -> {
                // Same as the desktop client (ApiClient.GetSyncVpnServersAsync): the free catalog is GET /servers,
                // the Pro catalog is GET /servers/pro. They are merged; a Pro failure (no subscription, guest)
                // must not hide the free servers.
                val pro = (syncVpnApi.proServers() as? SyncVpnResult.Success)?.value
                val merged = if (pro == null) response.value else response.value.copy(
                    data = response.value.data + pro.data,
                    serverGroups = ServerGroups(
                        free = response.value.serverGroups.free + pro.serverGroups.free,
                        pro = response.value.serverGroups.pro + pro.serverGroups.pro,
                        max = response.value.serverGroups.max + pro.serverGroups.max,
                        business = response.value.serverGroups.business + pro.serverGroups.business,
                    ),
                )
                val servers = withContext(dispatcherProvider.Comp) {
                    SyncVpnServerMapper.toServers(merged)
                }
                ProtonLogger.logCustom(
                    LogCategory.APP,
                    "SyncVPN catalog: status=${response.value.status} data=${response.value.data.size} pro=${pro?.data?.size} " +
                        "groups=${response.value.serverGroups.let { it.free.size + it.pro.size + it.max.size + it.business.size }} " +
                        "mapped=${servers.size}"
                )
                if (servers.isEmpty() && !response.value.status) {
                    PeriodicActionResult<Result>(Result.Error(null), isSuccess = false)
                } else {
                    prefs.serverListLastModified = System.currentTimeMillis()
                    // Marketing numbers ("N servers in M countries") come from our own list, not Proton's defaults.
                    prefs.vpnServerCount = servers.size
                    prefs.vpnCountryCount = servers.map { it.exitCountry }.distinct().size
                    serversDataManager.replaceServers(
                        servers,
                        newStatusId = null, // no Proton binary status; loads come with the list
                        retainIDs = emptySet(),
                    )
                    serversDataManager.updateLastUpdateTimestamp()
                    ProtonLogger.logCustom(
                        LogCategory.APP,
                        "SyncVPN server list: ${servers.size} servers, ${prefs.vpnCountryCount} countries"
                    )
                    PeriodicActionResult<Result>(Result.Success, isSuccess = true)
                }
            }
            is SyncVpnResult.Failure -> {
                // Login-related failures are handled by SyncVpnApi (it clears the session on 401/blocked).
                ProtonLogger.logCustom(
                    LogCategory.APP,
                    "SyncVPN server list FAILED: ${response.error} http=${response.httpCode} " +
                        "code=${response.errorCode} ${response.message.orEmpty()}"
                )
                val retryable = response.error == SyncVpnError.NETWORK ||
                    response.error == SyncVpnError.UNAVAILABLE ||
                    response.error == SyncVpnError.RATE_LIMITED
                PeriodicActionResult<Result>(Result.Error(null), isSuccess = false).also {
                    if (!retryable) prefs.serverListLastModified = 0
                }
            }
        }
    }
}
