/*
 * Copyright (c) 2026. Proton AG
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

package com.protonvpn.android.bugreport

import android.os.Build
import android.telephony.TelephonyManager
import com.protonvpn.android.BuildConfig
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.models.login.GenericResponse
import com.protonvpn.android.syncvpn.ContactRequest
import com.protonvpn.android.syncvpn.SyncVpnApi
import com.protonvpn.android.syncvpn.SyncVpnError
import com.protonvpn.android.syncvpn.SyncVpnResult
import com.protonvpn.android.syncvpn.SyncVpnSession
import com.protonvpn.android.tv.IsTvCheck
import dagger.Reusable
import me.proton.core.network.domain.ApiResult
import javax.inject.Inject

/**
 * Sends the report to the SyncVPN server: POST /bug-reports when signed in, POST /contact for guests.
 * Neither takes the app's text logs, so no log is attached.
 */
@Reusable
class PrepareAndPostBugReport @Inject constructor(
    private val currentUser: CurrentUser,
    private val api: SyncVpnApi,
    private val session: SyncVpnSession,
    private val telephony: TelephonyManager?,
    private val isTv: IsTvCheck,
) {

    suspend operator fun invoke(email: String, userGeneratedDescription: String): ApiResult<GenericResponse> {
        val description = buildString {
            append(userGeneratedDescription)
            append("\n\nEmail: $email")
            append("\nApp: ${if (isTv()) "Android TV" else "Android"} ${BuildConfig.VERSION_NAME}")
            append("\nAndroid ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
            currentUser.vpnUser()?.userTierName?.let { append("\nPlan: $it") }
            telephony?.networkOperatorName?.takeIf { it.isNotBlank() }?.let { append("\nMobile network: $it") }
        }
        val result = if (session.token == null) {
            api.contact(ContactRequest("technical", email.substringBefore('@'), email, description))
        } else {
            val section = sectionFor(userGeneratedDescription.lineSequence().firstOrNull().orEmpty())
            val first = api.bugReport(section, description)
            // "connection" is the section the server documents; use it if ours is not accepted.
            if (first is SyncVpnResult.Failure && first.httpCode == 422 && section != FALLBACK_SECTION) {
                api.bugReport(FALLBACK_SECTION, description)
            } else {
                first
            }
        }
        return when (result) {
            is SyncVpnResult.Success -> ApiResult.Success(GenericResponse(SUCCESS_CODE))
            is SyncVpnResult.Failure ->
                if (result.error == SyncVpnError.NETWORK) ApiResult.Error.Connection()
                else ApiResult.Error.Http(result.httpCode, result.message.orEmpty())
        }
    }

    private fun sectionFor(category: String) = when {
        category.contains("speed", ignoreCase = true) -> "speed"
        category.contains("stream", ignoreCase = true) -> "streaming"
        category.contains("connect", ignoreCase = true) -> FALLBACK_SECTION
        else -> "app"
    }

    private companion object {
        const val FALLBACK_SECTION = "connection"
        const val SUCCESS_CODE = 1000
    }
}
