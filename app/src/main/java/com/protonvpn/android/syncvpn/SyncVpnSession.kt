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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the SyncVPN installation id ("Deviceid" header) and the device token ("Authorization: Bearer").
 *
 * The device id is generated once per installation and registered with POST /devices/register.
 * The token is cleared on logout, on 401 AUTHENTICATION_REQUIRED and on force_logout.
 *
 * TODO: move the token to Android Keystore-backed storage (EncryptedSharedPreferences / Tink).
 */
@Singleton
class SyncVpnSession @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _loggedIn = MutableStateFlow(!prefs.getString(KEY_TOKEN, null).isNullOrEmpty())
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    /** Stable per-installation id. Created on first access. */
    val deviceId: String
        @Synchronized get() {
            prefs.getString(KEY_DEVICE_ID, null)?.let { return it }
            val id = "android-" + UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            return id
        }

    /** The push subscription id the backend was last told about. */
    var sentPushSubscriptionId: String?
        get() = prefs.getString("push_subscription_id", null)
        set(value) = prefs.edit().putString("push_subscription_id", value).apply()

    var deviceRegistered: Boolean
        get() = prefs.getBoolean(KEY_REGISTERED, false)
        set(value) = prefs.edit().putBoolean(KEY_REGISTERED, value).apply()

    val token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotEmpty() }

    @Synchronized
    fun saveToken(token: String) {
        prefs.edit().putString(KEY_TOKEN, token).apply()
        _loggedIn.value = true
    }

    @Synchronized
    fun clearToken() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
        _loggedIn.value = false
        _user.value = null
    }

    // ---- Cached user profile (from login / GET /auth/me), kept so the app can start offline. ----
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _user = MutableStateFlow(loadUser())
    val user: StateFlow<SyncVpnUser?> = _user.asStateFlow()

    @Synchronized
    fun saveUser(user: SyncVpnUser) {
        prefs.edit().putString(KEY_USER, json.encodeToString(SyncVpnUser.serializer(), user)).apply()
        _user.value = user
    }

    private fun loadUser(): SyncVpnUser? = try {
        prefs.getString(KEY_USER, null)?.let { json.decodeFromString(SyncVpnUser.serializer(), it) }
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val PREFS_NAME = "syncvpn_session"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_REGISTERED = "device_registered"
        const val KEY_TOKEN = "device_token"
        const val KEY_USER = "user_profile"
    }
}
