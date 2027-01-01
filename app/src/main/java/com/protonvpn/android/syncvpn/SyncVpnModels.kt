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
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// ---- Requests ----

@Serializable
data class RegisterDeviceRequest(
    @SerialName("device_id") val deviceId: String,
    val name: String,
    val platform: String = "android",
    val manufacturer: String? = null,
    val model: String? = null,
    @SerialName("os_version") val osVersion: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("app_build") val appBuild: String? = null,
    val architecture: String? = null,
    val locale: String? = null,
    val language: String,
    val timezone: String? = null,
    @SerialName("push_token") val pushToken: String? = null,
    @SerialName("onesignal_subscription_id") val oneSignalSubscriptionId: String? = null,
)

@Serializable
data class EmailLoginRequest(val email: String, val password: String)

@Serializable
data class CodeLoginRequest(val code: String)

@Serializable
data class GoogleLoginRequest(@SerialName("id_token") val idToken: String)

@Serializable
data class TwoFactorRequest(
    @SerialName("two_factor_token") val twoFactorToken: String,
    val code: String,
)

@Serializable
data class ForgotPasswordRequest(val email: String)

@Serializable
data class VerifyRecoveryCodeRequest(val email: String, val code: String)

@Serializable
data class WebAppStatusRequest(
    val key: String,
    @SerialName("poll_token") val pollToken: String,
)

/** protocol: "WireGuard" or "OpenVpn". transport ("tcp"/"udp") only for OpenVpn creation. */
@Serializable
data class AccountRequest(
    @SerialName("server_id") val serverId: Int? = null,
    val protocol: String? = null,
    val transport: String? = null,
)

@Serializable
data class CityAccountRequest(
    @SerialName("country_id") val countryId: Int,
    val city: String,
    val protocol: String,
    val transport: String? = null,
)

@Serializable
data class DnsFiltersRequest(
    @SerialName("block_ads") val blockAds: Boolean,
    @SerialName("block_gambling") val blockGambling: Boolean,
    @SerialName("block_threats") val blockThreats: Boolean,
    @SerialName("block_adult") val blockAdult: Boolean,
    @SerialName("block_crypto_exchanges") val blockCryptoExchanges: Boolean = false,
    @SerialName("block_gaming") val blockGaming: Boolean = false,
    @SerialName("block_social_networks") val blockSocialNetworks: Boolean = false,
)

// ---- Responses ----

@Serializable
data class SyncVpnDevice(
    val id: Int = 0,
    @SerialName("device_id") val deviceId: String = "",
    val name: String? = null,
    val platform: String? = null,
    val language: String? = null,
    val status: Boolean = false,
)

@Serializable
data class SyncVpnSandbox(
    val enabled: Boolean = false,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("max_accounts") val maxAccounts: Int? = null,
    val banner: String? = null,
    @SerialName("remaining_time") val remainingTime: RemainingTime? = null,
)

@Serializable
data class RemainingTime(val value: Int, val unit: String)

@Serializable
data class SyncVpnSubscription(
    @SerialName("plan_id") val planId: Int? = null,
    @SerialName("plan_name") val planName: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("max_devices") val maxDevices: Int? = null,
)

@Serializable
data class SyncVpnUser(
    val name: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val address: String? = null,
    @SerialName("password_set") val passwordSet: Boolean = false,
    @SerialName("purchase_account_token") val purchaseAccountToken: String? = null,
    @SerialName("google_obfuscated_account_id") val googleObfuscatedAccountId: String? = null,
    @SerialName("referral_code") val referralCode: String? = null,
    val sandbox: SyncVpnSandbox? = null,
    @SerialName("subscription_type") val subscriptionType: String = "free",
    @SerialName("is_pro") val isPro: Boolean = false,
    val subscription: SyncVpnSubscription? = null,
)

/** Body of a successful login (200) or of a 2FA challenge (202); only one group of fields is set. */
@Serializable
data class AuthData(
    // Login success
    val token: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val user: SyncVpnUser? = null,
    val device: SyncVpnDevice? = null,
    val devices: List<SyncVpnDevice> = emptyList(),
    // 2FA challenge
    @SerialName("two_factor_token") val twoFactorToken: String? = null,
    @SerialName("code_length") val codeLength: Int? = null,
    @SerialName("expires_in") val expiresIn: Int? = null,
    // Browser login polling
    val state: String? = null,
    @SerialName("is_logged_in") val isLoggedIn: Boolean = false,
    @SerialName("purchase_completed") val purchaseCompleted: Boolean = false,
)

@Serializable
data class AuthResponse(
    val status: Boolean = false,
    @SerialName("requires_login") val requiresLogin: Boolean = false,
    @SerialName("requires_two_factor") val requiresTwoFactor: Boolean = false,
    @SerialName("next_step") val nextStep: String? = null,
    val message: String? = null,
    val data: AuthData? = null,
)

@Serializable
data class DeviceRegisterResponse(
    val status: Boolean = false,
    @SerialName("requires_login") val requiresLogin: Boolean = true,
    val language: String? = null,
    val data: DeviceRegisterData? = null,
)

@Serializable
data class DeviceRegisterData(val device: SyncVpnDevice? = null)

@Serializable
data class WebAppCreateData(
    val key: String,
    @SerialName("verification_url") val verificationUrl: String,
    @SerialName("expires_in") val expiresIn: Int = 300,
    @SerialName("poll_interval") val pollInterval: Int = 3,
    @SerialName("status_url") val statusUrl: String? = null,
    // The server returns the poll token only once, in this response. Never log it or put it in a URL.
    @SerialName("poll_token") val pollToken: String? = null,
)

@Serializable
data class WebAppCreateResponse(val status: Boolean = false, val data: WebAppCreateData? = null)

@Serializable
data class MeResponse(val status: Boolean = false, val data: MeData? = null)

@Serializable
data class MeData(
    val user: SyncVpnUser? = null,
    val device: SyncVpnDevice? = null,
    val dns: DnsInfo? = null,
    @SerialName("dns_filters") val dnsFilters: DnsFiltersData? = null,
)

@Serializable
data class DnsInfo(
    @SerialName("profile_mask") val profileMask: Int = 0,
    val transport: String = "plain",
    val port: Int = 53,
    @SerialName("primary_dns") val primaryDns: String? = null,
    @SerialName("secondary_dns") val secondaryDns: String? = null,
    @SerialName("primary_dns_ipv6") val primaryDnsIpv6: String? = null,
    @SerialName("secondary_dns_ipv6") val secondaryDnsIpv6: String? = null,
    val doh: String? = null,
)

@Serializable
data class DnsFilters(
    @SerialName("block_ads") val blockAds: Boolean = false,
    @SerialName("block_gambling") val blockGambling: Boolean = false,
    @SerialName("block_threats") val blockThreats: Boolean = false,
    @SerialName("block_adult") val blockAdult: Boolean = false,
    @SerialName("block_crypto_exchanges") val blockCryptoExchanges: Boolean = false,
    @SerialName("block_gaming") val blockGaming: Boolean = false,
    @SerialName("block_social_networks") val blockSocialNetworks: Boolean = false,
)

@Serializable
data class DnsFiltersData(
    @SerialName("account_name") val accountName: String? = null,
    @SerialName("subscription_active") val subscriptionActive: Boolean = false,
    @SerialName("can_update") val canUpdate: Boolean = false,
    val filters: DnsFilters = DnsFilters(),
    @SerialName("settings_revision") val settingsRevision: Int = 0,
    val dns: DnsInfo? = null,
    @SerialName("dns_servers") val dnsServers: List<String> = emptyList(),
)

@Serializable
data class DnsFiltersResponse(
    val status: Boolean = false,
    val filters: DnsFilters = DnsFilters(),
    val dns: DnsInfo? = null,
    @SerialName("dns_servers") val dnsServers: List<String> = emptyList(),
    @SerialName("settings_revision") val settingsRevision: Int = 0,
    val data: DnsFiltersData? = null,
)

// ---- Servers ----

@Serializable
data class SyncVpnCountryRef(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("short_name") val shortName: String? = null,
)

/**
 * An entry of `data`: normally a country with cities -> servers (GET /servers). Older backends and
 * GET /servers/pro send a flat server list instead (like the Windows client's ServerCatalogConverter),
 * so the server fields are accepted here too.
 */
@Serializable
data class SyncVpnCountry(
    val id: Int = 0,
    val name: String = "",
    val flag: String? = null,
    val emoji: String? = null,
    @SerialName("short_name") val shortName: String? = null,
    val cities: List<SyncVpnCity> = emptyList(),
    // Flat-server fields:
    val country: SyncVpnCountryRef? = null,
    val city: String? = null,
    val datacenter: String? = null,
    val location: SyncVpnLocation? = null,
    val protocols: List<String> = emptyList(),
    @Serializable(with = LenientIntSerializer::class) val free: Int = 0,
    val rate: Double = 0.0,
    @SerialName("usage_percent") @Serializable(with = LenientIntSerializer::class) val usagePercent: Int = 0,
    @SerialName("is_dedicated_ip_server") val isDedicatedIpServer: Boolean = false,
    val category: String? = null,
)

@Serializable
data class SyncVpnCity(val name: String? = null, val servers: List<SyncVpnServer> = emptyList())

@Serializable
data class SyncVpnLocation(val lat: Double = 0.0, @SerialName("long") val lon: Double = 0.0)

@Serializable
data class SyncVpnServer(
    val id: Int,
    val name: String,
    val city: String? = null,
    val datacenter: String? = null,
    val country: SyncVpnCountryRef? = null,
    val location: SyncVpnLocation? = null,
    val protocols: List<String> = emptyList(),
    @Serializable(with = LenientIntSerializer::class) val free: Int = 0,
    val rate: Double = 0.0,
    @SerialName("accounts_count") @Serializable(with = LenientIntSerializer::class) val accountsCount: Int = 0,
    @SerialName("max_accounts") @Serializable(with = LenientIntSerializer::class) val maxAccounts: Int = 0,
    @SerialName("usage_percent") @Serializable(with = LenientIntSerializer::class) val usagePercent: Int = 0,
    @SerialName("is_dedicated_ip_server") val isDedicatedIpServer: Boolean = false,
    val category: String = "pro",
)

@Serializable
data class ServerGroups(
    val free: List<SyncVpnCountry> = emptyList(),
    val pro: List<SyncVpnCountry> = emptyList(),
    val max: List<SyncVpnCountry> = emptyList(),
    val business: List<SyncVpnCountry> = emptyList(),
)

@Serializable
data class ServersResponse(
    val status: Boolean = false,
    val data: List<SyncVpnCountry> = emptyList(),
    @SerialName("server_groups") @Serializable(with = LenientServerGroupsSerializer::class)
    val serverGroups: ServerGroups = ServerGroups(),
)

// ---- Account (VPN configuration) ----

@Serializable
data class WireGuardInterface(
    @SerialName("private_key") val privateKey: String? = null,
    @SerialName("public_key") val publicKey: String? = null,
    val address: String? = null,
    val dns: List<String> = emptyList(),
    val mtu: Int? = null,
)

@Serializable
data class WireGuardPeer(
    @SerialName("public_key") val publicKey: String? = null,
    val endpoint: String? = null,
    val port: Int? = null,
    @SerialName("available_ports") val availablePorts: List<Int> = emptyList(),
    @SerialName("allowed_ips") val allowedIps: List<String> = emptyList(),
    @SerialName("persistent_keepalive") val persistentKeepalive: Int? = null,
)

@Serializable
data class WireGuardConfig(
    @SerialName("interface") val wgInterface: WireGuardInterface? = null,
    val peer: WireGuardPeer? = null,
    val configuration: String? = null,
)

@Serializable
data class OpenVpnConfig(
    val transport: String? = null,
    val remote: String? = null,
    val port: Int? = null,
    @SerialName("available_ports") val availablePorts: List<Int> = emptyList(),
    val username: String? = null,
    val password: String? = null,
    val configuration: String? = null,
    val dns: List<String> = emptyList(),
)

@Serializable
data class Ikev2Config(
    val server: String? = null,
    val username: String? = null,
    val password: String? = null,
    @SerialName("ca_certificate") val caCertificate: String? = null,
    @SerialName("client_certificate") val clientCertificate: String? = null,
    @SerialName("client_certificate_password") val clientCertificatePassword: String? = null,
)

@Serializable
data class DedicatedIp(val ipv4: String? = null, val ipv6: String? = null)

@Serializable
data class VpnAccount(
    val name: String? = null,
    val username: String? = null,
    val protocol: String,
    val transport: String? = null,
    val config: String? = null,
    val free: Boolean = true,
    val country: String? = null,
    @SerialName("server_id") val serverId: Int? = null,
    @SerialName("server_hostname") val serverHostname: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    val status: Boolean = true,
    val wireguard: WireGuardConfig? = null,
    val openvpn: OpenVpnConfig? = null,
    val ikev2: Ikev2Config? = null,
    @SerialName("dns_servers") val dnsServers: List<String> = emptyList(),
    val dns: DnsInfo? = null,
    val dedicateip: Boolean = false,
    @SerialName("dedicated_ip") val dedicatedIp: DedicatedIp? = null,
)

@Serializable
data class AccountData(
    val account: VpnAccount? = null,
    @SerialName("server_free") val serverFree: Boolean? = null,
    val user: SyncVpnUser? = null,
)

@Serializable
data class AccountResponse(
    val status: Boolean = false,
    val replayed: Boolean = false,
    val message: String? = null,
    val data: AccountData? = null,
)

/** Error body shared by all endpoints that return JSON errors. */
@Serializable
data class ApiErrorBody(
    val status: Boolean = false,
    @SerialName("error_code") val errorCode: String? = null,
    val message: String? = null,
    val retryable: Boolean = false,
    @SerialName("requires_login") val requiresLogin: Boolean = false,
    @SerialName("force_logout") val forceLogout: Boolean = false,
    @SerialName("requires_device_registration") val requiresDeviceRegistration: Boolean = false,
    @SerialName("retry_after") val retryAfter: Int? = null,
)


/** Accepts ints sent as bool (true/false), decimals (12.5) or numeric strings. */
object LenientIntSerializer : JsonTransformingSerializer<Int>(Int.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val p = element as? JsonPrimitive ?: return JsonPrimitive(0)
        p.booleanOrNull?.let { return JsonPrimitive(if (it) 1 else 0) }
        p.doubleOrNull?.let { return JsonPrimitive(it.toInt()) }
        return JsonPrimitive(0)
    }
}

/** PHP sends an empty object as `[]`; treat anything that is not an object as "no groups". */
object LenientServerGroupsSerializer : JsonTransformingSerializer<ServerGroups>(ServerGroups.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonObject) element else JsonObject(emptyMap())
}

@Serializable
data class BugReportRequest(val section: String, val description: String)

@Serializable
data class ContactRequest(val section: String, val name: String, val email: String, val description: String)
