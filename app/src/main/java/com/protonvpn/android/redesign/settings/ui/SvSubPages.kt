package com.protonvpn.android.redesign.settings.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.protonvpn.android.base.ui.nav.rememberVpnNavHostController
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.bugreport.ui.BugReportNav
import com.protonvpn.android.bugreport.ui.BugReportViewModel
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.ui.drawer.LogActivityViewModel
import com.protonvpn.android.utils.openUrl
import kotlinx.coroutines.launch
import me.proton.core.compose.theme.ProtonTheme

private val PageShape = RoundedCornerShape(16.dp)

@Composable
private fun SvPageCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(PageShape)
            .border(BorderStroke(1.dp, ProtonTheme.colors.vpnGreen.copy(alpha = 0.18f)), PageShape)
            .background(ProtonTheme.colors.backgroundSecondary)
    ) { content() }
}

/** Embedded web page (Help center, Terms, Privacy choices). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SvWebPage(title: String, url: String, onClose: () -> Unit) {
    BasicSubSetting(title = title, onClose = onClose) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    webViewClient = WebViewClient()
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    loadUrl(url)
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

/** Open source licenses, rendered from the bundled HTML asset. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SvLicensesPage(onClose: () -> Unit, title: String) {
    val night = (LocalContext.current.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    BasicSubSetting(title = title, onClose = onClose) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    loadUrl("file:///android_asset/oss_licenses/oss_licenses_${if (night) "dark" else "light"}.html")
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

/** App log viewer with a share button. */
@Composable
fun SvLogsPage(onClose: () -> Unit, title: String, shareLabel: String) {
    val context = LocalContext.current
    val viewModel = hiltViewModel<LogActivityViewModel>()
    val lines = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            ProtonLogger.getLogLinesForDisplay().collect { new ->
                val atBottom = !listState.canScrollForward
                lines.addAll(new)
                if (atBottom && lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
            }
        }
    }

    BasicSubSetting(title = title, onClose = onClose) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Text(
                text = shareLabel,
                color = ProtonTheme.colors.vpnGreen,
                fontSize = 15.sp,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.End)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        scope.launch { viewModel.shareLogFile()?.let { context.startActivity(it) } }
                    }
                    .padding(8.dp),
            )
            SvPageCard(Modifier.weight(1f).padding(bottom = 16.dp)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    items(lines) { line ->
                        Text(
                            text = line,
                            color = ProtonTheme.colors.textNorm,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

/** In-app bug report flow (the same steps as the old screen, hosted inside the page). */
@Composable
fun SvReportBugPage(onClose: () -> Unit) {
    val context = LocalContext.current
    val bugReportViewModel = hiltViewModel<BugReportViewModel>()
    val navController = rememberVpnNavHostController()
    BugReportNav(selfNav = navController).NavHost(
        bugReportViewModel = bugReportViewModel,
        onClose = onClose,
        onOpenLink = { context.openUrl(it) },
        onUpdateApp = { (context.findActivity())?.let { bugReportViewModel.onAppUpdateStart(it) } },
    )
}

/** Notifications page: status plus a switch row that opens the system channel settings. */
@Composable
fun SvNotificationsPage(onClose: () -> Unit, title: String, description: String) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var enabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }
    val open = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
    SubSetting(title = title, onClose = onClose) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SvPageCard {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { open() }.padding(16.dp),
                ) {
                    Text(
                        text = title,
                        color = ProtonTheme.colors.textNorm,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = enabled, onCheckedChange = { open() })
                }
            }
            Text(text = description, color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is android.content.ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
