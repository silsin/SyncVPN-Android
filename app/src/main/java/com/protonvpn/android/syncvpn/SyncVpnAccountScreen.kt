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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import me.proton.core.compose.theme.ProtonTheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.VpnOutlinedButton
import com.protonvpn.android.base.ui.VpnSolidButton
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.redesign.base.ui.ProtonOutlinedTextField
import com.protonvpn.android.redesign.settings.ui.SubSetting
import com.protonvpn.android.syncvpn.SyncVpnAccountDetailsViewModel.Failure
import com.protonvpn.android.utils.openUrl
import me.proton.core.compose.theme.isNightMode
import me.proton.core.presentation.R as CoreR
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val CardShape = RoundedCornerShape(16.dp)
private val ScreenPadding = 16.dp

/** Palette from the Windows client, with the bright "neon" green used for the main call to action. */
private class SvPalette(
    val neon: Color,
    val onNeon: Color,
    val card: Color,
    val border: Color,
    val text: Color,
    val textWeak: Color,
    val danger: Color,
)

private val DarkPalette = SvPalette(
    neon = Color(0xFF00F523), onNeon = Color(0xFF04130A),
    card = Color(0xFF0E1A16), border = Color(0xFF1B2A24),
    text = Color(0xFFF5F7FA), textWeak = Color(0xB3F5F7FA), danger = Color(0xFFFF6B6B),
)
private val LightPalette = SvPalette(
    neon = Color(0xFF16A34A), onNeon = Color(0xFFFFFFFF),
    card = Color(0xFFF2F7F4), border = Color(0xFFD6E9DD),
    text = Color(0xFF0C0C14), textWeak = Color(0xB30C0C14), danger = Color(0xFFDC2626),
)

private val LocalSvPalette = staticCompositionLocalOf { LightPalette }
private val sv: SvPalette @Composable get() = LocalSvPalette.current

/** SyncVPN Account page: profile card, subscription, web dashboard, security, this device, sign out. */
@Composable
fun SyncVpnAccountScreen(
    onClose: () -> Unit,
    viewModel: SyncVpnAccountDetailsViewModel = hiltViewModel(),
) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val context = LocalContext.current
    val user = state.user
    var showLogoutConfirm by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    // Delete account opens the web too: this keeps its loading on itself, not on the dashboard button.
    var openingDelete by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val openWeb = {
        openingDelete = false
        viewModel.openWebDashboard { url -> context.openUrl(url) }
    }

    // Use the same theme-derived colors as the other SyncVPN sections (Settings, Protocol).
    val base = if (isNightMode()) DarkPalette else LightPalette
    val themed = SvPalette(
        neon = ProtonTheme.colors.vpnGreen,
        onNeon = base.onNeon,
        card = ProtonTheme.colors.backgroundSecondary,
        border = ProtonTheme.colors.vpnGreen.copy(alpha = 0.18f),
        text = ProtonTheme.colors.textNorm,
        textWeak = ProtonTheme.colors.textWeak,
        danger = base.danger,
    )
    CompositionLocalProvider(LocalSvPalette provides themed) {
        SubSetting(title = stringResource(R.string.settings_account_settings_title), onClose = onClose) {
            Column(modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp)) {
                ProfileCard(user = user)

                when {
                    state.isLoading && user == null ->
                        Hint(stringResource(R.string.sv_account_loading))
                    state.loadFailure != null -> {
                        Hint(stringResource(R.string.sv_account_load_error), isError = true)
                        VpnOutlinedButton(
                            text = stringResource(R.string.sv_account_retry),
                            onClick = viewModel::refresh,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }

                // Subscription
                SectionLabel(stringResource(R.string.sv_account_subscription))
                Card {
                    InfoRow(stringResource(R.string.sv_account_plan), planLabel(user))
                    user?.subscription?.expiresAt?.takeIf { it.isNotBlank() }?.let { expiry ->
                        RowDivider()
                        InfoRow(stringResource(R.string.sv_account_renews_expires), formatDate(expiry))
                        ExpiryProgress(expiry = expiry, onManage = { openWeb() })
                    }
                }

                // Web dashboard (primary call to action)
                Spacer(Modifier.height(16.dp))
                NeonButton(
                    text = stringResource(R.string.sv_account_web_button),
                    isLoading = state.openingWeb && !openingDelete,
                    onClick = { openWeb() },
                )
                if (state.webFailure) Hint(stringResource(R.string.sv_account_web_error), isError = true)

                // Security
                SectionLabel(stringResource(R.string.sv_account_security_section))
                SecurityCard(
                    state = state,
                    viewModel = viewModel,
                    email = user?.email.orEmpty(),
                    passwordSet = user?.passwordSet == true,
                    maxDevices = user?.subscription?.maxDevices,
                    onDevices = { openWeb() },
                )

                // This device
                SectionLabel(stringResource(R.string.sv_account_this_device))
                Card {
                    InfoRow(stringResource(R.string.sv_account_device_label), state.device.name)
                    RowDivider()
                    InfoRow(
                        stringResource(R.string.sv_account_android_label),
                        state.device.operatingSystem.removePrefix("Android").trim(),
                    )
                    RowDivider()
                    InfoRow(stringResource(R.string.sv_account_app_version), state.device.appVersion)
                }

                // Sign out + delete account
                Spacer(Modifier.height(16.dp))
                SignOutButton(
                    text = stringResource(R.string.settings_sign_out),
                    onClick = { showLogoutConfirm = true },
                )
                if (showLogoutConfirm) {
                    SyncVpnLogoutDialog(
                        onConfirm = {
                            showLogoutConfirm = false
                            viewModel.signOut(onClose)
                        },
                        onDismiss = { showLogoutConfirm = false },
                    )
                }
                if (openingDelete && state.openingWeb) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = sv.textWeak, strokeWidth = 2.dp)
                    }
                } else {
                    Text(
                        text = stringResource(R.string.sv_account_delete),
                        color = sv.textWeak,
                        fontSize = 14.sp,
                        textDecoration = TextDecoration.Underline,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.openingWeb) {
                                openWeb()
                                openingDelete = true
                            }
                            .padding(vertical = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(user: SyncVpnUser?) {
    val title = user?.name?.takeIf { it.isNotBlank() } ?: user?.email.orEmpty()
    val subtitle = user?.email?.takeIf { user.name?.isNotBlank() == true } ?: user?.email.orEmpty()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Brush.horizontalGradient(listOf(sv.neon.copy(alpha = 0.14f), sv.card)))
            .border(1.dp, sv.neon.copy(alpha = 0.45f), CardShape)
            .padding(20.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(sv.neon.copy(alpha = 0.10f))
                .border(2.dp, sv.neon.copy(alpha = 0.85f), CircleShape),
        ) {
            Text(
                text = title.firstOrNull()?.uppercase() ?: "?",
                color = sv.neon,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = sv.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(text = subtitle, color = sv.textWeak, fontSize = 14.sp, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(text = planLabel(user), background = sv.text.copy(alpha = 0.10f), color = sv.text)
                if (user?.isPro == true) {
                    Chip(
                        text = stringResource(R.string.sv_account_paid),
                        background = sv.neon.copy(alpha = 0.16f),
                        color = sv.neon,
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, background: Color, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = sv.textWeak,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 6.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(sv.card)
            .border(1.dp, sv.border, CardShape),
    ) {
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = sv.textWeak, fontSize = 16.sp)
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            color = sv.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, trailing: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = sv.neon, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(text = label, color = sv.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        trailing?.let { Text(text = it, color = sv.textWeak, fontSize = 16.sp) }
        Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = sv.textWeak)
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(sv.border))
}

@Composable
private fun ExpiryProgress(expiry: String, onManage: () -> Unit) {
    val days = daysLeft(expiry)
    val fraction = ((days ?: 0) / 365f).coerceIn(0f, 1f)
    Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(sv.neon.copy(alpha = 0.18f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(sv.neon)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = days?.let { stringResource(R.string.sv_account_days_left, it.coerceAtLeast(0)) }.orEmpty(),
                color = sv.textWeak,
                fontSize = 13.sp,
            )
            Text(
                text = stringResource(R.string.sv_account_manage_plan) + " ›",
                color = sv.textWeak,
                fontSize = 13.sp,
                modifier = Modifier.clickable(onClick = onManage),
            )
        }
    }
}

@Composable
private fun NeonButton(text: String, isLoading: Boolean, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(sv.neon)
            .clickable(enabled = !isLoading, onClick = onClick),
    ) {
        if (isLoading) {
            CircularProgressIndicator(color = sv.onNeon, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_arrow_out_square),
                contentDescription = null,
                tint = sv.onNeon,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(text = text, color = sv.onNeon, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SignOutButton(text: String, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, sv.danger.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = sv.danger, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text = text, color = sv.danger, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SecurityCard(
    state: SyncVpnAccountDetailsViewModel.ViewState,
    viewModel: SyncVpnAccountDetailsViewModel,
    email: String,
    passwordSet: Boolean,
    maxDevices: Int?,
    onDevices: () -> Unit,
) {
    var current by rememberSaveable { mutableStateOf("") }
    var new by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val error = state.passwordFailure?.let { failureText(it, state.passwordMessage) }
    val title = stringResource(
        if (passwordSet) R.string.settings_account_change_password else R.string.sv_account_set_password
    )

    Card {
        InfoRow(stringResource(R.string.sv_account_email), email)
        RowDivider()
        ActionRow(Icons.Filled.Lock, title, trailing = null, onClick = { expanded = !expanded })
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                if (passwordSet) {
                    ProtonOutlinedTextField(
                        value = current,
                        onValueChange = { current = it },
                        labelText = stringResource(R.string.sv_account_current_password),
                        singleLine = true,
                        enabled = !state.passwordSaving,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    )
                }
                ProtonOutlinedTextField(
                    value = new,
                    onValueChange = { new = it },
                    labelText = stringResource(R.string.sv_account_new_password),
                    assistiveText = stringResource(R.string.sv_account_password_hint),
                    singleLine = true,
                    enabled = !state.passwordSaving,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                ProtonOutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    labelText = stringResource(R.string.sv_account_confirm_password),
                    singleLine = true,
                    enabled = !state.passwordSaving,
                    isError = error != null,
                    errorText = error,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                VpnSolidButton(
                    text = title,
                    onClick = {
                        viewModel.changePassword(current, new, confirm)
                        current = ""
                        new = ""
                        confirm = ""
                    },
                    isLoading = state.passwordSaving,
                    enabled = !state.passwordSaving && new.length >= 8 && new == confirm &&
                        (!passwordSet || current.isNotEmpty()),
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
        if (state.passwordSuccess) {
            Hint(stringResource(R.string.sv_account_password_saved), modifier = Modifier.padding(horizontal = 20.dp))
        }
        RowDivider()
        ActionRow(
            icon = Icons.Filled.Phone,
            label = stringResource(R.string.sv_account_devices),
            trailing = maxDevices?.let { stringResource(R.string.sv_account_devices_max, it) },
            onClick = onDevices,
        )
    }
}

@Composable
private fun Hint(text: String, isError: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 14.sp,
        color = if (isError) sv.danger else sv.textWeak,
        modifier = modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun failureText(failure: Failure, message: String?): String = when (failure) {
    Failure.NETWORK -> stringResource(R.string.sv_account_error_network)
    Failure.VALIDATION -> message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sv_account_error_validation)
    Failure.OTHER -> message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sv_account_error_generic)
}

@Composable
private fun planLabel(user: SyncVpnUser?): String =
    user?.subscription?.planName?.takeIf { it.isNotBlank() }
        ?: stringResource(if (user?.isPro == true) R.string.sv_account_plan_pro else R.string.sv_account_plan_free)

private fun parseDate(iso: String): LocalDate? =
    if (iso.length >= 10) runCatching { LocalDate.parse(iso.substring(0, 10)) }.getOrNull() else null

/** "2027-11-18T..." becomes "Nov 18, 2027". */
private fun formatDate(iso: String): String =
    parseDate(iso)?.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())) ?: iso

private fun daysLeft(iso: String): Int? =
    parseDate(iso)?.let { ChronoUnit.DAYS.between(LocalDate.now(), it).toInt() }
