/*
 * Copyright (c) 2024 Proton AG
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

package com.protonvpn.android.redesign.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.syncvpn.SvCard
import com.protonvpn.android.syncvpn.SvSectionLabel
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR

private const val DEFAULT_MTU = 1375
private const val MIN_MTU = 1280
private const val MAX_MTU = 1500

/** Advanced settings in the SyncVPN card style: Network / Connection / App sections plus a reset button. */
@Composable
fun AdvancedSettings(
    onClose: () -> Unit,
    profileOverrideInfo: SettingsViewModel.ProfileOverrideInfo?,
    altRouting: SettingsViewModel.SettingViewState.AltRouting,
    allowLan: SettingsViewModel.SettingViewState.LanConnections,
    ipV6: SettingsViewModel.SettingViewState.IPv6?,
    natType: SettingsViewModel.SettingViewState.Nat,
    customDns: SettingsViewModel.SettingViewState.CustomDns?,
    onAltRoutingChange: (Boolean) -> Unit,
    onNavigateToLan: () -> Unit,
    onIPv6Toggle: (Boolean) -> Unit,
    onNatTypeLearnMore: () -> Unit,
    onNavigateToNatType: () -> Unit,
    onNavigateToCustomDns: () -> Unit,
    onCustomDnsLearnMore: () -> Unit,
    onCustomDnsRestricted: () -> Unit,
    onAllowLanRestricted: () -> Unit,
    onNatTypeRestricted: () -> Unit,
    onIPv6InfoClick: () -> Unit,
    onToggleLan: (Boolean) -> Unit = { onNavigateToLan() },
    onNavigateToKillSwitch: () -> Unit = {},
) {
    val extrasViewModel = hiltViewModel<AdvancedExtrasViewModel>()
    val extras = extrasViewModel.state.collectAsStateWithLifecycle().value
    var showMtuDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    SubSetting(
        title = stringResource(id = R.string.settings_advanced_settings_title),
        onClose = onClose
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            profileOverrideInfo?.let {
                ProfileOverrideView(
                    modifier = Modifier.padding(bottom = 12.dp),
                    profileOverrideInfo = it
                )
            }

            SvSectionLabel(stringResource(R.string.sv_adv_section_network))
            SvCard {
                AdvToggleRow(
                    title = stringResource(R.string.sv_adv_lan_title),
                    description = stringResource(R.string.sv_adv_lan_desc),
                    checked = allowLan.value,
                    restricted = allowLan.isRestricted,
                    onCheckedChange = { if (allowLan.isRestricted) onAllowLanRestricted() else onToggleLan(it) },
                )
                if (customDns != null) {
                    AdvDivider()
                    AdvValueRow(
                        title = stringResource(R.string.sv_adv_dns_title),
                        description = stringResource(R.string.sv_adv_dns_desc),
                        value = stringResource(
                            if (customDns.value) R.string.custom_dns_state_on else R.string.custom_dns_state_off
                        ),
                        restricted = customDns.isRestricted,
                        warning = if (customDns.value) stringResource(R.string.sv_adv_dns_warning) else null,
                        onClick = if (customDns.isRestricted) onCustomDnsRestricted else onNavigateToCustomDns,
                    )
                }
                if (ipV6 != null) {
                    AdvDivider()
                    AdvToggleRow(
                        title = stringResource(R.string.sv_adv_ipv6_title),
                        description = stringResource(R.string.sv_adv_ipv6_desc),
                        checked = ipV6.value,
                        onCheckedChange = onIPv6Toggle,
                    )
                }
            }

            SvSectionLabel(stringResource(R.string.sv_adv_section_connection))
            SvCard {
                AdvValueRow(
                    title = stringResource(R.string.sv_adv_killswitch_title),
                    description = stringResource(R.string.sv_adv_killswitch_desc),
                    value = null,
                    onClick = onNavigateToKillSwitch,
                )
                AdvDivider()
                AdvValueRow(
                    title = stringResource(R.string.sv_adv_mtu_title),
                    description = stringResource(R.string.sv_adv_mtu_desc),
                    value = if (extras.mtuSize == DEFAULT_MTU) stringResource(R.string.sv_adv_mtu_auto)
                    else extras.mtuSize.toString(),
                    onClick = { showMtuDialog = true },
                )
            }

            SvSectionLabel(stringResource(R.string.sv_adv_section_app))
            SvCard {
                AdvToggleRow(
                    title = stringResource(R.string.sv_adv_crash_title),
                    description = stringResource(R.string.sv_adv_crash_desc),
                    checked = extras.crashReports,
                    onCheckedChange = extrasViewModel::setCrashReports,
                )
            }

            Spacer(Modifier.height(24.dp))
            val resetShape = RoundedCornerShape(16.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(resetShape)
                    .border(1.dp, ProtonTheme.colors.vpnGreen.copy(alpha = 0.3f), resetShape)
                    .clickable { showResetDialog = true }
                    .padding(vertical = 18.dp),
            ) {
                Text(
                    text = stringResource(R.string.sv_adv_reset),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 16.sp,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showMtuDialog) {
        MtuDialog(
            current = extras.mtuSize,
            onSave = {
                extrasViewModel.setMtu(it)
                showMtuDialog = false
            },
            onUseAuto = {
                extrasViewModel.setMtu(DEFAULT_MTU)
                showMtuDialog = false
            },
            onDismiss = { showMtuDialog = false },
        )
    }
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = ProtonTheme.colors.backgroundSecondary,
            title = { Text(stringResource(R.string.sv_adv_reset_title), color = ProtonTheme.colors.textNorm) },
            text = { Text(stringResource(R.string.sv_adv_reset_message), color = ProtonTheme.colors.textWeak) },
            confirmButton = {
                TextButton(
                    onClick = {
                        extrasViewModel.resetToDefaults()
                        showResetDialog = false
                    }
                ) {
                    Text(stringResource(R.string.sv_adv_reset), color = ProtonTheme.colors.notificationError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.cancel), color = ProtonTheme.colors.textNorm)
                }
            },
        )
    }
}

@Composable
private fun MtuDialog(current: Int, onSave: (Int) -> Unit, onUseAuto: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    val value = text.toIntOrNull()
    val valid = value != null && value in MIN_MTU..MAX_MTU
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ProtonTheme.colors.backgroundSecondary,
        title = { Text(stringResource(R.string.sv_adv_mtu_title), color = ProtonTheme.colors.textNorm) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(4) },
                singleLine = true,
                isError = !valid,
                supportingText = { Text(stringResource(R.string.sv_adv_mtu_dialog_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(value ?: DEFAULT_MTU) }) {
                Text(stringResource(R.string.sv_adv_mtu_save), color = ProtonTheme.colors.vpnGreen)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onUseAuto) {
                    Text(stringResource(R.string.sv_adv_mtu_reset_auto), color = ProtonTheme.colors.textNorm)
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel), color = ProtonTheme.colors.textNorm)
                }
            }
        },
    )
}

@Composable
private fun AdvDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ProtonTheme.colors.vpnGreen.copy(alpha = 0.10f))
    )
}

@Composable
private fun AdvTexts(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    warning: String? = null,
) {
    Column(modifier = modifier) {
        Text(title, color = ProtonTheme.colors.textNorm, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Text(description, color = ProtonTheme.colors.textWeak, fontSize = 14.sp)
        if (warning != null) {
            Spacer(Modifier.height(10.dp))
            val amber = Color(0xFFF59E0B)
            Text(
                text = warning,
                color = amber,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(amber.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun AdvToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    restricted: Boolean = false,
) {
    val green = ProtonTheme.colors.vpnGreen
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .alpha(if (restricted) 0.55f else 1f)
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        AdvTexts(title, description, Modifier.weight(1f))
        Spacer(Modifier.size(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = green,
                checkedBorderColor = green,
                uncheckedThumbColor = ProtonTheme.colors.textNorm,
                uncheckedTrackColor = ProtonTheme.colors.textWeak.copy(alpha = 0.25f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun AdvValueRow(
    title: String,
    description: String,
    value: String?,
    onClick: () -> Unit,
    restricted: Boolean = false,
    warning: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .alpha(if (restricted) 0.55f else 1f)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        AdvTexts(title, description, Modifier.weight(1f), warning)
        Spacer(Modifier.size(12.dp))
        if (value != null) {
            Text(value, color = ProtonTheme.colors.textWeak, fontSize = 16.sp)
            Spacer(Modifier.size(4.dp))
        }
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_chevron_right),
            contentDescription = null,
            tint = ProtonTheme.colors.textWeak,
            modifier = Modifier.size(20.dp),
        )
    }
}
