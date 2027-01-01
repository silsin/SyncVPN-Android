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

import com.protonvpn.android.BuildConfig
import com.protonvpn.android.syncvpn.SyncVpnSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class CloudException(val kind: Kind, message: String? = null, val httpCode: Int = 0) : Exception(message) {
    enum class Kind { NO_ACCESS, PROVISIONING, AUTH, NETWORK, TOO_BIG, QUOTA, RATE_LIMITED, UNAVAILABLE, OTHER }
}

data class CloudAccess(
    val enabled: Boolean,
    val available: Boolean,
    val status: String?,
    val quotaBytes: Long,
    val maxUploadBytes: Long,
)

data class CloudUsage(val quotaBytes: Long, val usedBytes: Long, val maxUploadBytes: Long)

/** The vault's key material; the private key is wrapped under the password and under the recovery phrase. */
@Serializable
data class VaultEnvelope(
    val id: String,
    val version: Int = 1,
    @SerialName("public_key") val publicKey: String,
    @SerialName("recovery_box") val recoveryBox: String,
    val salt: String,
    @SerialName("password_box") val passwordBox: String,
    val revision: Int = 0,
)

@Serializable
data class VaultState(
    val vault: VaultEnvelope? = null,
    @SerialName("quota_bytes") val quotaBytes: Long = 0,
    @SerialName("used_bytes") val usedBytes: Long = 0,
    @SerialName("chunk_bytes") val chunkBytes: Long = 4L * 1024 * 1024,
    @SerialName("max_upload_bytes") val maxUploadBytes: Long = 100L * 1024 * 1024,
)

/** A new vault for POST /cloud/vault. */
@Serializable
data class NewVault(
    val id: String,
    val version: Int,
    @SerialName("public_key") val publicKey: String,
    @SerialName("recovery_box") val recoveryBox: String,
    val salt: String,
    @SerialName("password_box") val passwordBox: String,
)

@Serializable
data class VaultPasswordChange(
    val revision: Int,
    val salt: String,
    @SerialName("password_box") val passwordBox: String,
)

/** One file, folder or unfinished upload. Names and the folder tree only exist after decrypting [metadataBox]. */
@Serializable
data class VaultItem(
    val id: String,
    val size: Long = 0,
    @SerialName("key_box") val keyBox: String,
    @SerialName("metadata_box") val metadataBox: String,
    @SerialName("next_chunk") val nextChunk: Int = 0,
    val complete: Boolean = false,
)

@Serializable
data class NewVaultItem(
    val id: String,
    val size: Long,
    @SerialName("key_box") val keyBox: String,
    @SerialName("metadata_box") val metadataBox: String,
)

@Serializable
data class VaultItemsPage(
    val items: List<VaultItem> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
)

data class RemoteItem(val hash: String, val name: String, val parentHash: String?, val isDir: Boolean, val size: Long)

/**
 * Client for the personal cloud HTTPS connector (GET/POST /cloud/files, an elFinder connector), /cloud and /cloud/usage.
 * Requests carry the AppToken, Deviceid and device bearer like every other SyncVPN call.
 */
@Singleton
class CloudApi @Inject constructor(private val session: SyncVpnSession) {

    private val baseUrl = BuildConfig.SYNCVPN_API_URL.let { if (it.endsWith("/")) it else "$it/" }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    // ---- Access & usage ----

    suspend fun access(): CloudAccess {
        val data = getJson(baseUrl + "cloud").dataObject()
        return CloudAccess(
            enabled = data["enabled"]?.jsonPrimitive?.booleanOrNull ?: false,
            available = data["available"]?.jsonPrimitive?.booleanOrNull ?: false,
            status = data["status"]?.jsonPrimitive?.contentOrNull,
            quotaBytes = data["quota_bytes"]?.jsonPrimitive?.longOrNull ?: 0L,
            maxUploadBytes = data["max_upload_bytes"]?.jsonPrimitive?.longOrNull ?: DEFAULT_MAX_UPLOAD,
        )
    }

    suspend fun usage(): CloudUsage {
        val data = getJson(baseUrl + "cloud/usage").dataObject()
        return CloudUsage(
            quotaBytes = data["quota_bytes"]?.jsonPrimitive?.longOrNull ?: 0L,
            usedBytes = data["used_bytes"]?.jsonPrimitive?.longOrNull ?: 0L,
            maxUploadBytes = data["max_upload_bytes"]?.jsonPrimitive?.longOrNull ?: DEFAULT_MAX_UPLOAD,
        )
    }

    // ---- Vault (cloud/vault): ciphertext only, the same API the Windows app uses ----

    suspend fun vaultState(): VaultState =
        vaultData(request(baseUrl + "cloud/vault").get().build(), VaultState.serializer())

    suspend fun createVault(vault: NewVault): VaultEnvelope = vaultData(
        request(baseUrl + "cloud/vault").post(jsonBody(NewVault.serializer(), vault)).build(), VaultEnvelope.serializer()
    )

    suspend fun changeVaultPassword(vaultId: String, change: VaultPasswordChange): VaultEnvelope = vaultData(
        request(vaultUrl(vaultId)).patch(jsonBody(VaultPasswordChange.serializer(), change)).build(),
        VaultEnvelope.serializer(),
    )

    suspend fun vaultItems(vaultId: String, after: String?): VaultItemsPage {
        val url = (vaultUrl(vaultId) + "/items").toHttpUrl().newBuilder()
        if (after != null) url.addQueryParameter("after", after)
        return vaultData(request(url.build().toString()).get().build(), VaultItemsPage.serializer())
    }

    suspend fun reserveVaultItem(vaultId: String, item: NewVaultItem) {
        execute(
            request(vaultUrl(vaultId) + "/items").post(jsonBody(NewVaultItem.serializer(), item)).build()
        ).close()
    }

    suspend fun uploadVaultChunk(vaultId: String, itemId: String, index: Int, chunk: ByteArray) {
        // The server wants exactly this content type, without parameters.
        val body = chunk.toRequestBody("application/octet-stream".toMediaType())
        execute(request("${vaultUrl(vaultId)}/items/$itemId/chunks/$index").put(body).build()).close()
    }

    suspend fun downloadVaultChunk(vaultId: String, itemId: String, index: Int): ByteArray {
        val response = execute(request("${vaultUrl(vaultId)}/items/$itemId/chunks/$index").get().build())
        return withContext(Dispatchers.IO) {
            response.use { it.body?.bytes() ?: throw IOException("Empty response") }
        }
    }

    suspend fun deleteVaultItem(vaultId: String, itemId: String) {
        execute(request("${vaultUrl(vaultId)}/items/$itemId").delete().build()).close()
    }

    private fun vaultUrl(vaultId: String) = "${baseUrl}cloud/vault/$vaultId"

    private fun <T> jsonBody(serializer: KSerializer<T>, value: T) =
        json.encodeToString(serializer, value).toRequestBody(jsonMedia)

    /** The "data" of a vault response. */
    private suspend fun <T> vaultData(request: Request, serializer: KSerializer<T>): T {
        val response = execute(request)
        return withContext(Dispatchers.IO) {
            val text = response.use { it.body?.string().orEmpty() }
            try {
                json.decodeFromJsonElement(serializer, json.parseToJsonElement(text).jsonObject.getValue("data"))
            } catch (e: Exception) {
                throw CloudException(CloudException.Kind.OTHER, "Unreadable server response")
            }
        }
    }

    // ---- elFinder commands ----

    /** Hash of the root folder of the personal space. */
    suspend fun rootHash(): String {
        val result = connectorGet("cmd" to "open", "init" to "1")
        return result["cwd"]?.jsonObject?.get("hash")?.jsonPrimitive?.contentOrNull
            ?: throw CloudException(CloudException.Kind.OTHER, "Storage root not found")
    }

    /** Children of [folderHash] (the folder itself is not included). */
    suspend fun list(folderHash: String): List<RemoteItem> {
        val result = connectorGet("cmd" to "open", "target" to folderHash)
        return result["files"]?.jsonArray.orEmpty().mapNotNull { it.toRemoteItem() }
            .filter { it.parentHash == folderHash }
    }

    suspend fun mkdir(parentHash: String, name: String): String =
        firstAdded(connectorPost(buildJsonObject { put("cmd", "mkdir"); put("target", parentHash); put("name", name) }))

    suspend fun mkfile(parentHash: String, name: String): String =
        firstAdded(connectorPost(buildJsonObject { put("cmd", "mkfile"); put("target", parentHash); put("name", name) }))

    suspend fun readText(hash: String): String =
        connectorGet("cmd" to "get", "target" to hash)["content"]?.jsonPrimitive?.contentOrNull.orEmpty()

    suspend fun writeText(hash: String, text: String) {
        connectorPost(
            buildJsonObject { put("cmd", "put"); put("target", hash); put("content", text); put("encoding", "UTF-8") }
        )
    }

    suspend fun remove(hashes: List<String>) {
        if (hashes.isEmpty()) return
        connectorPost(buildJsonObject {
            put("cmd", "rm")
            putJsonArray("targets") { hashes.forEach { add(JsonPrimitive(it)) } }
        })
    }

    /** Uploads [file] into [parentHash] as [remoteName]; [onProgress] gets 0f..1f. Returns the new item's hash. */
    suspend fun upload(parentHash: String, file: File, remoteName: String, onProgress: (Float) -> Unit): String {
        val fileBody = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = file.length()
            override fun writeTo(sink: BufferedSink) {
                val total = file.length().coerceAtLeast(1)
                var written = 0L
                file.source().use { source ->
                    while (true) {
                        val read = source.read(sink.buffer, 16 * 1024L)
                        if (read == -1L) break
                        written += read
                        sink.flush()
                        onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("cmd", "upload")
            .addFormDataPart("target", parentHash)
            .addFormDataPart("upload[]", remoteName, fileBody)
            .build()
        return firstAdded(parseConnector(execute(request(baseUrl + "cloud/files").post(body).build())))
    }

    /** Streams the content of [hash] to [consume]. The stream is closed afterwards. */
    suspend fun <T> download(hash: String, consume: (InputStream) -> T): T {
        val url = (baseUrl + "cloud/files").toHttpUrl().newBuilder()
            .addQueryParameter("cmd", "file").addQueryParameter("target", hash).addQueryParameter("download", "1")
            .build()
        val response = execute(request(url.toString()).get().build())
        return withContext(Dispatchers.IO) {
            response.use { r -> consume(r.body?.byteStream() ?: throw IOException("Empty response")) }
        }
    }

    // ---- Internals ----

    private fun request(url: String) = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("token", BuildConfig.SYNCVPN_APP_TOKEN)
        .header("Deviceid", session.deviceId)
        .apply { session.token?.let { header("Authorization", "Bearer $it") } }

    private suspend fun connectorGet(vararg params: Pair<String, String>): JsonObject {
        val url = (baseUrl + "cloud/files").toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return parseConnector(execute(request(url.toString()).get().build()))
    }

    private suspend fun connectorPost(body: JsonObject): JsonObject =
        parseConnector(
            execute(request(baseUrl + "cloud/files").post(body.toString().toRequestBody(jsonMedia)).build())
        )

    private suspend fun getJson(url: String): JsonObject =
        parseConnector(execute(request(url).get().build()))

    private suspend fun execute(request: Request): Response {
        val response = try {
            client.newCall(request).await()
        } catch (e: IOException) {
            throw CloudException(CloudException.Kind.NETWORK, e.message)
        }
        if (response.isSuccessful) return response
        val code = response.code
        response.close()
        throw when (code) {
            401 -> CloudException(CloudException.Kind.AUTH, null, code)
            403 -> CloudException(CloudException.Kind.NO_ACCESS, null, code)
            409 -> CloudException(CloudException.Kind.PROVISIONING, null, code)
            413 -> CloudException(CloudException.Kind.TOO_BIG, null, code)
            507 -> CloudException(CloudException.Kind.QUOTA, null, code)
            429 -> CloudException(CloudException.Kind.RATE_LIMITED, null, code)
            503 -> CloudException(CloudException.Kind.UNAVAILABLE, null, code)
            else -> CloudException(CloudException.Kind.OTHER, "HTTP $code", code)
        }
    }

    /** Parses a JSON response and turns a non-empty elFinder `error` into an exception (it can come with HTTP 200). */
    private suspend fun parseConnector(response: Response): JsonObject = withContext(Dispatchers.IO) {
        val text = response.use { it.body?.string().orEmpty() }
        val obj = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw CloudException(CloudException.Kind.OTHER, "Unreadable server response")
        }
        val error = obj["error"]
        val message = when (error) {
            is JsonArray -> error.joinToString(" ") { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() }
            is JsonPrimitive -> error.contentOrNull
            else -> null
        }
        if (!message.isNullOrBlank()) {
            throw CloudException(
                if (message.contains("quota", true) || message.contains("space", true)) CloudException.Kind.QUOTA
                else CloudException.Kind.OTHER,
                message,
            )
        }
        obj
    }

    private fun JsonObject.dataObject(): JsonObject = this["data"]?.jsonObject ?: this

    private fun firstAdded(result: JsonObject): String =
        result["added"]?.jsonArray?.firstOrNull()?.jsonObject?.get("hash")?.jsonPrimitive?.contentOrNull
            ?: throw CloudException(CloudException.Kind.OTHER, "Server did not confirm the change")

    private fun JsonElement.toRemoteItem(): RemoteItem? {
        val o = this as? JsonObject ?: return null
        val hash = o["hash"]?.jsonPrimitive?.contentOrNull ?: return null
        return RemoteItem(
            hash = hash,
            name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            parentHash = o["phash"]?.jsonPrimitive?.contentOrNull,
            isDir = o["mime"]?.jsonPrimitive?.contentOrNull == "directory",
            size = o["size"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                cont.resume(response)
            }
        })
    }

    companion object {
        const val DEFAULT_MAX_UPLOAD = 104_857_600L
    }
}
