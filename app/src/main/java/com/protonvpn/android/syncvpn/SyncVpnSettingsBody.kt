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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.R
import com.protonvpn.android.redesign.app.ui.SettingsChangeViewModel
import com.protonvpn.android.redesign.settings.ui.SettingValue
import com.protonvpn.android.redesign.settings.ui.SettingsViewModel
import com.protonvpn.android.utils.openUrl
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR

private enum class AccountTier { Guest, Free, Paid }

/** The Language row is part of the design but hidden for now (SyncVPN is English-only). Set to true to show it. */
private const val SHOW_LANGUAGE_ROW = false
/** The ads / privacy-choices row is hidden. Set to true to show it again for non-paying accounts. */
private const val SHOW_ADS_ROW = false
private const val SITE_URL = "https://syncvpn.com"

/**
 * SyncVPN-styled Settings page. Three looks: guest (not signed in), free account, paid account.
 * Rows that need a paid plan are dimmed with a PRO badge for guest and free users and lead to sign-up / upgrade.
 */
@Composable
fun SyncVpnSettingsBody(
    viewState: SettingsViewModel.SettingsViewState,
    isLoggedIn: Boolean,
    onAccountClick: () -> Unit,
    onSignInClick: () -> Unit,
    onSignUpClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onUpgradeClick: () -> Unit,
    onSplitTunnelClick: () -> Unit,
    onSplitTunnelUpgrade: () -> Unit,
    onAlwaysOnClick: () -> Unit,
    onProtocolClick: () -> Unit,
    onVpnAcceleratorUpgrade: () -> Unit,
    onAdvancedSettingsClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onOnHelpCenterClick: () -> Unit,
    onReportBugClick: () -> Unit,
    onDebugLogsClick: () -> Unit,
    onThirdPartyLicensesClick: () -> Unit,
    onDebugToolsClick: () -> Unit,
    modifier: Modifier = Modifier,
    onTermsClick: (() -> Unit)? = null,
    onPrivacyChoicesClick: (() -> Unit)? = null,
    onDevicesClick: (() -> Unit)? = null,
    onUploadsClick: (() -> Unit)? = null,
    onDedicatedIpClick: (() -> Unit)? = null,
    onSyncShieldClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as ComponentActivity
    val settingsChangeViewModel: SettingsChangeViewModel = hiltViewModel(viewModelStoreOwner = activity)
    val panelViewModel: SyncVpnHomePanelViewModel = hiltViewModel()
    val settingsViewModel: SyncVpnSettingsViewModel = hiltViewModel()
    val plan = settingsViewModel.plan.collectAsStateWithLifecycle().value
    val openWeb = { panelViewModel.openWebDashboard { url -> context.openUrl(url) } }

    val tier = when {
        !isLoggedIn -> AccountTier.Guest
        plan?.isPaid == true -> AccountTier.Paid
        else -> AccountTier.Free
    }
    val locked = tier != AccountTier.Paid
    // Guests can't upgrade without an account: send them to sign-up first.
    val lockedAction = if (tier == AccountTier.Guest) onSignUpClick else onUpgradeClick
    val proBadge = stringResource(R.string.sv_settings_pro_badge)

    // Notifications switch mirrors the system setting; refresh it when returning from system settings.
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showLanguageDialog by remember { mutableStateOf(false) }

    val protocolValue = when (val v = viewState.protocol.settingValueView) {
        is SettingValue.SettingText -> v.text
        is SettingValue.SettingStringRes -> stringResource(v.subtitleRes)
        else -> null
    }

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        // ---- Top card ----
        when (tier) {
            AccountTier.Guest -> SvGuestModeCard(onCreateAccount = onSignUpClick, onSignIn = onSignInClick)
            AccountTier.Free -> SvFreePlanCard(onUpgrade = onUpgradeClick)
            AccountTier.Paid -> plan?.let { SvPlanCard(it) }
        }

        // ---- Account (signed in) ----
        if (tier != AccountTier.Guest) {
            SvSectionLabel(stringResource(R.string.sv_settings_account_section))
            SvCard {
                SvRow(
                    icon = CoreR.drawable.ic_proton_user,
                    title = stringResource(R.string.settings_account_settings_title),
                    subtitle = plan?.email?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.sv_settings_account_subtitle),
                    onClick = onAccountClick,
                )
                SvDivider()
                SvRow(
                    icon = CoreR.drawable.ic_proton_mobile,
                    title = stringResource(R.string.sv_account_devices),
                    subtitle = plan?.maxDevices?.let { stringResource(R.string.sv_settings_devices_up_to, it) },
                    onClick = onDevicesClick ?: { openWeb() },
                )
                if (onDedicatedIpClick != null) {
                    SvDivider()
                    SvRow(
                        icon = CoreR.drawable.ic_proton_map_pin,
                        title = stringResource(R.string.sv_home_dedicated_ip),
                        onClick = onDedicatedIpClick,
                    )
                }
                if (onUploadsClick != null) {
                    SvDivider()
                    SvRow(
                        icon = CoreR.drawable.ic_proton_arrow_up_from_square,
                        title = stringResource(R.string.sv_files_title),
                        subtitle = stringResource(R.string.sv_files_row_sub),
                        onClick = onUploadsClick,
                    )
                }
            }
        }

        // ---- Refer & earn (signed in) ----
        if (tier != AccountTier.Guest) {
            SvSectionLabel(stringResource(R.string.sv_settings_refer_section))
            SvReferCard(
                title = stringResource(R.string.sv_settings_refer_title),
                subtitle = stringResource(R.string.sv_settings_refer_sub),
                onClick = {
                    // Signed-in link to the referral page; the plain address only if the server gives none.
                    panelViewModel.openWebDashboard("referrals", "$SITE_URL/portal/invite-and-earn") { url ->
                        context.openUrl(url)
                    }
                },
            )
        }

        // ---- Connection ----
        SvSectionLabel(stringResource(R.string.sv_settings_connection))
        SvCard {
            SvRow(
                icon = CoreR.drawable.ic_proton_bolt,
                title = stringResource(viewState.protocol.titleRes),
                value = protocolValue,
                onClick = onProtocolClick,
            )
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_lock,
                title = stringResource(R.string.sv_settings_kill_switch),
                subtitle = stringResource(R.string.sv_settings_kill_switch_sub),
                badge = proBadge.takeIf { locked },
                dim = locked,
                showChevron = !locked,
                onClick = if (locked) lockedAction else onAlwaysOnClick,
            )
            // Everyone can open SyncShield; plans without it see the page disabled with an upgrade card.
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_shield,
                title = stringResource(R.string.sv_home_netshield),
                subtitle = stringResource(R.string.sv_settings_shield_sub),
                badge = proBadge.takeIf { locked },
                dim = locked,
                onClick = onSyncShieldClick ?: lockedAction,
            )
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_arrows_cross,
                title = stringResource(viewState.splitTunneling.titleRes),
                subtitle = stringResource(R.string.sv_settings_split_sub),
                badge = proBadge.takeIf { locked },
                dim = locked,
                showChevron = !locked,
                onClick = when {
                    locked -> lockedAction
                    viewState.splitTunneling.isRestricted -> onSplitTunnelUpgrade
                    else -> onSplitTunnelClick
                },
            )
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_sliders,
                title = stringResource(R.string.settings_advanced_settings_title),
                onClick = onAdvancedSettingsClick,
            )
            if (viewState.showDebugTools) {
                SvDivider()
                SvRow(
                    icon = CoreR.drawable.ic_proton_wrench,
                    title = "Debug tools",
                    onClick = onDebugToolsClick,
                )
            }
        }

        // ---- App ----
        SvSectionLabel(stringResource(R.string.sv_settings_app_section))
        SvCard {
            SvRow(
                icon = CoreR.drawable.ic_proton_bell,
                title = stringResource(R.string.settings_notifications_title),
                toggle = notificationsEnabled,
                // The real switch lives in system settings; tapping anywhere on the row opens it.
                onToggle = { onNotificationsClick() },
            )
            if (SHOW_LANGUAGE_ROW) {
                SvDivider()
                SvRow(
                    icon = CoreR.drawable.ic_proton_globe,
                    title = stringResource(R.string.settings_language_title),
                    value = AppLanguage.current(context).nativeName,
                    onClick = { showLanguageDialog = true },
                )
            }
            if (SHOW_ADS_ROW && locked) {
                SvDivider()
                SvRow(
                    icon = CoreR.drawable.ic_proton_credit_card,
                    title = stringResource(R.string.sv_settings_ads_title),
                    subtitle = stringResource(R.string.sv_settings_ads_sub),
                    value = stringResource(R.string.sv_settings_privacy_choices),
                    onClick = onPrivacyChoicesClick ?: { context.openUrl(SITE_URL) },
                )
            }
        }

        // ---- Help & legal ----
        SvSectionLabel(stringResource(R.string.sv_settings_help_section))
        SvCard {
            SvRow(
                icon = CoreR.drawable.ic_proton_question_circle,
                title = stringResource(R.string.sv_settings_help_center),
                onClick = onOnHelpCenterClick,
            )
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_speech_bubble,
                title = stringResource(R.string.sv_settings_contact_support),
                onClick = onReportBugClick,
            )
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_file,
                title = stringResource(R.string.sv_settings_terms),
                onClick = onTermsClick ?: { context.openUrl(SITE_URL) },
            )
            SvDivider()
            SvRow(
                icon = CoreR.drawable.ic_proton_file_lines,
                title = stringResource(R.string.sv_settings_logs),
                onClick = onDebugLogsClick,
            )
        }

        // ---- Sign out (signed in only) ----
        if (isLoggedIn && viewState.showSignOut) {
            Spacer(Modifier.height(20.dp))
            var showLogoutConfirm by remember { mutableStateOf(false) }
            SvLogoutButton(
                text = stringResource(R.string.sv_settings_logout),
                onClick = { showLogoutConfirm = true },
            )
            if (showLogoutConfirm) {
                SyncVpnLogoutDialog(
                    onConfirm = {
                        showLogoutConfirm = false
                        onSignOutClick()
                    },
                    onDismiss = { showLogoutConfirm = false },
                )
            }
        }

        // ---- Footer ----
        val planLabel = when (tier) {
            AccountTier.Guest -> stringResource(R.string.sv_settings_footer_guest)
            AccountTier.Free -> stringResource(R.string.sv_settings_footer_free)
            AccountTier.Paid -> plan?.name.orEmpty()
        }
        Text(
            text = stringResource(R.string.sv_settings_footer, viewState.versionName, planLabel),
            color = ProtonTheme.colors.textWeak,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onThirdPartyLicensesClick)
                .padding(vertical = 24.dp)
                .align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(96.dp)) // room for the floating bottom bar
    }

    if (showLanguageDialog) {
        LanguageDialog(onDismiss = { showLanguageDialog = false })
    }
}
