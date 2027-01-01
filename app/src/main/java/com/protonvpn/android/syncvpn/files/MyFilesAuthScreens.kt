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
package com.protonvpn.android.syncvpn.files

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.protonvpn.android.R
import com.protonvpn.android.utils.openUrl
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR

@Composable
internal fun FilesPage(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(ProtonTheme.colors.backgroundNorm)
            .statusBarsPadding()
    ) { content() }
}

@Composable
internal fun LoadingScreen() {
    FilesPage {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = filesGreen())
        }
    }
}

@Composable
internal fun BlockedScreen(reason: BlockReason, onRetry: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val message = when (reason) {
        BlockReason.NO_PLAN -> R.string.sv_files_blocked_no_plan
        BlockReason.PROVISIONING -> R.string.sv_files_blocked_provisioning
        BlockReason.OFFLINE -> R.string.sv_files_err_network
        BlockReason.SIGN_IN -> R.string.sv_files_blocked_sign_in
        BlockReason.ERROR -> R.string.sv_files_err_generic
    }
    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            BackTitleRow(stringResource(R.string.sv_files_title), onBack)
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                LockTile(120.dp, 54.dp)
                Spacer(Modifier.height(28.dp))
                Text(
                    stringResource(message),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
            if (reason == BlockReason.NO_PLAN) {
                PrimaryPill(
                    stringResource(R.string.sv_files_blocked_open_site),
                    onClick = { context.openUrl("https://syncvpn.com") },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PrimaryPill(stringResource(R.string.sv_files_retry), onClick = onRetry, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Shown to accounts without a cloud plan: explains My Files and opens the plan / store page. */
@Composable
internal fun UpgradeScreen(onUpgrade: () -> Unit, onBack: () -> Unit) {
    val green = filesGreen()
    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                BackTitleRow(stringResource(R.string.sv_files_title), onBack)
                Spacer(Modifier.height(24.dp))
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    LockTile(120.dp, 54.dp)
                    Spacer(Modifier.height(28.dp))
                    Text(
                        stringResource(R.string.sv_files_upgrade_title),
                        color = ProtonTheme.colors.textNorm,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.sv_files_upgrade_sub),
                        color = ProtonTheme.colors.textWeak,
                        fontSize = 17.sp,
                        lineHeight = 26.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(30.dp))
                listOf(
                    R.string.sv_files_upgrade_f1,
                    R.string.sv_files_upgrade_f2,
                    R.string.sv_files_upgrade_f3,
                ).forEach { feature ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(ProtonTheme.colors.backgroundSecondary)
                            .border(1.dp, green.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(green.copy(alpha = 0.15f)),
                        ) {
                            Icon(painterResource(CoreR.drawable.ic_proton_checkmark), null, tint = green, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(stringResource(feature), color = ProtonTheme.colors.textNorm, fontSize = 17.sp)
                    }
                }
            }
            PrimaryPill(stringResource(R.string.sv_files_upgrade_button), onClick = onUpgrade, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Screen 1: choose the vault password. */
@Composable
internal fun SetPasswordScreen(
    busy: Boolean,
    errorRes: Int?,
    onBack: () -> Unit,
    onContinue: (String, String) -> Unit,
) {
    var password by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    val strength = VaultCrypto.strength(password)
    val strengthColor = when (strength) {
        VaultCrypto.Strength.Weak -> ProtonTheme.colors.notificationError
        VaultCrypto.Strength.Fair -> Amber
        else -> filesGreen()
    }
    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                BackTitleRow(stringResource(R.string.sv_files_title), onBack)
                Spacer(Modifier.height(8.dp))
                LockTile(100.dp, 44.dp)
                Spacer(Modifier.height(26.dp))
                Text(
                    stringResource(R.string.sv_files_setup_title),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 40.sp,
                )
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.sv_files_setup_sub), color = ProtonTheme.colors.textWeak, fontSize = 17.sp, lineHeight = 26.sp)
                Spacer(Modifier.height(28.dp))
                VaultField(
                    label = stringResource(R.string.sv_files_password_label),
                    value = password,
                    onValueChange = { password = it },
                    placeholder = stringResource(R.string.sv_files_password_hint),
                    password = true,
                    enabled = !busy,
                )
                Spacer(Modifier.height(22.dp))
                VaultField(
                    label = stringResource(R.string.sv_files_repeat_label),
                    value = repeat,
                    onValueChange = { repeat = it },
                    placeholder = stringResource(R.string.sv_files_repeat_hint),
                    password = true,
                    enabled = !busy,
                    isError = errorRes == R.string.sv_files_err_mismatch,
                    imeAction = ImeAction.Done,
                    onDone = { onContinue(password, repeat) },
                )
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThinProgress(if (password.isEmpty()) 0f else strength.fraction, Modifier.weight(1f), color = strengthColor)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        if (password.isEmpty()) "" else stringResource(strengthLabel(strength)),
                        color = ProtonTheme.colors.textWeak,
                        fontSize = 16.sp,
                    )
                }
                ErrorText(errorRes?.let { stringResource(it) })
                Spacer(Modifier.height(20.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(ProtonTheme.colors.backgroundSecondary)
                        .border(1.dp, filesGreen().copy(alpha = 0.18f), RoundedCornerShape(18.dp))
                        .padding(20.dp)
                ) {
                    Text(stringResource(R.string.sv_files_setup_info), color = ProtonTheme.colors.textNorm.copy(alpha = 0.85f), fontSize = 16.sp, lineHeight = 24.sp)
                }
                Spacer(Modifier.height(16.dp))
            }
            PrimaryPill(
                stringResource(R.string.sv_files_continue),
                onClick = { onContinue(password, repeat) },
                modifier = Modifier.fillMaxWidth(),
                enabled = password.isNotEmpty() && repeat.isNotEmpty(),
                loading = busy,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun strengthLabel(s: VaultCrypto.Strength) = when (s) {
    VaultCrypto.Strength.Weak -> R.string.sv_files_strength_weak
    VaultCrypto.Strength.Fair -> R.string.sv_files_strength_fair
    VaultCrypto.Strength.Good -> R.string.sv_files_strength_good
    VaultCrypto.Strength.Strong -> R.string.sv_files_strength_strong
}

/** Screen 2: the 12 recovery words. */
@Composable
internal fun RecoveryPhraseScreen(
    words: List<String>,
    onBack: () -> Unit,
    onSaveFile: () -> Unit,
    onConfirm: () -> Unit,
) {
    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                BackTitleRow(stringResource(R.string.sv_files_title), onBack)
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.sv_files_phrase_title),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.sv_files_phrase_sub), color = ProtonTheme.colors.textWeak, fontSize = 17.sp, lineHeight = 26.sp)
                Spacer(Modifier.height(24.dp))
                words.chunked(3).forEachIndexed { row, chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        chunk.forEachIndexed { col, word ->
                            WordChip(number = row * 3 + col + 1, word = word, modifier = Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinePill(
                    text = stringResource(R.string.sv_files_save_recovery_file),
                    onClick = onSaveFile,
                    modifier = Modifier.fillMaxWidth(),
                    height = 56.dp,
                    icon = {
                        Icon(painterResource(CoreR.drawable.ic_proton_arrow_down_line), null, tint = ProtonTheme.colors.textNorm, modifier = Modifier.size(22.dp))
                    },
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Amber.copy(alpha = 0.12f))
                        .border(1.dp, Amber.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Icon(painterResource(CoreR.drawable.ic_proton_exclamation_triangle_filled), null, tint = Amber, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.sv_files_phrase_warning), color = Color(0xFFE9C88A), fontSize = 15.sp, lineHeight = 21.sp)
                }
                Spacer(Modifier.height(16.dp))
            }
            PrimaryPill(stringResource(R.string.sv_files_phrase_confirm), onClick = onConfirm, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun WordChip(number: Int, word: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ProtonTheme.colors.backgroundSecondary)
            .border(1.dp, filesGreen().copy(alpha = 0.18f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp),
    ) {
        Text(number.toString(), color = ProtonTheme.colors.textWeak, fontSize = 14.sp, modifier = Modifier.width(22.dp))
        Text(word, color = ProtonTheme.colors.textNorm, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Screen 3: the vault is locked. */
@Composable
internal fun UnlockScreen(
    busy: Boolean,
    errorRes: Int?,
    onBack: () -> Unit,
    onUnlock: (String, useFingerprint: Boolean) -> Unit,
    onFingerprintKey: (ByteArray?) -> Unit,
    onForgot: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val bioAvailable = remember { VaultBiometrics.isAvailable(context) }
    val bioEnabled = remember { VaultBiometrics.isEnabled(context) }
    var password by rememberSaveable { mutableStateOf("") }
    var useFingerprint by rememberSaveable { mutableStateOf(bioEnabled) }

    // With the fingerprint switched on, ask for it as soon as the screen opens.
    LaunchedEffect(Unit) {
        if (bioEnabled && activity != null) VaultBiometrics.unlock(activity, onFingerprintKey)
    }

    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            BackTitleRow(stringResource(R.string.sv_files_title), onBack)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(36.dp))
                LockTile(132.dp, 58.dp)
                Spacer(Modifier.height(30.dp))
                Text(
                    stringResource(R.string.sv_files_locked_title),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.sv_files_locked_sub),
                    color = ProtonTheme.colors.textWeak,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(34.dp))
                VaultField(
                    label = stringResource(R.string.sv_files_password_label),
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    password = true,
                    focusedLook = true,
                    enabled = !busy,
                    isError = errorRes != null,
                    imeAction = ImeAction.Done,
                    onDone = { onUnlock(password, useFingerprint) },
                )
                ErrorText(errorRes?.let { stringResource(it) }, Modifier.fillMaxWidth())
                if (bioAvailable) {
                    Spacer(Modifier.height(20.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { useFingerprint = !useFingerprint },
                    ) {
                        Checkbox(useFingerprint)
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(R.string.sv_files_fingerprint), color = ProtonTheme.colors.textNorm.copy(alpha = 0.85f), fontSize = 17.sp)
                    }
                }
                Spacer(Modifier.height(22.dp))
                PrimaryPill(
                    stringResource(R.string.sv_files_unlock),
                    onClick = { onUnlock(password, useFingerprint) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = password.isNotEmpty(),
                    loading = busy,
                )
                Spacer(Modifier.height(26.dp))
                Text(
                    stringResource(R.string.sv_files_forgot_link),
                    color = filesGreen(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onForgot).padding(8.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
            Text(
                stringResource(R.string.sv_files_locks_again),
                color = ProtonTheme.colors.textWeak,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            )
        }
    }
}

@Composable
private fun Checkbox(checked: Boolean) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) filesGreen() else Color.White)
            .border(1.dp, if (checked) filesGreen() else Color(0xFF9AA8A0), RoundedCornerShape(8.dp)),
    ) {
        if (checked) {
            Icon(painterResource(CoreR.drawable.ic_proton_checkmark), null, tint = Color(0xFF04130A), modifier = Modifier.size(18.dp))
        }
    }
}

/** "Forgot password?": reset it with the 12 recovery words. */
@Composable
internal fun ForgotPasswordScreen(
    busy: Boolean,
    errorRes: Int?,
    onBack: () -> Unit,
    onReset: (words: String, password: String, repeat: String) -> Unit,
) {
    var words by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                BackTitleRow(stringResource(R.string.sv_files_title), onBack)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.sv_files_forgot_title),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.sv_files_forgot_sub), color = ProtonTheme.colors.textWeak, fontSize = 17.sp, lineHeight = 26.sp)
                Spacer(Modifier.height(26.dp))
                VaultField(
                    label = stringResource(R.string.sv_files_forgot_words),
                    value = words,
                    onValueChange = { words = it },
                    placeholder = stringResource(R.string.sv_files_forgot_words_hint),
                    singleLine = false,
                    minHeight = 120.dp,
                    enabled = !busy,
                    isError = errorRes == R.string.sv_files_err_bad_phrase,
                )
                Spacer(Modifier.height(22.dp))
                VaultField(
                    label = stringResource(R.string.sv_files_new_password),
                    value = password,
                    onValueChange = { password = it },
                    placeholder = stringResource(R.string.sv_files_password_hint),
                    password = true,
                    enabled = !busy,
                )
                Spacer(Modifier.height(22.dp))
                VaultField(
                    label = stringResource(R.string.sv_files_repeat_label),
                    value = repeat,
                    onValueChange = { repeat = it },
                    placeholder = stringResource(R.string.sv_files_repeat_hint),
                    password = true,
                    enabled = !busy,
                    imeAction = ImeAction.Done,
                    onDone = { onReset(words, password, repeat) },
                )
                ErrorText(errorRes?.let { stringResource(it) })
                Spacer(Modifier.height(16.dp))
            }
            PrimaryPill(
                stringResource(R.string.sv_files_reset),
                onClick = { onReset(words, password, repeat) },
                modifier = Modifier.fillMaxWidth(),
                enabled = words.isNotBlank() && password.isNotEmpty() && repeat.isNotEmpty(),
                loading = busy,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
