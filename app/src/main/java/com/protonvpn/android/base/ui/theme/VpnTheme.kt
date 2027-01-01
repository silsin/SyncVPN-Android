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

package com.protonvpn.android.base.ui.theme

import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineHeightStyle
import com.protonvpn.android.base.ui.LocalLocale
import com.protonvpn.android.base.ui.LocalStringProvider
import com.protonvpn.android.base.ui.StringProvider
import me.proton.core.compose.theme.ProtonColors
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.ProtonTheme3
import me.proton.core.compose.theme.defaultUnspecified
import me.proton.core.compose.theme.isNightMode
import me.proton.core.presentation.utils.currentLocale
import java.util.Locale

@Composable
fun VpnTheme(isDark: Boolean = isNightMode(), content: @Composable () -> Unit) {
    val colors = if (isDark) syncVpnDarkColors() else syncVpnLightColors()
    ProtonTheme(isDark = isDark, colors = colors) {
        ProtonTheme3(isDark = isDark, colors = colors) {
            val locale: Locale = if (LocalInspectionMode.current) {
                // LocalConfiguration Locale seems to be broken in previews.
                LocalConfiguration.current.locale ?: Locale.US
            } else {
                LocalConfiguration.current.currentLocale()
            }
            CompositionLocalProvider(
                LocalContentColor provides ProtonTheme.colors.textNorm,
                LocalTextStyle provides ProtonTheme.typography.defaultUnspecified,
                LocalStringProvider provides StringProvider { id, formatArgs -> stringResource(id, *formatArgs) },
                LocalLocale provides locale,
            ) {
                content()
            }
        }
    }
}

/** SyncVPN green palette, shared with the Windows client (Colors.xaml). */
private fun syncVpnLightColors(): ProtonColors = ProtonColors.light().copy(
    brandDarken40 = ComposeColor(0xFF14532D),
    brandDarken20 = ComposeColor(0xFF166534),
    brandNorm = ComposeColor(0xFF16A34A),
    brandLighten20 = ComposeColor(0xFF4ADE80),
    brandLighten40 = ComposeColor(0xFFBBF7D0),
    interactionNorm = ComposeColor(0xFF16A34A),
    interactionPressed = ComposeColor(0xFF15803D),
    textAccent = ComposeColor(0xFF15803D),
    iconAccent = ComposeColor(0xFF16A34A),
    backgroundNorm = ComposeColor(0xFFFFFFFF),
    backgroundSecondary = ComposeColor(0xFFF2F7F4),
    backgroundDeep = ComposeColor(0xFFE1ECE5),
    notificationSuccess = ComposeColor(0xFF16A34A),
)

private fun syncVpnDarkColors(): ProtonColors = ProtonColors.dark().copy(
    brandDarken40 = ComposeColor(0xFF15803D),
    brandDarken20 = ComposeColor(0xFF16A34A),
    brandNorm = ComposeColor(0xFF22C55E),
    brandLighten20 = ComposeColor(0xFF4ADE80),
    brandLighten40 = ComposeColor(0xFF86EFAC),
    interactionNorm = ComposeColor(0xFF22C55E),
    interactionPressed = ComposeColor(0xFF34D875),
    textAccent = ComposeColor(0xFF4ADE80),
    iconAccent = ComposeColor(0xFF22C55E),
    backgroundNorm = ComposeColor(0xFF07110D),
    backgroundSecondary = ComposeColor(0xFF0B1A14),
    backgroundDeep = ComposeColor(0xFF12261C),
    notificationSuccess = ComposeColor(0xFF22C55E),
)

val LineHeightStyle.Companion.NoTrim: LineHeightStyle
    get() = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None)

fun ComponentActivity.enableEdgeToEdgeVpn() {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
    )
    if (Build.VERSION.SDK_INT >= 29) {
        window.isNavigationBarContrastEnforced = false
    }
}
