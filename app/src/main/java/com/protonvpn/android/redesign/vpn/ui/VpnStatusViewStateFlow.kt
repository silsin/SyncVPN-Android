/*
 * Copyright (c) 2023. Proton AG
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

package com.protonvpn.android.redesign.vpn.ui

import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.netshield.NetShieldAvailability
import com.protonvpn.android.netshield.NetShieldViewState
import com.protonvpn.android.netshield.getNetShieldAvailability
import com.protonvpn.android.redesign.vpn.usecases.SettingsForConnection
import com.protonvpn.android.syncvpn.SyncVpnApi
import com.protonvpn.android.ui.home.ServerListUpdaterPrefs
import com.protonvpn.android.promooffers.ui.HomeScreenPromoBannerFlow
import com.protonvpn.android.utils.CountryTools
import com.protonvpn.android.vpn.DnsOverride
import com.protonvpn.android.vpn.DnsOverrideFlow
import com.protonvpn.android.vpn.VpnConnectionManager
import com.protonvpn.android.vpn.VpnState
import com.protonvpn.android.vpn.VpnStatusProviderUI
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.Locale
import javax.inject.Inject

class VpnStatusViewStateFlow(
    vpnStatusProvider: VpnStatusProviderUI,
    serverListUpdaterPrefs: ServerListUpdaterPrefs,
    vpnConnectionManager: VpnConnectionManager,
    settingsForConnection: SettingsForConnection,
    currentUser: CurrentUser,
    changeServerViewStateFlow: Flow<ChangeServerViewState?>,
    hasPromoBannerFlow: Flow<Boolean>,
    dnsOverrideFlow: Flow<DnsOverride>,
    /** SyncVPN: true when at least one SyncShield filter is on. The NetShield banner is hidden otherwise. */
    shieldActiveFlow: Flow<Boolean> = flowOf(true),
) : Flow<VpnStatusViewState> {

    @Inject
    constructor(
        vpnStatusProvider: VpnStatusProviderUI,
        serverListUpdaterPrefs: ServerListUpdaterPrefs,
        vpnConnectionManager: VpnConnectionManager,
        settingsForConnection: SettingsForConnection,
        currentUser: CurrentUser,
        changeServerViewStateFlow: ChangeServerViewStateFlow,
        homeScreenPromoBannerFlow: HomeScreenPromoBannerFlow,
        dnsOverrideFlow: DnsOverrideFlow,
        syncVpnApi: SyncVpnApi,
    ) : this(
        vpnStatusProvider,
        serverListUpdaterPrefs,
        vpnConnectionManager,
        settingsForConnection,
        currentUser,
        changeServerViewStateFlow as Flow<ChangeServerViewState?>,
        homeScreenPromoBannerFlow.hasBannerFlow(),
        dnsOverrideFlow as Flow<DnsOverride>,
        syncVpnApi.shieldFilters.map { f ->
            f != null && (f.blockAds || f.blockGambling || f.blockThreats || f.blockAdult ||
                f.blockCryptoExchanges || f.blockGaming || f.blockSocialNetworks)
        },
    )

    private val locationTextFlow = combine(
        serverListUpdaterPrefs.ipAddressFlow,
        serverListUpdaterPrefs.lastKnownCountryFlow
    ) { ipAddress, country ->
        getLocationText(country, ipAddress)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val bannerFlow: Flow<StatusBanner?> = settingsForConnection.getFlowForCurrentConnection().flatMapLatest { connectionSettings ->
        combine(
            vpnConnectionManager.netShieldStats,
            currentUser.vpnUserFlow,
            changeServerViewStateFlow,
            hasPromoBannerFlow,
            combine(dnsOverrideFlow, shieldActiveFlow) { dns, shield -> dns to shield },
        ) { stats, user, changeServer, hasPromoBanner, dnsAndShield ->
            val (dnsOverride, shieldActive) = dnsAndShield
            val availability = user.getNetShieldAvailability()
            val isNetShieldEnabled = connectionSettings.connectionSettings.isNetShieldEnabled
            when {
                hasPromoBanner && availability != NetShieldAvailability.AVAILABLE -> null
                changeServer is ChangeServerViewState.Locked -> StatusBanner.UnwantedCountry
                else -> when (availability) {
                    // SyncVPN: the banner is shown only when NetShield is enabled and a SyncShield filter is on.
                    NetShieldAvailability.AVAILABLE -> if (!isNetShieldEnabled || !shieldActive) null else {
                        val netShieldState = if (dnsOverride != DnsOverride.None) {
                            NetShieldViewState.Unavailable(isNetShieldEnabled, dnsOverride)
                        } else {
                            NetShieldViewState.Available(isNetShieldEnabled, stats)
                        }
                        StatusBanner.NetShieldBanner(netShieldState)
                    }
                    NetShieldAvailability.UPGRADE_VPN_PLUS -> null
                }
            }
        }
    }.distinctUntilChanged()

    private val vpnFlow = combine(
        vpnStatusProvider.uiStatus,
        locationTextFlow,
        bannerFlow,
    ) { status, locationText, statusBanner ->
        when (status.state) {
            VpnState.Loading -> VpnStatusViewState.Loading
            VpnState.Connected -> {
                val connectionParams = status.connectionParams
                VpnStatusViewState.Connected(connectionParams!!.server.isSecureCoreServer, statusBanner)
            }
            VpnState.ScanningPorts, VpnState.CheckingAvailability, VpnState.Connecting, VpnState.Reconnecting -> {
                VpnStatusViewState.Connecting(locationText)
            }
            VpnState.WaitingForNetwork -> {
                VpnStatusViewState.WaitingForNetwork(locationText)
            }
            VpnState.Disconnecting, VpnState.Disabled -> {
                VpnStatusViewState.Disabled(locationText)
            }
            is VpnState.Error -> {
                if (status.state.isFinal)
                    VpnStatusViewState.Disabled()
                else
                    VpnStatusViewState.Connecting()
            }
        }
    }

    private fun getLocationText(country: String, ip: String): LocationText? {
        if (country.isEmpty() || ip.isEmpty()) return null
        val countryName = CountryTools.getFullName(Locale.getDefault(), country)

        return LocationText(countryName, ip)
    }

    override suspend fun collect(collector: FlowCollector<VpnStatusViewState>) {
        vpnFlow.collect(collector)
    }
}
