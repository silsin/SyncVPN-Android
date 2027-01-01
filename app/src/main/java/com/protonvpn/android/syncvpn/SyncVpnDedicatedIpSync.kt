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

import com.protonvpn.android.appconfig.periodicupdates.IsInForeground
import com.protonvpn.android.servers.UpdateServerListFromApi
import com.protonvpn.android.ui.home.ServerListUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

/**
 * Keeps the dedicated IPs in the server list current while the app is used: they are bought and set up on the web,
 * so the app checks when it comes to the foreground and every few minutes after that. The server list is only
 * downloaded again when the dedicated IPs changed. Nothing here touches the VPN connection.
 */
@Singleton
class SyncVpnDedicatedIpSync @Inject constructor(
    private val scope: CoroutineScope,
    private val api: SyncVpnApi,
    private val session: SyncVpnSession,
    private val serverListUpdater: ServerListUpdater,
    @IsInForeground private val inForeground: Flow<Boolean>,
) {
    private val mutex = Mutex()

    /** What the dedicated IPs looked like when the server list was last known to match them. */
    private var known: String? = null

    fun start() {
        scope.launch {
            combine(inForeground, session.loggedIn) { foreground, loggedIn -> foreground to loggedIn }
                .distinctUntilChanged()
                .collectLatest { (foreground, loggedIn) ->
                    // Signing in or out reloads the server list anyway: start over.
                    if (!loggedIn) mutex.withLock { known = null }
                    while (foreground && loggedIn) {
                        check()
                        delay(CHECK_INTERVAL)
                    }
                }
        }
    }

    private suspend fun check() {
        when (val result = api.dedicatedIps()) {
            is SyncVpnResult.Success -> onLoaded(result.value.data?.subscriptions.orEmpty())
            // A free account answers with an error: it has no dedicated IP.
            is SyncVpnResult.Failure ->
                if (result.error == SyncVpnError.FORBIDDEN || result.error == SyncVpnError.CONFLICT) {
                    onLoaded(emptyList())
                }
        }
    }

    /** Call with every fresh answer of GET /dedicated-ip. */
    suspend fun onLoaded(subscriptions: List<DipSubscription>): Unit = mutex.withLock {
        val now = subscriptions
            .flatMap { subscription ->
                subscription.accounts.map { "${it.accountName}|${it.status}|${it.ipv4}|${it.ipv6}" } +
                    "${subscription.transactionId}|${subscription.subscriptionActive}|${subscription.status}"
            }
            .sorted()
            .joinToString("\n")
        val before = known
        if (before == null) {
            // First answer: the server list was loaded at app start or sign-in.
            known = now
        } else if (before != now) {
            // Keep the old value when the download fails, so the next check tries again.
            val result = serverListUpdater.updateServerList(forceFreshUpdate = true)
            if (result !is UpdateServerListFromApi.Result.Error) known = now
        }
    }

    private companion object {
        val CHECK_INTERVAL = 5.minutes
    }
}
