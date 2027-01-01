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

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.protonvpn.android.base.ui.theme.VpnTheme
import com.protonvpn.android.base.ui.theme.enableEdgeToEdgeVpn
import dagger.hilt.android.AndroidEntryPoint

/**
 * Hosts [SyncVpnLoginScreen]. Finishes with RESULT_OK once a device token is stored; the caller
 * (the app's main screen) then loads the account and server list.
 *
 * NOT yet wired into the app flow: the Proton/Core login is still what MainActivity starts.
 */
@AndroidEntryPoint
class SyncVpnLoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdgeVpn()
        super.onCreate(savedInstanceState)

        setContent {
            VpnTheme {
                val viewModel = hiltViewModel<SyncVpnLoginViewModel>()
                val state by viewModel.state.collectAsStateWithLifecycle()

                LaunchedEffect(viewModel) {
                    viewModel.events.collect { event ->
                        when (event) {
                            LoginEvent.LoggedIn -> {
                                setResult(RESULT_OK)
                                finish()
                            }
                            is LoginEvent.OpenBrowser -> openUrl(event.url)
                        }
                    }
                }

                // Back steps out of the secondary screens first; on the credentials screen it closes the activity.
                BackHandler(enabled = state.step != LoginStep.Welcome) { viewModel.back() }

                SyncVpnLoginScreen(
                    state = state,
                    onModeChange = viewModel::setMode,
                    onEmailLogin = viewModel::loginWithEmail,
                    onCodeLogin = viewModel::loginWithCode,
                    onTwoFactor = viewModel::verifyTwoFactor,
                    onForgotPassword = viewModel::openRecovery,
                    onSendRecoveryCode = viewModel::requestRecoveryCode,
                    onVerifyRecoveryCode = viewModel::verifyRecoveryCode,
                    onBrowserLogin = { viewModel.startWebLogin() },
                    onReopenBrowser = viewModel::reopenBrowser,
                    onBack = viewModel::back,
                    onShowSignIn = viewModel::showSignIn,
                    onShowSignUp = viewModel::showSignUp,
                    onWebRegister = viewModel::startWebRegister,
                    onGoogle = { googleSignIn(viewModel, register = false) },
                    onGoogleSignUp = { googleSignIn(viewModel, register = true) },
                )
            }
        }
    }

    /** Native Google picker, then /auth/google (sign in) or /auth/google/register (sign up). */
    private fun googleSignIn(viewModel: SyncVpnLoginViewModel, register: Boolean) {
                        lifecycleScope.launch {
                            val result = GoogleSignInHelper.getIdToken(this@SyncVpnLoginActivity)
                            android.util.Log.i("SyncGoogleSignIn", "picker result: ${result::class.simpleName}")
                            when (result) {
                                is GoogleSignInResult.Token ->
                                    if (register) viewModel.registerWithGoogle(result.idToken)
                                    else viewModel.loginWithGoogle(result.idToken)
                                GoogleSignInResult.Cancelled -> Unit
                                // Native only: never fall back to the browser.
                                GoogleSignInResult.NotConfigured -> viewModel.showGoogleNotConfigured()
                                is GoogleSignInResult.Failed -> viewModel.showGoogleFailed(result.message)
                                GoogleSignInResult.Unavailable -> viewModel.showGoogleUnavailable()
                            }
                        }
    }

    // Only the server-provided verification_url is opened, with no extra headers or data.
    private fun openUrl(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            // No browser installed; the screen keeps showing the waiting state.
        }
    }
}
