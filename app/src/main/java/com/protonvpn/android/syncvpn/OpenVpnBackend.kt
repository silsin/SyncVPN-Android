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
import android.os.IBinder
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.concurrency.VpnDispatcherProvider
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.models.config.TransmissionProtocol
import com.protonvpn.android.models.config.VpnProtocol
import com.protonvpn.android.models.vpn.ConnectionParams
import com.protonvpn.android.redesign.app.ui.MainActivity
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
import de.blinkt.openvpn.VpnProfile
import de.blinkt.openvpn.core.ConfigParser
import de.blinkt.openvpn.core.ConnectionStatus
import de.blinkt.openvpn.core.OpenVPNService
import de.blinkt.openvpn.core.ProfileManager
import de.blinkt.openvpn.core.VPNLaunchHelper
import de.blinkt.openvpn.core.SyncVpnNotificationHook
import de.blinkt.openvpn.core.VpnStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.proton.core.network.data.di.SharedOkHttpClient
import me.proton.core.network.domain.NetworkManager
import okhttp3.OkHttpClient
import java.io.StringReader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OpenVPN through ics-openvpn (libs/openvpn-ics.aar). The claim (POST /account, protocol "OpenVpn") returns the
 * full .ovpn text with the backend's CA embedded, plus the username and password for auth-user-pass.
 */
@Singleton
class OpenVpnBackend @Inject constructor(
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
    okHttp, VpnProtocol.OpenVPN,
) {
    override val claimProtocol = "OpenVpn"

    override fun claimTransport(transmission: TransmissionProtocol) =
        if (transmission == TransmissionProtocol.TCP) "tcp" else "udp"

    override fun isUsable(account: VpnAccount) =
        !account.openvpn?.configuration.isNullOrBlank() || !account.config.isNullOrBlank()

    override fun remember(serverId: String, account: VpnAccount) = SyncVpnClaims.putOpenVpn(serverId, account)

    override fun hostOf(account: VpnAccount) = account.openvpn?.remote?.takeIf { it.isNotBlank() }
        ?: account.serverHostname

    override fun portOf(account: VpnAccount) = account.openvpn?.port

    private val stateListener = object : VpnStatus.StateListener {
        override fun updateState(
            state: String?,
            logmessage: String?,
            localizedResId: Int,
            level: ConnectionStatus?,
            intent: Intent?,
        ) {
            onOpenVpnState(level)
        }

        override fun setConnectedVPN(uuid: String?) = Unit
    }

    init {
        // One notification for every protocol: OpenVPN shows the app's own one instead of its own.
        SyncVpnNotificationHook.sProvider = object : SyncVpnNotificationHook.Provider {
            override fun getId() = com.protonvpn.android.utils.Constants.NOTIFICATION_ID
            override fun build() = notificationHelper.get().buildNotification()
        }
        VpnStatus.addStateListener(stateListener)
    }

    private fun onOpenVpnState(level: ConnectionStatus?) {
        if (!tunnelActive) return
        val newState = when (level) {
            ConnectionStatus.LEVEL_CONNECTED -> VpnState.Connected
            ConnectionStatus.LEVEL_START,
            ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED,
            ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET -> VpnState.Connecting
            ConnectionStatus.LEVEL_NONETWORK -> VpnState.WaitingForNetwork
            ConnectionStatus.LEVEL_AUTH_FAILED -> VpnState.Error(ErrorType.AUTH_FAILED, isFinal = true)
            ConnectionStatus.LEVEL_NOTCONNECTED -> if (sawProgress) VpnState.Disabled else null
            else -> null
        } ?: return
        if (newState != VpnState.Disabled) sawProgress = true
        setTunnelState(newState)
    }

    override suspend fun connect(connectionParams: ConnectionParams) {
        super.connect(connectionParams)
        val account = SyncVpnClaims.getOpenVpn(connectionParams.server.serverId)
        val ovpn = account?.openvpn
        val config = ovpn?.configuration?.takeIf { it.isNotBlank() } ?: account?.config?.takeIf { it.isNotBlank() }
        if (config == null) {
            failConnect("no OpenVPN configuration for server ${connectionParams.server.serverId}")
            return
        }
        // The profile parser only asks for credentials when the config says so.
        val fullConfig = if (config.contains("auth-user-pass")) config else "$config\nauth-user-pass\n"
        vpnProtocolState = VpnState.Connecting
        sawProgress = false
        tunnelActive = true
        try {
            withContext(dispatcherProvider.Main) {
                OpenVPNService.setNotificationActivityClass(MainActivity::class.java)
                startProfile(
                    fullConfig,
                    connectionParams.server.serverName,
                    ovpn?.username ?: account?.username.orEmpty(),
                    ovpn?.password.orEmpty(),
                    settingsForConnection.getFor(connectionParams.connectIntent).splitTunneling,
                    SyncVpnClaims.tunnelDns(connectionParams.server),
                )
            }
        } catch (e: Exception) {
            failConnect("startVpn failed", e)
        }
    }

    /**
     * The same steps as the library's OpenVpnApi.startVpn, which has no way to pass split tunneling to the
     * profile before it starts.
     */
    private fun startProfile(
        config: String,
        name: String,
        username: String,
        password: String,
        splitTunneling: SplitTunnelingSettings,
        dns: List<String>,
    ) {
        val parser = ConfigParser()
        parser.parseConfig(StringReader(config))
        val profile = parser.convertProfile()
        profile.mName = name
        val error = profile.checkProfile(context)
        check(error == de.blinkt.openvpn.R.string.no_error_found) { context.getString(error) }
        profile.mProfileCreator = context.packageName
        profile.mUsername = username
        profile.mPassword = password
        applySplitTunneling(profile, splitTunneling)
        if (dns.isNotEmpty()) {
            // The account's SyncShield DNS instead of the one the server pushes.
            profile.mOverrideDNS = true
            profile.mDNS1 = dns[0]
            profile.mDNS2 = dns.getOrElse(1) { "" }
            profile.mUseCustomConfig = true
            profile.mCustomConfigOptions =
                profile.mCustomConfigOptions.orEmpty() + "\npull-filter ignore \"dhcp-option DNS\"\n"
        }
        ProfileManager.setTemporaryProfile(context, profile)
        VPNLaunchHelper.startOpenVpn(profile, context)
    }

    private fun applySplitTunneling(profile: VpnProfile, settings: SplitTunnelingSettings) {
        val includeOnly = settings.isEnabled && settings.mode == SplitTunnelingMode.INCLUDE_ONLY
        // SyncVPN's own traffic (its API calls) always stays outside the VPN.
        val apps = if (settings.isEnabled) settings.currentModeApps() - context.packageName else emptyList()
        if (includeOnly && apps.isNotEmpty()) {
            profile.mAllowedAppsVpn = HashSet(apps)
            profile.mAllowedAppsVpnAreDisallowed = false
        } else {
            profile.mAllowedAppsVpn = HashSet(if (includeOnly) emptyList() else apps).apply { add(context.packageName) }
            profile.mAllowedAppsVpnAreDisallowed = true
        }
        if (!settings.isEnabled) return

        val (v6, v4) = settings.currentModeIps().partition { ':' in it }
        val routesV4 = v4.joinToString(" ") { "$it/32" }
        val routesV6 = v6.joinToString(" ") { "$it/128" }
        if (includeOnly) {
            if (routesV4.isEmpty() && routesV6.isEmpty()) return
            // Only the listed addresses go through the VPN: ignore the routes pushed by the server.
            profile.mRoutenopull = true
            profile.mUseDefaultRoute = false
            profile.mUseDefaultRoutev6 = false
            profile.mCustomRoutes = routesV4
            profile.mCustomRoutesv6 = routesV6
        } else {
            if (routesV4.isNotEmpty()) profile.mExcludedRoutes = routesV4
            if (routesV6.isNotEmpty()) profile.mExcludedRoutesv6 = routesV6
        }
    }

    override suspend fun closeVpnTunnel(withStateChange: Boolean) {
        tunnelActive = false
        stopOpenVpnService()
        if (withStateChange) {
            vpnProtocolState = VpnState.Disabled
            delay(10)
        }
    }

    /** Same as ics-openvpn's DisconnectVPNActivity: bind to the running service and stop its management thread. */
    private suspend fun stopOpenVpnService() = withContext(dispatcherProvider.Main) {
        ProfileManager.setConntectedVpnProfileDisconnected(context)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                try {
                    val service = (binder as? OpenVPNService.LocalBinder)?.service
                    service?.management?.stopVPN(false)
                } catch (e: Exception) {
                    ProtonLogger.logCustom(LogCategory.CONN, "OpenVPN stop failed: $e")
                } finally {
                    context.unbindService(this)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        val intent = Intent(context, OpenVPNService::class.java).setAction(OpenVPNService.START_SERVICE)
        // No BIND_AUTO_CREATE: if the service is not running there is nothing to stop.
        context.bindService(intent, connection, 0)
    }
}
