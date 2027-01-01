/*
 * Copyright (c) 2022 Proton AG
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

package com.protonvpn.android.vpn

import com.protonvpn.android.appconfig.AppConfig
import com.protonvpn.android.logging.ConnConnectScan
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.models.config.TransmissionProtocol
import com.protonvpn.android.models.config.VpnProtocol
import com.protonvpn.android.servers.api.ConnectingDomain
import com.protonvpn.android.servers.Server
import com.protonvpn.android.servers.ServerManager2
import com.protonvpn.android.syncvpn.AccountRequest
import com.protonvpn.android.syncvpn.AccountResponse
import com.protonvpn.android.syncvpn.SyncVpnApi
import com.protonvpn.android.syncvpn.SyncVpnClaims
import com.protonvpn.android.syncvpn.SyncVpnDeviceRegistrar
import com.protonvpn.android.syncvpn.SyncVpnResult
import com.protonvpn.android.models.vpn.usecase.GetConnectingDomain
import com.protonvpn.android.utils.DebugUtils
import com.protonvpn.android.utils.takeRandomStable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import me.proton.core.util.kotlin.filterNullValues
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PrepareForConnection @Inject constructor(
    private val appConfig: AppConfig,
    private val serverAvailabilityCheck: ServerAvailabilityCheck,
    private val getConnectingDomain: GetConnectingDomain,
    private val syncVpnApi: SyncVpnApi,
    private val deviceRegistrar: SyncVpnDeviceRegistrar,
    private val serverManager: dagger.Lazy<ServerManager2>,
) {
    data class ProtocolInfo(
        val connectingDomain: ConnectingDomain,
        val transmissionProtocol: TransmissionProtocol,
        val entryIp: String,
        val port: Int
    )

    suspend fun prepare(
        server: Server,
        vpnProtocol: VpnProtocol,
        transmissionProtocols: Set<TransmissionProtocol>,
        scan: Boolean,
        numberOfPorts: Int,
        waitForAll: Boolean,
        primaryTcpPort: Int,
        includeTls: Boolean,
    ): List<ProtocolInfo> {
        // SyncVPN: claim the WireGuard account for this server (POST /account) and connect with what it returns.
        // The Proton port scan/handshake probe does not apply to SyncVPN servers.
        if (server.serverId.toIntOrNull() != null) return claimSyncVpn(server)
        return if (!scan) {
            DebugUtils.debugAssert { transmissionProtocols.size == 1 }
            val transmission = transmissionProtocols.first()
            val protocol = ProtocolSelection(vpnProtocol, transmission)
            val connectingDomain = getConnectingDomain.random(server, protocol) ?: run {
                ProtonLogger.log(ConnConnectScan, "${protocol.apiName} not supported on ${server.displayName}")
                return emptyList()
            }
            val ports = connectingDomain.getEntryPorts(protocol) ?: getFallbackPorts(protocol)
            val entryIp = connectingDomain.getEntryIp(protocol)
            if (entryIp == null || ports.isEmpty())
                return emptyList()
            listOf(ProtocolInfo(connectingDomain, transmission, entryIp, ports.random()))
        } else {
            scanPorts(server, numberOfPorts, vpnProtocol, transmissionProtocols, waitForAll,
                primaryTcpPort, includeTls = includeTls)
        }
    }

    /**
     * SyncVPN: claim the WireGuard account (POST /account) like the desktop client. A server-side failure
     * (5xx / retryable) is retried on the same server, then up to [MAX_SERVER_FAILOVERS] other servers of the
     * same tier are tried. Never falls back to the Proton path: SyncVPN servers have no usable placeholder
     * key/IP, so a failure must end the attempt (empty list), not crash the tunnel setup.
     */
    private suspend fun claimSyncVpn(server: Server): List<ProtocolInfo> {
        deviceRegistrar.ensureRegistered()
        val failovers = serverManager.get().allServersFlow.first()
            .filter { it.serverId != server.serverId && it.tier == server.tier && it.serverId.toIntOrNull() != null }
            .take(MAX_SERVER_FAILOVERS)
        for (candidate in listOf(server) + failovers) {
            claimOne(candidate)?.let { info ->
                // The connection params keep the originally requested server, so key the claim by its id too.
                SyncVpnClaims.get(candidate.serverId)?.let { SyncVpnClaims.put(server.serverId, it) }
                return listOf(info)
            }
        }
        return emptyList()
    }

    private suspend fun claimOne(server: Server): ProtocolInfo? {
        val serverId = server.serverId.toInt()
        var result: SyncVpnResult<AccountResponse>? = null
        for (attempt in 1..CLAIM_ATTEMPTS) {
            result = syncVpnApi.account(AccountRequest(serverId = serverId, protocol = "WireGuard"))
            if (result is SyncVpnResult.Success) break
            val failure = result as SyncVpnResult.Failure
            ProtonLogger.log(ConnConnectScan, "SyncVPN claim failed for server $serverId (attempt $attempt): $failure")
            if (!(failure.retryable || failure.httpCode in 500..599) || attempt == CLAIM_ATTEMPTS) break
            delay(attempt * 1000L)
        }
        val success = result as? SyncVpnResult.Success ?: return null
        val wg = success.value.data?.account?.wireguard
        val peer = wg?.peer
        val endpoint = peer?.endpoint?.takeIf { it.isNotBlank() }
        val port = peer?.port ?: peer?.availablePorts?.firstOrNull()
        val peerKey = peer?.publicKey?.takeIf { it.isNotBlank() }
        if (wg == null || endpoint == null || port == null || peerKey == null ||
            wg.wgInterface?.privateKey.isNullOrBlank() || wg.wgInterface?.address.isNullOrBlank()
        ) {
            ProtonLogger.log(ConnConnectScan, "SyncVPN claim for server $serverId has no usable WireGuard config")
            return null
        }
        // The endpoint may carry a port ("host:port"); the port is passed separately.
        val host = endpoint.substringBeforeLast(':', endpoint).trim('[', ']')
        SyncVpnClaims.put(server.serverId, wg)
        val domain = ConnectingDomain(
            entryIp = host,
            entryDomain = host,
            id = server.serverId,
            isOnline = true,
            publicKeyX25519 = peerKey,
        )
        return ProtocolInfo(domain, TransmissionProtocol.UDP, host, port)
    }

    private suspend fun getFallbackPorts(
        protocol: ProtocolSelection,
    ) = when (protocol.vpn) {
        VpnProtocol.WireGuard -> appConfig.getWireguardPorts()
        VpnProtocol.ProTun -> appConfig.getWireguardPorts()
        VpnProtocol.Smart -> error("Real protocol expected")
        VpnProtocol.OpenVPN, VpnProtocol.IKEv2 -> error("SyncVPN protocols do not use the Proton port list")
    }.let {
        when (protocol.transmission) {
            TransmissionProtocol.UDP, null -> it.udpPorts
            TransmissionProtocol.TCP -> it.tcpPorts
            TransmissionProtocol.TLS -> it.tlsPorts
        }
    }

    private suspend fun scanPorts(
        server: Server,
        numberOfPorts: Int,
        vpnProtocol: VpnProtocol,
        transmissionProtocols: Set<TransmissionProtocol>,
        waitForAll: Boolean,
        primaryTcpPort: Int,
        includeTls: Boolean = false // true for protocols that support TLS transport
    ): List<ProtocolInfo> {
        val result = mutableListOf<ProtocolInfo>()
        val transmissions =
            if (includeTls) transmissionProtocols
            else transmissionProtocols.minus(TransmissionProtocol.TLS)
        val transmissionsToConnectingDomains = transmissions.associateWith { transmission ->
            getConnectingDomain.random(server, ProtocolSelection(vpnProtocol, transmission))
        }.filterNullValues()
        val destinations = transmissionsToConnectingDomains.mapValues { (transmission, connectingDomain) ->
            val protocol = ProtocolSelection(vpnProtocol, transmission)
            val ip = requireNotNull(connectingDomain.getEntryIp(protocol))
            val allPorts = connectingDomain.getEntryPorts(protocol) ?: getFallbackPorts(protocol)
            val ports = samplePorts(
                allPorts, numberOfPorts, if (transmission == TransmissionProtocol.UDP) null else primaryTcpPort)
            ProtonLogger.log(
                ConnConnectScan,
                "${connectingDomain.entryDomain}/$ip/$vpnProtocol, ${transmission.name} ports: $ports"
            )
            ServerAvailabilityCheck.Destination(ip, ports, connectingDomain.publicKeyX25519)
        }
        serverAvailabilityCheck
            .pingInParallel(destinations, waitForAll)
            .forEach { (transmission, destination) ->
                destination.ports.forEach {
                    result += ProtocolInfo(
                        requireNotNull(transmissionsToConnectingDomains[transmission]),
                        transmission,
                        destination.ip,
                        it)
                }
            }
        return result
    }

    private fun samplePorts(list: List<Int>, count: Int, primaryPort: Int? = null) =
        if (primaryPort != null && list.contains(primaryPort))
            list.filter { it != primaryPort }.takeRandomStable(count - 1) + primaryPort
        else
            list.takeRandomStable(count)

    private companion object {
        const val CLAIM_ATTEMPTS = 3
        const val MAX_SERVER_FAILOVERS = 2
    }
}
