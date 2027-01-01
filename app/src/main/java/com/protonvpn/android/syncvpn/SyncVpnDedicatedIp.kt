package com.protonvpn.android.syncvpn

import android.content.ClipData
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.VpnOutlinedButton
import com.protonvpn.android.base.ui.VpnSolidButton
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.redesign.CountryId
import com.protonvpn.android.redesign.settings.ui.SubSetting
import com.protonvpn.android.redesign.vpn.ConnectIntent
import com.protonvpn.android.redesign.vpn.ServerFeature
import com.protonvpn.android.servers.ServerManager2
import com.protonvpn.android.vpn.VpnUiDelegate
import com.protonvpn.android.utils.openUrl
import com.protonvpn.android.vpn.ConnectTrigger
import com.protonvpn.android.vpn.VpnConnect
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.EnumSet
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR

// ---- GET /dedicated-ip, GET /dedicateip, DELETE /dedicated-ip/accounts/{name} ----

@Serializable
data class DipListResponse(val data: DipListData? = null)

@Serializable
data class DipListData(val subscriptions: List<DipSubscription> = emptyList())

@Serializable
data class DipSubscription(
    @SerialName("transaction_id") val transactionId: Long = 0,
    @SerialName("plan_name") val planName: String? = null,
    @SerialName("subscription_active") val subscriptionActive: Boolean = false,
    @SerialName("expires_at") val expiresAt: String? = null,
    val status: String = "",
    @SerialName("slots_total") val slotsTotal: Int = 0,
    @SerialName("slots_available") val slotsAvailable: Int = 0,
    val accounts: List<DipAccount> = emptyList(),
    @SerialName("setup_completed") val setupCompleted: Boolean = false,
    val message: String? = null,
    @SerialName("dedicated_ip_location") val location: DipLocation? = null,
    @SerialName("dedicated_ip") val address: DipAddress? = null,
)

@Serializable
data class DipAccount(
    @SerialName("account_name") val accountName: String = "",
    val status: String = "",
    val ipv4: String? = null,
    val ipv6: String? = null,
    val country: String = "",
    val city: String = "",
    val protocol: String = "",
    @SerialName("server_id") val serverId: Long = 0,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("egress_verified_at") val egressVerifiedAt: String? = null,
)

@Serializable
data class DipLocation(
    @SerialName("server_id") val serverId: Long = 0,
    val country: String? = null,
    val city: String? = null,
)

@Serializable
data class DipAddress(val ipv4: String? = null, val ipv6: String? = null)

@Serializable
data class DipSetupLinkResponse(val data: DipSetupLinkData? = null)

@Serializable
data class DipSetupLinkData(
    val processing: Boolean = false,
    @SerialName("setup_completed") val setupCompleted: Boolean = false,
    @SerialName("setup_url") val setupUrl: String? = null,
)

private const val STATUS_ACTIVE = "active"
private const val STATUS_PROVISIONING = "provisioning"

private val DipSubscription.isProvisioning get() = status.equals(STATUS_PROVISIONING, ignoreCase = true)

/** The IP shown for a purchase: its active account, or the allocated address when no account exists yet. */
private val DipSubscription.activeAccount get() = accounts.firstOrNull { it.status.equals(STATUS_ACTIVE, ignoreCase = true) }

private fun DipSubscription.ipText(): String? =
    activeAccount?.let { it.ipv4 ?: it.ipv6 } ?: address?.let { it.ipv4 ?: it.ipv6 }

data class DedicatedIpUiState(
    val loading: Boolean = true,
    /** Null until the first answer; empty list = the account has no dedicated IP purchase (Sync Max upsell). */
    val subscriptions: List<DipSubscription>? = null,
    val error: Boolean = false,
    val busy: Boolean = false,
)

@HiltViewModel
class SyncVpnDedicatedIpViewModel @Inject constructor(
    private val sync: SyncVpnDedicatedIpSync,
    private val api: SyncVpnApi,
    private val vpnConnect: VpnConnect,
    serverManager: ServerManager2,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(DedicatedIpUiState())
    val state: StateFlow<DedicatedIpUiState> = _state.asStateFlow()

    private val servers = serverManager.allServersFlow

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false) }
            when (val result = api.dedicatedIps()) {
                is SyncVpnResult.Success -> {
                    val subscriptions = result.value.data?.subscriptions.orEmpty()
                    _state.update { it.copy(loading = false, subscriptions = subscriptions) }
                    // Also covers removing an IP here: the list follows at once.
                    sync.onLoaded(subscriptions)
                }
                // A free account answers with an error here: treat it like "no purchase" so the upsell shows.
                is SyncVpnResult.Failure -> _state.update {
                    val noAccess = result.error == SyncVpnError.FORBIDDEN || result.error == SyncVpnError.CONFLICT
                    it.copy(
                        loading = false,
                        subscriptions = if (noAccess) emptyList() else it.subscriptions,
                        error = !noAccess,
                    )
                }
            }
        }
    }

    /** Opens the one-time browser setup link of a purchase; [onUrl] gets it. */
    fun openSetup(transactionId: Long, onUrl: (String) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val link = (api.dedicatedIpSetupLink(transactionId) as? SyncVpnResult.Success)?.value?.data?.setupUrl
            _state.update { it.copy(busy = false) }
            if (link != null) onUrl(link) else Toast.makeText(appContext, R.string.sv_dip_error, Toast.LENGTH_LONG).show()
        }
    }

    fun remove(accountName: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val ok = api.removeDedicatedIp(accountName) is SyncVpnResult.Success
            _state.update { it.copy(busy = false) }
            if (ok) refresh() else Toast.makeText(appContext, R.string.sv_dip_error, Toast.LENGTH_LONG).show()
        }
    }

    /** Connects to the server that holds the dedicated IP; [onResult] is false when it isn't in the catalog. */
    fun connect(delegate: VpnUiDelegate, serverId: Long, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val server = servers.first().firstOrNull { it.serverId == serverId.toString() }
            if (server != null) {
                vpnConnect(
                    delegate,
                    ConnectIntent.Server(server.serverId, CountryId(server.exitCountry), EnumSet.noneOf(ServerFeature::class.java)),
                    ConnectTrigger.CountriesServer("dedicated IP (SyncVPN)"),
                )
            }
            onResult(server != null)
        }
    }
}

@Composable
fun SyncVpnDedicatedIpScreen(
    onClose: () -> Unit,
    onUpgrade: () -> Unit,
    onConnected: () -> Unit,
    delegate: VpnUiDelegate,
) {
    val viewModel = hiltViewModel<SyncVpnDedicatedIpViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Coming back from the browser setup: look again, the IP appears by itself within a few minutes.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SubSetting(title = stringResource(R.string.sv_dip_title), onClose = onClose) {
        val subscriptions = state.subscriptions
        when {
            subscriptions == null && state.loading -> CenterSpinner()
            subscriptions == null -> ErrorBlock(onRetry = viewModel::refresh)
            subscriptions.isEmpty() -> UpsellBlock(onUpgrade)
            else -> Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.error) ErrorBlock(onRetry = viewModel::refresh)
                subscriptions.forEach { subscription ->
                    SubscriptionCard(
                        subscription = subscription,
                        busy = state.busy,
                        onSetup = { viewModel.openSetup(subscription.transactionId) { url -> context.openUrl(url) } },
                        onConnect = { serverId ->
                            viewModel.connect(delegate, serverId) { found ->
                                if (found) onConnected()
                                else Toast.makeText(context, R.string.sv_dip_server_missing, Toast.LENGTH_LONG).show()
                            }
                        },
                        onRemove = viewModel::remove,
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterSpinner() {
    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = ProtonTheme.colors.vpnGreen)
    }
}

@Composable
private fun ErrorBlock(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.sv_dip_error), color = ProtonTheme.colors.textWeak, textAlign = TextAlign.Center)
        VpnOutlinedButton(text = stringResource(R.string.sv_dip_retry), onClick = onRetry)
    }
}

@Composable
private fun IconTile(icon: Int, size: Int = 36) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(ProtonTheme.colors.vpnGreen.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = ProtonTheme.colors.vpnGreen, modifier = Modifier.size((size / 2).dp))
    }
}

@Composable
private fun StatusPill(text: String, warning: Boolean = false) {
    val color = if (warning) Color(0xFFF5C451) else ProtonTheme.colors.vpnGreen
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
private fun UpsellBlock(onUpgrade: () -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconTile(CoreR.drawable.ic_proton_map_pin, size = 64)
        Spacer(Modifier.height(12.dp))
        StatusPill(stringResource(R.string.sv_dip_badge))
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.sv_dip_upsell_title),
            color = ProtonTheme.colors.textNorm,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.sv_dip_upsell_desc),
            color = ProtonTheme.colors.textWeak,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        SvCard {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Feature(CoreR.drawable.ic_proton_user, R.string.sv_dip_feat_own_title, R.string.sv_dip_feat_own_desc)
                Feature(CoreR.drawable.ic_proton_arrows_rotate, R.string.sv_dip_feat_same_title, R.string.sv_dip_feat_same_desc)
                Feature(CoreR.drawable.ic_proton_shield, R.string.sv_dip_feat_clean_title, R.string.sv_dip_feat_clean_desc)
            }
        }
        Spacer(Modifier.height(16.dp))
        VpnSolidButton(text = stringResource(R.string.sv_dip_get_max), onClick = onUpgrade)
        Text(
            stringResource(R.string.sv_dip_store_note),
            color = ProtonTheme.colors.textWeak,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun Feature(icon: Int, title: Int, description: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Column {
            Text(stringResource(title), color = ProtonTheme.colors.textNorm, fontWeight = FontWeight.Medium)
            Text(stringResource(description), color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: DipSubscription,
    busy: Boolean,
    onSetup: () -> Unit,
    onConnect: (serverId: Long) -> Unit,
    onRemove: (accountName: String) -> Unit,
) {
    val account = subscription.activeAccount
    val ip = subscription.ipText()
    val location = account?.let { listOf(it.city, it.country).filter(String::isNotBlank).joinToString(", ") }
        ?: subscription.location?.let { listOf(it.city, it.country).filterNot { s -> s.isNullOrBlank() }.joinToString(", ") }
    val serverId = account?.serverId?.takeIf { it > 0 } ?: subscription.location?.serverId?.takeIf { it > 0 }
    var confirmRemove by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    SvCard {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.sv_dip_slots, subscription.slotsTotal - subscription.slotsAvailable, subscription.slotsTotal),
                    color = ProtonTheme.colors.textWeak,
                    fontSize = 12.sp,
                )
                when {
                    !subscription.subscriptionActive -> StatusPill(stringResource(R.string.sv_dip_status_expired), warning = true)
                    subscription.isProvisioning -> StatusPill(stringResource(R.string.sv_dip_status_provisioning), warning = true)
                    account != null || ip != null -> StatusPill(stringResource(R.string.sv_dip_status_active))
                    else -> StatusPill(stringResource(R.string.sv_dip_status_setup), warning = true)
                }
            }

            if (ip != null && subscription.subscriptionActive) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(CoreR.drawable.ic_proton_map_pin)
                    Text(location.orEmpty(), color = ProtonTheme.colors.textNorm, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Row(
                    Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ProtonTheme.colors.backgroundNorm)
                        .clickable {
                            scope.launch {
                                clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(ClipData.newPlainText("IP", ip)))
                            }
                            Toast.makeText(context, R.string.sv_dip_copied, Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(stringResource(R.string.sv_dip_your_ip), color = ProtonTheme.colors.textWeak, fontSize = 12.sp)
                        Text(ip, color = ProtonTheme.colors.textNorm, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                    }
                    Icon(painterResource(CoreR.drawable.ic_proton_squares), null, tint = ProtonTheme.colors.textWeak, modifier = Modifier.size(18.dp))
                }
                if (account?.egressVerifiedAt != null) {
                    Text(
                        stringResource(R.string.sv_dip_verified),
                        color = ProtonTheme.colors.vpnGreen,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                (account?.expiresAt ?: subscription.expiresAt)?.take(10)?.let { date ->
                    Text(
                        stringResource(R.string.sv_dip_renews, date),
                        color = ProtonTheme.colors.textWeak,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (serverId != null) {
                    VpnSolidButton(
                        text = stringResource(R.string.sv_dip_connect),
                        onClick = { onConnect(serverId) },
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                if (account != null) {
                    TextButton(onClick = { confirmRemove = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.sv_dip_remove), color = ProtonTheme.colors.notificationError, fontSize = 13.sp)
                    }
                }
            } else {
                val text = when {
                    !subscription.subscriptionActive -> stringResource(R.string.sv_dip_expired_desc)
                    subscription.isProvisioning -> stringResource(R.string.sv_dip_provisioning_desc)
                    else -> subscription.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sv_dip_setup_desc)
                }
                Text(text, color = ProtonTheme.colors.textWeak, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                if (subscription.subscriptionActive && !subscription.isProvisioning) {
                    VpnOutlinedButton(
                        text = stringResource(R.string.sv_dip_setup_button),
                        isExternalLink = true,
                        onClick = onSetup,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
            if (busy) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = ProtonTheme.colors.vpnGreen, strokeWidth = 2.dp)
                }
            }
        }
    }

    if (confirmRemove && account != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.sv_dip_remove_title)) },
            text = { Text(stringResource(R.string.sv_dip_remove_message, ip.orEmpty())) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemove(account.accountName) }) {
                    Text(stringResource(R.string.sv_dip_remove_confirm), color = ProtonTheme.colors.notificationError)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.sv_dip_cancel)) }
            },
        )
    }
}
