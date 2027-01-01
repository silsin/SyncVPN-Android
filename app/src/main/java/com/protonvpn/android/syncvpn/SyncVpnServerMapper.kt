/*
 * Copyright (c) 2026 SyncVPN
 *
 * This file is part of SyncVPN, a derivative work of ProtonVPN (Copyright (c) Proton AG).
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

import com.protonvpn.android.servers.Server
import com.protonvpn.android.servers.api.ConnectingDomain
import com.protonvpn.android.servers.api.ServerLocation

/**
 * Converts the SyncVPN catalog (country -> cities -> servers) into the app's [Server] model so that the
 * existing server list, country list, search and recents UI keep working.
 *
 * Differences from Proton's data that matter:
 *  - No physical endpoints here. The host/IP/keys only arrive with POST /account (see SyncVpnApi), so
 *    [ConnectingDomain.entryDomain] is a placeholder and must not be used for connecting.
 *  - tier: 0 = free server, 2 = paid (Pro/Max). The app only distinguishes free vs "Plus or above".
 *  - load = usage_percent, score = usage_percent (lower is better).
 */
/** True for SyncVPN dedicated-IP servers, which the Countries screen lists in their own section. */
val Server.isDedicatedIpServer: Boolean get() = features and SyncVpnServerMapper.FEATURE_DEDICATED_IP != 0

object SyncVpnServerMapper {

    const val TIER_FREE = 0
    const val TIER_PAID = 2
    /** SyncVPN-only bit in [Server.features]: the server holds dedicated IPs (not one of Proton's feature flags). */
    const val FEATURE_DEDICATED_IP = 1024
    private const val PLACEHOLDER_ENTRY_IP = "0.0.0.0"
    private const val PLACEHOLDER_PUBLIC_KEY = "placeholder-replaced-by-post-account"

    fun toServers(response: ServersResponse): List<Server> {
        val groups = response.serverGroups
        val grouped = groups.free + groups.pro + groups.max + groups.business
        // Like the desktop client, `data` is the catalog; `server_groups` is only a fallback.
        val countries = response.data.ifEmpty { grouped }

        val seen = HashSet<Int>()
        val result = ArrayList<Server>()
        val counters = HashMap<String, Int>()
        fun add(server: SyncVpnServer, parentCode: String?, cityName: String?) {
            val code = normalizeCountryCode(server.country?.shortName?.takeIf { it.isNotBlank() } ?: parentCode)
            if (code.isEmpty() || !seen.add(server.id)) return
            val n = (counters[code] ?: 0) + 1
            counters[code] = n
            result += toServer(server, code, cityName ?: server.city, n)
        }
        for (entry in countries) {
            if (entry.cities.isNotEmpty()) {
                for (city in entry.cities) {
                    for (server in city.servers) add(server, entry.shortName, city.name)
                }
            } else {
                // Flat server entry (no "cities"): the entry itself is the server.
                add(
                    SyncVpnServer(
                        id = entry.id, name = entry.name, city = entry.city, datacenter = entry.datacenter,
                        country = entry.country, location = entry.location, protocols = entry.protocols,
                        free = entry.free, rate = entry.rate, usagePercent = entry.usagePercent,
                        isDedicatedIpServer = entry.isDedicatedIpServer, category = entry.category ?: "pro",
                    ),
                    entry.shortName, entry.city,
                )
            }
        }
        return result
    }

    private fun toServer(s: SyncVpnServer, countryCode: String, cityName: String?, ordinal: Int): Server {
        val tier = if (s.free == 1 || s.category == "free") TIER_FREE else TIER_PAID
        val location = ServerLocation(
            latitude = (s.location?.lat ?: 0.0).toFloat(),
            longitude = (s.location?.lon ?: 0.0).toFloat(),
        )
        val number = trailingNumber(s.name) ?: ordinal
        return Server(
            serverId = s.id.toString(),
            entryCountry = countryCode,
            rawExitCountry = countryCode,
            serverName = "$countryCode#$number",
            connectingDomains = listOf(
                ConnectingDomain(
                    // Placeholders, see class comment. The app's protocol filter (supportsProtocol) drops any
                    // server without an entry IP (and a WireGuard key), so without these every server is hidden.
                    entryIp = PLACEHOLDER_ENTRY_IP,
                    publicKeyX25519 = PLACEHOLDER_PUBLIC_KEY,
                    entryDomain = s.id.toString(),
                    id = s.id.toString(),
                    isOnline = true,
                )
            ),
            hostCountry = null,
            load = s.usagePercent.toFloat(),
            tier = tier,
            state = null,
            city = cityName ?: s.city,
            features = if (s.isDedicatedIpServer) FEATURE_DEDICATED_IP else 0,
            exitLocation = location,
            entryLocation = location,
            translations = null,
            rawGatewayName = null,
            statusReference = null,
            score = s.usagePercent.toDouble(),
            rawIsOnline = true,
            isVisible = true,
        )
    }

    /** "Germany 01" -> 1, "Germany 12 Max" -> 12. */
    private fun trailingNumber(name: String): Int? =
        Regex("(\\d+)").find(name)?.value?.toIntOrNull()

    private fun normalizeCountryCode(shortName: String?): String =
        shortName.orEmpty().trim().uppercase().let { if (it == "UK") "GB" else it }
}
