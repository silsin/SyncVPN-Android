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

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.speedBytesToString
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.bus.TrafficUpdate
import com.protonvpn.android.models.config.TransmissionProtocol
import com.protonvpn.android.models.config.VpnProtocol
import com.protonvpn.android.redesign.app.ui.SettingsChangeViewModel
import com.protonvpn.android.settings.data.EffectiveCurrentUserSettings
import com.protonvpn.android.utils.TrafficMonitor
import com.protonvpn.android.utils.openUrl
import com.protonvpn.android.vpn.ProtocolSelection
import com.protonvpn.android.vpn.ui.LocalVpnUiDelegate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR
import javax.inject.Inject

@HiltViewModel
class SyncVpnHomePanelViewModel @Inject constructor(
    trafficMonitor: TrafficMonitor,
    effectiveSettings: EffectiveCurrentUserSettings,
    private val api: SyncVpnApi,
) : ViewModel() {

    val traffic: StateFlow<TrafficUpdate?> = trafficMonitor.trafficStatus

    val protocol: StateFlow<ProtocolSelection?> = effectiveSettings.protocol
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _openingWeb = MutableStateFlow(false)
    val openingWeb: StateFlow<Boolean> = _openingWeb

    /** Opens the signed-in web dashboard (used by the "Dedicated IP" and "My Files" shortcuts). */
    fun openWebDashboard(page: String = "profile", fallbackUrl: String? = null, onUrl: (String) -> Unit) {
        _openingWeb.update { true }
        viewModelScope.launch {
            val url = (api.webLoginLink(page) as? SyncVpnResult.Success)?.value?.resolveUrl() ?: fallbackUrl
            _openingWeb.update { false }
            if (url != null) onUrl(url)
        }
    }
}

private class PanelColors(
    val card: Color,
    val border: Color,
    val text: Color,
    val textWeak: Color,
    val green: Color,
    val orange: Color,
)

@Composable
private fun panelColors() = PanelColors(
    card = ProtonTheme.colors.backgroundSecondary,
    border = ProtonTheme.colors.vpnGreen.copy(alpha = 0.18f),
    text = ProtonTheme.colors.textNorm,
    textWeak = ProtonTheme.colors.textWeak,
    green = ProtonTheme.colors.vpnGreen,
    orange = Color(0xFFF59E0B),
)

private val PanelShape = RoundedCornerShape(16.dp)

/** Extra content of the expanded home sheet while connected: traffic, shortcuts and the protocol picker. */
@Composable
fun SyncVpnHomePanel(modifier: Modifier = Modifier) {
    val viewModel: SyncVpnHomePanelViewModel = hiltViewModel()
    val traffic = viewModel.traffic.collectAsStateWithLifecycle().value
    val c = panelColors()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Traffic
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(PanelShape)
                .border(1.dp, c.border, PanelShape)
                .background(c.card)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_arrow_right_arrow_left),
                contentDescription = null,
                tint = c.textWeak,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.sv_home_traffic), color = c.textWeak, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(
                text = "↓ " + (traffic?.downloadSpeed ?: 0L).speedBytesToString(),
                color = c.green,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "↑ " + (traffic?.uploadSpeed ?: 0L).speedBytesToString(),
                color = c.orange,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** Full "Protocol" page opened from the bottom navigation bar. */
@Composable
fun SyncVpnProtocolPage(modifier: Modifier = Modifier) {
    val viewModel: SyncVpnHomePanelViewModel = hiltViewModel()
    val activity = LocalActivity.current as ComponentActivity
    val settingsChangeViewModel: SettingsChangeViewModel = hiltViewModel(viewModelStoreOwner = activity)
    val uiDelegate = LocalVpnUiDelegate.current
    val protocol = viewModel.protocol.collectAsStateWithLifecycle().value
    val c = panelColors()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ProtonTheme.colors.backgroundNorm)
            .statusBarsPadding()
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.sv_home_protocol),
            color = c.text,
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PanelShape)
                .border(1.dp, c.border, PanelShape)
                .background(c.card),
        ) {
            PROTOCOL_CHOICES.forEachIndexed { index, choice ->
                ProtocolRow(
                    icon = choice.iconRes,
                    label = stringResource(choice.labelRes),
                    description = stringResource(choice.descriptionRes),
                    selected = protocol != null && choice.matches(protocol),
                    colors = c,
                    onClick = { settingsChangeViewModel.updateProtocol(uiDelegate, choice.selection) },
                )
                if (index < PROTOCOL_CHOICES.lastIndex) {
                    Box(
                        Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(c.border)
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.sv_protocol_hint),
            color = c.textWeak,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
        )
        }
    }
}

private class ProtocolChoice(
    val selection: ProtocolSelection,
    val labelRes: Int,
    val iconRes: Int,
    val descriptionRes: Int,
) {
    fun matches(current: ProtocolSelection) =
        current.vpn == selection.vpn && current.transmission == selection.transmission
}

private val PROTOCOL_CHOICES = listOf(
    ProtocolChoice(ProtocolSelection(VpnProtocol.WireGuard, TransmissionProtocol.UDP), R.string.sv_home_protocol_wireguard, CoreR.drawable.ic_proton_bolt, R.string.sv_home_protocol_wireguard_desc),
    ProtocolChoice(ProtocolSelection.OPENVPN_TCP, R.string.sv_home_protocol_openvpn_tcp, CoreR.drawable.ic_proton_servers, R.string.sv_home_protocol_openvpn_tcp_desc),
    ProtocolChoice(ProtocolSelection.OPENVPN_UDP, R.string.sv_home_protocol_openvpn_udp, CoreR.drawable.ic_proton_arrow_right_arrow_left, R.string.sv_home_protocol_openvpn_udp_desc),
    ProtocolChoice(ProtocolSelection.IKEV2, R.string.sv_home_protocol_ikev2, CoreR.drawable.ic_proton_lock, R.string.sv_home_protocol_ikev2_desc),
)

/** Always-visible floating shortcuts on the home screen: Dedicated IP and My Files (open the web dashboard). */
@Composable
fun SyncVpnFloatingActions(onFilesClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = panelColors()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FloatingActionCircle(
            icon = CoreR.drawable.ic_proton_folder,
            contentDescription = stringResource(R.string.sv_home_my_files),
            colors = c,
            onClick = onFilesClick,
        )
    }
}

@Composable
private fun FloatingActionCircle(
    icon: Int,
    contentDescription: String,
    colors: PanelColors,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .shadow(6.dp, androidx.compose.foundation.shape.CircleShape)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(colors.card)
            .border(1.dp, colors.green.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onClick),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = colors.green,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ProtocolRow(
    icon: Int,
    label: String,
    description: String,
    selected: Boolean,
    colors: PanelColors,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colors.green.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) colors.green.copy(alpha = 0.20f) else colors.text.copy(alpha = 0.06f)),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (selected) colors.green else colors.textWeak,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.textWeak, fontSize = 13.sp)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .border(
                    2.dp,
                    if (selected) colors.green else colors.textWeak.copy(alpha = 0.5f),
                    androidx.compose.foundation.shape.CircleShape,
                ),
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(colors.green)
                )
            }
        }
    }
}
