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

import java.util.concurrent.ConcurrentHashMap

/**
 * Holds the WireGuard account returned by POST /account (like the Windows client's claim step) so that
 * the tunnel config can use its private key, address, DNS and peer. Keyed by server id. The connection
 * params are not injectable, hence the process-wide holder.
 */
object SyncVpnClaims {
    private val wireGuard = ConcurrentHashMap<String, WireGuardConfig>()
    private val openVpn = ConcurrentHashMap<String, VpnAccount>()
    private val ikev2 = ConcurrentHashMap<String, VpnAccount>()

    /**
     * DNS servers of the account's SyncShield profile (GET/PATCH account/dns-filters). The tunnels resolve
     * through them, which is what does the blocking. Empty until loaded.
     */
    @Volatile
    var shieldDns: List<String> = emptyList()

    /** A dedicated IP brings its own DNS, so it is left alone. */
    fun tunnelDns(server: com.protonvpn.android.servers.Server): List<String> =
        if (server.isDedicatedIpServer) emptyList() else shieldDns

    fun putOpenVpn(serverId: String, account: VpnAccount) { openVpn[serverId] = account }
    fun getOpenVpn(serverId: String): VpnAccount? = openVpn[serverId]
    fun putIkev2(serverId: String, account: VpnAccount) { ikev2[serverId] = account }
    fun getIkev2(serverId: String): VpnAccount? = ikev2[serverId]

    fun put(serverId: String, config: WireGuardConfig) {
        wireGuard[serverId] = config
    }

    fun get(serverId: String): WireGuardConfig? = wireGuard[serverId]

    fun clear() = wireGuard.clear()
}
