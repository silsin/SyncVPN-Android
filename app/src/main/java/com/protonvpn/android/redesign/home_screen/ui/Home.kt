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

package com.protonvpn.android.redesign.home_screen.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.material.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.windowInsetsPadding
import com.protonvpn.android.redesign.vpn.ui.label
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.SimpleModalBottomSheet
import com.protonvpn.android.base.ui.collectAsEffect
import com.protonvpn.android.base.ui.extraPaddingForWindowSize
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.excludedlocations.ui.ExcludedLocationsAdoptionBottomSheet
import com.protonvpn.android.netshield.NetShieldActions
import com.protonvpn.android.promooffers.ui.ProminentBannerState
import com.protonvpn.android.promooffers.ui.PromoOfferBanner
import com.protonvpn.android.promooffers.ui.PromoOfferBannerState
import com.protonvpn.android.promooffers.ui.PromoOfferProminentBanner
import com.protonvpn.android.redesign.app.ui.MainActivityViewModel
import com.protonvpn.android.redesign.app.ui.SettingsChangeViewModel
import com.protonvpn.android.redesign.app.ui.nav.MainNavEvent
import com.protonvpn.android.redesign.base.ui.ProtonAlert
import com.protonvpn.android.redesign.home_screen.ui.HomeViewModel.DialogState
import com.protonvpn.android.redesign.main_screen.ui.MainScreenViewModel
import com.protonvpn.android.redesign.recents.ui.RecentBottomSheetDialog
import com.protonvpn.android.redesign.recents.ui.RecentItemViewState
import com.protonvpn.android.redesign.recents.ui.RecentsExpandState
import com.protonvpn.android.redesign.recents.ui.RecentsList
import com.protonvpn.android.redesign.recents.ui.rememberRecentBottomSheetState
import com.protonvpn.android.redesign.recents.ui.rememberRecentsExpandState
import com.protonvpn.android.redesign.recents.usecases.RecentsListViewState
import com.protonvpn.android.redesign.settings.ui.DefaultConnectionSelection
import com.protonvpn.android.redesign.settings.ui.nav.SubSettingsScreen
import com.protonvpn.android.redesign.vpn.ui.ChangeServerViewState
import com.protonvpn.android.redesign.vpn.ui.VpnStatusBottom
import com.protonvpn.android.redesign.vpn.ui.VpnStatusTop
import com.protonvpn.android.redesign.vpn.ui.VpnStatusViewState
import com.protonvpn.android.redesign.vpn.ui.rememberVpnStateAnimationProgress
import com.protonvpn.android.redesign.vpn.ui.vpnStatusOverlayBackground
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.telemetry.UpgradeTrigger
import com.protonvpn.android.tv.main.CountryHighlight
import com.protonvpn.android.ui.home.vpn.ChangeServerButton
import com.protonvpn.android.ui.planupgrade.UpgradeDialogLauncherVM
import com.protonvpn.android.utils.Constants
import com.protonvpn.android.utils.isNightMode
import com.protonvpn.android.utils.openUrl
import com.protonvpn.android.vpn.ConnectTrigger
import com.protonvpn.android.vpn.DisconnectTrigger
import com.protonvpn.android.vpn.VpnErrorUIManager
import com.protonvpn.android.vpn.ui.LocalVpnUiDelegate
import com.protonvpn.android.widget.ui.OnboardingWidgetBottomSheetContent
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonTheme
import kotlin.math.roundToInt

typealias ShowcaseRecents = Boolean

@Composable
fun HomeRoute(
    mainScreenViewModel: MainScreenViewModel,
    onConnectionCardClick: () -> Unit,
    onNavigateToSubSetting: (SubSettingsScreen.Type) -> Unit,
    onOpenSyncShield: () -> Unit,
    onChangeCountry: () -> Unit = {},
) {
    val activity = LocalActivity.current as ComponentActivity
    val vpnUiDelegate = LocalVpnUiDelegate.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val activityViewModel: MainActivityViewModel = hiltViewModel(viewModelStoreOwner = activity)
    val homeViewModel: HomeViewModel = hiltViewModel()
    val settingsChangeViewModel: SettingsChangeViewModel = hiltViewModel(viewModelStoreOwner = activity)
    val upgradeDialogLauncher: UpgradeDialogLauncherVM = hiltViewModel()
    // The MainActivity keeps the splash screen on until VPN status is available so that it can be shown here
    // instantly. That's why the flow from MainActivityViewModel is used, and not an independent flow in HomeViewModel.
    val vpnStatusViewState = activityViewModel.vpnStateViewFlow.collectAsStateWithLifecycle().value
    val recentsViewState = homeViewModel.recentsViewState.collectAsStateWithLifecycle(null)
    val mapState =
        homeViewModel.mapHighlightState.collectAsStateWithLifecycle(initialValue = null).value
    val serverPoints =
        homeViewModel.serverMapPoints.collectAsStateWithLifecycle(initialValue = emptyList()).value
    val userLocation = homeViewModel.userLocation.collectAsStateWithLifecycle().value
    // The map opens on where the user is, found from their IP address (no GPS, no permission).
    LaunchedEffect(Unit) { homeViewModel.refreshUserLocation() }
    val dialogState = homeViewModel.dialogStateFlow.collectAsStateWithLifecycle().value
    val changeServerState =
        homeViewModel.changeServerViewState.collectAsStateWithLifecycle(null).value
    val upsellCarouselState = homeViewModel.upsellCarouselState.collectAsStateWithLifecycle().value
    val isNightMode = LocalConfiguration.current.isNightMode()
    val bottomPromoBannerState =
        remember(isNightMode) { homeViewModel.getBottomPromoBannerStateFlow(isNightMode) }
            .collectAsStateWithLifecycle()
            .value
    val prominentPromoBannerState =
        homeViewModel.prominentPromoBannerStateFlow.collectAsStateWithLifecycle().value
    val snackError = homeViewModel.snackbarErrorFlow.collectAsStateWithLifecycle().value
    val adoptionComponent = homeViewModel.adoptionComponentFlow.collectAsStateWithLifecycle().value

    // Not using material3 snackbar because of inability to show multiline correctly
    val snackbarHostState = remember { androidx.compose.material.SnackbarHostState() }
    val fullyDrawn by remember { derivedStateOf { recentsViewState.value != null } }

    val bottomPromoComponent = bottomPromoBannerState?.let {
        BottomPromoComponent(
            state = it,
            onClick = {
                homeViewModel.openPromoOffer(it, context)
            },
            onDismiss = {
                homeViewModel.dismissPromoOffer(it.notificationId)
            }
        )
    }

    val connectionCardComponent = ConnectionCardComponent(
        changeServerState = changeServerState,
        onConnect = remember(vpnUiDelegate) {
            {
                coroutineScope.launch {
                    homeViewModel.connect(
                        vpnUiDelegate,
                        ConnectTrigger.ConnectionCard
                    )
                }
            }
        },
        onDisconnect = remember(homeViewModel) {
            { homeViewModel.disconnect(DisconnectTrigger.ConnectionCard) }
        },
        onChangeServerClick = { homeViewModel.changeServer(vpnUiDelegate) },
        onChangeServerUpgradeButtonShown = homeViewModel::onChangeServerUpgradeButtonShown,
        onChangeServerUpgradeClick = {
            upgradeDialogLauncher.launch(context, UpgradeSource.COUNTRIES, UpgradeTrigger.HOME)
        },
        onConnectionCardClick = onConnectionCardClick,
        onChangeCountry = onChangeCountry,
    )

    val recentsComponent = RecentsComponent(
        recentsViewState = recentsViewState,
        onRecentPinToggle = homeViewModel::togglePinned,
        onRecentRemove = homeViewModel::removeRecent,
        eventCollapseRecents = mainScreenViewModel.eventCollapseRecents,
        onEventCollapseRecentsConsumed = { mainScreenViewModel.consumeEventCollapseRecents() },
        onRecentClickedAction = remember(vpnUiDelegate) {
            { item -> coroutineScope.launch { homeViewModel.onRecentClicked(item, vpnUiDelegate) } }
        },
        recentsExpandState = rememberRecentsExpandState()
    )

    val prominentBannerPromo = prominentPromoBannerState?.let {
        ProminentPromoComponent(
            state = it,
            onClick = {
                homeViewModel.openPromoOffer(it, context)
            },
            onDismiss = {
                homeViewModel.dismissPromoOffer(it.notificationId)
            }
        )
    }

    activityViewModel.navEventsFlow.collectAsEffect { navEvent ->
        when (navEvent) {
            is MainNavEvent.OnNavigateToSubSettings -> {
                onNavigateToSubSetting(navEvent.type)
            }
        }
    }

    HomeView(
        vpnState = vpnStatusViewState,
        mapState = mapState,
        serverPoints = serverPoints,
        userLocation = userLocation,
        dialogState = dialogState,
        upsellCarouselState = upsellCarouselState,
        elapsedRealtimeClock = homeViewModel.elapsedRealtimeClock,
        onDismissDialog = homeViewModel::dismissDialog,
        onNetShieldToggleChanged = homeViewModel::setNetShieldEnabled,
        onDisableCustomDns = {
            if (homeViewModel.disableCustomDns())
                settingsChangeViewModel.showDnsReconnectionDialog(vpnUiDelegate)
        },
        snackbarHostState = snackbarHostState,
        bottomPromoComponent = bottomPromoComponent,
        prominentPromoComponent = prominentBannerPromo,
        connectionCardComponent = connectionCardComponent,
        recentsComponent = recentsComponent,
        adoptionComponent = adoptionComponent,
        onOpenConnectionPreferences = homeViewModel::openConnectionPreferences,
        onOpenSmartDiscoveryConnectionPreferences = homeViewModel::openSmartDiscoveryConnectionPreferences,
        onDismissSmartDiscoveryConnectionPreferencesDialog = homeViewModel::dismissSmartDiscoveryConnectionPreferencesDialog,
        onLaunchUpgradeDialog = { s, t -> upgradeDialogLauncher.launch(context, s, t) },
        onOpenFiles = { onNavigateToSubSetting(SubSettingsScreen.Type.Uploads) },
        onConnectMapPoint = { point -> homeViewModel.connectToMapPoint(vpnUiDelegate, point) },
        onOpenSyncShield = onOpenSyncShield,
    )

    homeViewModel.eventFlow.collectAsEffect { event ->
        when (event) {
            HomeViewModel.Event.OnNavigateToConnectionPreferences -> {
                onNavigateToSubSetting(SubSettingsScreen.Type.ConnectionPreferences)
            }

            is HomeViewModel.Event.OnNavigateToUpgrade -> {
                upgradeDialogLauncher.launch(
                    context,
                    UpgradeSource.COUNTRIES,
                    event.upgradeTrigger,
                )
            }
        }
    }

    if (snackError != null) {
        LaunchedEffect(snackError) {
            handleSnackbarError(context, snackbarHostState, snackError)
            homeViewModel.consumeErrorMessage()
        }
    }

    ReportDrawnWhen { fullyDrawn }

    if (adoptionComponent != null) {
        LaunchedEffect(key1 = adoptionComponent) {
            when (adoptionComponent) {
                is AdoptionComponent.ExcludedLocationsAdoptionComponent -> {
                    homeViewModel.onExcludedLocationsAdoptionShown()
                }

                is AdoptionComponent.WidgetAdoptionComponent -> Unit
            }
        }
    }
}

/**
 * Callout shown next to a tapped server point, like tapping a place on Google Maps: the card sits above the point
 * (or below it when there is no room) with a small arrow touching it. [anchorX]/[anchorY] are window pixels.
 */
@Composable
private fun MapPointConnectPrompt(
    point: ServerMapPoint,
    anchorX: Float,
    anchorY: Float,
    rootX: Float,
    rootY: Float,
    onConnect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardColor = ProtonTheme.colors.backgroundSecondary
    androidx.compose.ui.layout.Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            MapPointCard(point, onConnect, onDismiss)
            Box(
                Modifier
                    .size(width = 18.dp, height = 10.dp)
                    .drawBehind {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close()
                        }
                        drawPath(path, cardColor)
                    }
            )
        },
    ) { measurables, constraints ->
        val margin = 12.dp.roundToPx()
        val markerGap = 22.dp.roundToPx() // keeps the arrow tip just clear of the marker circle
        val card = measurables[0].measure(
            androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth - 2 * margin)
        )
        val arrow = measurables[1].measure(androidx.compose.ui.unit.Constraints())
        val ax = anchorX - rootX
        val ay = anchorY - rootY
        val x = (ax - card.width / 2f).toInt().coerceIn(margin, (constraints.maxWidth - card.width - margin).coerceAtLeast(margin))
        val topLimit = 56.dp.roundToPx() // below the status bar
        val above = ay - markerGap - arrow.height - card.height >= topLimit
        val cardY = if (above) (ay - markerGap - arrow.height - card.height).toInt()
        else (ay + markerGap + arrow.height).toInt()
        val arrowX = (ax - arrow.width / 2f).toInt()
        val arrowY = if (above) cardY + card.height else cardY - arrow.height
        layout(constraints.maxWidth, constraints.maxHeight) {
            card.place(x, cardY)
            // Pointing up when the card is below the marker: draw the same triangle flipped.
            if (above) arrow.place(arrowX, arrowY) else arrow.placeWithLayer(arrowX, arrowY) { rotationZ = 180f }
        }
    }
}

@Composable
private fun MapPointCard(
    point: ServerMapPoint,
    onConnect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val country = com.protonvpn.android.redesign.CountryId(point.countryCode).label()
    val place = point.city ?: country
    val green = ProtonTheme.colors.vpnGreen
    // One compact line: flag, name, Connect. Tapping the empty map closes it.
    androidx.compose.material3.Surface(
        color = ProtonTheme.colors.backgroundSecondary,
        shape = RoundedCornerShape(50),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        ) {
            androidx.compose.foundation.Image(
                painter = painterResource(com.protonvpn.android.utils.CountryTools.getFlagResource(context, point.countryCode)),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).scale(1.5f),
            )
            Text(
                text = place,
                style = ProtonTheme.typography.body2Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp).widthIn(max = 150.dp),
            )
            Text(
                text = stringResource(R.string.sv_map_connect_button),
                color = androidx.compose.ui.graphics.Color(0xFF04130A),
                fontSize = 12.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(green)
                    .clickable(onClick = onConnect)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

private val ListBgGradientHeightBasic = 100.dp
private val ListBgGradientOffsetBasic = ListBgGradientHeightBasic - 32.dp
private val ListBgGradientHeightExpanded = 200.dp
private val PromoOfferBannerState?.peekOffset get() = if (this?.isDismissible == true) 60.dp else 44.dp

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun HomeView(
    vpnState: VpnStatusViewState,
    mapState: Pair<String, CountryHighlight>?,
    dialogState: DialogState?,
    upsellCarouselState: UpsellCarouselState?,
    serverPoints: List<ServerMapPoint> = emptyList(),
    userLocation: ServerMapPoint? = null,
    elapsedRealtimeClock: () -> Long,
    onDismissDialog: () -> Unit,
    onNetShieldToggleChanged: (Boolean) -> Unit,
    onOpenSyncShield: () -> Unit = {},
    onDisableCustomDns: () -> Unit,
    bottomPromoComponent: BottomPromoComponent?,
    prominentPromoComponent: ProminentPromoComponent?,
    connectionCardComponent: ConnectionCardComponent,
    snackbarHostState: SnackbarHostState,
    recentsComponent: RecentsComponent,
    adoptionComponent: AdoptionComponent?,
    onOpenConnectionPreferences: () -> Unit,
    onOpenSmartDiscoveryConnectionPreferences: () -> Unit,
    onDismissSmartDiscoveryConnectionPreferencesDialog: () -> Unit,
    onLaunchUpgradeDialog: (upgradeSource: UpgradeSource, upgradeTrigger: UpgradeTrigger) -> Unit,
    onOpenFiles: () -> Unit = {},
    onConnectMapPoint: (ServerMapPoint) -> Unit = {},
) {
    val context = LocalContext.current
    var selectedMapPoint by remember { mutableStateOf<ServerMapPoint?>(null) }
    var mapPointAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var rootOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val coroutineScope = rememberCoroutineScope()
    val vpnStateTransitionProgress = rememberVpnStateAnimationProgress(vpnState)
    val recentBottomSheetState = rememberRecentBottomSheetState()

    // SyncVPN hides the "Change server" button under Disconnect.
    val changeServerButton: (@Composable ColumnScope.() -> Unit)? = connectionCardComponent.changeServerState?.takeIf { false }?.let { state ->
        @Composable {
            ChangeServerButton(
                state,
                onChangeServerClick = connectionCardComponent.onChangeServerClick,
                onUpgradeButtonShown = connectionCardComponent.onChangeServerUpgradeButtonShown,
                onUpgradeClick = connectionCardComponent.onChangeServerUpgradeClick,
            )
        }
    }

    adoptionComponent?.let { component ->
        when (component) {
            is AdoptionComponent.ExcludedLocationsAdoptionComponent -> {
                ExcludedLocationsAdoptionBottomSheet(
                    onAction = component.onExcludeLocationsClick,
                    onDismiss = component.onDismiss,
                )
            }

            is AdoptionComponent.WidgetAdoptionComponent -> {
                SimpleModalBottomSheet(
                    onDismissRequest = component.onDismiss,
                ) {
                    OnboardingWidgetBottomSheetContent(
                        onClose = component.onDismiss,
                        onAddWidget = component.onAddWidget,
                    )
                }
            }
        }
    }

    var defaultConnectionModalShown by remember { mutableStateOf(false) }
    val onDefaultConnectionOpen = { defaultConnectionModalShown = true }
    if (defaultConnectionModalShown) {
        val dismiss = { defaultConnectionModalShown = false }
        SimpleModalBottomSheet(
            onDismissRequest = dismiss,
        ) {
            Text(
                text = stringResource(R.string.select_default_connection),
                style = ProtonTheme.typography.body1Regular,
                modifier = Modifier.padding(16.dp)
            )
            DefaultConnectionSelection(
                onClose = dismiss
            )
        }
    }

    val bottomPromoBanner: (@Composable (Modifier) -> Unit)? =
        bottomPromoComponent?.let {
            @Composable { modifier ->
                PromoOfferBanner(
                    state = it.state,
                    onClick = it.onClick,
                    onDismiss = it.onDismiss,
                    modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                )
            }
        }

    // SyncVPN has no paid upsell: the "Discover VPN Plus" carousel is disabled.
    val upsellCarouselContent: (@Composable (Modifier, Dp) -> Unit)? = upsellCarouselState?.takeIf { false }?.let { state ->
        @Composable { modifier, paddingValues ->
            HomeUpsellCarousel(
                state = state,
                horizontalMargin = paddingValues + 16.dp,
                onOpenUpgradeScreen = { upgradeSource ->
                    onLaunchUpgradeDialog(upgradeSource, UpgradeTrigger.HOME_CAROUSEL)
                },
                modifier = modifier.padding(bottom = 24.dp),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.positionInWindow() }) {
    selectedMapPoint?.let { point ->
        MapPointConnectPrompt(
            point = point,
            anchorX = mapPointAnchor.x,
            anchorY = mapPointAnchor.y,
            rootX = rootOrigin.x,
            rootY = rootOrigin.y,
            onConnect = {
                selectedMapPoint = null
                onConnectMapPoint(point)
            },
            onDismiss = { selectedMapPoint = null },
            modifier = Modifier.zIndex(10f),
        )
    }
    ConstraintLayout(
        modifier = Modifier.fillMaxSize()
    ) {
        val (vpnStatusTop, vpnStatusBottom, map) = createRefs()
        if (mapState != null) {
            Box(modifier = Modifier
                .constrainAs(map) {
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                }
            ) {
                val parallaxAlignment = remember(recentsComponent.recentsExpandState.fullExpandProgress) {
                    MapParallaxAlignment(recentsComponent.recentsExpandState.fullExpandProgress)
                }
                HomeMap(
                    modifier = Modifier
                        .fillMaxSize()
                        .align(parallaxAlignment),
                    coroutineScope,
                    mapState,
                    elapsedRealtimeClock,
                    serverPoints,
                    userLocation,
                    onPointClick = { point, x, y ->
                        mapPointAnchor = androidx.compose.ui.geometry.Offset(x, y)
                        selectedMapPoint = point
                    },
                    onEmptyTap = { selectedMapPoint = null },
                )
            }
        }
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .vpnStatusOverlayBackground(vpnState)
        )
        val netShieldActions = remember {
            NetShieldActions(
                onChangeServerPromoUpgrade = { onLaunchUpgradeDialog(UpgradeSource.COUNTRIES, UpgradeTrigger.HOME_BANNER) },
                onNetShieldToggleChanged = onNetShieldToggleChanged,
                onUpgradeNetShield = { onLaunchUpgradeDialog(UpgradeSource.NETSHIELD, UpgradeTrigger.HOME_BANNER) },
                onNetShieldLearnMore = { context.openUrl(Constants.URL_NETSHIELD_LEARN_MORE) },
                onDisableCustomDns = onDisableCustomDns,
                onOpenSyncShield = onOpenSyncShield,
            )
        }

        VpnStatusBottom(
            state = vpnState,
            transitionValue = { vpnStateTransitionProgress.value },
            netShieldActions = netShieldActions,
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .constrainAs(vpnStatusBottom) {
                    top.linkTo(vpnStatusTop.bottom)
                    centerHorizontallyTo(parent)
                }
        )

        val listBgColor = ProtonTheme.colors.backgroundNorm
        val listBgGradientColors = listOf(Color.Transparent, listBgColor)
        val recentsShowcaseRevealHeight = with (LocalDensity.current) { 56.dp.toPx() }
        recentsComponent.eventCollapseRecents.collectAsEffect { showcaseRecents ->
            recentsComponent.onEventCollapseRecentsConsumed()
            recentsComponent.recentsExpandState.collapse()
            if (showcaseRecents) {
                recentsComponent.recentsExpandState.peekBelowTheFold(recentsShowcaseRevealHeight)
            }
        }
        BoxWithConstraints {
            val viewportSize = DpSize(maxWidth, maxHeight)
            val widthSizeClass = remember(viewportSize) {
                // Normally the window size class should be computed from the screen size (e.g. in activity).
                // The Home view can however be displayed side-by-side with the connection panel, so compute its
                // size class here to take that into account.
                WindowSizeClass.calculateFromSize(viewportSize).widthSizeClass
            }
            val recentsViewStateValue = recentsComponent.recentsViewState.value
            if (recentsViewStateValue != null) {
                val maxHeightPx = LocalDensity.current.run { maxHeight.toPx() }
                recentsComponent.recentsExpandState.setMaxHeight(maxHeightPx.roundToInt())
                val horizontalPadding = ProtonTheme.extraPaddingForWindowSize(viewportSize)

                val listBgGradientHeight =
                    if (widthSizeClass == WindowWidthSizeClass.Compact) ListBgGradientHeightBasic else ListBgGradientHeightExpanded
                val listBgGradientOffset =
                    if (widthSizeClass == WindowWidthSizeClass.Compact) ListBgGradientOffsetBasic else ListBgGradientHeightExpanded / 2

                RecentsList(
                    // Recents live on the Countries page now.
                    viewState = recentsViewStateValue.copy(recents = emptyList()),
                    expandState = recentsComponent.recentsExpandState,
                    changeServerButton = changeServerButton,
                    promoBanner = bottomPromoBanner,
                    promoBannerPeekOffset = bottomPromoComponent?.state.peekOffset ?: 0.dp,
                    upsellContent = upsellCarouselContent,
                    onConnectClicked = connectionCardComponent.onConnect,
                    onDisconnectClicked = connectionCardComponent.onDisconnect,
                    onOpenConnectionPanelClicked = connectionCardComponent.onConnectionCardClick,
                    onChangeCountry = connectionCardComponent.onChangeCountry,
                    onOpenDefaultConnection = onDefaultConnectionOpen,
                    onRecentClicked = recentsComponent.onRecentClickedAction,
                    onRecentOpen = { recentBottomSheetState.onRecentSettingOpen(it) },
                    horizontalPadding = horizontalPadding,
                    topPadding = listBgGradientOffset,
                    errorSnackBar = snackbarHostState,
                    modifier = Modifier
                        .offset { IntOffset(0, recentsComponent.recentsExpandState.listOffsetPx) }
                        .drawBehind {
                            val gradientBottom = listBgGradientHeight.toPx()
                            drawRect(
                                brush = Brush.linearGradient(
                                    listBgGradientColors,
                                    start = Offset(0f, 0f),
                                    end = Offset(0f, gradientBottom)
                                )
                            )
                            drawRect(listBgColor, topLeft = Offset(0f, gradientBottom))
                        }
                )
            }
        }

        RecentBottomSheetDialog(
            state = recentBottomSheetState,
            onRecentPinToggle = recentsComponent.onRecentPinToggle,
            onRecentRemove = recentsComponent.onRecentRemove
        )

        val vpnStatusTopMinHeight = 48.dp
        val fullCoverThresholdPx = LocalDensity.current.run {
            (ListBgGradientOffsetBasic - vpnStatusTopMinHeight).toPx()
        }
        val coverAlpha = remember(fullCoverThresholdPx) {
            derivedStateOf { calculateOverlayAlpha(recentsComponent.recentsExpandState.listOffsetPx, fullCoverThresholdPx) }
        }
        VpnStatusTop(
            vpnState,
            transitionValue = { vpnStateTransitionProgress.value },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = vpnStatusTopMinHeight)
                .recentsScrollOverlayBackground(coverAlpha)
                .statusBarsPadding()
                .constrainAs(vpnStatusTop) {}
        )

        prominentPromoComponent?.let {
            PromoOfferProminentBanner(
                state = it.state,
                onDismiss = it.onDismiss,
                onAction = it.onClick,
                contentWindowInsets = WindowInsets.statusBars,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    // "My Files" now lives in the Settings menu; no floating shortcut on Home.
    }

    if (dialogState != null) {
        val (onConfirmClick, onCancelClick, onDismiss) = remember(key1 = dialogState) {
            when (dialogState) {
                DialogState.CityInMaintenance,
                DialogState.CountryInMaintenance,
                DialogState.GatewayInMaintenance,
                DialogState.StateInMaintenance,
                is DialogState.ProfileNotAvailable,
                DialogState.ServerInMaintenance,
                DialogState.ServerNotAvailable -> {
                    Triple(
                        first = onDismissDialog,
                        second = null,
                        third = onDismissDialog,
                    )
                }

                DialogState.ServerLocationExcluded -> {
                    Triple(
                        first = onDismissDialog,
                        second = onOpenConnectionPreferences,
                        third = onDismissDialog,
                    )
                }

                DialogState.SmartConnectionPreferencesDiscovery -> {
                    Triple(
                        first = onDismissSmartDiscoveryConnectionPreferencesDialog,
                        second = onOpenSmartDiscoveryConnectionPreferences,
                        third = onDismissSmartDiscoveryConnectionPreferencesDialog,
                    )
                }
            }
        }

        HomeDialog(
            dialogState = dialogState,
            onConfirmClick = onConfirmClick,
            onCancelClick = onCancelClick,
            onDismiss = onDismiss,
        )
    }
}

data class BottomPromoComponent(
    val state: PromoOfferBannerState,
    val onDismiss: () -> Unit,
    val onClick: (suspend () -> Unit)
)

data class ProminentPromoComponent(
    val state: ProminentBannerState,
    val onDismiss: () -> Unit,
    val onClick: (suspend () -> Unit)
)

data class ConnectionCardComponent(
    val changeServerState: ChangeServerViewState?,
    val onConnect: () -> Unit,
    val onDisconnect: () -> Unit,
    val onChangeServerClick: () -> Unit,
    val onChangeServerUpgradeButtonShown: () -> Unit,
    val onChangeServerUpgradeClick: () -> Unit,
    val onConnectionCardClick: () -> Unit,
    val onChangeCountry: (() -> Unit)? = null,
)

data class RecentsComponent(
    val recentsViewState: State<RecentsListViewState?>,
    val onRecentPinToggle: (RecentItemViewState) -> Unit,
    val onRecentRemove: (RecentItemViewState) -> Unit,
    val eventCollapseRecents: SharedFlow<ShowcaseRecents>,
    val onEventCollapseRecentsConsumed: () -> Unit,
    val onRecentClickedAction: (RecentItemViewState) -> Unit,
    val recentsExpandState: RecentsExpandState
)

sealed interface AdoptionComponent {

    data class ExcludedLocationsAdoptionComponent(
        val onDismiss: () -> Unit,
        val onExcludeLocationsClick: () -> Unit,
    ) : AdoptionComponent

    data class WidgetAdoptionComponent(
        val onDismiss: () -> Unit,
        val onAddWidget: (() -> Unit)?,
    ) : AdoptionComponent

}

private suspend fun handleSnackbarError(
    context: Context,
    snackbarHostState: SnackbarHostState,
    snackError: VpnErrorUIManager.SnackError,
) {
    val snackbarResult = snackbarHostState.showSnackbar(
        message = context.getString(snackError.errorRes, snackError.additionalDetails),
        actionLabel = snackError.helpUrl?.actionTitleRes?.let { actionRes ->
            context.getString(
                actionRes
            )
        },
        duration = if (snackError.helpUrl == null) androidx.compose.material.SnackbarDuration.Long else androidx.compose.material.SnackbarDuration.Short
    )

    if (snackError.helpUrl != null && snackbarResult == androidx.compose.material.SnackbarResult.ActionPerformed) {
        context.openUrl(snackError.helpUrl.actionUrl)
    }
}

@Composable
private fun HomeDialog(
    dialogState: DialogState,
    onConfirmClick: () -> Unit,
    onCancelClick: (() -> Unit)?,
    onDismiss: () -> Unit,
) = with(dialogState) {
    ProtonAlert(
        title = stringResource(id = titleResId),
        text = stringResource(id = messageResId, formatArgs = messageArgs),
        textColor = ProtonTheme.colors.textWeak,
        confirmLabel = stringResource(id = confirmLabelResId),
        onConfirm = { onConfirmClick() },
        dismissLabel = cancelLabelResId?.let { stringResource(id = it) },
        onDismissButton = { onCancelClick?.invoke() },
        onDismissRequest = onDismiss,
    )
}

private fun Modifier.recentsScrollOverlayBackground(
    alpha: State<Float>
): Modifier = composed {
    val separatorHeight = 1.dp
    val backgroundColor = ProtonTheme.colors.backgroundNorm
    val separatorColor = ProtonTheme.colors.separatorNorm
    drawBehind {
        drawRect(color = backgroundColor, alpha = alpha.value)
        drawRect(
            color = separatorColor,
            topLeft = Offset(0f, size.height - separatorHeight.toPx()),
            size = Size(size.width, separatorHeight.toPx()),
            alpha = alpha.value
        )
    }
}

private fun calculateOverlayAlpha(offset: Int, fullCoverPx: Float): Float {
    return when {
        offset >= 0 && offset < fullCoverPx -> 1f - offset.toFloat() / fullCoverPx
        else -> 0f
    }
}
