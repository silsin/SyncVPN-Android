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

import android.os.SystemClock
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.servers.Server
import com.protonvpn.android.servers.ServerManager2
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * POST /account for OpenVPN and IKEv2, the same way the desktop client claims: retry a server-side failure on the
 * same server, then try up to [MAX_SERVER_FAILOVERS] other servers of the same tier.
 */
@Singleton
class SyncVpnClaimer @Inject constructor(
    private val api: SyncVpnApi,
    private val registrar: SyncVpnDeviceRegistrar,
    private val serverManager: dagger.Lazy<ServerManager2>,
) {
    class Claimed(val server: Server, val account: VpnAccount)

    /** When the API last failed to answer at all, to not repeat the same wait on the immediate fallback attempt. */
    @Volatile
    private var lastNetworkFailureMs = 0L

    suspend fun claim(
        server: Server,
        protocol: String,
        transport: String?,
        isUsable: (VpnAccount) -> Boolean,
    ): Claimed? {
        if (SystemClock.elapsedRealtime() - lastNetworkFailureMs < NETWORK_FAILURE_HOLD_MS) return null
        registrar.ensureRegistered()
        val failovers = serverManager.get().allServersFlow.first()
            .filter { it.serverId != server.serverId && it.tier == server.tier && it.serverId.toIntOrNull() != null }
            .take(MAX_SERVER_FAILOVERS)
        for (candidate in listOf(server) + failovers) {
            claimOne(candidate, protocol, transport, isUsable)?.let { return Claimed(candidate, it) }
            // No answer from the API: every server is claimed through it, so trying others only adds waiting.
            if (SystemClock.elapsedRealtime() - lastNetworkFailureMs < NETWORK_FAILURE_HOLD_MS) break
        }
        return null
    }

    private suspend fun claimOne(
        server: Server,
        protocol: String,
        transport: String?,
        isUsable: (VpnAccount) -> Boolean,
    ): VpnAccount? {
        val serverId = server.serverId.toIntOrNull() ?: return null
        var result: SyncVpnResult<AccountResponse>? = null
        for (attempt in 1..CLAIM_ATTEMPTS) {
            result = api.account(AccountRequest(serverId = serverId, protocol = protocol, transport = transport))
            if (result is SyncVpnResult.Success) break
            val failure = result as SyncVpnResult.Failure
            ProtonLogger.logCustom(
                LogCategory.CONN,
                "SyncVPN claim $protocol/$transport failed for server $serverId (attempt $attempt): $failure"
            )
            if (failure.error == SyncVpnError.NETWORK) lastNetworkFailureMs = SystemClock.elapsedRealtime()
            if (!(failure.retryable || failure.httpCode in 500..599) || attempt == CLAIM_ATTEMPTS) break
            delay(attempt * 1000L)
        }
        val account = (result as? SyncVpnResult.Success)?.value?.data?.account ?: return null
        if (!isUsable(account)) {
            ProtonLogger.logCustom(LogCategory.CONN, "SyncVPN claim $protocol for server $serverId has no usable config")
            return null
        }
        return account
    }

    private companion object {
        const val CLAIM_ATTEMPTS = 3
        const val MAX_SERVER_FAILOVERS = 2
        const val NETWORK_FAILURE_HOLD_MS = 2_000L
    }
}
