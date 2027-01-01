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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.netshield.NetShieldAvailability
import com.protonvpn.android.netshield.getNetShieldAvailability
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.telemetry.UpgradeTrigger
import com.protonvpn.android.ui.planupgrade.UpgradeDialogLauncherVM
import com.protonvpn.android.utils.openUrl
import com.protonvpn.android.settings.data.CurrentUserLocalSettingsManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR
import javax.inject.Inject

enum class ShieldCategory(val labelRes: Int, val iconRes: Int) {
    ADS(R.string.sv_shield_ads, CoreR.drawable.ic_proton_bag_percent),
    GAMBLING(R.string.sv_shield_gambling, CoreR.drawable.ic_proton_credit_card),
    THREATS(R.string.sv_shield_threats, CoreR.drawable.ic_proton_exclamation_triangle_filled),
    ADULT(R.string.sv_shield_porn, CoreR.drawable.ic_proton_user_circle),
    CRYPTO(R.string.sv_shield_crypto, CoreR.drawable.ic_proton_buildings),
    GAMING(R.string.sv_shield_gaming, CoreR.drawable.ic_proton_rocket),
    SOCIAL(R.string.sv_shield_social, CoreR.drawable.ic_proton_users);

    fun isOn(f: DnsFilters) = when (this) {
        ADS -> f.blockAds
        GAMBLING -> f.blockGambling
        THREATS -> f.blockThreats
        ADULT -> f.blockAdult
        CRYPTO -> f.blockCryptoExchanges
        GAMING -> f.blockGaming
        SOCIAL -> f.blockSocialNetworks
    }

    fun set(f: DnsFilters, on: Boolean) = when (this) {
        ADS -> f.copy(blockAds = on)
        GAMBLING -> f.copy(blockGambling = on)
        THREATS -> f.copy(blockThreats = on)
        ADULT -> f.copy(blockAdult = on)
        CRYPTO -> f.copy(blockCryptoExchanges = on)
        GAMING -> f.copy(blockGaming = on)
        SOCIAL -> f.copy(blockSocialNetworks = on)
    }
}

@HiltViewModel
class SyncShieldViewModel @Inject constructor(
    private val api: SyncVpnApi,
    private val currentUser: CurrentUser,
    private val userSettingsManager: CurrentUserLocalSettingsManager,
    applier: SyncShieldApplier,
) : ViewModel() {
    /** True while the VPN reconnects to use a change. */
    val applying: StateFlow<Boolean> = applier.applying


    data class State(
        val filters: DnsFilters = DnsFilters(),
        val canUpdate: Boolean = false,
        val loading: Boolean = true,
        val saving: Boolean = false,
        val failed: Boolean = false,
        /** True when the account's subscription doesn't include SyncShield (same rule as the Settings row). */
        val restricted: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    init {
        viewModelScope.launch {
            currentUser.vpnUserFlow.collect { vpnUser ->
                _state.update { it.copy(restricted = vpnUser.getNetShieldAvailability() != NetShieldAvailability.AVAILABLE) }
            }
        }
        // The home switch changes the same filters: follow it while this page is kept in the background.
        viewModelScope.launch {
            api.shieldFilters.collect { filters ->
                if (filters != null) _state.update { if (it.saving) it else it.copy(filters = filters) }
            }
        }
    }

    fun refresh() {
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (val result = api.dnsFilters()) {
                is SyncVpnResult.Success -> {
                    val response = result.value
                    val data = response.data
                    _state.update {
                        it.copy(
                            filters = data?.filters ?: response.filters,
                            canUpdate = data?.canUpdate ?: false,
                            loading = false,
                        )
                    }
                }
                is SyncVpnResult.Failure -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    /** SyncShield levels: 1 = malware; 2 = malware, ads and trackers; 3 = also adult content. 0 = off. */
    fun selectLevel(level: Int) {
        val updated = when (level) {
            1 -> DnsFilters(blockThreats = true)
            2 -> DnsFilters(blockThreats = true, blockAds = true)
            3 -> DnsFilters(blockThreats = true, blockAds = true, blockAdult = true)
            else -> DnsFilters()
        }
        saveFilters(updated)
    }

    private fun saveFilters(updated: DnsFilters) {
        val previous = _state.value.filters
        _state.update { it.copy(filters = updated, saving = true, failed = false) }
        viewModelScope.launch {
            val request = DnsFiltersRequest(
                blockAds = updated.blockAds,
                blockGambling = updated.blockGambling,
                blockThreats = updated.blockThreats,
                blockAdult = updated.blockAdult,
                blockCryptoExchanges = updated.blockCryptoExchanges,
                blockGaming = updated.blockGaming,
                blockSocialNetworks = updated.blockSocialNetworks,
            )
            when (val result = api.updateDnsFilters(request)) {
                is SyncVpnResult.Success -> {
                    val response = result.value
                    // The other SyncShield switches show the phone's setting: keep it in step with the page.
                    userSettingsManager.setNetShieldEnabled(ShieldCategory.entries.any { it.isOn(updated) })
                    _state.update {
                        it.copy(filters = response.data?.filters ?: response.filters.takeIf { f -> f != DnsFilters() } ?: updated, saving = false)
                    }
                }
                is SyncVpnResult.Failure -> _state.update { it.copy(filters = previous, saving = false, failed = true) }
            }
        }
    }
}

/** Bottom-bar "SyncShield" page: DNS filtering categories backed by the SyncVPN account (GET/PATCH account/dns-filters). */
@Composable
fun SyncShieldPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: SyncShieldViewModel = hiltViewModel()
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val panelViewModel: SyncVpnHomePanelViewModel = hiltViewModel()
    val upgradeLauncher: UpgradeDialogLauncherVM = hiltViewModel()
    val context = LocalContext.current
    val green = ProtonTheme.colors.vpnGreen
    // Load on every visit: the setting also changes from the other switches, the website and other devices.
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refresh() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ProtonTheme.colors.backgroundNorm)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 14.dp)) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_arrow_left),
                contentDescription = null,
                tint = ProtonTheme.colors.textNorm,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(onClick = onBack),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = stringResource(R.string.sv_home_netshield),
                color = ProtonTheme.colors.textNorm,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.sv_shield_description),
            color = ProtonTheme.colors.textWeak,
            fontSize = 16.sp,
            modifier = Modifier.padding(bottom = 16.dp),
        )

        // Plans without SyncShield still see the page, but every switch is disabled and an upgrade card leads the way.
        if (state.restricted) {
            ShieldUpgradeCard(
                onUpgrade = { upgradeLauncher.launch(context, UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS) },
            )
            Spacer(Modifier.height(18.dp))
        }

        if (state.loading && !state.restricted) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = green)
            }
        }

        if (viewModel.applying.collectAsStateWithLifecycle().value) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), color = green, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.sv_shield_applying), color = ProtonTheme.colors.textNorm, fontSize = 14.sp)
            }
        }

        val level = shieldLevelOf(state.filters)
        val canChange = !state.restricted && state.canUpdate && !state.saving
        listOf(
            Triple(0, R.string.sv_shield_off_title, R.string.sv_shield_off_desc),
            Triple(1, R.string.sv_shield_level1_title, R.string.sv_shield_level1_desc),
            Triple(2, R.string.sv_shield_level2_title, R.string.sv_shield_level2_desc),
            Triple(3, R.string.sv_shield_level3_title, R.string.sv_shield_level3_desc),
        ).forEach { (value, title, desc) ->
            ShieldLevelRow(
                title = stringResource(title),
                description = stringResource(desc),
                selected = !state.restricted && level == value,
                enabled = canChange,
                onClick = { if (level != value) viewModel.selectLevel(value) },
                dimmed = state.restricted,
            )
            Spacer(Modifier.height(10.dp))
        }

        if (!state.restricted && !state.loading && !state.canUpdate) {
            Text(
                text = stringResource(R.string.sv_shield_locked),
                color = ProtonTheme.colors.textWeak,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            )
        }
        if (state.failed) {
            Text(
                text = stringResource(R.string.sv_account_error_generic),
                color = Color(0xFFFF6B6B),
                fontSize = 13.sp,
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = 6.dp)
                    .clickable { viewModel.refresh() },
            )
        }
        Spacer(Modifier.height(24.dp))
        }
    }
}

/** The SyncShield level (1..3) the account's filters correspond to, 0 when none. */
private fun shieldLevelOf(f: DnsFilters): Int = when {
    f.blockThreats && f.blockAds && f.blockAdult -> 3
    f.blockThreats && f.blockAds -> 2
    f.blockThreats -> 1
    else -> 0
}

@Composable
private fun ShieldLevelRow(
    title: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    dimmed: Boolean = false,
) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.5f else 1f)
            .clip(shape)
            .background(if (selected) green.copy(alpha = 0.14f) else ProtonTheme.colors.backgroundSecondary)
            .border(if (selected) 1.5.dp else 1.dp, green.copy(alpha = if (selected) 0.8f else 0.16f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = ProtonTheme.colors.textNorm, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(description, color = ProtonTheme.colors.textWeak, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) green else Color.Transparent)
                .border(1.5.dp, if (selected) green else ProtonTheme.colors.textWeak.copy(alpha = 0.5f), CircleShape),
        ) {
            if (selected) Icon(
                painter = painterResource(CoreR.drawable.ic_proton_checkmark),
                contentDescription = null,
                tint = Color(0xFF04130A),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** Shown on top of the page when the subscription doesn't include SyncShield. */
@Composable
private fun ShieldUpgradeCard(onUpgrade: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(22.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(green.copy(alpha = 0.20f), green.copy(alpha = 0.06f))),
            )
            .border(1.dp, green.copy(alpha = 0.35f), shape)
            .padding(horizontal = 20.dp, vertical = 22.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(green.copy(alpha = 0.18f))
                .border(1.dp, green.copy(alpha = 0.45f), CircleShape),
        ) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_lock),
                contentDescription = null,
                tint = green,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.sv_shield_upgrade_title),
            color = ProtonTheme.colors.textNorm,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.sv_shield_upgrade_msg),
            color = ProtonTheme.colors.textWeak,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(green)
                .clickable(onClick = onUpgrade)
                .padding(vertical = 15.dp),
        ) {
            Text(
                text = stringResource(R.string.sv_shield_upgrade_button),
                color = Color(0xFF04130A),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ShieldRow(
    category: ShieldCategory,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    dimmed: Boolean = false,
) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.5f else 1f)
            .clip(shape)
            .background(ProtonTheme.colors.backgroundSecondary)
            .border(1.dp, green.copy(alpha = 0.16f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(green.copy(alpha = 0.12f))
                .border(1.dp, green.copy(alpha = 0.25f), RoundedCornerShape(13.dp)),
        ) {
            Icon(painterResource(category.iconRes), contentDescription = null, tint = green, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = stringResource(category.labelRes),
            color = ProtonTheme.colors.textNorm,
            fontSize = 17.sp,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF04130A),
                checkedTrackColor = green,
                checkedBorderColor = green,
                uncheckedThumbColor = ProtonTheme.colors.textNorm,
                uncheckedTrackColor = ProtonTheme.colors.textWeak.copy(alpha = 0.25f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
