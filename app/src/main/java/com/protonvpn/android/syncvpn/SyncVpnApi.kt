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

import com.protonvpn.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.InputStream
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Why a request failed, mapped from the HTTP codes / error_code values in the SyncVPN API docs. */
enum class SyncVpnError {
    /** 404 HTML page: the AppToken is missing or wrong. A build/config problem, not a user problem. */
    INVALID_APP_TOKEN,
    /** 401 AUTHENTICATION_REQUIRED: show the login screen (never a purchase prompt). */
    AUTH_REQUIRED,
    /** 403 force_logout / blocked: local session was cleared, direct the user to support. */
    BLOCKED,
    /** 403 other (PRO_SERVER_REQUIRED, MAX_SERVER_REQUIRED, ACTIVE_SUBSCRIPTION_REQUIRED, SANDBOX_*, ...). */
    FORBIDDEN,
    /** 422 requires_device_registration: call registerDevice() and retry. */
    DEVICE_NOT_REGISTERED,
    /** 422 validation or wrong/expired code. */
    VALIDATION,
    /** 409: DEVICE_LIMIT_REACHED, ACCOUNT_LIMIT_REACHED, DNS_PROFILE_UNAVAILABLE, purchase conflicts, ... */
    CONFLICT,
    /** 410 WEB_LOGIN_EXPIRED. */
    EXPIRED,
    /** 429 rate limit. */
    RATE_LIMITED,
    /** 503 SYSTEM_MAINTENANCE (use retryAfterSeconds) or temporary provisioning failure. */
    UNAVAILABLE,
    /** No connectivity, timeout, TLS failure. */
    NETWORK,
    UNKNOWN,
}

sealed class SyncVpnResult<out T> {
    /** [httpCode] 200/201 = done, 202 = a further step is needed (2FA, pending web login, queued). */
    data class Success<T>(val value: T, val httpCode: Int) : SyncVpnResult<T>()

    data class Failure(
        val error: SyncVpnError,
        val httpCode: Int,
        val errorCode: String? = null,
        val message: String? = null,
        val retryable: Boolean = false,
        val retryAfterSeconds: Int? = null,
    ) : SyncVpnResult<Nothing>()
}

/**
 * Thin client for https://syncvpn.com/api. Every request carries the `token` (AppToken) header, and
 * `Deviceid` (all calls except /devices/register). `Authorization: Bearer` is added when logged in.
 *
 * Uses plain OkHttp + kotlinx.serialization on purpose: no extra Gradle dependencies.
 */
@OptIn(ExperimentalSerializationApi::class)
@Singleton
class SyncVpnApi @Inject constructor(
    private val session: SyncVpnSession,
) {
    /** Last known SyncShield (DNS filter) settings of the account; null until loaded. */
    private val _shieldFilters = kotlinx.coroutines.flow.MutableStateFlow<DnsFilters?>(null)
    val shieldFilters: kotlinx.coroutines.flow.StateFlow<DnsFilters?> = _shieldFilters

    private val _shieldChanges = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    /** A change saved from this app: the running connection has to be made again to use it. */
    val shieldChanges: kotlinx.coroutines.flow.SharedFlow<Unit> = _shieldChanges

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false // omit null fields from requests
        encodeDefaults = true // fields like platform="android" and filter flags must always be sent
        coerceInputValues = true
    }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val baseUrl = BuildConfig.SYNCVPN_API_URL.let { if (it.endsWith("/")) it else "$it/" }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS) // account creation can take several seconds server-side
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    /**
     * POST /account runs while connecting or switching protocols, when a pooled connection may belong to a network
     * or tunnel that is gone. Never reuse one, and give up quickly so the user is not left waiting.
     */
    private val accountClient = client.newBuilder()
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Connections opened before the VPN connected or disconnected are dead: drop them. */
    fun dropIdleConnections() = client.connectionPool.evictAll()

    private val uploadClient = client.newBuilder()
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    // ---- Device ----
    suspend fun registerDevice(body: RegisterDeviceRequest) =
        call("devices/register", "POST", body, RegisterDeviceRequest.serializer(), DeviceRegisterResponse.serializer(), sendDeviceId = false)
            .also { if (it is SyncVpnResult.Success) session.deviceRegistered = true }

    // ---- Auth ----
    suspend fun login(email: String, password: String) =
        authCall("auth/login", EmailLoginRequest(email, password), EmailLoginRequest.serializer())

    suspend fun loginWithCode(code: String) =
        authCall("auth/code-login", CodeLoginRequest(code), CodeLoginRequest.serializer())

    suspend fun loginWithGoogle(idToken: String) =
        authCall("auth/google", GoogleLoginRequest(idToken), GoogleLoginRequest.serializer())

    /** POST /auth/google/register: creates a membership from a verified Google ID token (201 carries the device token). */
    suspend fun registerWithGoogle(idToken: String) =
        authCall("auth/google/register", GoogleLoginRequest(idToken), GoogleLoginRequest.serializer())

    suspend fun verifyTwoFactor(twoFactorToken: String, code: String) =
        authCall("auth/2fa/verify", TwoFactorRequest(twoFactorToken, code), TwoFactorRequest.serializer())

    suspend fun forgotPassword(email: String) =
        call("auth/password/forgot", "POST", ForgotPasswordRequest(email), ForgotPasswordRequest.serializer(), kotlinx.serialization.json.JsonObject.serializer())

    suspend fun verifyRecoveryCode(email: String, code: String) =
        call("auth/password/verify", "POST", VerifyRecoveryCodeRequest(email, code), VerifyRecoveryCodeRequest.serializer(), kotlinx.serialization.json.JsonObject.serializer())

    /** Starts browser login. Open only `verificationUrl`, with no extra headers; keep pollToken out of logs/URLs. */
    suspend fun startWebLogin() =
        call<Unit, WebAppCreateResponse>("auth/web-app", "POST", null, null, WebAppCreateResponse.serializer())

    /** Starts browser sign-up (same response shape as [startWebLogin]). */
    suspend fun startWebRegister() =
        call<Unit, WebAppCreateResponse>("auth/web-app/register", "POST", null, null, WebAppCreateResponse.serializer())

    /** Poll every ~3s. 202 = pending, 200 = logged in (token saved), 410 = expired. */
    suspend fun pollWebLogin(key: String, pollToken: String) =
        authCall("auth/web-app/status", WebAppStatusRequest(key, pollToken), WebAppStatusRequest.serializer())

    suspend fun me() = call<Unit, MeResponse>("auth/me", "GET", null, null, MeResponse.serializer())
        .also { result ->
            if (result is SyncVpnResult.Success) {
                result.value.data?.user?.let(session::saveUser)
                result.value.data?.dnsFilters?.filters?.let { _shieldFilters.value = it }
                rememberDns(result.value.data?.dnsFilters?.dns)
            }
        }

    /** PATCH /profile: name, phone, address and/or password. Refreshes the cached user on success. */
    suspend fun updateProfile(request: UpdateProfileRequest) =
        call("profile", "PATCH", request, UpdateProfileRequest.serializer(), UpdateProfileResponse.serializer())
            .also { result ->
                if (result is SyncVpnResult.Success) result.value.data?.user?.let(session::saveUser)
            }

    /** POST /auth/web-login: a link that opens the SyncVPN website already signed in. */
    suspend fun webLoginLink(link: String = "profile") =
        call("auth/web-login", "POST", WebLoginLinkRequest(link), WebLoginLinkRequest.serializer(), WebLoginLinkResponse.serializer())

    suspend fun logout(): SyncVpnResult<kotlinx.serialization.json.JsonObject> {
        val result = call<Unit, kotlinx.serialization.json.JsonObject>(
            "auth/logout", "POST", null, null, kotlinx.serialization.json.JsonObject.serializer()
        )
        // Clear locally even if the server call failed: the user asked to sign out of this device.
        session.clearToken()
        return result
    }

    // ---- Dedicated IP ----
    suspend fun dedicatedIps() = call<Unit, DipListResponse>("dedicated-ip", "GET", null, null, DipListResponse.serializer())

    /** One-time browser link to set up the dedicated IP of a purchase. */
    suspend fun dedicatedIpSetupLink(transactionId: Long) =
        call<Unit, DipSetupLinkResponse>("dedicateip?transaction_id=$transactionId", "GET", null, null, DipSetupLinkResponse.serializer())

    suspend fun removeDedicatedIp(accountName: String) = call<Unit, kotlinx.serialization.json.JsonObject>(
        "dedicated-ip/accounts/" + java.net.URLEncoder.encode(accountName, "UTF-8"), "DELETE", null, null,
        kotlinx.serialization.json.JsonObject.serializer(),
    )

    // ---- Servers ----
    /**
     * Catalog for the current user: free servers for guests and users without a subscription, the paid
     * catalog for subscribers (see the GET /servers docs). Guests only need the AppToken and Deviceid.
     */
    suspend fun servers() = call<Unit, ServersResponse>("servers", "GET", null, null, ServersResponse.serializer())

    /** Pro catalog; requires an active subscription and a device token. */
    suspend fun proServers() = call<Unit, ServersResponse>("servers/pro", "GET", null, null, ServersResponse.serializer())

    // ---- VPN account / config ----
    /** Empty request returns the active account of this device. */
    suspend fun account(request: AccountRequest = AccountRequest()) =
        call("account", "POST", request, AccountRequest.serializer(), AccountResponse.serializer(), http = accountClient)

    suspend fun accountByCity(request: CityAccountRequest) =
        call("account/city", "POST", request, CityAccountRequest.serializer(), AccountResponse.serializer())

    // ---- Support ----
    /** Signed-in users only: the server knows the sender from the token. */
    suspend fun bugReport(section: String, description: String) = call(
        "bug-reports", "POST", BugReportRequest(section, description), BugReportRequest.serializer(),
        kotlinx.serialization.json.JsonObject.serializer()
    )

    /** Contact form; works for guests too. */
    suspend fun contact(request: ContactRequest) = call(
        "contact", "POST", request, ContactRequest.serializer(), kotlinx.serialization.json.JsonObject.serializer()
    )

    // ---- DNS filters ----
    suspend fun dnsFilters() =
        call<Unit, DnsFiltersResponse>(
            "account/dns-filters", "GET", null, null, DnsFiltersResponse.serializer(), http = accountClient
        )
            .also(::rememberFilters)

    suspend fun updateDnsFilters(request: DnsFiltersRequest): SyncVpnResult<DnsFiltersResponse> {
        val before = shieldFilters.value
        val result = call(
            "account/dns-filters", "PATCH", request, DnsFiltersRequest.serializer(), DnsFiltersResponse.serializer(),
            http = accountClient
        ).also(::rememberFilters)
        if (result is SyncVpnResult.Success && shieldFilters.value != before) _shieldChanges.tryEmit(Unit)
        return result
    }

    /**
     * For the SyncShield switches outside its page: the page shows the account's DNS filters, so they change those.
     * On = level 2 of the page (malware, ads and trackers), off = nothing blocked.
     */
    suspend fun setShieldEnabled(isEnabled: Boolean) {
        // Off is always sent: a stored copy saying "already off" can be stale and would leave the account on.
        if (isEnabled) {
            // Turning on keeps a level that is already chosen on the account, so ask the server, not the copy.
            val current = (dnsFilters() as? SyncVpnResult.Success)?.value?.let { it.data?.filters ?: it.filters }
            if (current != null && current != DnsFilters()) return
        }
        updateDnsFilters(
            DnsFiltersRequest(
                blockAds = isEnabled,
                blockGambling = false,
                blockThreats = isEnabled,
                blockAdult = false,
            )
        )
    }

    private fun rememberFilters(result: SyncVpnResult<DnsFiltersResponse>) {
        if (result is SyncVpnResult.Success) {
            val r = result.value
            _shieldFilters.value = r.data?.filters ?: r.filters
            rememberDns(r.data?.dns ?: r.dns)
        }
    }

    private fun rememberDns(dns: DnsInfo?) {
        // A response without a "dns" block leaves the known servers as they are.
        val servers = listOfNotNull(dns?.primaryDns, dns?.secondaryDns).filter { it.isNotBlank() }
        if (servers.isNotEmpty()) SyncVpnClaims.shieldDns = servers
    }

    // ---- Files ----
    /**
     * POST [UPLOAD_PATH] as multipart/form-data (field `file`). [openStream] is called once per attempt.
     * [onProgress] receives 0f..1f from the IO thread.
     */
    suspend fun uploadFile(
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        openStream: () -> InputStream?,
        onProgress: (Float) -> Unit,
    ): SyncVpnResult<kotlinx.serialization.json.JsonObject> = withContext(Dispatchers.IO) {
        val stream = openStream()
            ?: return@withContext SyncVpnResult.Failure(SyncVpnError.UNKNOWN, 0, message = "Cannot read file")
        val fileBody = object : RequestBody() {
            override fun contentType(): MediaType? = mimeType.toMediaType()
            override fun contentLength(): Long = sizeBytes
            override fun writeTo(sink: BufferedSink) {
                stream.use { input ->
                    val source = input.source()
                    var written = 0L
                    while (true) {
                        val read = source.read(sink.buffer, 8192L)
                        if (read == -1L) break
                        written += read
                        sink.flush()
                        if (sizeBytes > 0) onProgress((written.toFloat() / sizeBytes).coerceIn(0f, 1f))
                    }
                }
            }
        }
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, fileBody)
            .build()
        val bearer = session.token
        val request = Request.Builder()
            .url(baseUrl + UPLOAD_PATH)
            .post(multipart)
            .header("Accept", "application/json")
            .header("token", BuildConfig.SYNCVPN_APP_TOKEN)
            .header("Deviceid", session.deviceId)
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        try {
            uploadClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val parsed = try {
                        json.decodeFromString(kotlinx.serialization.json.JsonObject.serializer(), text.ifBlank { "{}" })
                    } catch (e: Exception) {
                        kotlinx.serialization.json.JsonObject(emptyMap())
                    }
                    SyncVpnResult.Success(parsed, response.code)
                } else {
                    mapError(response.code, text, response.header("Retry-After")?.toIntOrNull(), hadToken = bearer != null)
                }
            }
        } catch (e: IOException) {
            SyncVpnResult.Failure(SyncVpnError.NETWORK, 0, message = e.message)
        }
    }

    // ---- Internals ----

    /** Login-type calls: a 200 response carries the device token, which is stored automatically. */
    private suspend fun <B> authCall(path: String, body: B, bodySerializer: KSerializer<B>): SyncVpnResult<AuthResponse> {
        val result = call(path, "POST", body, bodySerializer, AuthResponse.serializer())
        if (result is SyncVpnResult.Success && result.httpCode in 200..201) {
            result.value.data?.token?.takeIf { it.isNotEmpty() }?.let { token ->
                // Profile first, so observers of "logged in" already see the plan.
                result.value.data?.user?.let(session::saveUser)
                session.saveToken(token)
            }
        }
        return result
    }

    private suspend fun <B, R> call(
        path: String,
        method: String,
        body: B?,
        bodySerializer: KSerializer<B>?,
        responseSerializer: KSerializer<R>,
        sendDeviceId: Boolean = true,
        http: OkHttpClient = client,
    ): SyncVpnResult<R> = withContext(Dispatchers.IO) {
        val bearer = session.token
        val requestBody = when {
            body != null && bodySerializer != null -> json.encodeToString(bodySerializer, body).toRequestBody(jsonMedia)
            method == "POST" || method == "PATCH" -> "{}".toRequestBody(jsonMedia)
            else -> null
        }
        val request = Request.Builder()
            .url(baseUrl + path)
            .method(method, requestBody)
            .header("Accept", "application/json")
            .header("token", BuildConfig.SYNCVPN_APP_TOKEN)
            .apply {
                if (sendDeviceId) header("Deviceid", session.deviceId)
                if (bearer != null) header("Authorization", "Bearer $bearer")
            }
            .build()

        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val code = response.code
                if (response.isSuccessful) {
                    try {
                        SyncVpnResult.Success(json.decodeFromString(responseSerializer, text), code)
                    } catch (e: Exception) {
                        com.protonvpn.android.logging.ProtonLogger.logCustom(
                            com.protonvpn.android.logging.LogCategory.APP,
                            "SyncVPN parse error for $path: ${e.message?.take(300)} body=${text.take(200)}"
                        )
                        SyncVpnResult.Failure(SyncVpnError.UNKNOWN, code, message = "Unreadable server response")
                    }
                } else {
                    mapError(code, text, response.header("Retry-After")?.toIntOrNull(), hadToken = bearer != null)
                }
            }
        } catch (e: IOException) {
            // The pooled connection may be dead (network or VPN tunnel changed): don't reuse it for the next call.
            client.connectionPool.evictAll()
            com.protonvpn.android.logging.ProtonLogger.logCustom(
                com.protonvpn.android.logging.LogCategory.APP,
                "SyncVPN request failed: $method $path ${e.javaClass.simpleName}: ${e.message}, " +
                    "cause: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message}"
            )
            SyncVpnResult.Failure(SyncVpnError.NETWORK, 0, message = e.message)
        }
    }

    private fun mapError(code: Int, text: String, retryAfterHeader: Int?, hadToken: Boolean): SyncVpnResult.Failure {
        val err = try {
            json.decodeFromString(ApiErrorBody.serializer(), text)
        } catch (e: Exception) {
            null // e.g. the HTML 404 page
        }
        val kind = when {
            code == 404 && err == null -> SyncVpnError.INVALID_APP_TOKEN
            err?.forceLogout == true || err?.errorCode == "USER_BLOCKED" || err?.errorCode == "DEVICE_BLOCKED" -> SyncVpnError.BLOCKED
            code == 401 -> SyncVpnError.AUTH_REQUIRED
            code == 403 -> SyncVpnError.FORBIDDEN
            code == 410 -> SyncVpnError.EXPIRED
            code == 422 && err?.requiresDeviceRegistration == true -> SyncVpnError.DEVICE_NOT_REGISTERED
            code == 422 -> SyncVpnError.VALIDATION
            code == 409 -> SyncVpnError.CONFLICT
            code == 429 -> SyncVpnError.RATE_LIMITED
            code == 503 -> SyncVpnError.UNAVAILABLE
            else -> SyncVpnError.UNKNOWN
        }
        // The token is no longer valid on the server: drop it so the UI returns to login.
        if (hadToken && (kind == SyncVpnError.AUTH_REQUIRED || kind == SyncVpnError.BLOCKED)) {
            session.clearToken()
        }
        return SyncVpnResult.Failure(
            error = kind,
            httpCode = code,
            errorCode = err?.errorCode,
            message = err?.message,
            retryable = err?.retryable ?: false,
            retryAfterSeconds = err?.retryAfter ?: retryAfterHeader,
        )
    }
}

/** Relative to SYNCVPN_API_URL. Change here if the backend uses a different upload route. */
private const val UPLOAD_PATH = "files/upload"
