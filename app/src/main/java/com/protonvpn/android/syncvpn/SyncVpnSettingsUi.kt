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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.vpnGreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR
import javax.inject.Inject

data class SyncVpnPlanInfo(
    val name: String,
    val isPaid: Boolean,
    val email: String = "",
    val maxDevices: Int? = null,
) {
    /** Short tag shown next to paid features, e.g. "Sync Max" -> "MAX". */
    val badge: String get() = name.trim().split(" ").last().uppercase()
}

@HiltViewModel
class SyncVpnSettingsViewModel @Inject constructor(
    session: SyncVpnSession,
) : ViewModel() {
    val plan: StateFlow<SyncVpnPlanInfo?> = session.user
        .map { user ->
            user?.let {
                val paid = it.isPro || it.subscriptionType == "pro" || it.subscriptionType == "sandbox"
                SyncVpnPlanInfo(
                    name = it.subscription?.planName?.takeIf { n -> n.isNotBlank() } ?: if (paid) "Pro" else "Free",
                    isPaid = paid,
                    email = it.email.orEmpty(),
                    maxDevices = it.subscription?.maxDevices,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val CardShape = RoundedCornerShape(18.dp)

@Composable
fun SvSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = ProtonTheme.colors.textWeak,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp),
    )
}

@Composable
fun SvCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(ProtonTheme.colors.backgroundSecondary)
            .border(1.dp, ProtonTheme.colors.vpnGreen.copy(alpha = 0.16f), CardShape),
    ) { content() }
}

@Composable
fun SvDivider() {
    Box(
        Modifier
            .padding(start = 70.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(ProtonTheme.colors.vpnGreen.copy(alpha = 0.10f))
    )
}

/** One settings row: tinted icon tile, title (+ optional badge/subtitle) and a trailing value, switch or chevron. */
@Composable
fun SvRow(
    icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    badge: String? = null,
    toggle: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    showChevron: Boolean = toggle == null,
    dim: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val green = ProtonTheme.colors.vpnGreen
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .alpha(if (dim) 0.55f else 1f)
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(green.copy(alpha = 0.12f))
                .border(1.dp, green.copy(alpha = 0.25f), RoundedCornerShape(13.dp)),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = green, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = ProtonTheme.colors.textNorm, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = badge,
                        color = green,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(green.copy(alpha = 0.14f))
                            .border(1.dp, green.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            if (subtitle != null) {
                Text(subtitle, color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
            }
        }
        if (value != null) {
            Text(value, color = ProtonTheme.colors.textWeak, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
        }
        if (toggle != null) {
            Switch(
                checked = toggle,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF04130A),
                    checkedTrackColor = green,
                    checkedBorderColor = green,
                    uncheckedThumbColor = ProtonTheme.colors.textNorm,
                    uncheckedTrackColor = ProtonTheme.colors.textWeak.copy(alpha = 0.25f),
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        } else if (showChevron) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_chevron_right),
                contentDescription = null,
                tint = ProtonTheme.colors.textWeak,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun SvAccountCard(subtitle: String, onClick: () -> Unit) {
    SvCard {
        SvRow(
            icon = CoreR.drawable.ic_proton_user,
            title = stringResource(R.string.settings_account_settings_title),
            subtitle = subtitle,
            onClick = onClick,
        )
    }
}

@Composable
private fun CheckItem(text: String, modifier: Modifier = Modifier) {
    val green = ProtonTheme.colors.vpnGreen
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = green, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = ProtonTheme.colors.textNorm, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun TwoColumnChecks(items: List<String>) {
    // Two columns, filled column by column like the design.
    val half = (items.size + 1) / 2
    Row(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.take(half).forEach { CheckItem(it) }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.drop(half).forEach { CheckItem(it) }
        }
    }
}

private fun Modifier.greenCard(shape: RoundedCornerShape, green: Color): Modifier =
    this.fillMaxWidth()
        .clip(shape)
        .background(Brush.linearGradient(listOf(green.copy(alpha = 0.26f), green.copy(alpha = 0.05f))))
        .border(1.dp, green.copy(alpha = 0.45f), shape)
        .padding(18.dp)

/** Guest (not signed in): explains the benefits of an account and offers Create account / Sign in. */
@Composable
fun SvGuestModeCard(onCreateAccount: () -> Unit, onSignIn: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    Column(modifier = Modifier.greenCard(RoundedCornerShape(20.dp), green)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.sv_guest_mode),
                color = ProtonTheme.colors.textNorm,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.sv_guest_not_signed_in),
                color = ProtonTheme.colors.textNorm,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Text(
            stringResource(R.string.sv_guest_mode_sub),
            color = ProtonTheme.colors.textWeak,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
        TwoColumnChecks(
            listOf(
                stringResource(R.string.sv_guest_check_free),
                stringResource(R.string.sv_guest_check_friends),
                stringResource(R.string.sv_guest_check_sync),
                stringResource(R.string.sv_guest_check_upgrade),
            )
        )
        Spacer(Modifier.height(16.dp))
        GuestButton(stringResource(R.string.sv_guest_create_free), filled = true, onClick = onCreateAccount, modifier = Modifier.fillMaxWidth().height(52.dp))
        Spacer(Modifier.height(10.dp))
        GuestButton(stringResource(R.string.sv_guest_have_account), filled = false, onClick = onSignIn, modifier = Modifier.fillMaxWidth().height(52.dp), neutral = true)
    }
}

/** Signed-in free plan: what Pro adds, with an Upgrade button. */
@Composable
fun SvFreePlanCard(onUpgrade: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    Column(modifier = Modifier.greenCard(RoundedCornerShape(20.dp), green)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.sv_free_plan),
                color = ProtonTheme.colors.textNorm,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.sv_free_plan_limits),
                color = ProtonTheme.colors.textNorm,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Text(
            stringResource(R.string.sv_free_plan_sub),
            color = ProtonTheme.colors.textWeak,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
        TwoColumnChecks(
            listOf(
                stringResource(R.string.sv_free_check_no_ads),
                stringResource(R.string.sv_free_check_locations),
                stringResource(R.string.sv_free_check_shield),
                stringResource(R.string.sv_free_check_devices),
                stringResource(R.string.sv_free_check_speed),
                stringResource(R.string.sv_free_check_kill),
            )
        )
        Spacer(Modifier.height(16.dp))
        GuestButton(stringResource(R.string.sv_free_upgrade), filled = true, onClick = onUpgrade, modifier = Modifier.fillMaxWidth().height(52.dp))
    }
}

/** "Refer & earn" invitation with a dashed outline. */
@Composable
fun SvReferCard(title: String, subtitle: String, onClick: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(green.copy(alpha = 0.06f))
            .drawBehind {
                drawRoundRect(
                    color = green.copy(alpha = 0.5f),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                )
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(painterResource(CoreR.drawable.ic_proton_gift), contentDescription = null, tint = green, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = ProtonTheme.colors.textNorm, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
        }
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_chevron_right),
            contentDescription = null,
            tint = ProtonTheme.colors.textWeak,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun GuestButton(text: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, neutral: Boolean = false) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(if (filled) Color(0xFF3F7F43) else if (neutral) Color.Black.copy(alpha = 0.3f) else Color.Transparent)
            .border(1.dp, if (filled) Color.Transparent else if (neutral) green.copy(alpha = 0.25f) else green, shape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text,
            color = if (filled || neutral) Color.White else green,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun SvPlanCard(plan: SyncVpnPlanInfo) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(green.copy(alpha = 0.28f), green.copy(alpha = 0.08f))))
            .border(1.dp, green.copy(alpha = 0.5f), shape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_shield_filled),
            contentDescription = null,
            tint = green,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.sv_settings_your_plan), color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
            Text(plan.name, color = ProtonTheme.colors.textNorm, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        if (plan.isPaid) {
            Text(
                text = stringResource(R.string.sv_settings_active),
                color = green,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(green.copy(alpha = 0.14f))
                    .border(1.dp, green.copy(alpha = 0.55f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun SvLogoutButton(text: String, onClick: () -> Unit) {
    val red = Color(0xFFFF6B6B)
    val shape = RoundedCornerShape(18.dp)
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(red.copy(alpha = 0.08f))
            .border(1.dp, red.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick),
    ) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_arrow_out_from_rectangle),
            contentDescription = null,
            tint = red,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, color = red, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

