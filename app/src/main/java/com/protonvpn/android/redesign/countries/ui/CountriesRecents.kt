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
package com.protonvpn.android.redesign.countries.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.VpnDivider
import com.protonvpn.android.redesign.recents.ui.RecentBottomSheetDialog
import com.protonvpn.android.redesign.recents.ui.RecentItemViewState
import com.protonvpn.android.redesign.recents.ui.RecentRow
import com.protonvpn.android.redesign.recents.ui.rememberRecentBottomSheetState
import com.protonvpn.android.redesign.recents.usecases.RecentsListViewStateFlow
import com.protonvpn.android.redesign.recents.usecases.RecentsManager
import com.protonvpn.android.redesign.vpn.ui.ConnectIntentAvailability
import com.protonvpn.android.vpn.ConnectTrigger
import com.protonvpn.android.vpn.VpnConnectionManager
import com.protonvpn.android.vpn.ui.LocalVpnUiDelegate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonTheme
import javax.inject.Inject

@HiltViewModel
class CountriesRecentsViewModel @Inject constructor(
    recentsListViewStateFlow: RecentsListViewStateFlow,
    private val recentsManager: RecentsManager,
    private val vpnConnectionManager: VpnConnectionManager,
) : ViewModel() {

    val recents: StateFlow<List<RecentItemViewState>> = recentsListViewStateFlow
        .map { it.recents }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Connects to the recent if it is available; returns true when a connection was started. */
    suspend fun onRecentClicked(
        item: RecentItemViewState,
        uiDelegate: com.protonvpn.android.vpn.VpnUiDelegate,
    ): Boolean {
        val recent = recentsManager.getRecentById(item.id) ?: return false
        if (item.availability != ConnectIntentAvailability.ONLINE) return false
        val trigger = if (recent.isPinned) ConnectTrigger.RecentPinned else ConnectTrigger.RecentRegular
        vpnConnectionManager.connect(uiDelegate, recent.connectIntent, trigger)
        return true
    }

    fun togglePinned(item: RecentItemViewState) {
        if (item.isPinned) recentsManager.unpin(item.id) else recentsManager.pin(item.id)
    }

    fun removeRecent(item: RecentItemViewState) = recentsManager.remove(item.id)
}

/** "Recents" block shown at the top of the Countries list. Renders nothing when there are no recents. */
@Composable
fun CountriesRecentsSection(onConnected: () -> Unit) {
    val viewModel: CountriesRecentsViewModel = hiltViewModel()
    val recents = viewModel.recents.collectAsStateWithLifecycle().value
    val uiDelegate = LocalVpnUiDelegate.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberRecentBottomSheetState()

    if (recents.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.recents_headline),
            style = ProtonTheme.typography.body2Regular,
            color = ProtonTheme.colors.textWeak,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        recents.forEachIndexed { index, item ->
            RecentRow(
                item = item,
                onClick = {
                    scope.launch { if (viewModel.onRecentClicked(item, uiDelegate)) onConnected() }
                },
                onRecentSettingOpen = { sheetState.onRecentSettingOpen(it) },
            )
            if (index < recents.lastIndex) VpnDivider()
        }
        VpnDivider(modifier = Modifier.padding(top = 8.dp))
    }

    RecentBottomSheetDialog(
        state = sheetState,
        onRecentPinToggle = viewModel::togglePinned,
        onRecentRemove = viewModel::removeRecent,
    )
}
