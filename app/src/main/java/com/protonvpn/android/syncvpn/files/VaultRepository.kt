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
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/** One file or folder of the vault, decrypted. */
data class VaultEntry(
    val id: String,
    val parentId: String? = null,
    val name: String,
    val folder: Boolean = false,
    val size: Long = 0,
    val mime: String = "",
    val created: Long = 0,
    /** "ready", "uploading" or "incomplete" (an upload that was interrupted). */
    val state: String = STATE_READY,
    /** The item's key, sealed to the vault. */
    val keyBox: String = "",
    val chunks: Int = 0,
    val thumbHash: String? = null,
) {
    val isImage get() = mime.startsWith("image/")
    val isIncomplete get() = state == STATE_INCOMPLETE

    companion object {
        const val STATE_READY = "ready"
        const val STATE_UPLOADING = "uploading"
        const val STATE_INCOMPLETE = "incomplete"
    }
}

/**
 * The encrypted vault, stored through the server's cloud/vault API like the Windows app does: every file and folder
 * is its own item, encrypted on the phone. The list shown only changes once the server accepted the change.
 */
@Singleton
class VaultRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: CloudApi,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private var state: VaultState? = null
    private var privateKey: ByteArray? = null

    /** A vault that was set up but not yet sent: it is created once the recovery words are saved. */
    private var pending: Pair<NewVault, ByteArray>? = null

    private val _entries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val entries: StateFlow<List<VaultEntry>> = _entries.asStateFlow()

    val isUnlocked: Boolean get() = privateKey != null
    val maxUploadBytes: Long get() = state?.maxUploadBytes ?: 0
    fun masterKeyCopy(): ByteArray? = privateKey?.copyOf()

    suspend fun access() = api.access()

    suspend fun usage(): CloudUsage {
        val fresh = api.vaultState()
        state = fresh
        return CloudUsage(fresh.quotaBytes, fresh.usedBytes, fresh.maxUploadBytes)
    }

    // ---- Setup / unlock ----

    /** True when a vault exists. */
    suspend fun load(): Boolean {
        val fresh = api.vaultState()
        state = fresh
        return fresh.vault != null
    }

    /** Prepares a new vault protected by [password] and returns the recovery words; [confirmCreate] stores it. */
    suspend fun create(password: String): List<String> = withContext(Dispatchers.Default) {
        val id = UUID.randomUUID().toString()
        val key = VaultCrypto.newPrivateKey()
        val salt = VaultCrypto.newSalt()
        val entropy = VaultCrypto.newEntropy()
        val vault = NewVault(
            id = id,
            version = VaultCrypto.FORMAT_VERSION,
            publicKey = VaultCrypto.encode(VaultCrypto.publicKey(key)),
            recoveryBox = VaultCrypto.encode(
                VaultCrypto.seal(VaultCrypto.recoveryKey(entropy), key, VaultCrypto.aad("recovery", id))
            ),
            salt = VaultCrypto.encode(salt),
            passwordBox = VaultCrypto.encode(
                VaultCrypto.seal(VaultCrypto.passwordKey(password, salt), key, VaultCrypto.aad("password", id))
            ),
        )
        pending = vault to key
        VaultCrypto.words(entropy)
    }

    /** Creates the vault on the server and leaves it unlocked. */
    suspend fun confirmCreate() {
        val (vault, key) = pending ?: throw IllegalStateException("nothing to create")
        val envelope = api.createVault(vault)
        state = (state ?: VaultState()).copy(vault = envelope)
        pending = null
        privateKey = key
        _entries.value = emptyList()
    }

    /** True when [password] opened the vault. */
    suspend fun unlock(password: String): Boolean {
        val envelope = state?.vault ?: return false
        val key = withContext(Dispatchers.Default) {
            val passwordKey = VaultCrypto.passwordKey(password, VaultCrypto.decode(envelope.salt))
            openPrivateKey(envelope, passwordKey, envelope.passwordBox, "password")
        } ?: return false
        finishUnlock(key)
        return true
    }

    /** Unlock with the private key released by the fingerprint (see [VaultBiometrics]). */
    suspend fun unlockWithMasterKey(key: ByteArray): Boolean {
        val envelope = state?.vault ?: return false
        if (!matches(envelope, key)) return false
        finishUnlock(key)
        return true
    }

    /** Resets the password using the recovery words. True on success. */
    suspend fun recover(words: String, newPassword: String): Boolean {
        val envelope = state?.vault ?: return false
        val key = withContext(Dispatchers.Default) {
            val entropy = VaultCrypto.entropy(words) ?: return@withContext null
            openPrivateKey(envelope, VaultCrypto.recoveryKey(entropy), envelope.recoveryBox, "recovery")
        } ?: return false
        replacePassword(envelope, key, newPassword)
        finishUnlock(key)
        return true
    }

    suspend fun changePassword(current: String, new: String): Boolean {
        val envelope = state?.vault ?: return false
        val key = withContext(Dispatchers.Default) {
            val passwordKey = VaultCrypto.passwordKey(current, VaultCrypto.decode(envelope.salt))
            openPrivateKey(envelope, passwordKey, envelope.passwordBox, "password")
        } ?: return false
        replacePassword(envelope, key, new)
        return true
    }

    fun lock() {
        privateKey?.fill(0)
        privateKey = null
        pending = null
        _entries.value = emptyList()
        File(context.cacheDir, "share").deleteRecursively()
        File(context.cacheDir, "vault_tmp").deleteRecursively()
    }

    private fun openPrivateKey(envelope: VaultEnvelope, wrappingKey: ByteArray, box: String, purpose: String): ByteArray? {
        val key = try {
            VaultCrypto.open(wrappingKey, VaultCrypto.decode(box), VaultCrypto.aad(purpose, envelope.id))
        } catch (e: VaultCrypto.WrongKeyException) {
            return null
        } finally {
            wrappingKey.fill(0)
        }
        return key.takeIf { matches(envelope, it) }
    }

    /** The private key must belong to the public key the server holds. */
    private fun matches(envelope: VaultEnvelope, key: ByteArray) =
        key.size == VaultCrypto.KEY_SIZE &&
            VaultCrypto.publicKey(key).contentEquals(VaultCrypto.decode(envelope.publicKey))

    private suspend fun replacePassword(envelope: VaultEnvelope, key: ByteArray, password: String) {
        val change = withContext(Dispatchers.Default) {
            val salt = VaultCrypto.newSalt()
            val box = VaultCrypto.seal(
                VaultCrypto.passwordKey(password, salt), key, VaultCrypto.aad("password", envelope.id)
            )
            VaultPasswordChange(envelope.revision, VaultCrypto.encode(salt), VaultCrypto.encode(box))
        }
        state = state?.copy(vault = api.changeVaultPassword(envelope.id, change))
    }

    /** Reads every page of items and decrypts their names on this device. */
    private suspend fun finishUnlock(key: ByteArray) {
        val envelope = state?.vault ?: throw IllegalStateException("no vault")
        val items = ArrayList<VaultItem>()
        var after: String? = null
        do {
            val page = api.vaultItems(envelope.id, after)
            items += page.items
            after = page.nextCursor
        } while (after != null)
        privateKey = key
        _entries.value = withContext(Dispatchers.Default) {
            // One item that doesn't verify doesn't hide the others.
            items.mapNotNull { item -> runCatching { decrypt(item, key, envelope) }.getOrNull() }
        }
    }

    private fun decrypt(item: VaultItem, key: ByteArray, envelope: VaultEnvelope): VaultEntry {
        val itemKey = itemKey(item.id, item.keyBox, key, envelope)
        val metadata = json.parseToJsonElement(
            VaultCrypto.open(
                itemKey, VaultCrypto.decode(item.metadataBox), VaultCrypto.itemAad("metadata", item.id, envelope.id)
            ).decodeToString()
        ).jsonObject
        val name = metadata.getValue("name").jsonPrimitive.content
        val folder = metadata.getValue("folder").jsonPrimitive.booleanOrNull == true
        return VaultEntry(
            id = item.id,
            parentId = metadata["parent"]?.jsonPrimitive?.contentOrNull,
            name = name,
            folder = folder,
            size = item.size,
            mime = if (folder) "" else mimeOf(name),
            created = metadata["modified"]?.jsonPrimitive?.longOrNull ?: 0,
            state = if (item.complete) VaultEntry.STATE_READY else VaultEntry.STATE_INCOMPLETE,
            keyBox = item.keyBox,
            chunks = item.nextChunk,
        )
    }

    private fun itemKey(itemId: String, keyBox: String, key: ByteArray, envelope: VaultEnvelope) =
        VaultCrypto.unsealKey(
            key, VaultCrypto.publicKey(key), VaultCrypto.decode(keyBox),
            VaultCrypto.itemAad("key", itemId, envelope.id),
        )

    private fun mimeOf(name: String) =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    // ---- Browsing ----

    fun children(parentId: String?): List<VaultEntry> = _entries.value.filter { it.parentId == parentId }

    fun path(folderId: String?): List<VaultEntry> {
        val byId = _entries.value.associateBy { it.id }
        val out = ArrayList<VaultEntry>()
        var cur = folderId?.let { byId[it] }
        // The size check stops a damaged tree with a loop.
        while (cur != null && out.size < byId.size) {
            out.add(0, cur)
            cur = cur.parentId?.let { byId[it] }
        }
        return out
    }

    fun search(query: String): List<VaultEntry> =
        _entries.value.filter { it.name.contains(query, ignoreCase = true) }

    // ---- Changes ----

    private class NewItem(val request: NewVaultItem, val key: ByteArray, val entry: VaultEntry)

    private fun newItem(name: String, folder: Boolean, parentId: String?, size: Long): NewItem {
        val key = privateKey ?: throw IllegalStateException("locked")
        val envelope = state?.vault ?: throw IllegalStateException("no vault")
        val id = UUID.randomUUID().toString()
        val itemKey = VaultCrypto.randomBytes(VaultCrypto.KEY_SIZE)
        val modified = System.currentTimeMillis()
        val metadata = buildJsonObject {
            put("v", VaultCrypto.FORMAT_VERSION)
            put("name", name)
            put("folder", folder)
            put("parent", parentId)
            put("modified", modified)
        }.toString().encodeToByteArray()
        val keyBox = VaultCrypto.encode(
            VaultCrypto.sealKey(VaultCrypto.publicKey(key), itemKey, VaultCrypto.itemAad("key", id, envelope.id))
        )
        val request = NewVaultItem(
            id = id,
            size = size,
            keyBox = keyBox,
            metadataBox = VaultCrypto.encode(
                VaultCrypto.seal(itemKey, metadata, VaultCrypto.itemAad("metadata", id, envelope.id))
            ),
        )
        val entry = VaultEntry(
            id = id, parentId = parentId, name = name, folder = folder, size = size,
            mime = if (folder) "" else mimeOf(name), created = modified, keyBox = keyBox,
        )
        return NewItem(request, itemKey, entry)
    }

    private fun vaultId() = state?.vault?.id ?: throw IllegalStateException("no vault")

    suspend fun createFolder(parentId: String?, name: String): VaultEntry {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "empty" }
        if (children(parentId).any { it.name.equals(clean, true) }) throw NameTakenException()
        val item = newItem(clean, folder = true, parentId = parentId, size = 0)
        api.reserveVaultItem(vaultId(), item.request)
        _entries.update { it + item.entry }
        return item.entry
    }

    /** Deletes a file, or a folder with everything in it (the server doesn't know the tree). */
    suspend fun delete(entry: VaultEntry) {
        children(entry.id).forEach { delete(it) }
        api.deleteVaultItem(vaultId(), entry.id)
        _entries.update { list -> list.filterNot { it.id == entry.id } }
    }

    /** Removes an interrupted upload. */
    suspend fun discardIncomplete(entry: VaultEntry) = delete(entry)

    // ---- Upload ----

    /**
     * Encrypts [uri] on the phone and uploads it chunk by chunk. [onProgress] gets (fraction 0..1, bytes done).
     * Throws [CloudException] (TOO_BIG, QUOTA, ...); cancelling the coroutine removes the partial upload.
     */
    suspend fun upload(uri: Uri, parentId: String?, onProgress: (VaultEntry, Float, Long) -> Unit): VaultEntry =
        withContext(Dispatchers.IO) {
            val vaultId = vaultId()
            val fileName = displayName(uri)
            // Count the bytes: the size the provider reports isn't reliable and the chunks must match it.
            val size = openInput(uri).use { input -> countBytes(input, maxUploadBytes) }
            var name = fileName
            var n = 1
            while (children(parentId).any { it.name.equals(name, true) }) {
                val dot = fileName.lastIndexOf('.')
                name = if (dot > 0) "${fileName.substring(0, dot)} (${n++})${fileName.substring(dot)}"
                else "$fileName (${n++})"
            }
            val chunkSize = (state?.chunkBytes ?: VaultState().chunkBytes).toInt()
            val chunks = ((size + chunkSize - 1) / chunkSize).toInt()
            val item = newItem(name, folder = false, parentId = parentId, size = size)
            val entry = item.entry.copy(chunks = chunks)
            api.reserveVaultItem(vaultId, item.request)
            var done = false
            try {
                _entries.update { it + entry.copy(state = VaultEntry.STATE_UPLOADING) }
                DataInputStream(openInput(uri)).use { input ->
                    var sent = 0L
                    for (index in 0 until chunks) {
                        coroutineContext.ensureActive()
                        val plain = ByteArray(minOf(chunkSize.toLong(), size - sent).toInt())
                        input.readFully(plain)
                        val aad = VaultCrypto.chunkAad(entry.id, vaultId, index, index == chunks - 1)
                        api.uploadVaultChunk(vaultId, entry.id, index, VaultCrypto.seal(item.key, plain, aad))
                        sent += plain.size
                        onProgress(entry, sent.toFloat() / size, sent)
                    }
                }
                done = true
                _entries.update { list -> list.map { if (it.id == entry.id) entry else it } }
                entry
            } finally {
                item.key.fill(0)
                if (!done) {
                    withContext(NonCancellable) {
                        runCatching { api.deleteVaultItem(vaultId, entry.id) }
                        _entries.update { list -> list.filterNot { it.id == entry.id } }
                    }
                }
            }
        }

    // ---- Reading files ----

    /** The vault format has no thumbnails. */
    suspend fun thumbnail(entry: VaultEntry): Bitmap? = null

    /** Decrypts [entry] into [out]; [onProgress] gets plain bytes written. */
    suspend fun decryptTo(entry: VaultEntry, out: OutputStream, onProgress: (Long) -> Unit = {}) {
        val key = privateKey ?: throw IllegalStateException("locked")
        val envelope = state?.vault ?: throw IllegalStateException("no vault")
        if (entry.isIncomplete) throw IOException("File is not uploaded")
        val itemKey = itemKey(entry.id, entry.keyBox, key, envelope)
        var written = 0L
        try {
            for (index in 0 until entry.chunks) {
                val box = api.downloadVaultChunk(envelope.id, entry.id, index)
                val plain = VaultCrypto.open(
                    itemKey, box, VaultCrypto.chunkAad(entry.id, envelope.id, index, index == entry.chunks - 1)
                )
                withContext(Dispatchers.IO) { out.write(plain) }
                written += plain.size
                onProgress(written)
            }
        } finally {
            itemKey.fill(0)
        }
    }

    /** Decrypts into the cache folder that the FileProvider shares ("share/"). Removed again when the vault locks. */
    suspend fun decryptToCache(entry: VaultEntry): File {
        val dir = File(context.cacheDir, "share/${entry.id}").apply { mkdirs() }
        val file = File(dir, entry.name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        withContext(Dispatchers.IO) { file.outputStream().buffered().use { decryptTo(entry, it) } }
        return file
    }

    // ---- Internals ----

    class NameTakenException : Exception()

    private fun openInput(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read file")

    private fun countBytes(input: InputStream, limit: Long): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return total
            total += read
            if (total > limit) throw CloudException(CloudException.Kind.TOO_BIG)
        }
    }

    private fun displayName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "file"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
            }
        }
        return name.take(255)
    }
}
