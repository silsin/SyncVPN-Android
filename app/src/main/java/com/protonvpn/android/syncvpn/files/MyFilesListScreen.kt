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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.protonvpn.android.R
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.presentation.R as CoreR
import java.util.Locale

private const val KIB = 1024.0

/** 840 KiB, 2.1 MiB, 12.4 GiB ... */
internal fun iec(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KiB", "MiB", "GiB", "TiB")
    var value = bytes / KIB
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= KIB
        unit++
    }
    val text = if (value >= 100 || value % 1.0 == 0.0) String.format(Locale.US, "%.0f", value) else String.format(Locale.US, "%.1f", value)
    return "$text ${units[unit]}"
}

private fun quotaLabel(bytes: Long): String {
    val tb = bytes / (KIB * KIB * KIB * KIB)
    if (tb >= 1) return String.format(Locale.US, if (tb % 1.0 == 0.0) "%.0f TB" else "%.1f TB", tb)
    return String.format(Locale.US, "%.0f GB", bytes / (KIB * KIB * KIB))
}

private fun typeLabelRes(entry: VaultEntry): Int = when {
    entry.mime.startsWith("image/") -> R.string.sv_files_type_image
    entry.mime.startsWith("video/") -> R.string.sv_files_type_video
    entry.mime.startsWith("audio/") -> R.string.sv_files_type_audio
    entry.mime == "application/pdf" -> R.string.sv_files_type_pdf
    entry.mime.startsWith("text/") -> R.string.sv_files_type_text
    entry.name.substringAfterLast('.', "").lowercase() in setOf("zip", "rar", "7z", "tar", "gz") -> R.string.sv_files_type_archive
    else -> R.string.sv_files_type_file
}

private fun badge(entry: VaultEntry): String {
    val ext = entry.name.substringAfterLast('.', "").uppercase()
    return when {
        entry.mime == "application/pdf" -> "PDF"
        entry.mime.startsWith("text/") -> "TXT"
        ext.isNotEmpty() && ext.length <= 4 -> ext
        entry.mime.startsWith("image/") -> "IMG"
        entry.mime.startsWith("video/") -> "VID"
        entry.mime.startsWith("audio/") -> "AUD"
        else -> "FILE"
    }
}

@Composable
internal fun FilesListScreen(
    vm: MyFilesViewModel,
    listState: ListState,
    usage: CloudUsage?,
    upload: UploadState?,
    query: String,
    sort: SortOrder,
    sheetEntry: VaultEntry?,
    previewImage: Pair<String, android.graphics.Bitmap>?,
    onBack: () -> Unit,
    onPickFiles: () -> Unit,
    onSaveEntry: (VaultEntry) -> Unit,
) {
    var showNewFolder by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<VaultEntry?>(null) }

    FilesPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
                Icon(
                    painter = painterResource(CoreR.drawable.ic_proton_arrow_left),
                    contentDescription = null,
                    tint = ProtonTheme.colors.textNorm,
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onBack),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.sv_files_title),
                    color = ProtonTheme.colors.textNorm,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(filesGreen().copy(alpha = 0.12f))
                        .clickable { vm.lock() },
                ) {
                    Icon(painterResource(CoreR.drawable.ic_proton_lock), stringResource(R.string.sv_files_lock_now), tint = filesGreen(), modifier = Modifier.size(22.dp))
                }
                Box {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable { showMenu = true },
                        contentAlignment = Alignment.Center,
                    ) { MoreIcon(ProtonTheme.colors.textNorm) }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier.background(cardColor()),
                    ) {
                        listOf(
                            SortOrder.NAME to R.string.sv_files_sort_name,
                            SortOrder.NEWEST to R.string.sv_files_sort_newest,
                            SortOrder.SIZE to R.string.sv_files_sort_size,
                        ).forEach { (order, label) ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(label),
                                        color = if (order == sort) filesGreen() else ProtonTheme.colors.textNorm,
                                        fontWeight = if (order == sort) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = { vm.sort.value = order; showMenu = false },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sv_files_change_password), color = ProtonTheme.colors.textNorm) },
                            onClick = { showMenu = false; showChangePassword = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sv_files_lock_now), color = ProtonTheme.colors.textNorm) },
                            onClick = { showMenu = false; vm.lock() },
                        )
                    }
                }
            }

            if (upload != null) {
                Spacer(Modifier.height(12.dp))
                UploadCard(upload, onCancel = vm::cancelUploads)
                Spacer(Modifier.height(10.dp))
            } else {
                QuotaBlock(usage)
                Spacer(Modifier.height(18.dp))
                VaultField(
                    label = null,
                    value = query,
                    onValueChange = { vm.query.value = it },
                    placeholder = stringResource(R.string.sv_files_search),
                    imeAction = ImeAction.Search,
                    minHeight = 52.dp,
                    leading = {
                        Icon(painterResource(CoreR.drawable.ic_proton_magnifier), null, tint = ProtonTheme.colors.textWeak, modifier = Modifier.size(24.dp))
                    },
                )
                Spacer(Modifier.height(18.dp))
                Breadcrumb(listState, onRoot = { vm.openFolderById(null) }, onFolder = { vm.openFolderById(it.id) })
                Spacer(Modifier.height(8.dp))
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (listState.items.isEmpty()) {
                    Text(
                        stringResource(if (listState.searching) R.string.sv_files_no_results else R.string.sv_files_empty),
                        color = ProtonTheme.colors.textWeak,
                        fontSize = 14.sp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp),
                    )
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 180.dp), modifier = Modifier.fillMaxSize()) {
                    items(listState.items, key = { it.id }) { entry ->
                        EntryRow(
                            entry = entry,
                            vm = vm,
                            onClick = {
                                if (entry.folder) vm.openFolder(entry) else if (!entry.isIncomplete) vm.preview(entry)
                            },
                            onMore = { vm.sheetEntry.value = entry },
                            onDiscard = { vm.discard(entry) },
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 10.dp),
                ) {
                    OutlinePill(
                        text = stringResource(R.string.sv_files_new_folder),
                        onClick = { showNewFolder = true },
                        icon = { FolderPlusIcon(ProtonTheme.colors.textNorm) },
                        height = 50.dp,
                    )
                    PrimaryPill(
                        text = stringResource(R.string.sv_files_upload),
                        onClick = onPickFiles,
                        icon = CoreR.drawable.ic_proton_arrow_up_line,
                        height = 54.dp,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            ) {
                Icon(painterResource(CoreR.drawable.ic_proton_lock), null, tint = filesGreen(), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sv_files_encrypted_footer), color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
            }
        }
    }

    if (sheetEntry != null) EntrySheet(
        entry = sheetEntry,
        vm = vm,
        onDismiss = { vm.sheetEntry.value = null },
        onPreview = { vm.preview(sheetEntry) },
        onSave = { onSaveEntry(sheetEntry) },
        onShare = { vm.share(sheetEntry) },
        onDelete = { vm.sheetEntry.value = null; deleteTarget = sheetEntry },
    )

    if (showNewFolder) NewFolderDialog(
        onDismiss = { showNewFolder = false },
        onCreate = { name, onError -> vm.createFolder(name) { error -> if (error == null) showNewFolder = false else onError(error) } },
    )

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = cardColor(),
            title = { Text(stringResource(R.string.sv_files_delete_title, target.name), color = ProtonTheme.colors.textNorm) },
            text = {
                Text(
                    stringResource(if (target.folder) R.string.sv_files_delete_folder_msg else R.string.sv_files_delete_msg),
                    color = ProtonTheme.colors.textWeak,
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.delete(target); deleteTarget = null }) {
                    Text(stringResource(R.string.sv_files_delete), color = ProtonTheme.colors.notificationError)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.sv_files_cancel), color = ProtonTheme.colors.textNorm) }
            },
        )
    }

    if (showChangePassword) ChangePasswordDialog(
        busy = false,
        onDismiss = { showChangePassword = false },
        onSubmit = { current, new -> vm.changePassword(current, new) { ok -> if (ok) showChangePassword = false } },
    )

    previewImage?.let { (name, bitmap) ->
        Dialog(onDismissRequest = { vm.previewImage.value = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().background(Color(0x99000000)).padding(16.dp),
                ) {
                    Text(name, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(
                        painterResource(CoreR.drawable.ic_proton_cross),
                        stringResource(R.string.sv_files_close),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp).clip(CircleShape).clickable { vm.previewImage.value = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuotaBlock(usage: CloudUsage?) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                text = if (usage == null) stringResource(R.string.sv_files_usage_loading)
                else stringResource(R.string.sv_files_usage, iec(usage.usedBytes), quotaLabel(usage.quotaBytes)),
                color = ProtonTheme.colors.textWeak,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            if (usage != null) {
                Text(
                    text = if (usage.quotaBytes >= 1024L * 1024 * 1024 * 1024) stringResource(R.string.sv_files_plan_max) else quotaLabel(usage.quotaBytes),
                    color = ProtonTheme.colors.textWeak,
                    fontSize = 14.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val fraction = if (usage == null || usage.quotaBytes <= 0) 0f else usage.usedBytes.toFloat() / usage.quotaBytes
        ThinProgress(fraction, height = 8.dp)
    }
}

@Composable
private fun Breadcrumb(state: ListState, onRoot: () -> Unit, onFolder: (VaultEntry) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        if (state.searching) {
            Text(stringResource(R.string.sv_files_search_results), color = ProtonTheme.colors.textNorm, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            return@Row
        }
        val atRoot = state.path.isEmpty()
        Text(
            stringResource(R.string.sv_files_title),
            color = if (atRoot) ProtonTheme.colors.textNorm else ProtonTheme.colors.textWeak,
            fontSize = 15.sp,
            fontWeight = if (atRoot) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.clickable(onClick = onRoot),
        )
        state.path.forEachIndexed { index, folder ->
            Icon(painterResource(CoreR.drawable.ic_proton_chevron_right), null, tint = ProtonTheme.colors.textWeak, modifier = Modifier.padding(horizontal = 6.dp).size(16.dp))
            val last = index == state.path.lastIndex
            Text(
                folder.name,
                color = if (last) ProtonTheme.colors.textNorm else ProtonTheme.colors.textWeak,
                fontSize = 15.sp,
                fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.clickable { onFolder(folder) },
            )
        }
    }
}

@Composable
private fun EntryTile(entry: VaultEntry, vm: MyFilesViewModel, size: androidx.compose.ui.unit.Dp) {
    val green = filesGreen()
    val shape = RoundedCornerShape(size * 0.28f)
    val thumb by produceState<android.graphics.Bitmap?>(null, entry.id, entry.thumbHash) {
        value = if (entry.thumbHash != null) vm.thumbnail(entry) else null
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(if (entry.isImage) Brush.linearGradient(listOf(green.copy(alpha = 0.35f), Color(0xFF12261C))) else Brush.linearGradient(listOf(cardColor(), cardColor())))
            .border(1.dp, green.copy(alpha = 0.16f), shape),
    ) {
        when {
            entry.isIncomplete -> Icon(painterResource(CoreR.drawable.ic_proton_clock_rotate_left), null, tint = Amber, modifier = Modifier.size(size * 0.42f))
            entry.folder -> Icon(painterResource(CoreR.drawable.ic_proton_folder), null, tint = green, modifier = Modifier.size(size * 0.44f))
            thumb != null -> Image(thumb!!.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            entry.isImage -> Unit
            else -> Text(badge(entry), color = ProtonTheme.colors.textNorm, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(entry: VaultEntry, vm: MyFilesViewModel, onClick: () -> Unit, onMore: () -> Unit, onDiscard: () -> Unit) {
    val dim = entry.isIncomplete
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(enabled = !dim, onClick = onClick, onLongClick = onMore)
            .padding(vertical = 10.dp),
    ) {
        EntryTile(entry, vm, 62.dp)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                color = if (dim) ProtonTheme.colors.textWeak else ProtonTheme.colors.textNorm,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    entry.isIncomplete -> stringResource(R.string.sv_files_incomplete)
                    entry.folder -> stringResource(R.string.sv_files_folder)
                    else -> "${iec(entry.size)} · ${stringResource(typeLabelRes(entry))}"
                },
                color = if (entry.isIncomplete) Amber else ProtonTheme.colors.textWeak,
                fontSize = 15.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            entry.isIncomplete -> Text(
                stringResource(R.string.sv_files_discard),
                color = ProtonTheme.colors.textNorm,
                fontSize = 16.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, filesGreen().copy(alpha = 0.3f), RoundedCornerShape(50))
                    .clickable(onClick = onDiscard)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )
            entry.folder -> Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(CoreR.drawable.ic_proton_chevron_right), null, tint = ProtonTheme.colors.textWeak, modifier = Modifier.size(22.dp))
            }
            else -> Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) { MoreIcon(ProtonTheme.colors.textWeak) }
        }
    }
}

@Composable
private fun UploadCard(state: UploadState, onCancel: () -> Unit) {
    val percent = (state.fraction * 100).toInt().coerceIn(0, 100)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cardColor())
            .border(1.dp, filesGreen().copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    if (state.totalFiles == 1) R.string.sv_files_uploading_one else R.string.sv_files_uploading_many,
                    state.totalFiles,
                ),
                color = ProtonTheme.colors.textNorm,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text("$percent%", color = ProtonTheme.colors.textWeak, fontSize = 15.sp)
        }
        Spacer(Modifier.height(14.dp))
        ThinProgress(state.fraction, height = 8.dp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (state.currentName.isEmpty()) "" else "${state.currentName} · " +
                    stringResource(R.string.sv_files_of_size, iec(state.currentDoneBytes), iec(state.currentSizeBytes)),
                color = ProtonTheme.colors.textWeak,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.sv_files_cancel),
                color = ProtonTheme.colors.textNorm,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onCancel).padding(8.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntrySheet(
    entry: VaultEntry,
    vm: MyFilesViewModel,
    onDismiss: () -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C1F17),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryTile(entry, vm, 70.dp)
                Spacer(Modifier.width(18.dp))
                Column {
                    Text(entry.name, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (entry.folder) stringResource(R.string.sv_files_folder)
                        else "${iec(entry.size)} · ${stringResource(R.string.sv_files_encrypted)}",
                        color = ProtonTheme.colors.textWeak,
                        fontSize = 14.sp,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(filesGreen().copy(alpha = 0.14f)))
            Spacer(Modifier.height(8.dp))
            if (!entry.folder) {
                SheetAction(CoreR.drawable.ic_proton_eye, R.string.sv_files_preview, ProtonTheme.colors.textNorm, onPreview)
                SheetAction(CoreR.drawable.ic_proton_arrow_down_line, R.string.sv_files_save_device, ProtonTheme.colors.textNorm, onSave)
                SheetAction(CoreR.drawable.ic_proton_arrow_up_from_square, R.string.sv_files_share, ProtonTheme.colors.textNorm, onShare)
            }
            SheetAction(CoreR.drawable.ic_proton_trash, R.string.sv_files_delete, Color(0xFFF08A82), onDelete)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.sv_files_sheet_note), color = ProtonTheme.colors.textWeak, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SheetAction(icon: Int, label: Int, tint: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 18.dp, horizontal = 4.dp),
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(22.dp))
        Text(stringResource(label), color = tint, fontSize = 20.sp)
    }
}

@Composable
private fun NewFolderDialog(onDismiss: () -> Unit, onCreate: (String, (Int) -> Unit) -> Unit) {
    var name by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val submit = {
        if (name.isNotBlank() && !creating) {
            creating = true
            error = null
            onCreate(name) { message ->
                creating = false
                error = message
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cardColor(),
        title = { Text(stringResource(R.string.sv_files_new_folder), color = ProtonTheme.colors.textNorm) },
        text = {
            Column {
                VaultField(
                    label = null,
                    value = name,
                    onValueChange = { name = it.take(120); error = null },
                    placeholder = stringResource(R.string.sv_files_folder_name),
                    imeAction = ImeAction.Done,
                    onDone = { submit() },
                )
                error?.let {
                    Text(
                        stringResource(it),
                        color = ProtonTheme.colors.notificationError,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = name.isNotBlank() && !creating) {
                if (creating) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = filesGreen(), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.sv_files_create), color = filesGreen())
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sv_files_cancel), color = ProtonTheme.colors.textNorm) }
        },
    )
}

@Composable
private fun ChangePasswordDialog(busy: Boolean, onDismiss: () -> Unit, onSubmit: (String, String) -> Unit) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cardColor(),
        title = { Text(stringResource(R.string.sv_files_change_password), color = ProtonTheme.colors.textNorm) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                VaultField(label = stringResource(R.string.sv_files_current_password), value = current, onValueChange = { current = it }, password = true, enabled = !busy)
                VaultField(
                    label = stringResource(R.string.sv_files_new_password),
                    value = new,
                    onValueChange = { new = it },
                    placeholder = stringResource(R.string.sv_files_password_hint),
                    password = true,
                    enabled = !busy,
                    imeAction = ImeAction.Done,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(current, new) }, enabled = current.isNotEmpty() && new.isNotEmpty()) {
                Text(stringResource(R.string.sv_files_change), color = filesGreen())
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sv_files_cancel), color = ProtonTheme.colors.textNorm) }
        },
    )
}
