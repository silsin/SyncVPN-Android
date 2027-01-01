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

import com.protonvpn.android.ui.planupgrade.UpgradeDialogLauncherVM
import com.protonvpn.android.telemetry.UpgradeTrigger
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.redesign.CountryId
import com.protonvpn.android.redesign.countries.ui.CountriesRecentsSection
import com.protonvpn.android.redesign.countries.ui.CountriesRecentsViewModel
import com.protonvpn.android.redesign.vpn.ConnectIntent
import com.protonvpn.android.redesign.vpn.ServerFeature
import com.protonvpn.android.servers.Server
import com.protonvpn.android.servers.ServerManager2
import com.protonvpn.android.utils.CountryTools
import com.protonvpn.android.vpn.ConnectTrigger
import com.protonvpn.android.vpn.VpnConnect
import com.protonvpn.android.vpn.VpnUiDelegate
import com.protonvpn.android.vpn.DisconnectTrigger
import com.protonvpn.android.vpn.VpnConnectionManager
import com.protonvpn.android.vpn.VpnState
import com.protonvpn.android.vpn.VpnStatusProviderUI
import com.protonvpn.android.vpn.ui.LocalVpnUiDelegate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR
import java.util.EnumSet
import javax.inject.Inject

data class CityNode(val name: String, val servers: List<Server>)

/**
 * A "SyncRoute" location has its IP in the country but is served by a nearby SyncVPN server, i.e. the server's
 * hosting country differs from the country it exits in. Servers with no hosting country are never routed.
 */
fun Server.isRoutedLocation(): Boolean = hostCountry != null && !hostCountry.equals(exitCountry, ignoreCase = true)

data class CountryNode(val code: String, val name: String, val cities: List<CityNode>) {
    val serverCount: Int get() = cities.sumOf { it.servers.size }
    val routed: Boolean get() = cities.any { city -> city.servers.any { it.isRoutedLocation() } }
}

@HiltViewModel
class SyncVpnCountriesViewModel @Inject constructor(
    serverManager: ServerManager2,
    private val vpnConnect: VpnConnect,
    private val currentUser: CurrentUser,
    vpnStatusProvider: VpnStatusProviderUI,
    private val vpnConnectionManager: VpnConnectionManager,
    @ApplicationContext context: Context,
) : ViewModel() {

    private val prefs = context.getSharedPreferences("syncvpn_favorites", Context.MODE_PRIVATE)
    private val _favoriteIds = MutableStateFlow(prefs.getStringSet(KEY, emptySet()).orEmpty().toSet())
    val favoriteIds: StateFlow<Set<String>> = _favoriteIds

    private val _maxTier = MutableStateFlow(0)
    val maxTier: StateFlow<Int> = _maxTier

    val allServers: StateFlow<List<Server>> = serverManager.allServersFlow
        .map { servers -> servers.filter { it.rawGatewayName == null && !it.isSecureCoreServer } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The server the VPN is connected to right now; its country, city and row offer Disconnect. */
    val connectedServerId: StateFlow<String?> = vpnStatusProvider.uiStatus
        .map { status -> status.connectionParams?.server?.serverId.takeIf { status.state == VpnState.Connected } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun disconnect() = vpnConnectionManager.disconnect(DisconnectTrigger.Server("countries (SyncVPN)"))

    /** Dedicated-IP servers get their own section instead of being mixed into the countries. */
    val dedicatedServers: StateFlow<List<Server>> = allServers
        .map { servers -> servers.filter { it.isDedicatedIpServer }.sortedWith(compareBy({ it.exitCountry }, { it.serverName })) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val countries: StateFlow<List<CountryNode>> = allServers
        .map { servers -> servers.filter { !it.isDedicatedIpServer } }
        .map { servers ->
            servers.groupBy { it.exitCountry }
                .map { (code, list) ->
                    val cities = list.groupBy { it.city.orEmpty().ifBlank { CountryTools.getFullName(code) } }
                        .map { (city, cityServers) -> CityNode(city, cityServers.sortedBy { it.serverName }) }
                        .sortedBy { it.name }
                    CountryNode(code, CountryTools.getFullName(code), cities)
                }
                .sortedBy { it.name }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteServers: StateFlow<List<Server>> = combine(allServers, favoriteIds) { servers, ids ->
        servers.filter { it.serverId in ids }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // Follow the account: the plan changes after sign-in or an upgrade while this screen is kept alive.
        viewModelScope.launch { currentUser.vpnUserFlow.collect { _maxTier.value = it?.maxTier ?: 0 } }
    }

    fun toggleFavorite(server: Server) {
        _favoriteIds.update { if (server.serverId in it) it - server.serverId else it + server.serverId }
        prefs.edit().putStringSet(KEY, _favoriteIds.value).apply()
    }

    fun connectCountry(delegate: VpnUiDelegate, code: String) = vpnConnect(
        delegate,
        ConnectIntent.FastestInCountry(CountryId(code), EnumSet.noneOf(ServerFeature::class.java)),
        ConnectTrigger.CountriesCountry("countries (SyncVPN): country"),
    )

    fun connectCity(delegate: VpnUiDelegate, code: String, cityEn: String, fallbackToCountry: Boolean) = vpnConnect(
        delegate,
        if (fallbackToCountry) ConnectIntent.FastestInCountry(CountryId(code), EnumSet.noneOf(ServerFeature::class.java))
        else ConnectIntent.FastestInCity(CountryId(code), cityEn, EnumSet.noneOf(ServerFeature::class.java)),
        ConnectTrigger.CountriesCity("countries (SyncVPN): city"),
    )

    fun connectServer(delegate: VpnUiDelegate, server: Server) = vpnConnect(
        delegate,
        ConnectIntent.Server(server.serverId, CountryId(server.exitCountry), EnumSet.noneOf(ServerFeature::class.java)),
        ConnectTrigger.CountriesServer("countries (SyncVPN): server"),
    )

    private companion object {
        const val KEY = "favorite_server_ids"
    }
}

// Deep green palette of the SyncVPN Countries design.
private val ScreenBackground = Color(0xFF0A1B14)
private val CardBackground = Color(0xFF10261C)

private enum class QuickPanel { None, Favorites, Recents }

@Composable
fun SyncVpnCountriesScreen(onBack: () -> Unit, onConnected: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: SyncVpnCountriesViewModel = hiltViewModel()
    val recentsViewModel: CountriesRecentsViewModel = hiltViewModel()
    val delegate = LocalVpnUiDelegate.current
    val countries = viewModel.countries.collectAsStateWithLifecycle().value
    val favoriteIds = viewModel.favoriteIds.collectAsStateWithLifecycle().value
    val favoriteServers = viewModel.favoriteServers.collectAsStateWithLifecycle().value
    val dedicatedServers = viewModel.dedicatedServers.collectAsStateWithLifecycle().value
    val maxTier = viewModel.maxTier.collectAsStateWithLifecycle().value
    val connectedId = viewModel.connectedServerId.collectAsStateWithLifecycle().value
    val recents = recentsViewModel.recents.collectAsStateWithLifecycle().value
    val green = ProtonTheme.colors.vpnGreen

    var query by rememberSaveable { mutableStateOf("") }
    var panel by rememberSaveable { mutableStateOf(QuickPanel.None) }
    var openCountry by rememberSaveable { mutableStateOf<String?>(null) }
    var openCity by rememberSaveable { mutableStateOf<String?>(null) }
    var routedOnly by rememberSaveable { mutableStateOf(false) }
    var showRouteInfo by rememberSaveable { mutableStateOf(false) }

    val narrow = LocalConfiguration.current.screenWidthDp < 360
    val q = query.trim().lowercase()
    val routedCount = countries.count { it.routed }
    val allCountries = if (routedOnly) countries.filter { it.routed } else countries
    val visible = if (q.isEmpty()) allCountries else allCountries.mapNotNull { c ->
        if (c.name.lowercase().contains(q)) c
        else {
            val cities = c.cities.mapNotNull { city ->
                if (city.name.lowercase().contains(q)) city
                else city.servers.filter { it.serverName.lowercase().contains(q) }
                    .takeIf { it.isNotEmpty() }?.let { CityNode(city.name, it) }
            }
            cities.takeIf { it.isNotEmpty() }?.let { c.copy(cities = it) }
        }
    }

    val connect: (() -> Unit) -> Unit = { block -> block(); onConnected() }
    val context = LocalContext.current
    val upgradeViewModel: UpgradeDialogLauncherVM = hiltViewModel()
    // A locked server opens the plans instead of doing nothing.
    val upgrade: (String) -> Unit = { code ->
        upgradeViewModel.launchCountries(context, UpgradeTrigger.COUNTRY_SELECTION, CountryId(code))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 14.dp)) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_arrow_left),
                contentDescription = null,
                tint = ProtonTheme.colors.textNorm,
                modifier = Modifier.size(24.dp).clickable(onClick = onBack),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                stringResource(R.string.countries_title),
                color = ProtonTheme.colors.textNorm,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // Search
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(CardBackground)
                .border(1.dp, green.copy(alpha = 0.18f), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_proton_magnifier),
                contentDescription = null,
                tint = ProtonTheme.colors.textWeak,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(stringResource(R.string.sv_countries_search), color = ProtonTheme.colors.textWeak, fontSize = 18.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = ProtonTheme.colors.textNorm, fontSize = 18.sp),
                    cursorBrush = SolidColor(green),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Only the content below the title and the search bar scrolls.
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        // Favorites / Recent
        Spacer(Modifier.height(12.dp))
        // IntrinsicSize.Min + fillMaxHeight on the cards keeps both the same height, even with large system fonts.
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        ) {
            QuickCard(
                icon = CoreR.drawable.ic_proton_star_filled,
                iconTint = Color(0xFFF5B83D),
                iconBackground = Color(0xFFF5B83D).copy(alpha = 0.16f),
                title = stringResource(R.string.sv_countries_favorites),
                subtitle = pluralStringResource(R.plurals.sv_countries_servers_plural, favoriteServers.size, favoriteServers.size),
                selected = panel == QuickPanel.Favorites,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = { panel = if (panel == QuickPanel.Favorites) QuickPanel.None else QuickPanel.Favorites },
            )
            QuickCard(
                icon = CoreR.drawable.ic_proton_clock_rotate_left,
                iconTint = green,
                iconBackground = green.copy(alpha = 0.16f),
                title = stringResource(R.string.sv_countries_recent),
                subtitle = pluralStringResource(R.plurals.sv_countries_servers_plural, recents.size, recents.size),
                selected = panel == QuickPanel.Recents,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = { panel = if (panel == QuickPanel.Recents) QuickPanel.None else QuickPanel.Recents },
            )
        }
        if (routedCount > 0) {
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            ) {
                QuickCard(
                    icon = CoreR.drawable.ic_proton_arrow_right_arrow_left,
                    iconTint = green,
                    iconBackground = green.copy(alpha = 0.16f),
                    title = stringResource(R.string.sv_countries_syncroute),
                    subtitle = stringResource(R.string.sv_countries_countries_count, routedCount),
                    selected = routedOnly,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { routedOnly = !routedOnly },
                )
                Spacer(Modifier.weight(1f))
            }
        }

        when (panel) {
            QuickPanel.Favorites -> {
                Spacer(Modifier.height(10.dp))
                if (favoriteServers.isEmpty()) {
                    Text(stringResource(R.string.sv_countries_no_favorites), color = ProtonTheme.colors.textWeak, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
                }
                favoriteServers.forEach { server ->
                    ServerRow(
                        server = server,
                        accessible = server.tier <= maxTier,
                        favorite = true,
                        showConnect = true,
                        onFavorite = { viewModel.toggleFavorite(server) },
                        onConnect = {
                            if (server.tier <= maxTier) connect { viewModel.connectServer(delegate, server) }
                            else upgrade(server.exitCountry)
                        },
                        connected = server.serverId == connectedId,
                        onDisconnect = { viewModel.disconnect() },
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
            QuickPanel.Recents -> {
                Spacer(Modifier.height(10.dp))
                CountriesRecentsSection(onConnected = onConnected)
            }
            QuickPanel.None -> Unit
        }

        // Dedicated servers: separate from the countries so they are easy to recognise.
        if (dedicatedServers.isNotEmpty()) {
            Text(
                text = stringResource(R.string.sv_countries_dedicated).uppercase(),
                color = ProtonTheme.colors.textWeak,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.2.sp,
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 22.dp, bottom = 10.dp),
            )
            dedicatedServers.forEach { server ->
                ServerRow(
                    server = server,
                    accessible = server.tier <= maxTier,
                    favorite = server.serverId in favoriteIds,
                    showConnect = true,
                    onFavorite = { viewModel.toggleFavorite(server) },
                    onConnect = {
                            if (server.tier <= maxTier) connect { viewModel.connectServer(delegate, server) }
                            else upgrade(server.exitCountry)
                        },
                    connected = server.serverId == connectedId,
                    onDisconnect = { viewModel.disconnect() },
                    modifier = Modifier.padding(bottom = 8.dp),
                    showFlag = true,
                )
            }
        }

        // All locations
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 22.dp, bottom = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.sv_countries_all_locations).uppercase(),
                color = ProtonTheme.colors.textWeak,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.2.sp,
                modifier = Modifier.weight(1f),
            )
            if (routedCount > 0) {
                SyncRouteBadge()
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.sv_countries_routed_legend),
                    color = ProtonTheme.colors.textWeak,
                    fontSize = 12.sp,
                )
            }
        }
        visible.forEach { country ->
            val expanded = q.isNotEmpty() || openCountry == country.code
            CountryRow(
                country = country,
                expanded = expanded,
                accessible = country.cities.any { c -> c.servers.any { it.tier <= maxTier } },
                // Countries only open their cities; Connect buttons are on cities and servers.
                showConnect = false,
                connected = country.cities.any { c -> c.servers.any { it.serverId == connectedId } },
                onDisconnect = { viewModel.disconnect() },
                onToggle = {
                    openCountry = if (openCountry == country.code) null else country.code
                    openCity = null
                },
                onConnect = { connect { viewModel.connectCountry(delegate, country.code) } },
            )
            if (expanded) {
                TreeBranch(narrow) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (country.routed) {
                            RoutedInfoBanner(country.name, onWhatIsThis = { showRouteInfo = true })
                            Spacer(Modifier.height(8.dp))
                        }
                        country.cities.forEach { city ->
                            val key = "${country.code}/${city.name}"
                            val cityExpanded = q.isNotEmpty() || openCity == key
                            CityRow(
                                city = city,
                                expanded = cityExpanded,
                                accessible = city.servers.any { it.tier <= maxTier },
                                showConnect = true,
                                connected = city.servers.any { it.serverId == connectedId },
                                onDisconnect = { viewModel.disconnect() },
                                onToggle = { openCity = if (openCity == key) null else key },
                                onConnect = {
                                    if (city.servers.none { it.tier <= maxTier }) upgrade(country.code)
                                    else connect {
                                        viewModel.connectCity(
                                            delegate,
                                            country.code,
                                            city.name,
                                            fallbackToCountry = city.servers.firstOrNull()?.city.isNullOrBlank(),
                                        )
                                    }
                                },
                            )
                            if (cityExpanded) {
                                TreeBranch(narrow) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                                        city.servers.forEach { server ->
                                            ServerRow(
                                                server = server,
                                                accessible = server.tier <= maxTier,
                                                favorite = server.serverId in favoriteIds,
                                                showConnect = true,
                                                onFavorite = { viewModel.toggleFavorite(server) },
                                                onConnect = {
                            if (server.tier <= maxTier) connect { viewModel.connectServer(delegate, server) }
                            else upgrade(server.exitCountry)
                        },
                                                connected = server.serverId == connectedId,
                                                onDisconnect = { viewModel.disconnect() },
                                                modifier = Modifier.padding(bottom = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        // Space for the floating bottom bar.
        Spacer(Modifier.height(110.dp))
        }
    }

    if (showRouteInfo) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRouteInfo = false },
            title = { Text(stringResource(R.string.sv_countries_syncroute)) },
            text = { Text(stringResource(R.string.sv_countries_syncroute_explain)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showRouteInfo = false }) {
                    Text(stringResource(R.string.sv_countries_got_it))
                }
            },
        )
    }
}

/**
 * Indented branch with a vertical guide line. The line is drawn behind the content instead of using a Row with
 * IntrinsicSize.Min, because the rows inside use BoxWithConstraints, which cannot answer intrinsic measurements.
 */
@Composable
private fun TreeBranch(narrow: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val lineColor = ProtonTheme.colors.vpnGreen.copy(alpha = 0.25f)
    val lineStart = if (narrow) 8.dp else 18.dp
    val indent = if (narrow) 18.dp else 32.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .drawBehind {
                val x = lineStart.toPx()
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            }
            .padding(start = indent),
        content = content,
    )
}

@Composable
private fun QuickCard(
    icon: Int,
    iconTint: Color,
    iconBackground: Color,
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 72.dp) // grows with large system fonts; the Row makes both cards equal
            .clip(shape)
            .background(CardBackground)
            .border(1.dp, if (selected) green else green.copy(alpha = 0.16f), shape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(38.dp).clip(CircleShape).background(iconBackground),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                title,
                color = ProtonTheme.colors.textNorm,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = ProtonTheme.colors.textWeak,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Small green "SyncRoute" tag used on routed locations and in the list legend. */
@Composable
private fun SyncRouteBadge(modifier: Modifier = Modifier) {
    val green = ProtonTheme.colors.vpnGreen
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(green.copy(alpha = 0.14f))
            .border(1.dp, green.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_arrow_right_arrow_left),
            contentDescription = null,
            tint = green,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(R.string.sv_countries_syncroute),
            color = ProtonTheme.colors.textNorm,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** Explains routed locations at the top of an expanded country. */
@Composable
private fun RoutedInfoBanner(countryName: String, onWhatIsThis: () -> Unit) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(green.copy(alpha = 0.08f))
            .border(1.dp, green.copy(alpha = 0.25f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_proton_arrow_right_arrow_left),
            contentDescription = null,
            tint = green,
            modifier = Modifier.padding(top = 2.dp).size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = androidx.compose.ui.text.buildAnnotatedString {
                append(stringResource(R.string.sv_countries_routed_info, countryName))
                append(" ")
                pushStyle(
                    androidx.compose.ui.text.SpanStyle(
                        color = green,
                        fontWeight = FontWeight.Bold,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                    )
                )
                append(stringResource(R.string.sv_countries_whats_this))
                pop()
            },
            color = ProtonTheme.colors.textNorm,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            modifier = Modifier.weight(1f).clickable(onClick = onWhatIsThis),
        )
    }
}

@Composable
private fun ConnectPill(accessible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val green = ProtonTheme.colors.vpnGreen
    Text(
        text = stringResource(R.string.sv_countries_connect),
        color = Color(0xFF04130A),
        fontSize = if (compact) 12.sp else 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (accessible) green else green.copy(alpha = 0.35f))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 5.dp else 6.dp),
    )
}

@Composable
private fun DisconnectPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val red = Color(0xFFF87171)
    Text(
        text = stringResource(R.string.disconnect),
        color = red,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, red.copy(alpha = 0.7f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

/** Below these widths the Connect button moves under the text instead of squeezing it. */
private val CountryCompactWidth = 300.dp
private val CityCompactWidth = 280.dp
private val ServerCompactWidth = 300.dp

@Composable
private fun CountryRow(
    country: CountryNode,
    expanded: Boolean,
    accessible: Boolean,
    showConnect: Boolean,
    connected: Boolean,
    onDisconnect: () -> Unit,
    onToggle: () -> Unit,
    onConnect: () -> Unit,
) {
    val context = LocalContext.current
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(18.dp)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardBackground)
            .border(1.dp, if (connected) green else if (expanded) green.copy(alpha = 0.6f) else green.copy(alpha = 0.16f), shape)
            .clickable(onClick = onToggle),
    ) {
        val compact = maxWidth < CountryCompactWidth
        Column(modifier = Modifier.padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(CountryTools.getFlagResource(context, country.code)),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(if (compact) 30.dp else 34.dp).clip(CircleShape).scale(1.5f),
                )
                Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        country.name,
                        color = ProtonTheme.colors.textNorm,
                        fontSize = if (compact) 17.sp else 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (connected) ConnectedLabel()
                    if (country.routed) {
                        SyncRouteBadge(modifier = Modifier.padding(vertical = 4.dp))
                    }
                    Text(
                        pluralStringResource(R.plurals.sv_countries_cities_plural, country.cities.size, country.cities.size) + " · " + pluralStringResource(R.plurals.sv_countries_servers_plural, country.serverCount, country.serverCount),
                        color = ProtonTheme.colors.textWeak,
                        fontSize = if (compact) 13.sp else 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (connected && !compact) {
                    DisconnectPill(onDisconnect)
                } else if (showConnect && !compact) {
                    ConnectPill(accessible, onConnect, compact = true)
                }
                Spacer(Modifier.width(6.dp))
                Chevron(expanded)
            }
            if (connected && compact) {
                DisconnectPill(onDisconnect, Modifier.fillMaxWidth().padding(top = 10.dp))
            } else if (showConnect && compact) {
                ConnectPill(accessible, onConnect, Modifier.fillMaxWidth().padding(top = 10.dp), compact = true)
            }
        }
    }
}

@Composable
private fun CityRow(
    city: CityNode,
    expanded: Boolean,
    accessible: Boolean,
    showConnect: Boolean,
    connected: Boolean,
    onDisconnect: () -> Unit,
    onToggle: () -> Unit,
    onConnect: () -> Unit,
) {
    val green = ProtonTheme.colors.vpnGreen
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardBackground)
            .border(1.dp, if (connected) green else if (expanded) green.copy(alpha = 0.6f) else green.copy(alpha = 0.16f), shape)
            .clickable(onClick = onToggle),
    ) {
        val compact = maxWidth < CityCompactWidth
        Column(modifier = Modifier.padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(if (compact) 36.dp else 42.dp)
                        .clip(CircleShape)
                        .background(green.copy(alpha = 0.10f))
                        .border(1.dp, green.copy(alpha = 0.3f), CircleShape),
                ) {
                    Icon(painterResource(CoreR.drawable.ic_proton_map_pin), contentDescription = null, tint = green, modifier = Modifier.size(if (compact) 18.dp else 20.dp))
                }
                Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        city.name,
                        color = ProtonTheme.colors.textNorm,
                        fontSize = if (compact) 16.sp else 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (connected) ConnectedLabel()
                    Text(
                        pluralStringResource(R.plurals.sv_countries_servers_plural, city.servers.size, city.servers.size),
                        color = ProtonTheme.colors.textWeak,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showConnect && !compact) {
                    if (connected) DisconnectPill(onDisconnect) else ConnectPill(accessible, onConnect, compact = true)
                    Spacer(Modifier.width(4.dp))
                }
                Spacer(Modifier.width(4.dp))
                Chevron(expanded)
            }
            if (showConnect && compact) {
                if (connected) DisconnectPill(onDisconnect, Modifier.fillMaxWidth().padding(top = 8.dp))
                else ConnectPill(accessible, onConnect, Modifier.fillMaxWidth().padding(top = 8.dp), compact = true)
            }
        }
    }
}

@Composable
private fun ConnectedLabel() {
    Text(
        stringResource(R.string.state_connected),
        color = ProtonTheme.colors.vpnGreen,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

@Composable
private fun Chevron(expanded: Boolean) {
    Icon(
        painter = painterResource(CoreR.drawable.ic_proton_chevron_right),
        contentDescription = null,
        tint = ProtonTheme.colors.textWeak,
        modifier = Modifier.size(22.dp).rotate(if (expanded) 90f else 0f),
    )
}

@Composable
private fun ServerRow(
    server: Server,
    accessible: Boolean,
    favorite: Boolean,
    showConnect: Boolean,
    onFavorite: () -> Unit,
    onConnect: () -> Unit,
    connected: Boolean,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    showFlag: Boolean = false,
) {
    val green = ProtonTheme.colors.vpnGreen
    val context = androidx.compose.ui.platform.LocalContext.current
    val load = server.load.toInt().coerceIn(0, 100)
    val (loadColor, loadLabelRes) = when {
        load < 50 -> green to R.string.sv_countries_load_low
        load < 75 -> Color(0xFFF59E0B) to R.string.sv_countries_load_medium
        else -> Color(0xFFF87171) to R.string.sv_countries_load_busy
    }
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardBackground)
            .border(1.dp, if (connected) green else green.copy(alpha = 0.16f), shape)
            // Tapping the connected server must not restart the connection.
            .clickable(enabled = !connected, onClick = onConnect),
    ) {
        val compact = maxWidth < ServerCompactWidth
        val tileSize = if (compact) 36.dp else 42.dp
        val star: @Composable () -> Unit = {
            Icon(
                painter = painterResource(if (favorite) CoreR.drawable.ic_proton_star_filled else CoreR.drawable.ic_proton_star),
                contentDescription = null,
                tint = if (favorite) Color(0xFFF5B83D) else ProtonTheme.colors.textWeak,
                modifier = Modifier.size(24.dp).clickable(onClick = onFavorite),
            )
        }
        val loadBar: @Composable (Modifier) -> Unit = { barModifier ->
            Box(barModifier.height(4.dp).clip(RoundedCornerShape(50)).background(loadColor.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(load / 100f).clip(RoundedCornerShape(50)).background(loadColor))
            }
        }
        Column(modifier = Modifier.padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showFlag) {
                    Image(
                        painter = painterResource(CountryTools.getFlagResource(context, server.exitCountry)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(tileSize).clip(CircleShape).scale(1.5f),
                    )
                } else Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(tileSize)
                        .clip(CircleShape)
                        .background(green.copy(alpha = 0.10f))
                        .border(1.dp, green.copy(alpha = 0.3f), CircleShape),
                ) {
                    Icon(painterResource(CoreR.drawable.ic_proton_servers), contentDescription = null, tint = ProtonTheme.colors.textNorm, modifier = Modifier.size(if (compact) 18.dp else 20.dp))
                }
                Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        server.serverName,
                        color = if (accessible) ProtonTheme.colors.textNorm else ProtonTheme.colors.textWeak,
                        fontSize = if (compact) 14.sp else 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (connected) ConnectedLabel()
                    if (!showFlag) Text(stringResource(loadLabelRes), color = ProtonTheme.colors.textWeak, fontSize = 13.sp, maxLines = 1)
                }
                if (!compact && !showFlag) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("$load%", color = loadColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        loadBar(Modifier.width(60.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                star()
                if (showConnect) {
                    Spacer(Modifier.width(8.dp))
                    if (connected) DisconnectPill(onDisconnect) else ConnectPill(accessible, onConnect, compact = true)
                }
            }
            if (compact && !showFlag) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("$load%", color = loadColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(10.dp))
                    loadBar(Modifier.weight(1f))
                }
            }
        }
    }
}
