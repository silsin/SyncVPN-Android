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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.protonvpn.android.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class BlockReason { NO_PLAN, PROVISIONING, OFFLINE, SIGN_IN, ERROR }

sealed interface VaultScreen {
    data object Loading : VaultScreen
    data class Blocked(val reason: BlockReason) : VaultScreen
    data object Setup : VaultScreen
    data class Recovery(val words: List<String>) : VaultScreen
    data object Unlock : VaultScreen
    data object Forgot : VaultScreen
    data object Files : VaultScreen
}

enum class SortOrder { NAME, NEWEST, SIZE }

data class UploadState(
    val totalFiles: Int,
    val doneFiles: Int,
    val currentName: String,
    val fraction: Float,
    val currentDoneBytes: Long,
    val currentSizeBytes: Long,
)

data class ListState(
    val path: List<VaultEntry> = emptyList(),
    val items: List<VaultEntry> = emptyList(),
    val searching: Boolean = false,
)

sealed interface VaultEvent {
    data class Message(@StringRes val res: Int, val args: List<String> = emptyList()) : VaultEvent
    data class OpenFile(val file: File, val mime: String) : VaultEvent
    data class ShareFile(val file: File, val mime: String) : VaultEvent
}

@HiltViewModel
class MyFilesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: VaultRepository,
) : ViewModel() {

    val screen = MutableStateFlow<VaultScreen>(VaultScreen.Loading)
    val busy = MutableStateFlow(false)
    /** String resource of the error shown under the form, or null. */
    val formError = MutableStateFlow<Int?>(null)

    val folderId = MutableStateFlow<String?>(null)
    val query = MutableStateFlow("")
    val sort = MutableStateFlow(SortOrder.NAME)

    val usage = MutableStateFlow<CloudUsage?>(null)
    val upload = MutableStateFlow<UploadState?>(null)
    val sheetEntry = MutableStateFlow<VaultEntry?>(null)
    val previewImage = MutableStateFlow<Pair<String, Bitmap>?>(null)

    private val eventChannel = Channel<VaultEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    private var uploadJob: Job? = null
    private var skipNextLock = false

    val listState: StateFlow<ListState> = combine(repo.entries, folderId, query, sort) { all, folder, q, order ->
        val searching = q.isNotBlank()
        val raw = if (searching) all.filter { it.name.contains(q.trim(), true) && !it.isIncomplete }
        else all.filter { it.parentId == folder }
        val sorted = raw.sortedWith(
            compareBy<VaultEntry>({ it.isIncomplete }, { !it.folder }).thenComparator { a, b ->
                when (order) {
                    SortOrder.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                    SortOrder.NEWEST -> b.created.compareTo(a.created)
                    SortOrder.SIZE -> b.size.compareTo(a.size)
                }
            }
        )
        ListState(path = if (searching) emptyList() else repo.path(folder), items = sorted, searching = searching)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListState())

    init {
        bootstrap()
    }

    fun bootstrap() {
        screen.value = VaultScreen.Loading
        viewModelScope.launch {
            try {
                val access = repo.access()
                when {
                    !access.enabled -> screen.value = VaultScreen.Blocked(BlockReason.NO_PLAN)
                    !access.available -> screen.value = VaultScreen.Blocked(BlockReason.PROVISIONING)
                    repo.isUnlocked -> openFiles()
                    repo.load() -> screen.value = VaultScreen.Unlock
                    else -> screen.value = VaultScreen.Setup
                }
            } catch (e: CloudException) {
                screen.value = VaultScreen.Blocked(e.toReason())
            } catch (e: Exception) {
                screen.value = VaultScreen.Blocked(BlockReason.ERROR)
            }
        }
    }

    // ---- Set password / recovery phrase ----

    fun createVault(password: String, repeat: String) {
        formError.value = null
        when {
            password.length < VaultCrypto.MIN_PASSWORD_LENGTH -> formError.value = R.string.sv_files_err_short_password
            password != repeat -> formError.value = R.string.sv_files_err_mismatch
            else -> runBusy {
                val words = repo.create(password)
                screen.value = VaultScreen.Recovery(words)
            }
        }
    }

    fun confirmRecoverySaved() = runBusy {
        repo.confirmCreate()
        // A fingerprint saved for an earlier vault holds the wrong key.
        VaultBiometrics.disable(context)
        openFiles()
    }

    // ---- Unlock ----

    fun unlock(password: String, onUnlocked: () -> Unit = {}) {
        formError.value = null
        if (password.isEmpty()) return
        runBusy {
            if (repo.unlock(password)) {
                openFiles()
                onUnlocked()
            } else {
                formError.value = R.string.sv_files_err_wrong_password
            }
        }
    }

    fun unlockWithKey(key: ByteArray?) {
        if (key == null) return
        runBusy {
            if (repo.unlockWithMasterKey(key)) openFiles() else formError.value = R.string.sv_files_err_wrong_password
        }
    }

    fun showForgot() {
        formError.value = null
        screen.value = VaultScreen.Forgot
    }

    fun showUnlock() {
        formError.value = null
        screen.value = VaultScreen.Unlock
    }

    fun recover(words: String, newPassword: String, repeat: String) {
        formError.value = null
        when {
            VaultCrypto.entropy(words) == null -> formError.value = R.string.sv_files_err_bad_phrase
            newPassword.length < VaultCrypto.MIN_PASSWORD_LENGTH -> formError.value = R.string.sv_files_err_short_password
            newPassword != repeat -> formError.value = R.string.sv_files_err_mismatch
            else -> runBusy {
                if (repo.recover(words, newPassword)) {
                    VaultBiometrics.disable(context)
                    openFiles()
                } else {
                    formError.value = R.string.sv_files_err_bad_phrase
                }
            }
        }
    }

    fun changePassword(current: String, new: String, onResult: (Boolean) -> Unit) {
        if (new.length < VaultCrypto.MIN_PASSWORD_LENGTH) {
            sendMessage(R.string.sv_files_err_short_password)
            onResult(false)
            return
        }
        runBusy {
            val ok = repo.changePassword(current, new)
            if (ok) {
                VaultBiometrics.disable(context)
                sendMessage(R.string.sv_files_toast_password_changed)
            } else {
                sendMessage(R.string.sv_files_err_wrong_password)
            }
            onResult(ok)
        }
    }

    fun masterKeyForBiometrics(): ByteArray? = repo.masterKeyCopy()

    // ---- Locking ----

    fun lock() {
        repo.lock()
        folderId.value = null
        query.value = ""
        sheetEntry.value = null
        previewImage.value = null
        formError.value = null
        if (screen.value is VaultScreen.Files) screen.value = VaultScreen.Unlock
        // The new vault was not sent yet, so there is nothing to unlock.
        if (screen.value is VaultScreen.Recovery) screen.value = VaultScreen.Setup
    }

    /** Called when the app goes to the background: the vault locks, except while we open a system dialog ourselves. */
    fun onAppStopped() {
        if (skipNextLock) {
            skipNextLock = false
            return
        }
        if (screen.value is VaultScreen.Files) lock()
    }

    /** Call right before launching a picker / share sheet / viewer so leaving the app does not lock the vault. */
    fun expectExternalScreen() {
        skipNextLock = true
    }

    // ---- Browsing ----

    fun openFolder(entry: VaultEntry) {
        query.value = ""
        folderId.value = entry.id
    }

    fun openFolderById(id: String?) {
        query.value = ""
        folderId.value = id
    }

    /** Handles the back button inside the file list. True when it was consumed. */
    fun onBack(): Boolean {
        if (screen.value is VaultScreen.Forgot) {
            showUnlock()
            return true
        }
        if (screen.value !is VaultScreen.Files) return false
        if (query.value.isNotEmpty()) {
            query.value = ""
            return true
        }
        val current = folderId.value ?: return false
        folderId.value = repo.path(current).dropLast(1).lastOrNull()?.id
        return true
    }

    // ---- Actions ----

    /** [onDone] gets null on success, otherwise the message the dialog shows. */
    fun createFolder(name: String, onDone: (Int?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.createFolder(folderId.value, name)
                onDone(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: VaultRepository.NameTakenException) {
                onDone(R.string.sv_files_err_name_taken)
            } catch (e: Exception) {
                onDone(e.toMessage())
            }
        }
    }

    fun delete(entry: VaultEntry) {
        sheetEntry.value = null
        viewModelScope.launch {
            try {
                repo.delete(entry)
                sendMessage(R.string.sv_files_toast_deleted)
                refreshUsage()
            } catch (e: Exception) {
                sendMessage(e.toMessage())
            }
        }
    }

    fun discard(entry: VaultEntry) {
        viewModelScope.launch {
            try {
                repo.discardIncomplete(entry)
                refreshUsage()
            } catch (e: Exception) {
                sendMessage(e.toMessage())
            }
        }
    }

    fun preview(entry: VaultEntry) {
        sheetEntry.value = null
        viewModelScope.launch {
            try {
                val file = withBusy { repo.decryptToCache(entry) }
                if (entry.isImage) {
                    val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath) }
                    if (bmp != null) {
                        previewImage.value = entry.name to bmp
                        return@launch
                    }
                }
                expectExternalScreen()
                eventChannel.trySend(VaultEvent.OpenFile(file, entry.mime.ifEmpty { "*/*" }))
            } catch (e: Exception) {
                sendMessage(e.toMessage())
            }
        }
    }

    fun share(entry: VaultEntry) {
        sheetEntry.value = null
        viewModelScope.launch {
            try {
                val file = withBusy { repo.decryptToCache(entry) }
                expectExternalScreen()
                eventChannel.trySend(VaultEvent.ShareFile(file, entry.mime.ifEmpty { "*/*" }))
            } catch (e: Exception) {
                sendMessage(e.toMessage())
            }
        }
    }

    /** Writes the decrypted [entry] to a location the user picked. */
    fun saveTo(entry: VaultEntry, target: Uri?) {
        sheetEntry.value = null
        if (target == null) return
        viewModelScope.launch {
            try {
                withBusy {
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(target, "wt") ?: throw java.io.IOException()
                        out.buffered().use { repo.decryptTo(entry, it) }
                    }
                }
                sendMessage(R.string.sv_files_toast_saved)
            } catch (e: Exception) {
                sendMessage(e.toMessage())
            }
        }
    }

    fun writeRecoveryFile(words: List<String>, target: Uri?) {
        if (target == null) return
        viewModelScope.launch(Dispatchers.IO) {
            val text = buildString {
                appendLine("SyncVPN My Files recovery phrase")
                appendLine()
                appendLine(words.joinToString(" "))
                appendLine()
                appendLine("Keep this file somewhere safe. Anyone with these words can open your files.")
            }
            val ok = runCatching {
                context.contentResolver.openOutputStream(target, "wt")?.use { it.write(text.encodeToByteArray()) }
            }.isSuccess
            sendMessage(if (ok) R.string.sv_files_toast_recovery_saved else R.string.sv_files_err_generic)
        }
    }

    // ---- Upload ----

    fun startUpload(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val parent = folderId.value
        val previous = uploadJob
        uploadJob = viewModelScope.launch {
            previous?.join()
            upload.value = UploadState(uris.size, 0, "", 0f, 0, 0)
            var done = 0
            try {
                for (uri in uris) {
                    try {
                        repo.upload(uri, parent) { entry, fraction, bytes ->
                            upload.value = UploadState(
                                totalFiles = uris.size,
                                doneFiles = done,
                                currentName = entry.name,
                                fraction = (done + fraction) / uris.size,
                                currentDoneBytes = bytes,
                                currentSizeBytes = entry.size,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: CloudException) {
                        sendMessage(
                            when (e.kind) {
                                CloudException.Kind.TOO_BIG -> R.string.sv_files_toast_too_big
                                CloudException.Kind.QUOTA -> R.string.sv_files_toast_quota
                                else -> R.string.sv_files_toast_upload_failed
                            }
                        )
                    } catch (e: Exception) {
                        sendMessage(R.string.sv_files_toast_upload_failed)
                    }
                    done++
                }
            } finally {
                upload.value = null
                refreshUsage()
            }
        }
    }

    fun cancelUploads() {
        uploadJob?.cancel()
    }

    fun refreshUsage() {
        viewModelScope.launch { usage.value = runCatching { repo.usage() }.getOrNull() ?: usage.value }
    }

    suspend fun thumbnail(entry: VaultEntry): Bitmap? = repo.thumbnail(entry)

    // ---- Helpers ----

    private fun openFiles() {
        folderId.value = null
        query.value = ""
        formError.value = null
        screen.value = VaultScreen.Files
        refreshUsage()
    }

    private fun runBusy(block: suspend () -> Unit) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                formError.value = e.toMessage()
            } finally {
                busy.value = false
            }
        }
    }

    private suspend fun <T> withBusy(block: suspend () -> T): T {
        busy.update { true }
        try {
            return block()
        } finally {
            busy.update { false }
        }
    }

    private fun sendMessage(@StringRes res: Int) {
        eventChannel.trySend(VaultEvent.Message(res))
    }

    @StringRes
    private fun Exception.toMessage(): Int = when {
        this is CloudException && kind == CloudException.Kind.NETWORK -> R.string.sv_files_err_network
        this is CloudException && kind == CloudException.Kind.QUOTA -> R.string.sv_files_toast_quota
        else -> R.string.sv_files_err_generic
    }

    private fun CloudException.toReason() = when (kind) {
        CloudException.Kind.NO_ACCESS -> BlockReason.NO_PLAN
        CloudException.Kind.PROVISIONING -> BlockReason.PROVISIONING
        CloudException.Kind.NETWORK -> BlockReason.OFFLINE
        CloudException.Kind.AUTH -> BlockReason.SIGN_IN
        else -> BlockReason.ERROR
    }

    override fun onCleared() {
        // Leaving My Files locks the vault and wipes the decrypted copies from the cache.
        repo.lock()
        super.onCleared()
    }
}
