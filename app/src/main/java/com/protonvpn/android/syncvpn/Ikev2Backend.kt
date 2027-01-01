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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.concurrency.VpnDispatcherProvider
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.models.config.TransmissionProtocol
import com.protonvpn.android.models.config.VpnProtocol
import com.protonvpn.android.models.vpn.ConnectionParams
import com.protonvpn.android.redesign.vpn.usecases.SettingsForConnection
import com.protonvpn.android.settings.data.SplitTunnelingMode
import com.protonvpn.android.settings.data.SplitTunnelingSettings
import com.protonvpn.android.ui.ForegroundActivityTracker
import com.protonvpn.android.ui.home.GetNetZone
import com.protonvpn.android.vpn.CertificateRepository
import com.protonvpn.android.vpn.ErrorType
import com.protonvpn.android.vpn.LocalAgentUnreachableTracker
import com.protonvpn.android.vpn.NetworkCapabilitiesFlow
import com.protonvpn.android.vpn.VpnState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.proton.core.network.data.di.SharedOkHttpClient
import me.proton.core.network.domain.NetworkManager
import okhttp3.OkHttpClient
import org.strongswan.android.StrongSwanContext
import org.strongswan.android.data.VpnProfile
import org.strongswan.android.data.VpnProfileDataSource
import org.strongswan.android.data.VpnType
import org.strongswan.android.logic.CharonVpnService
import org.strongswan.android.logic.TrustedCertificateManager
import org.strongswan.android.logic.VpnStateService
import org.strongswan.android.security.LocalCertificateStore
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import javax.inject.Inject
import javax.inject.Singleton

/**
 * IKEv2 (EAP username/password) through strongSwan (module :strongswan). The claim (POST /account, protocol
 * "IKEv2") returns the server host name, the EAP credentials and the CA that signed the server certificate.
 */
@Singleton
class Ikev2Backend @Inject constructor(
    @ApplicationContext context: Context,
    claimer: SyncVpnClaimer,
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
    @SharedOkHttpClient okHttp: OkHttpClient,
    notificationHelper: dagger.Lazy<com.protonvpn.android.notifications.NotificationHelper>,
) : SyncVpnBackend(
    context, claimer, networkManager, networkCapabilitiesFlow, settingsForConnection, certificateRepository,
    dispatcherProvider, mainScope, localAgentUnreachableTracker, currentUser, getNetZone, foregroundActivityTracker,
    okHttp, VpnProtocol.IKEv2,
) {
    override val claimProtocol = "IKEv2"

    init {
        // One notification for every protocol: strongSwan shows the app's own one instead of its own.
        CharonVpnService.sNotificationProvider = object : CharonVpnService.NotificationProvider {
            override fun getId() = com.protonvpn.android.utils.Constants.NOTIFICATION_ID
            override fun build() = notificationHelper.get().buildNotification()
        }
    }

    // Transport is only valid for OpenVPN and must be omitted for IKEv2.
    override fun claimTransport(transmission: TransmissionProtocol): String? = null

    override fun isUsable(account: VpnAccount) =
        !account.ikev2?.server.isNullOrBlank() && !account.ikev2?.username.isNullOrBlank()

    override fun remember(serverId: String, account: VpnAccount) = SyncVpnClaims.putIkev2(serverId, account)

    override fun hostOf(account: VpnAccount) = account.ikev2?.server

    override fun portOf(account: VpnAccount): Int? = null

    private var stateService: VpnStateService? = null
    private var pendingBundle: Bundle? = null

    private val stateListener = VpnStateService.VpnStateListener { onStrongSwanState() }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = (binder as? VpnStateService.LocalBinder)?.service ?: return
            stateService = service
            service.registerListener(stateListener)
            pendingBundle?.let { bundle ->
                pendingBundle = null
                service.connect(bundle, true)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            stateService = null
        }
    }

    private fun onStrongSwanState() {
        if (!tunnelActive) return
        val service = stateService ?: return
        val newState = when {
            service.errorState != VpnStateService.ErrorState.NO_ERROR -> VpnState.Error(
                when (service.errorState) {
                    VpnStateService.ErrorState.AUTH_FAILED -> ErrorType.AUTH_FAILED
                    VpnStateService.ErrorState.PEER_AUTH_FAILED -> ErrorType.PEER_AUTH_FAILED
                    VpnStateService.ErrorState.LOOKUP_FAILED,
                    VpnStateService.ErrorState.UNREACHABLE -> ErrorType.UNREACHABLE
                    else -> ErrorType.GENERIC_ERROR
                },
                isFinal = true,
            )
            else -> when (service.state) {
                VpnStateService.State.CONNECTED -> VpnState.Connected
                VpnStateService.State.CONNECTING -> VpnState.Connecting
                VpnStateService.State.DISCONNECTING -> VpnState.Disconnecting
                VpnStateService.State.DISABLED -> if (sawProgress) VpnState.Disabled else null
                else -> null
            }
        } ?: return
        if (newState != VpnState.Disabled) sawProgress = true
        setTunnelState(newState)
    }

    override suspend fun connect(connectionParams: ConnectionParams) {
        super.connect(connectionParams)
        val ikev2 = SyncVpnClaims.getIkev2(connectionParams.server.serverId)?.ikev2
        val host = ikev2?.server?.takeIf { it.isNotBlank() }
        val user = ikev2?.username?.takeIf { it.isNotBlank() }
        if (ikev2 == null || host == null || user == null) {
            failConnect("no IKEv2 account for server ${connectionParams.server.serverId}")
            return
        }
        vpnProtocolState = VpnState.Connecting
        sawProgress = false
        tunnelActive = true
        try {
            withContext(dispatcherProvider.Io) {
                StrongSwanContext.init(context)
            }
            val splitTunneling = settingsForConnection.getFor(connectionParams.connectIntent).splitTunneling
            val bundle = withContext(dispatcherProvider.Io) {
                createProfile(connectionParams, host, user, ikev2.password.orEmpty(), ikev2.caCertificate, splitTunneling)
            }
            withContext(dispatcherProvider.Main) {
                val service = stateService
                if (service != null) {
                    service.connect(bundle, true)
                } else {
                    pendingBundle = bundle
                    context.bindService(
                        Intent(context, VpnStateService::class.java), serviceConnection, Context.BIND_AUTO_CREATE
                    )
                }
            }
        } catch (e: Exception) {
            failConnect("strongSwan start failed", e)
        } catch (e: UnsatisfiedLinkError) {
            failConnect("strongSwan native library missing for this CPU", e)
        }
    }

    /** Per-app and per-address split tunneling, the same settings the WireGuard tunnel uses. */
    private fun applySplitTunneling(profile: VpnProfile, settings: SplitTunnelingSettings) {
        // SyncVPN's own traffic (its API calls) always stays outside the VPN.
        val apps = if (settings.isEnabled) {
            (settings.currentModeApps() - context.packageName).toSortedSet()
        } else {
            sortedSetOf()
        }
        if (settings.isEnabled && settings.mode == SplitTunnelingMode.INCLUDE_ONLY && apps.isNotEmpty()) {
            profile.setSelectedApps(apps)
            profile.setSelectedAppsHandling(VpnProfile.SelectedAppsHandling.SELECTED_APPS_ONLY)
        } else {
            if (settings.mode == SplitTunnelingMode.INCLUDE_ONLY) apps.clear()
            apps.add(context.packageName)
            profile.setSelectedApps(apps)
            profile.setSelectedAppsHandling(VpnProfile.SelectedAppsHandling.SELECTED_APPS_EXCLUDE)
        }
        if (!settings.isEnabled) return
        val subnets = settings.currentModeIps()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ") { ip -> if (ip.contains('/')) ip else if (ip.contains(':')) "$ip/128" else "$ip/32" }
            .ifEmpty { null }
        when (settings.mode) {
            SplitTunnelingMode.INCLUDE_ONLY -> profile.includedSubnets = subnets
            SplitTunnelingMode.EXCLUDE_ONLY -> profile.excludedSubnets = subnets
        }
    }

    /** Installs the CA, replaces any previous profile with one for this server and returns the start bundle. */
    private fun createProfile(
        params: ConnectionParams,
        host: String,
        user: String,
        password: String,
        caPem: String?,
        splitTunneling: SplitTunnelingSettings,
    ): Bundle {
        val profile = VpnProfile().apply {
            name = params.server.serverName
            gateway = host
            // The servers present the wildcard certificate "CN=*.syncvpn.com" (IDr is that DN). By default strongSwan
            // requires the identity to equal the gateway host ("test1.syncvpn.com") and rejects it with
            // PEER_AUTH_FAILED, so pin the identity to the wildcard of the host's domain instead of disabling the check.
            host.substringAfter('.', "").takeIf { it.contains('.') }?.let { remoteId = "CN=*.$it" }
            username = user
            this.password = password
            vpnType = VpnType.IKEV2_EAP
            // 1 = suppress cert requests, 2 = no CRL, 4 = no OCSP: the backend CA does not publish revocation info.
            flags = 7
            // The account's SyncShield DNS; a plain public resolver until it is known.
            dnsServers = SyncVpnClaims.tunnelDns(params.server).ifEmpty { listOf(DEFAULT_DNS) }.joinToString(" ")
        }
        applySplitTunneling(profile, splitTunneling)
        if (!caPem.isNullOrBlank()) {
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(caPem.toByteArray()))
            val store = LocalCertificateStore()
            if (store.addCertificate(cert)) {
                profile.certificateAlias = store.getCertificateAlias(cert)
                TrustedCertificateManager.getInstance().reset()
            } else {
                ProtonLogger.logCustom(LogCategory.CONN, "IKEv2: could not store the server CA certificate")
            }
        }
        val dataSource = VpnProfileDataSource(context)
        dataSource.open()
        try {
            dataSource.allVpnProfiles.forEach { dataSource.deleteVpnProfile(it) }
            dataSource.insertProfile(profile)
        } finally {
            dataSource.close()
        }
        return Bundle().apply {
            putString(VpnProfileDataSource.KEY_UUID, profile.uuid.toString())
            putString(VpnProfileDataSource.KEY_USERNAME, profile.username)
            putString(VpnProfileDataSource.KEY_PASSWORD, profile.password)
        }
    }

    override suspend fun closeVpnTunnel(withStateChange: Boolean) {
        tunnelActive = false
        withContext(dispatcherProvider.Main) {
            val service = stateService
            if (service != null) {
                service.disconnect()
            } else {
                // Not bound (e.g. after the app process was recreated): ask the running VPN service to stop.
                context.startService(
                    Intent(context, CharonVpnService::class.java).setAction(CharonVpnService.DISCONNECT_ACTION)
                )
            }
        }
        if (withStateChange) {
            vpnProtocolState = VpnState.Disabled
            delay(10)
        }
    }

    private companion object {
        const val DEFAULT_DNS = "1.1.1.1"
    }
}
