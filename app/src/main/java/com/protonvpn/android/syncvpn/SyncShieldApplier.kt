/*
 * Copyright (c) 2026 SyncVPN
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
import android.widget.Toast
import com.protonvpn.android.R
import com.protonvpn.android.vpn.VpnConnectionManager
import com.protonvpn.android.vpn.VpnState
import com.protonvpn.android.vpn.VpnStatusProviderUI
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Reconnects the VPN after a SyncShield change, so the connection uses the new filtering. */
@Singleton
class SyncShieldApplier @Inject constructor(
    private val scope: CoroutineScope,
    private val api: SyncVpnApi,
    private val vpnConnectionManager: VpnConnectionManager,
    private val vpnStatus: VpnStatusProviderUI,
    @ApplicationContext private val context: Context,
) {
    private val _applying = MutableStateFlow(false)
    val applying: StateFlow<Boolean> = _applying.asStateFlow()

    fun start() {
        scope.launch {
            vpnStatus.uiStatus.map { it.state == VpnState.Connected }.distinctUntilChanged().collect {
                withContext(Dispatchers.IO) { api.dropIdleConnections() }
            }
        }
        scope.launch {
            api.shieldChanges.collectLatest {
                // Several taps in a row make one reconnection.
                delay(1_000)
                val state = vpnStatus.uiStatus.value.state
                if (state == VpnState.Disabled || state is VpnState.Error) return@collectLatest
                _applying.value = true
                try {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, R.string.sv_shield_applying, Toast.LENGTH_LONG).show()
                    }
                    vpnConnectionManager.reconnect("SyncShield changed")
                    // Give the old connection time to leave "connected" before waiting for the new one.
                    delay(2_000)
                    withTimeoutOrNull(40_000) {
                        vpnStatus.uiStatus.first { it.state == VpnState.Connected || it.state is VpnState.Error }
                    }
                } finally {
                    _applying.value = false
                }
            }
        }
    }
}
