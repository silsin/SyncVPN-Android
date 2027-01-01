package com.protonvpn.android.redesign.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.VpnOutlinedButton
import com.protonvpn.android.syncvpn.SvCard
import com.protonvpn.android.syncvpn.SvDivider
import com.protonvpn.android.syncvpn.SvRow
import com.protonvpn.android.syncvpn.SvSectionLabel
import com.protonvpn.android.syncvpn.SyncVpnAccountDetailsViewModel
import com.protonvpn.android.utils.openUrl
import me.proton.core.presentation.R as CoreR

/** In-app Devices page: this device's details and the plan's device limit. */
@Composable
fun SvDevicesPage(onClose: () -> Unit) {
    val viewModel = hiltViewModel<SyncVpnAccountDetailsViewModel>()
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val context = LocalContext.current
    val device = state.device
    val maxDevices = state.user?.subscription?.maxDevices

    SubSetting(title = stringResource(R.string.sv_account_devices), onClose = onClose) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SvSectionLabel(stringResource(R.string.sv_devices_this_device))
            SvCard {
                SvRow(
                    icon = CoreR.drawable.ic_proton_mobile,
                    title = device.name.ifBlank { stringResource(R.string.sv_devices_this_device) },
                    subtitle = device.operatingSystem,
                    badge = if (device.serverStatusActive == true) stringResource(R.string.sv_devices_active) else null,
                    showChevron = false,
                )
                SvDivider()
                SvRow(
                    icon = CoreR.drawable.ic_proton_info_circle_filled,
                    title = stringResource(R.string.sv_account_app_version),
                    value = device.appVersion,
                    showChevron = false,
                )
                SvDivider()
                SvRow(
                    icon = CoreR.drawable.ic_proton_servers,
                    title = stringResource(R.string.sv_devices_limit),
                    value = maxDevices?.let { stringResource(R.string.sv_account_devices_max, it) } ?: "-",
                    showChevron = false,
                )
            }
            SvSectionLabel(stringResource(R.string.sv_devices_manage))
            VpnOutlinedButton(
                text = stringResource(R.string.sv_devices_manage_web),
                isExternalLink = true,
                onClick = {
                    viewModel.openWebDashboard("devices", "https://syncvpn.com/portal/devices") { context.openUrl(it) }
                },
            )
        }
    }
}
