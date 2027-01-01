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

import android.content.Context
import com.protonvpn.android.redesign.home_screen.ui.ServerMapPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Approximate location of the user derived from their public IP address (no GPS, no location permission).
 *
 * Only meaningful while the VPN is off: when connected the public IP belongs to the VPN server, so callers must not
 * refresh then. The service receives a plain GET without any account or device information. The last result is
 * cached so the map can open on it immediately next time.
 */
@Singleton
class UserLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _location = MutableStateFlow(readCached())
    val location: StateFlow<ServerMapPoint?> = _location

    /** The user's own public IP, last seen while the VPN was off ("" until the first lookup). */
    private val _userIp = MutableStateFlow(prefs.getString(KEY_IP, "").orEmpty())
    val userIp: StateFlow<String> = _userIp

    suspend fun refresh() {
        val fresh = withContext(Dispatchers.IO) { fetch() } ?: return
        _location.value = fresh.point
        _userIp.value = fresh.ip
        prefs.edit().putFloat(KEY_LAT, fresh.point.latitude).putFloat(KEY_LON, fresh.point.longitude)
            .putString(KEY_IP, fresh.ip).apply()
    }

    /** The public IP as seen right now (while the VPN is on this is the VPN server's exit IP). Null if offline. */
    suspend fun currentPublicIp(): String? = withContext(Dispatchers.IO) { fetch()?.ip }

    private class Lookup(val point: ServerMapPoint, val ip: String)

    private fun readCached(): ServerMapPoint? =
        if (prefs.contains(KEY_LAT) && prefs.contains(KEY_LON))
            ServerMapPoint(prefs.getFloat(KEY_LAT, 0f), prefs.getFloat(KEY_LON, 0f))
        else
            null

    private fun fetch(): Lookup? = try {
        val connection = (URL(LOOKUP_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                null
            } else {
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                if (json.optBoolean("success", false) && json.has("latitude") && json.has("longitude"))
                    Lookup(
                        ServerMapPoint(json.getDouble("latitude").toFloat(), json.getDouble("longitude").toFloat()),
                        json.optString("ip", ""),
                    )
                else
                    null
            }
        } finally {
            connection.disconnect()
        }
    } catch (e: Exception) {
        null // Offline or blocked: the map keeps its previous / country view.
    }

    private companion object {
        // Free HTTPS IP geolocation (returns success, latitude, longitude). Replace with a SyncVPN endpoint if available.
        const val LOOKUP_URL = "https://ipwho.is/?fields=success,ip,latitude,longitude"
        const val TIMEOUT_MS = 6_000
        const val PREFS = "syncvpn_user_location"
        const val KEY_LAT = "lat"
        const val KEY_LON = "lon"
        const val KEY_IP = "ip"
    }
}
