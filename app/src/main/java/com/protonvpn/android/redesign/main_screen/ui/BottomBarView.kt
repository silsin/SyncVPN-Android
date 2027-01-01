/*
 * Copyright (c) 2023 Proton AG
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

package com.protonvpn.android.redesign.main_screen.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import com.protonvpn.android.base.ui.vpnGreen
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.ProtonVpnPreview
import com.protonvpn.android.base.ui.VpnBadgeDot
import com.protonvpn.android.redesign.main_screen.ui.nav.MainTarget
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.captionStrongUnspecified
import java.util.EnumSet
import me.proton.core.presentation.R as CoreR

@Composable
fun BottomBarView(
    modifier: Modifier = Modifier,
    showCountries: Boolean,
    showGateways: Boolean,
    selectedTarget: MainTarget? = MainTarget.Home,
    notificationDots: Set<MainTarget> = emptySet(),
    navigateTo: (MainTarget) -> Unit,
) {
    val bgColor = ProtonTheme.colors.backgroundSecondary
    val accent = ProtonTheme.colors.vpnGreen
    val indicatorColor = accent.copy(alpha = 0.18f).compositeOver(bgColor)
    val pillShape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
    // Labels must stay on one line: pick the font size from the width each tab really gets.
    val visibleTabs = MainTarget.entries.count { target ->
        !(target == MainTarget.Countries && !showCountries) &&
            target != MainTarget.Gateways && target != MainTarget.Profiles
    }.coerceAtLeast(1)
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val outerPadding = if (screenWidthDp < 360) 8 else 14
    val perTabDp = (screenWidthDp - outerPadding * 2 - 16) / visibleTabs
    val labelSize = when {
        perTabDp >= 84 -> 12.sp
        perTabDp >= 72 -> 11.sp
        perTabDp >= 62 -> 10.sp
        else -> 9.sp
    }
    // Custom bar (instead of NavigationBarItem) so the selection highlight and the tap ripple cover the icon and
    // its label together.
    val itemShape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            // Keep the floating pill above the system navigation bar / gesture area.
            .navigationBarsPadding()
            .padding(horizontal = outerPadding.dp, vertical = 8.dp)
            .clip(pillShape)
            .background(bgColor)
            .border(1.dp, accent.copy(alpha = 0.18f), pillShape)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MainTarget.entries.forEach { target ->
            if (target == MainTarget.Countries && !showCountries) {
                return@forEach
            }

            if (target == MainTarget.Gateways && !showGateways)
                return@forEach

            // SyncVPN bottom bar: Home / Countries / NetShield / Protocol / Settings.
            if (target == MainTarget.Gateways || target == MainTarget.Profiles)
                return@forEach

            val isSelected = target == selectedTarget
            val label = stringResource(id = target.labelRes())
            val tint = if (isSelected) accent else ProtonTheme.colors.textWeak
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(itemShape)
                    .background(if (isSelected) indicatorColor else Color.Transparent)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { navigateTo(target) },
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Box {
                    Icon(
                        painter = painterResource(id = target.getIcon(isSelected)),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(24.dp),
                    )
                    if (notificationDots.contains(target)) {
                        VpnBadgeDot(borderColor = bgColor)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = label,
                    color = tint,
                    style = ProtonTheme.typography.captionStrongUnspecified,
                    fontSize = labelSize,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@StringRes
private fun MainTarget.labelRes(): Int = when (this) {
    MainTarget.Home -> R.string.bottom_nav_home
    MainTarget.Gateways -> R.string.bottom_nav_gateways
    MainTarget.Profiles -> R.string.bottom_nav_profiles
    MainTarget.Countries -> R.string.bottom_nav_countries
    MainTarget.NetShield -> R.string.sv_home_netshield
    MainTarget.Protocol -> R.string.sv_home_protocol
    MainTarget.Settings -> R.string.botton_nav_settings
}

@DrawableRes
private fun MainTarget.getIcon(selected: Boolean): Int = when (this) {
    MainTarget.Home ->
        if (selected) CoreR.drawable.ic_proton_house_filled else CoreR.drawable.ic_proton_house
    MainTarget.Profiles ->
        //TODO: use core asset for _filled when available
        if (selected) R.drawable.ic_proton_window_terminal_filled else CoreR.drawable.ic_proton_window_terminal
    MainTarget.Gateways ->
        if (selected) CoreR.drawable.ic_proton_servers_filled else CoreR.drawable.ic_proton_servers
    MainTarget.Countries ->
        if (selected) CoreR.drawable.ic_proton_earth_filled else CoreR.drawable.ic_proton_earth
    MainTarget.NetShield ->
        if (selected) CoreR.drawable.ic_proton_shield_filled else CoreR.drawable.ic_proton_shield
    MainTarget.Protocol -> CoreR.drawable.ic_proton_bolt
    MainTarget.Settings ->
        if (selected) CoreR.drawable.ic_proton_cog_wheel_filled else CoreR.drawable.ic_proton_cog_wheel
}

@Preview()
@Composable
fun BottomBarPreviewDark() {
    ProtonVpnPreview {
        BottomBarView(
            selectedTarget = MainTarget.Home,
            showCountries = true,
            showGateways = true,
            notificationDots = EnumSet.of(MainTarget.Profiles, MainTarget.Settings),
            navigateTo = {}
        )
    }
}
