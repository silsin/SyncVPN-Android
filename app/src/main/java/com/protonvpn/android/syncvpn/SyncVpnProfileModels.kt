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

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** PATCH /profile. Fields left null are not sent and stay unchanged; an empty phone/address clears it. */
@Serializable
data class UpdateProfileRequest(
    val name: String? = null,
    val phone: String? = null,
    val address: String? = null,
    @SerialName("current_password") val currentPassword: String? = null,
    val password: String? = null,
    @SerialName("password_confirmation") val passwordConfirmation: String? = null,
)

@Serializable
data class UpdateProfileData(val user: SyncVpnUser? = null)

@Serializable
data class UpdateProfileResponse(
    val status: Boolean = false,
    val message: String? = null,
    val data: UpdateProfileData? = null,
)

/** POST /auth/web-login. Which page of the website the signed-in link should open. */
@Serializable
data class WebLoginLinkRequest(val link: String = "profile")

/**
 * Response of POST /auth/web-login. The field that holds the URL isn't pinned down, so [url] accepts the
 * usual names at the top level or under "data" (same approach as the Windows client).
 */
@Serializable
data class WebLoginLinkResponse(
    val status: Boolean = false,
    val message: String? = null,
    val data: JsonElement? = null,
    val url: String? = null,
    val link: String? = null,
    @SerialName("login_url") val loginUrl: String? = null,
    @SerialName("redirect_url") val redirectUrl: String? = null,
    @SerialName("web_url") val webUrl: String? = null,
) {
    fun resolveUrl(): String? {
        val nested = when (data) {
            is JsonPrimitive -> listOf(data.contentOrNull)
            is JsonObject -> URL_FIELDS.map { (data[it] as? JsonPrimitive)?.contentOrNull }
            else -> emptyList()
        }
        return (nested + listOf(url, link, loginUrl, redirectUrl, webUrl))
            .firstOrNull { it != null && (it.startsWith("https://") || it.startsWith("http://")) }
    }

    companion object {
        val URL_FIELDS = listOf("url", "link", "login_url", "redirect_url", "web_url", "verification_url")
    }
}
