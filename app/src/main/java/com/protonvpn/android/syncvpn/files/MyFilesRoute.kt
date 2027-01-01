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
package com.protonvpn.android.syncvpn.files

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.BuildConfig
import com.protonvpn.android.R
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.telemetry.UpgradeTrigger
import com.protonvpn.android.ui.planupgrade.UpgradeDialogLauncherVM

/** Entry point of the My Files feature: decides which screen to show and wires system pickers and sharing. */
@Composable
fun MyFilesRoute(onClose: () -> Unit) {
    val vm = hiltViewModel<MyFilesViewModel>()
    val upgradeLauncher = hiltViewModel<UpgradeDialogLauncherVM>()
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity

    val screen by vm.screen.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val formError by vm.formError.collectAsStateWithLifecycle()
    val listState by vm.listState.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val upload by vm.upload.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val sheetEntry by vm.sheetEntry.collectAsStateWithLifecycle()
    val previewImage by vm.previewImage.collectAsStateWithLifecycle()

    // "Files lock again when you leave the app."
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentScreen by rememberUpdatedState(screen)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.onAppStopped()
            // Coming back from the plan page: check again whether the account has a cloud plan now.
            if (event == Lifecycle.Event.ON_START && (currentScreen as? VaultScreen.Blocked)?.reason == BlockReason.NO_PLAN) {
                vm.bootstrap()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when (screen) {
            is VaultScreen.Recovery -> Unit // the phrase must be confirmed first
            else -> if (!vm.onBack()) onClose()
        }
    }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is VaultEvent.Message ->
                    Toast.makeText(context, context.getString(event.res, *event.args.toTypedArray()), Toast.LENGTH_LONG).show()
                is VaultEvent.OpenFile -> {
                    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", event.file)
                    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, event.mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try {
                        context.startActivity(intent)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(context, R.string.sv_files_toast_no_app, Toast.LENGTH_LONG).show()
                    }
                }
                is VaultEvent.ShareFile -> {
                    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", event.file)
                    val send = Intent(Intent.ACTION_SEND).setType(event.mime)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, null))
                }
            }
        }
    }

    // System pickers. Opening one sends the app to the background, which must not lock the vault.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.startUpload(uris)
    }
    var pendingSave by remember { mutableStateOf<VaultEntry?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        pendingSave?.let { vm.saveTo(it, uri) }
        pendingSave = null
    }
    val recoveryWords = (screen as? VaultScreen.Recovery)?.words.orEmpty()
    val currentWords by rememberUpdatedState(recoveryWords)
    val recoverySaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        vm.writeRecoveryFile(currentWords, uri)
    }

    when (val current = screen) {
        VaultScreen.Loading -> LoadingScreen()
        is VaultScreen.Blocked ->
            if (current.reason == BlockReason.NO_PLAN) {
                UpgradeScreen(
                    onUpgrade = { upgradeLauncher.launch(context, UpgradeSource.ACCOUNT, UpgradeTrigger.SETTINGS) },
                    onBack = onClose,
                )
            } else {
                BlockedScreen(current.reason, onRetry = vm::bootstrap, onBack = onClose)
            }
        VaultScreen.Setup -> SetPasswordScreen(
            busy = busy,
            errorRes = formError,
            onBack = onClose,
            onContinue = vm::createVault,
        )
        is VaultScreen.Recovery -> RecoveryPhraseScreen(
            words = current.words,
            onBack = {},
            onSaveFile = {
                vm.expectExternalScreen()
                recoverySaver.launch("syncvpn-recovery-phrase.txt")
            },
            onConfirm = vm::confirmRecoverySaved,
        )
        VaultScreen.Unlock -> UnlockScreen(
            busy = busy,
            errorRes = formError,
            onBack = onClose,
            onUnlock = { password, useFingerprint ->
                vm.unlock(password) {
                    if (activity != null && VaultBiometrics.isAvailable(context)) {
                        val enabled = VaultBiometrics.isEnabled(context)
                        if (useFingerprint && !enabled) {
                            vm.masterKeyForBiometrics()?.let { key -> VaultBiometrics.enable(activity, key) { } }
                        } else if (!useFingerprint && enabled) {
                            VaultBiometrics.disable(context)
                        }
                    }
                }
            },
            onFingerprintKey = vm::unlockWithKey,
            onForgot = vm::showForgot,
        )
        VaultScreen.Forgot -> ForgotPasswordScreen(
            busy = busy,
            errorRes = formError,
            onBack = vm::showUnlock,
            onReset = vm::recover,
        )
        VaultScreen.Files -> FilesListScreen(
            vm = vm,
            listState = listState,
            usage = usage,
            upload = upload,
            query = query,
            sort = sort,
            sheetEntry = sheetEntry,
            previewImage = previewImage,
            onBack = { if (!vm.onBack()) onClose() },
            onPickFiles = {
                vm.expectExternalScreen()
                picker.launch(arrayOf("*/*"))
            },
            onSaveEntry = { entry ->
                vm.sheetEntry.value = null
                pendingSave = entry
                vm.expectExternalScreen()
                saver.launch(entry.name)
            },
        )
    }
}
