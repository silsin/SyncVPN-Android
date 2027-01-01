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

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.VpnSolidButton
import com.protonvpn.android.base.ui.VpnTextButton
import com.protonvpn.android.base.ui.VpnWeakSolidButton
import com.protonvpn.android.base.ui.largeScreenContentPadding
import com.protonvpn.android.base.ui.upsellGradientEnd
import com.protonvpn.android.base.ui.upsellGradientMid
import com.protonvpn.android.base.ui.upsellGradientStart
import com.protonvpn.android.redesign.base.ui.ProtonOutlinedTextField
import me.proton.core.compose.component.VerticalSpacer
import me.proton.core.compose.theme.ProtonTheme

/**
 * Login UI built with the app's own design system (same look as the existing sign-in landing screen):
 * gradient background, logo, hero title, ProtonOutlinedTextField fields and Vpn*Button buttons.
 *
 * Stateless: state and callbacks come from [SyncVpnLoginViewModel]; typed text is local to the screen.
 */
@Composable
fun SyncVpnLoginScreen(
    state: LoginUiState,
    onModeChange: (LoginMode) -> Unit,
    onEmailLogin: (email: String, password: String) -> Unit,
    onCodeLogin: (code: String) -> Unit,
    onTwoFactor: (code: String) -> Unit,
    onForgotPassword: () -> Unit,
    onSendRecoveryCode: (email: String) -> Unit,
    onVerifyRecoveryCode: (code: String) -> Unit,
    onBrowserLogin: () -> Unit,
    onReopenBrowser: () -> Unit,
    onBack: () -> Unit,
    onShowSignIn: () -> Unit,
    onShowSignUp: () -> Unit,
    onWebRegister: () -> Unit,
    modifier: Modifier = Modifier,
    onGoogle: () -> Unit = onBrowserLogin,
    onGoogleSignUp: () -> Unit = onGoogle,
) {
    LoginFrame(modifier) {
        when (val step = state.step) {
            is LoginStep.Welcome -> WelcomeStep(onLogIn = onShowSignIn, onCreateAccount = onShowSignUp)
            is LoginStep.SignUp -> SignUpStep(
                state = state,
                errorText = errorTextOrNull(state),
                onCreateAccount = onWebRegister,
                onGoogle = onGoogleSignUp,
                onSignIn = onShowSignIn,
            )
            is LoginStep.Credentials ->
                if (state.mode == LoginMode.CODE) CodeSignInStep(
                    state = state,
                    errorText = errorTextOrNull(state),
                    codeLength = CODE_LENGTH,
                    onCodeLogin = onCodeLogin,
                    onUseEmail = { onModeChange(LoginMode.EMAIL) },
                    onBrowserLogin = onBrowserLogin,
                ) else SignInStep(
                    state = state,
                    errorText = errorTextOrNull(state),
                    onEmailLogin = onEmailLogin,
                    onForgotPassword = onForgotPassword,
                    onGoogle = onGoogle,
                    onUseCode = { onModeChange(LoginMode.CODE) },
                    onCreateAccount = onShowSignUp,
                )
            is LoginStep.TwoFactor -> CodeStep(
                title = stringResource(R.string.sv_2fa_title),
                description = stringResource(R.string.sv_2fa_description, step.codeLength),
                label = stringResource(R.string.sv_2fa_code),
                button = stringResource(R.string.sv_2fa_verify),
                numeric = true,
                state = state,
                onSubmit = onTwoFactor,
                onBack = onBack,
            )
            is LoginStep.RecoveryEmail -> RecoveryEmailStep(state, errorTextOrNull(state), onSendRecoveryCode, onBack)
            is LoginStep.RecoveryCode -> RecoveryCodeStep(
                email = step.email,
                state = state,
                errorText = errorTextOrNull(state),
                onVerify = onVerifyRecoveryCode,
                onResend = { onSendRecoveryCode(step.email) },
                onBack = onBack,
            )
            is LoginStep.RecoveryDone -> RecoveryDoneStep(onBackToSignIn = onBack)
            is LoginStep.WebWaiting -> WebWaitingStep(
                url = step.verificationUrl,
                expiresAtMs = step.expiresAtMs,
                register = step.register,
                onReopen = onReopenBrowser,
                onCancel = onBack,
            )
            is LoginStep.WebDone -> WebDoneStep()
        }
    }
}

/** SyncVPN green background and centered column shared by every sign-in / sign-up step. */
@Composable
private fun LoginFrame(modifier: Modifier, content: @Composable () -> Unit) {
    AuthBackground(modifier) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            content()
            VerticalSpacer(height = 24.dp)
        }
    }
}

@Composable
private fun Header(title: String, description: String? = null) {
    Text(title, style = ProtonTheme.typography.hero, textAlign = TextAlign.Center)
    if (description != null) {
        VerticalSpacer(height = 8.dp)
        Text(
            description,
            style = ProtonTheme.typography.body1Regular,
            color = ProtonTheme.colors.textWeak,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun errorTextOrNull(state: LoginUiState): String? =
    state.errorRes?.let { stringResource(it) } ?: state.errorText

@Composable
private fun CredentialsStep(
    state: LoginUiState,
    onModeChange: (LoginMode) -> Unit,
    onEmailLogin: (String, String) -> Unit,
    onCodeLogin: (String) -> Unit,
    onForgotPassword: () -> Unit,
    onBrowserLogin: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    val error = errorTextOrNull(state)

    Header(stringResource(R.string.sv_login_title))
    VerticalSpacer(height = 24.dp)

    when (state.mode) {
        LoginMode.EMAIL -> {
            ProtonOutlinedTextField(
                value = email,
                onValueChange = { email = it },
                labelText = stringResource(R.string.sv_login_email),
                singleLine = true,
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = 16.dp)
            ProtonOutlinedTextField(
                value = password,
                onValueChange = { password = it },
                labelText = stringResource(R.string.sv_login_password),
                singleLine = true,
                enabled = !state.isLoading,
                isError = error != null,
                errorText = error,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = 24.dp)
            VpnSolidButton(
                text = stringResource(R.string.sv_login_button),
                onClick = { onEmailLogin(email, password) },
                enabled = email.isNotBlank() && password.isNotEmpty() && !state.isLoading,
                isLoading = state.isLoading,
            )
            VerticalSpacer(height = 8.dp)
            VpnTextButton(text = stringResource(R.string.sv_login_forgot), onClick = onForgotPassword)
            // "Sign in with a login code" link is hidden on purpose.
        }
        LoginMode.CODE -> {
            ProtonOutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isLetterOrDigit() }.take(CODE_LENGTH).uppercase() },
                labelText = stringResource(R.string.sv_login_code_label),
                singleLine = true,
                enabled = !state.isLoading,
                isError = error != null,
                errorText = error,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = 24.dp)
            VpnSolidButton(
                text = stringResource(R.string.sv_login_button),
                onClick = { onCodeLogin(code) },
                enabled = code.length == CODE_LENGTH && !state.isLoading,
                isLoading = state.isLoading,
            )
            VerticalSpacer(height = 8.dp)
            VpnTextButton(
                text = stringResource(R.string.sv_login_use_email),
                onClick = { onModeChange(LoginMode.EMAIL) },
            )
        }
    }

    VerticalSpacer(height = 8.dp)
    VpnWeakSolidButton(
        text = stringResource(R.string.sv_login_browser),
        onClick = onBrowserLogin,
        enabled = !state.isLoading,
        isExternalLink = true,
    )
}

@Composable
private fun CodeStep(
    title: String,
    description: String,
    label: String,
    button: String,
    numeric: Boolean,
    state: LoginUiState,
    onSubmit: (String) -> Unit,
    onBack: () -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    val error = errorTextOrNull(state)

    Header(title, description)
    VerticalSpacer(height = 24.dp)
    ProtonOutlinedTextField(
        value = code,
        onValueChange = { code = it.filter { c -> c.isLetterOrDigit() }.take(CODE_LENGTH) },
        labelText = label,
        singleLine = true,
        enabled = !state.isLoading,
        isError = error != null,
        errorText = error,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Text,
            capitalization = if (numeric) KeyboardCapitalization.None else KeyboardCapitalization.Characters,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    VerticalSpacer(height = 24.dp)
    VpnSolidButton(
        text = button,
        onClick = { onSubmit(code) },
        enabled = code.isNotEmpty() && !state.isLoading,
        isLoading = state.isLoading,
    )
    VerticalSpacer(height = 8.dp)
    VpnTextButton(text = stringResource(R.string.sv_back), onClick = onBack)
}

private const val CODE_LENGTH = 16
