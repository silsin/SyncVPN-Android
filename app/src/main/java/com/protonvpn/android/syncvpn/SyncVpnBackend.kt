/*
 * Copyright (c) 2026 Proton AG
 *
 * This file is part of SyncVPN.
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

import android.content.Context
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.concurrency.VpnDispatcherProvider
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.models.config.TransmissionProtocol
import com.protonvpn.android.models.config.VpnProtocol
import com.protonvpn.android.models.vpn.ConnectionParams
import com.protonvpn.android.redesign.vpn.AnyConnectIntent
import com.protonvpn.android.redesign.vpn.usecases.SettingsForConnection
import com.protonvpn.android.servers.Server
import com.protonvpn.android.servers.api.ConnectingDomain
import com.protonvpn.android.ui.ForegroundActivityTracker
import com.protonvpn.android.ui.home.GetNetZone
import com.protonvpn.android.vpn.CertificateRepository
import com.protonvpn.android.vpn.ErrorType
import com.protonvpn.android.vpn.LocalAgentUnreachableTracker
import com.protonvpn.android.vpn.NetworkCapabilitiesFlow
import com.protonvpn.android.vpn.PrepareResult
import com.protonvpn.android.vpn.VpnBackend
import com.protonvpn.android.vpn.VpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.proton.core.network.domain.NetworkManager
import okhttp3.OkHttpClient

/**
 * Base for the SyncVPN-only protocols (OpenVPN, IKEv2). There is no Proton session here, so Proton's local agent
 * is never used and the backend only has to start/stop its tunnel and report the tunnel state.
 */
abstract class SyncVpnBackend(
    protected val context: Context,
    protected val claimer: SyncVpnClaimer,
    networkManager: NetworkManager,
    networkCapabilitiesFlow: NetworkCapabilitiesFlow,
    settingsForConnection: SettingsForConnection,
    certificateRepository: CertificateRepository,
    dispatcherProvider: VpnDispatcherProvider,
    mainScope: CoroutineScope,
    localAgentUnreachableTracker: LocalAgentUnreachableTracker,
    currentUser: CurrentUser,
    getNetZone: GetNetZone,
    foregroundActivityTracker: ForegroundActivityTracker,
    okHttp: OkHttpClient,
    vpnProtocol: VpnProtocol,
) : VpnBackend(
    settingsForConnection, certificateRepository, networkManager, networkCapabilitiesFlow, vpnProtocol, mainScope,
    dispatcherProvider, localAgentUnreachableTracker, currentUser, getNetZone, foregroundActivityTracker, okHttp
) {
    /** Protocol name as POST /account expects it ("OpenVpn", "IKEv2"). */
    protected abstract val claimProtocol: String
    protected abstract fun claimTransport(transmission: TransmissionProtocol): String?
    protected abstract fun isUsable(account: VpnAccount): Boolean
    protected abstract fun remember(serverId: String, account: VpnAccount)
    protected abstract fun hostOf(account: VpnAccount): String?
    protected abstract fun portOf(account: VpnAccount): Int?

    /** True from connect() until the tunnel is closed; ignores stale state callbacks otherwise. */
    @Volatile
    protected var tunnelActive = false

    /** Becomes true after the first non-"disconnected" state so a replayed old state is not taken as a disconnect. */
    @Volatile
    protected var sawProgress = false

    final override suspend fun prepareForConnection(
        connectIntent: AnyConnectIntent,
        server: Server,
        transmissionProtocols: Set<TransmissionProtocol>,
        scan: Boolean,
        numberOfPorts: Int,
        waitForAll: Boolean,
    ): List<PrepareResult> {
        val transmission =
            if (TransmissionProtocol.UDP !in transmissionProtocols && TransmissionProtocol.TCP in transmissionProtocols)
                TransmissionProtocol.TCP
            else
                TransmissionProtocol.UDP
        val claimed = claimer.claim(server, claimProtocol, claimTransport(transmission), ::isUsable)
            ?: return emptyList()
        // The connection params keep the requested server, so key the account by its id.
        remember(server.serverId, claimed.account)
        val host = hostOf(claimed.account)
        val domain = ConnectingDomain(
            entryIp = host,
            entryDomain = host ?: server.serverId,
            id = server.serverId,
            isOnline = true,
        )
        val params = ConnectionParams(
            connectIntent,
            server,
            domain,
            vpnProtocol,
            host,
            portOf(claimed.account),
            if (vpnProtocol == VpnProtocol.IKEv2) null else transmission,
        )
        return listOf(PrepareResult(this, params))
    }

    protected fun setTunnelState(state: VpnState) {
        mainScope.launch(dispatcherProvider.Main) {
            if (state != vpnProtocolState) vpnProtocolState = state
        }
    }

    protected fun failConnect(reason: String, error: Throwable? = null) {
        ProtonLogger.logCustom(LogCategory.CONN, "$vpnProtocol connect failed: $reason ${error ?: ""}")
        tunnelActive = false
        selfStateFlow.value = VpnState.Error(ErrorType.GENERIC_ERROR, isFinal = true)
    }
}
