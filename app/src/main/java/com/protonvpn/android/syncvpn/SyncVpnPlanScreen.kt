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

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.protonvpn.android.BuildConfig
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import com.protonvpn.android.ui.planupgrade.PaymentPanelState
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel
import com.protonvpn.android.ui.planupgrade.cycleLabelStringResource
import com.protonvpn.android.utils.openUrl
import me.proton.core.compose.theme.ProtonTheme

private val Muted = Color(0xFF9AA8A0)
private val ButtonGreen = Color(0xFF3F7F43)

/** SyncVPN "Choose your plan" page (Free / Pro / Max comparison, plan + billing cycle choice, Continue). */
@Composable
fun SyncVpnPlanScreen(
    state: PaymentPanelState,
    snackbarHostState: SnackbarHostState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.systemBars,
) {
    val green = ProtonTheme.colors.vpnGreen
    val panelViewModel: SyncVpnHomePanelViewModel = hiltViewModel()
    val context = LocalContext.current
    val openWeb = { panelViewModel.openWebDashboard { url -> context.openUrl(url) } }
    val upgradeState = state.upgradeState
    val ready = upgradeState as? UpgradeDialogViewModel.State.PurchaseReady

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to green.copy(alpha = 0.30f),
                    0.35f to green.copy(alpha = 0.08f),
                    0.6f to ProtonTheme.colors.backgroundNorm,
                )
            )
            .background(ProtonTheme.colors.backgroundNorm.copy(alpha = 0.0f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(windowInsets)
                .padding(horizontal = 16.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.close),
                tint = ProtonTheme.colors.textNorm,
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(28.dp)
                    .clickable(onClick = onClose),
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                text = stringResource(R.string.sv_plans_title),
                color = ProtonTheme.colors.textNorm,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Text(
                text = stringResource(R.string.sv_plans_subtitle),
                color = Muted,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 14.dp),
            )

            ComparisonTable()

            Spacer(Modifier.height(16.dp))

            ready?.let { r ->
                val cycleInfo = r.selectedPlan.cycles.firstOrNull { it.cycle.paymentCycle == state.selectedCycle }
                if (cycleInfo != null) {
                    RenewalText(cycleInfo)
                }
            }

            ContinueButton(state, openWeb)

            Row(
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) {
                FooterLink(stringResource(R.string.sv_plans_restore)) { state.onErrorButtonClicked() }
                Spacer(Modifier.width(22.dp))
                FooterLink(stringResource(R.string.sv_plans_terms)) { openWeb() }
                Spacer(Modifier.width(22.dp))
                FooterLink(stringResource(R.string.sv_plans_privacy)) { openWeb() }
            }
            Text(
                text = stringResource(R.string.sv_plans_footer),
                color = Muted.copy(alpha = 0.8f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp),
            )
            }
        }
        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

private data class TableRow(val label: Int, val free: String, val pro: String, val max: String)

private const val YES = "yes"
private const val NO = "no"

@Composable
private fun ComparisonTable() {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(16.dp)
    val rows = listOf(
        TableRow(R.string.sv_plans_row_devices, "1", "10", "10"),
        TableRow(R.string.sv_plans_row_speed, stringResource(R.string.sv_plans_val_100mbps), stringResource(R.string.sv_plans_val_full), stringResource(R.string.sv_plans_val_full)),
        TableRow(R.string.sv_plans_row_locations, stringResource(R.string.sv_plans_val_few), stringResource(R.string.sv_plans_val_all), stringResource(R.string.sv_plans_val_all)),
        TableRow(R.string.sv_plans_row_no_ads, NO, YES, YES),
        TableRow(R.string.sv_plans_row_shield, NO, YES, YES),
        TableRow(R.string.sv_plans_row_kill_switch, NO, YES, YES),
        TableRow(R.string.sv_plans_row_dedicated_ip, NO, NO, stringResource(R.string.sv_plans_val_20_countries)),
        TableRow(R.string.sv_plans_row_storage, NO, NO, stringResource(R.string.sv_plans_val_1tb)),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProtonTheme.colors.backgroundSecondary.copy(alpha = 0.85f))
            .border(1.dp, green.copy(alpha = 0.18f), shape),
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.weight(LABEL_WEIGHT).fillMaxHeight())
            HeaderCell(stringResource(R.string.sv_plans_free), highlighted = false, modifier = Modifier.weight(1f))
            HeaderCell(stringResource(R.string.sv_plans_pro), highlighted = true, modifier = Modifier.weight(1f))
            HeaderCell(stringResource(R.string.sv_plans_max), highlighted = false, modifier = Modifier.weight(1f))
        }
        rows.forEach { row ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(green.copy(alpha = 0.10f)))
            // The row is as tall as its tallest cell, so wrapped labels/values never collide with their neighbours.
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(LABEL_WEIGHT).fillMaxHeight().heightIn(min = ROW_MIN_HEIGHT),
                ) {
                    Text(
                        text = stringResource(row.label),
                        color = Muted,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    )
                }
                ValueCell(row.free, highlighted = false, modifier = Modifier.weight(1f))
                ValueCell(row.pro, highlighted = true, modifier = Modifier.weight(1f))
                ValueCell(row.max, highlighted = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, highlighted: Boolean, modifier: Modifier) {
    val green = ProtonTheme.colors.vpnGreen
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 48.dp)
            .background(if (highlighted) green.copy(alpha = 0.10f) else Color.Transparent),
    ) {
        Text(
            text = text,
            color = if (highlighted) green else ProtonTheme.colors.textNorm,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ValueCell(value: String, highlighted: Boolean, modifier: Modifier) {
    val green = ProtonTheme.colors.vpnGreen
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = ROW_MIN_HEIGHT)
            .background(if (highlighted) green.copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        when (value) {
            YES -> Icon(Icons.Filled.Check, contentDescription = null, tint = if (highlighted) green else ProtonTheme.colors.textNorm, modifier = Modifier.size(18.dp))
            NO -> Text("—", color = Muted, fontSize = 16.sp)
            else -> Text(
                text = value,
                color = ProtonTheme.colors.textNorm,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                fontWeight = if (value.length > 4) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val ROW_MIN_HEIGHT = 52.dp
private const val LABEL_WEIGHT = 1.9f

@Composable
private fun PlanTabs(state: PaymentPanelState, ready: UpgradeDialogViewModel.State.PurchaseReady?) {
    val shape = RoundedCornerShape(50)
    val plans = ready?.allPlans.orEmpty()
    val labels = if (plans.isEmpty()) listOf(
        stringResource(R.string.sv_plans_pro), stringResource(R.string.sv_plans_max)
    ) else plans.map { it.displayName }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProtonTheme.colors.backgroundSecondary)
            .padding(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = ready != null && plans.getOrNull(index) == ready.selectedPlan
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(shape)
                    .background(if (selected) Color(0xFFEAF2EC) else Color.Transparent)
                    .clickable(enabled = plans.isNotEmpty()) { plans.getOrNull(index)?.let(state.onPlanSelected) },
            ) {
                Text(
                    text = label,
                    color = if (selected) Color(0xFF0C1A12) else Muted,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun CycleCards(state: PaymentPanelState, ready: UpgradeDialogViewModel.State.PurchaseReady?) {
    val green = ProtonTheme.colors.vpnGreen
    if (ready == null) {
        if (state.upgradeState is UpgradeDialogViewModel.State.LoadingPlans) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = green)
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ready.selectedPlan.cycles.forEach { cycle ->
            val paymentCycle = cycle.cycle.paymentCycle
            val selected = paymentCycle == state.selectedCycle
            val shape = RoundedCornerShape(18.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(ProtonTheme.colors.backgroundSecondary)
                    .border(if (selected) 2.dp else 1.dp, if (selected) Color(0xFFEAF2EC) else green.copy(alpha = 0.18f), shape)
                    .clickable { state.onCycleSelected(paymentCycle) }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Text(
                    text = cycleLabelStringResource(paymentCycle),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                cycle.priceInfo.savePercent?.let { percent ->
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "-$percent%",
                        color = Color(0xFF04130A),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(green)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = cycle.priceInfo.formattedPrice,
                        color = ProtonTheme.colors.textNorm,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    cycle.priceInfo.formattedPerMonthPrice?.let {
                        Text(stringResource(R.string.sv_plans_per_month, it), color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RenewalText(cycleInfo: UpgradeDialogViewModel.CycleViewInfo) {
    val cycle = cycleInfo.cycle.paymentCycle
    val unit = stringResource(if (cycle is PaymentCycle.Year) R.string.sv_plans_unit_year else R.string.sv_plans_unit_month)
    val today = stringResource(R.string.sv_plans_today, cycleInfo.priceInfo.formattedPrice)
    val renews = stringResource(R.string.sv_plans_renews, cycleInfo.priceInfo.formattedRenewPrice, unit)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = ProtonTheme.colors.textNorm)) { append(today) }
            append(" $renews")
        },
        color = Muted,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, start = 6.dp, end = 6.dp),
    )
}

@Composable
private fun ContinueButton(state: PaymentPanelState, openWeb: () -> Unit) {
    val activity = LocalActivity.current
    val upgradeState = state.upgradeState
    // Only the Play Store build can buy in the app; the others send the user to the website if that fails.
    val useWebsite = BuildConfig.FLAVOR_distribution != "playStore" &&
        upgradeState !is UpgradeDialogViewModel.State.PurchaseReady
    val label = if (useWebsite) stringResource(R.string.sv_plans_continue) else when (upgradeState) {
        is UpgradeDialogViewModel.State.LoadError -> stringResource(R.string.try_again)
        is UpgradeDialogViewModel.State.UpgradeDisabled -> stringResource(R.string.close)
        else -> stringResource(R.string.sv_plans_continue)
    }
    val enabled = useWebsite || upgradeState is UpgradeDialogViewModel.State.PurchaseReady ||
        upgradeState is UpgradeDialogViewModel.State.LoadError
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .height(58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(ButtonGreen, Color(0xFF4F9A53))))
            .clickable(enabled = useWebsite || (enabled && !upgradeState.inProgress)) {
                if (useWebsite) openWeb()
                else when (upgradeState) {
                    is UpgradeDialogViewModel.State.PurchaseReady -> activity?.let { state.onPayClicked(it) }
                    is UpgradeDialogViewModel.State.LoadError -> state.onErrorButtonClicked()
                    else -> Unit
                }
            },
    ) {
        if (upgradeState.inProgress && !useWebsite) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
        } else {
            Text(label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Muted,
        fontSize = 15.sp,
        textDecoration = TextDecoration.Underline,
        modifier = Modifier.clickable(onClick = onClick),
    )
}
