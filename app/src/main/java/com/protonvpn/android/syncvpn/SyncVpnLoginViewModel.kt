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

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LoginMode { EMAIL, CODE }

sealed interface LoginStep {
    data object Welcome : LoginStep
    data object SignUp : LoginStep
    data object Credentials : LoginStep
    data class TwoFactor(val challengeToken: String, val codeLength: Int) : LoginStep
    data object RecoveryEmail : LoginStep
    data class RecoveryCode(val email: String) : LoginStep
    data object RecoveryDone : LoginStep
    data class WebWaiting(val verificationUrl: String, val expiresAtMs: Long, val register: Boolean) : LoginStep
    data object WebDone : LoginStep
}

data class LoginUiState(
    val step: LoginStep = LoginStep.Welcome,
    val mode: LoginMode = LoginMode.EMAIL,
    val isLoading: Boolean = false,
    @StringRes val errorRes: Int? = null,
    /** Server-provided message used when there is no specific string for the error. */
    val errorText: String? = null,
)

/** One-off UI events. */
sealed interface LoginEvent {
    /** Login finished: the device token is stored. The host should close the screen / go to the app. */
    data object LoggedIn : LoginEvent
    /** Open this URL in the browser (no custom headers, nothing else added). */
    data class OpenBrowser(val url: String) : LoginEvent
}

@HiltViewModel
class SyncVpnLoginViewModel @Inject constructor(
    private val api: SyncVpnApi,
    private val registrar: SyncVpnDeviceRegistrar,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private val _events = Channel<LoginEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var webPollJob: Job? = null

    fun setMode(mode: LoginMode) = _state.update { it.copy(mode = mode, errorRes = null, errorText = null) }

    fun showGoogleUnavailable() = _state.update {
        it.copy(isLoading = false, errorRes = R.string.sv_error_google_unavailable, errorText = null)
    }

    /** Shows the real reason Google sign-in failed, so a misconfigured OAuth client is visible. */
    fun showGoogleFailed(message: String?) = _state.update {
        it.copy(isLoading = false, errorRes = null, errorText = "Google sign-in failed: ${message ?: "unknown error"}")
    }

    fun showGoogleNotConfigured() = _state.update {
        it.copy(isLoading = false, errorRes = R.string.sv_error_google_not_configured, errorText = null)
    }

    fun clearError() = _state.update { it.copy(errorRes = null, errorText = null) }

    // ---- Credentials ----

    fun loginWithEmail(email: String, password: String) {
        if (email.isBlank() || password.isEmpty()) return
        launchAuth { api.login(email.trim(), password) }
    }

    fun loginWithCode(code: String) {
        val normalized = code.filter { it.isLetterOrDigit() }.uppercase()
        if (normalized.length != CODE_LENGTH) {
            _state.update { it.copy(errorRes = R.string.sv_error_invalid_credentials, errorText = null) }
            return
        }
        launchAuth { api.loginWithCode(normalized) }
    }

    /** Called by the host once it obtained a Google ID token (Credential Manager / Google Sign-In). */
    fun registerWithGoogle(idToken: String) {
        android.util.Log.i("SyncAuth", "sending Google id token to /auth/google/register")
        launchAuth { api.registerWithGoogle(idToken) }
    }

    fun loginWithGoogle(idToken: String) {
        android.util.Log.i("SyncAuth", "sending Google id token to /auth/google")
        launchAuth { api.loginWithGoogle(idToken) }
    }

    fun verifyTwoFactor(code: String) {
        val step = _state.value.step as? LoginStep.TwoFactor ?: return
        val digits = code.filter { it.isDigit() }
        if (digits.length != step.codeLength) {
            _state.update { it.copy(errorRes = R.string.sv_error_invalid_code, errorText = null) }
            return
        }
        launchAuth { api.verifyTwoFactor(step.challengeToken, digits) }
    }

    // ---- Browser login ----

    fun showSignIn() = _state.update { it.copy(step = LoginStep.Credentials, errorRes = null, errorText = null) }

    fun showSignUp() = _state.update { it.copy(step = LoginStep.SignUp, errorRes = null, errorText = null) }

    /** Step back: sign-in / sign-up return to the welcome screen, the other steps to sign-in. */
    fun back() {
        webPollJob?.cancel()
        _state.update {
            val target = when (it.step) {
                LoginStep.Credentials, LoginStep.SignUp, LoginStep.Welcome -> LoginStep.Welcome
                else -> LoginStep.Credentials
            }
            it.copy(step = target, isLoading = false, errorRes = null, errorText = null)
        }
    }

    fun startWebRegister() = startWebLogin(register = true)

    fun startWebLogin(register: Boolean = false) {
        webPollJob?.cancel()
        webPollJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorRes = null, errorText = null) }
            registrar.ensureRegistered()?.let { return@launch fail(it) }
            when (val r = if (register) api.startWebRegister() else api.startWebLogin()) {
                is SyncVpnResult.Failure -> fail(r)
                is SyncVpnResult.Success -> {
                    val data = r.value.data
                    val pollToken = data?.pollToken
                    if (data == null || pollToken == null) {
                        _state.update { it.copy(isLoading = false, errorRes = R.string.sv_error_generic) }
                        return@launch
                    }
                    _state.update { it.copy(isLoading = false, step = LoginStep.WebWaiting(data.verificationUrl, System.currentTimeMillis() + data.expiresIn * 1000L, register)) }
                    _events.send(LoginEvent.OpenBrowser(data.verificationUrl))
                    pollWebLogin(data.key, pollToken, data.pollInterval, data.expiresIn)
                }
            }
        }
    }

    fun reopenBrowser() {
        (_state.value.step as? LoginStep.WebWaiting)?.let {
            _events.trySend(LoginEvent.OpenBrowser(it.verificationUrl))
        }
    }

    private suspend fun pollWebLogin(key: String, pollToken: String, intervalSeconds: Int, expiresInSeconds: Int) {
        val intervalMs = (intervalSeconds.coerceAtLeast(MIN_POLL_SECONDS)) * 1000L
        val deadline = System.currentTimeMillis() + expiresInSeconds * 1000L + intervalMs
        while (System.currentTimeMillis() < deadline) {
            delay(intervalMs)
            when (val r = api.pollWebLogin(key, pollToken)) {
                is SyncVpnResult.Success -> {
                    if (r.httpCode == 200 && r.value.data?.token != null) {
                        _state.update { it.copy(step = LoginStep.WebDone) }
                        delay(DONE_SCREEN_MS)
                        _events.send(LoginEvent.LoggedIn)
                        return
                    }
                    // 202: still pending, keep polling
                }
                is SyncVpnResult.Failure -> when (r.error) {
                    SyncVpnError.NETWORK, SyncVpnError.RATE_LIMITED, SyncVpnError.UNAVAILABLE -> Unit // retry
                    else -> {
                        _state.update { it.copy(step = LoginStep.Credentials) }
                        return fail(r)
                    }
                }
            }
        }
        _state.update { it.copy(step = LoginStep.Credentials, errorRes = R.string.sv_error_expired, errorText = null) }
    }

    // ---- Recovery ----

    fun openRecovery() = _state.update { it.copy(step = LoginStep.RecoveryEmail, errorRes = null, errorText = null) }

    fun requestRecoveryCode(email: String) {
        if (email.isBlank()) return
        val trimmed = email.trim()
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorRes = null, errorText = null) }
            registrar.ensureRegistered()?.let { return@launch fail(it) }
            when (val r = api.forgotPassword(trimmed)) {
                is SyncVpnResult.Failure -> fail(r)
                // The response is identical whether or not the email exists, by design.
                is SyncVpnResult.Success -> _state.update { it.copy(isLoading = false, step = LoginStep.RecoveryCode(trimmed)) }
            }
        }
    }

    fun verifyRecoveryCode(code: String) {
        val step = _state.value.step as? LoginStep.RecoveryCode ?: return
        val normalized = code.filter { it.isLetterOrDigit() }.uppercase()
        if (normalized.length != RECOVERY_CODE_LENGTH) {
            _state.update { it.copy(errorRes = R.string.sv_error_invalid_code, errorText = null) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorRes = null, errorText = null) }
            when (val r = api.verifyRecoveryCode(step.email, normalized)) {
                is SyncVpnResult.Failure -> fail(r)
                is SyncVpnResult.Success -> _state.update {
                    it.copy(isLoading = false, step = LoginStep.RecoveryDone, mode = LoginMode.CODE)
                }
            }
        }
    }

    /** Back/cancel from any secondary step to the credentials screen. */
    fun backToCredentials() {
        webPollJob?.cancel()
        _state.update { it.copy(step = LoginStep.Credentials, isLoading = false, errorRes = null, errorText = null) }
    }

    // ---- Internals ----

    private fun launchAuth(block: suspend () -> SyncVpnResult<AuthResponse>) {
        if (_state.value.isLoading) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorRes = null, errorText = null) }
            registrar.ensureRegistered()?.let { return@launch fail(it) }
            var result = block()
            // The backend forgot this device (e.g. data wipe on the server): register again, retry once.
            if (result is SyncVpnResult.Failure && result.error == SyncVpnError.DEVICE_NOT_REGISTERED) {
                registrar.ensureRegistered(force = true)?.let { return@launch fail(it) }
                result = block()
            }
            android.util.Log.i(
                "SyncAuth",
                when (result) {
                    is SyncVpnResult.Failure -> "auth failed: ${result.error} ${result.message}"
                    is SyncVpnResult.Success -> "auth ok: http ${result.httpCode}, token=${result.value.data?.token != null}"
                },
            )
            when (result) {
                is SyncVpnResult.Failure -> fail(result)
                is SyncVpnResult.Success -> handleAuthSuccess(result)
            }
        }
    }

    private suspend fun handleAuthSuccess(result: SyncVpnResult.Success<AuthResponse>) {
        val body = result.value
        val data = body.data
        when {
            result.httpCode == 202 && body.requiresTwoFactor && data?.twoFactorToken != null -> {
                _state.update {
                    it.copy(
                        isLoading = false,
                        step = LoginStep.TwoFactor(data.twoFactorToken, data.codeLength ?: DEFAULT_2FA_LENGTH),
                    )
                }
            }
            data?.token != null -> { // token already stored by SyncVpnApi
                _state.update { it.copy(isLoading = false) }
                _events.send(LoginEvent.LoggedIn)
            }
            else -> _state.update { it.copy(isLoading = false, errorRes = R.string.sv_error_generic, errorText = null) }
        }
    }

    private fun fail(failure: SyncVpnResult.Failure) {
        val res = failure.errorRes()
        _state.update {
            it.copy(
                isLoading = false,
                errorRes = res,
                errorText = if (res == null) failure.message else null,
            )
        }
    }

    override fun onCleared() {
        webPollJob?.cancel()
    }

    private companion object {
        const val CODE_LENGTH = 16
        const val RECOVERY_CODE_LENGTH = 6
        const val DEFAULT_2FA_LENGTH = 6
        const val MIN_POLL_SECONDS = 3
        const val DONE_SCREEN_MS = 1400L
    }
}

/** Maps a failure to a localized message. Null means "show the server message instead". */
@StringRes
fun SyncVpnResult.Failure.errorRes(): Int? = when (error) {
    SyncVpnError.NETWORK -> R.string.sv_error_network
    SyncVpnError.INVALID_APP_TOKEN -> R.string.sv_error_app_config
    SyncVpnError.AUTH_REQUIRED -> R.string.sv_error_invalid_credentials
    SyncVpnError.BLOCKED -> R.string.sv_error_blocked
    SyncVpnError.RATE_LIMITED -> R.string.sv_error_rate_limited
    SyncVpnError.UNAVAILABLE -> R.string.sv_error_maintenance
    SyncVpnError.EXPIRED -> R.string.sv_error_expired
    // Validation failures are not only about codes: show what the server says when it says something.
    SyncVpnError.VALIDATION -> if (message.isNullOrBlank()) R.string.sv_error_invalid_code else null
    SyncVpnError.CONFLICT -> if (errorCode == "DEVICE_LIMIT_REACHED") R.string.sv_error_device_limit else null
    SyncVpnError.FORBIDDEN ->
        if (errorCode == "LOGIN_CODE_DISABLED") R.string.sv_error_code_login_disabled else null
    SyncVpnError.DEVICE_NOT_REGISTERED, SyncVpnError.UNKNOWN -> R.string.sv_error_generic
}
