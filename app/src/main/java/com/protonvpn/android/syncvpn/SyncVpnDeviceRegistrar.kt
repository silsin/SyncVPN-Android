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

import android.os.Build
import com.protonvpn.android.BuildConfig
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Makes sure this installation is known to the backend (POST /devices/register). Every other call
 * except registration needs the registered Deviceid, so call [ensureRegistered] before the first
 * request and again when a call fails with [SyncVpnError.DEVICE_NOT_REGISTERED].
 */
@Singleton
class SyncVpnDeviceRegistrar @Inject constructor(
    private val api: SyncVpnApi,
    private val session: SyncVpnSession,
) {
    /** Returns null on success, or the failure to show. Registration is cheap and idempotent (it updates). */
    suspend fun ensureRegistered(force: Boolean = false): SyncVpnResult.Failure? {
        if (session.deviceRegistered && !force) return null
        val locale = Locale.getDefault()
        val pushSubscriptionId = PushProvider.subscriptionId
        val request = RegisterDeviceRequest(
            deviceId = session.deviceId,
            name = listOfNotNull(Build.MANUFACTURER, Build.MODEL).joinToString(" ").take(100),
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            osVersion = Build.VERSION.RELEASE,
            appVersion = BuildConfig.VERSION_NAME,
            appBuild = BuildConfig.VERSION_CODE.toString(),
            architecture = Build.SUPPORTED_ABIS.firstOrNull(),
            locale = locale.toLanguageTag(),
            language = locale.language.ifEmpty { "en" },
            timezone = TimeZone.getDefault().id,
            pushToken = PushProvider.token,
            oneSignalSubscriptionId = pushSubscriptionId,
        )
        val result = api.registerDevice(request)
        if (result is SyncVpnResult.Success) session.sentPushSubscriptionId = pushSubscriptionId
        return result as? SyncVpnResult.Failure
    }
}
