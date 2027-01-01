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

import android.util.Base64
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.SCrypt
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.math.ec.rfc7748.X25519
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer

/**
 * The Vault format (version 1), byte for byte the one of the Windows app (VaultCrypto.cs / VaultPrimitives.cs), so
 * both open the same vault. The server only stores opaque boxes:
 *
 *   password_box   nonce(24) || XChaCha20-Poly1305(scrypt(password, salt), private key)
 *   recovery_box   the same private key under a key from the recovery phrase
 *   key_box        an item's random key sealed to the vault's X25519 public key
 *   metadata_box   nonce(24) || XChaCha20-Poly1305(item key, JSON name/folder/parent/modified)
 *   chunk          nonce(24) || XChaCha20-Poly1305(item key, up to 4 MiB); item, number and "last" authenticated
 *
 * Changing anything here breaks the files already stored.
 */
object VaultCrypto {
    const val FORMAT_VERSION = 1
    const val KEY_SIZE = 32
    private const val NONCE_SIZE = 24
    private const val TAG_SIZE = 16
    private const val SALT_SIZE = 16
    private const val SCRYPT_COST = 1 shl 17
    private val rng = SecureRandom()

    class WrongKeyException : GeneralSecurityException("Wrong key or damaged data")

    fun randomBytes(n: Int) = ByteArray(n).also { rng.nextBytes(it) }
    fun newSalt() = randomBytes(SALT_SIZE)

    // ---- base64url, unpadded, as the server requires ----

    fun encode(data: ByteArray): String =
        Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    fun decode(text: String): ByteArray = Base64.decode(text, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    // ---- Associated data: every box authenticates its purpose and vault ----

    fun aad(purpose: String, vaultId: String) = "SyncVPN Vault v$FORMAT_VERSION|$purpose|$vaultId".toByteArray()

    fun itemAad(purpose: String, itemId: String, vaultId: String) = aad("$purpose|$itemId", vaultId)

    fun chunkAad(itemId: String, vaultId: String, index: Int, last: Boolean): ByteArray {
        val prefix = itemAad("chunk", itemId, vaultId)
        return ByteBuffer.allocate(prefix.size + 5).put(prefix).putInt(index).put(if (last) 1 else 0).array()
    }

    // ---- XChaCha20-Poly1305: HChaCha20 makes a subkey, ChaCha20-Poly1305 does the rest ----

    private fun aead(encrypt: Boolean, key: ByteArray, nonce: ByteArray, input: ByteArray, offset: Int, aad: ByteArray): ByteArray {
        val subkey = hChaCha20(key, nonce)
        val chachaNonce = ByteArray(12).also { nonce.copyInto(it, 4, 16, NONCE_SIZE) }
        try {
            val cipher = ChaCha20Poly1305()
            cipher.init(encrypt, AEADParameters(KeyParameter(subkey), TAG_SIZE * 8, chachaNonce, aad))
            val out = ByteArray(cipher.getOutputSize(input.size - offset))
            val written = cipher.processBytes(input, offset, input.size - offset, out, 0)
            cipher.doFinal(out, written)
            return out
        } catch (e: org.bouncycastle.crypto.InvalidCipherTextException) {
            throw WrongKeyException()
        } finally {
            subkey.fill(0)
        }
    }

    /** nonce || ciphertext || tag */
    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val nonce = randomBytes(NONCE_SIZE)
        return nonce + aead(true, key, nonce, plain, 0, aad)
    }

    /** Throws [WrongKeyException] when [key] is wrong or the data was modified. */
    fun open(key: ByteArray, box: ByteArray, aad: ByteArray): ByteArray {
        if (box.size < NONCE_SIZE + TAG_SIZE) throw WrongKeyException()
        return aead(false, key, box.copyOfRange(0, NONCE_SIZE), box, NONCE_SIZE, aad)
    }

    internal fun hChaCha20(key: ByteArray, nonce: ByteArray): ByteArray {
        val x = IntArray(16)
        x[0] = 0x61707865; x[1] = 0x3320646e; x[2] = 0x79622d32; x[3] = 0x6b206574
        fun le(b: ByteArray, i: Int) = (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or
            ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)
        for (i in 0 until 8) x[4 + i] = le(key, 4 * i)
        for (i in 0 until 4) x[12 + i] = le(nonce, 4 * i)
        fun quarter(a: Int, b: Int, c: Int, d: Int) {
            x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
            x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
            x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
            x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
        }
        repeat(10) {
            quarter(0, 4, 8, 12); quarter(1, 5, 9, 13); quarter(2, 6, 10, 14); quarter(3, 7, 11, 15)
            quarter(0, 5, 10, 15); quarter(1, 6, 11, 12); quarter(2, 7, 8, 13); quarter(3, 4, 9, 14)
        }
        val out = ByteArray(32)
        for (i in 0 until 8) {
            val word = if (i < 4) x[i] else x[8 + i]
            for (j in 0 until 4) out[4 * i + j] = (word ushr (8 * j)).toByte()
        }
        return out
    }

    // ---- Keys ----

    /** Slow and memory hard (128 MiB) on purpose: call off the main thread. */
    fun passwordKey(password: String, salt: ByteArray): ByteArray {
        val bytes = Normalizer.normalize(password, Normalizer.Form.NFKC).toByteArray(Charsets.UTF_8)
        try {
            return SCrypt.generate(bytes, salt, SCRYPT_COST, 8, 1, KEY_SIZE)
        } finally {
            bytes.fill(0)
        }
    }

    fun recoveryKey(entropy: ByteArray) = hkdf(entropy, null, "SyncVPN Vault v1 recovery key", KEY_SIZE)

    private fun hkdf(ikm: ByteArray, salt: ByteArray?, info: String, length: Int): ByteArray {
        val generator = HKDFBytesGenerator(SHA256Digest())
        generator.init(HKDFParameters(ikm, salt, info.toByteArray()))
        return ByteArray(length).also { generator.generateBytes(it, 0, length) }
    }

    // ---- X25519 sealed box of an item key: ephemeral public key(32) || ciphertext(32) || tag(16) ----

    fun newPrivateKey() = ByteArray(KEY_SIZE).also { X25519.generatePrivateKey(rng, it) }

    fun publicKey(privateKey: ByteArray) = ByteArray(KEY_SIZE).also { X25519.generatePublicKey(privateKey, 0, it, 0) }

    private fun agree(privateKey: ByteArray, peer: ByteArray): ByteArray {
        val shared = ByteArray(KEY_SIZE)
        X25519.calculateAgreement(privateKey, 0, peer, 0, shared, 0)
        if (shared.all { it == 0.toByte() }) throw WrongKeyException()
        return shared
    }

    /** Key and nonce of a sealed box. */
    private fun sealKeys(shared: ByteArray, ephemeral: ByteArray, recipient: ByteArray): Pair<ByteArray, ByteArray> {
        val material = hkdf(shared, ephemeral + recipient, "SyncVPN Vault v1 sealed key", KEY_SIZE + NONCE_SIZE)
        return material.copyOfRange(0, KEY_SIZE) to material.copyOfRange(KEY_SIZE, material.size)
    }

    fun sealKey(publicKey: ByteArray, itemKey: ByteArray, aad: ByteArray): ByteArray {
        val ephemeralPrivate = newPrivateKey()
        val ephemeral = publicKey(ephemeralPrivate)
        val (key, nonce) = sealKeys(agree(ephemeralPrivate, publicKey), ephemeral, publicKey)
        ephemeralPrivate.fill(0)
        return ephemeral + aead(true, key, nonce, itemKey, 0, aad)
    }

    fun unsealKey(privateKey: ByteArray, publicKey: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        if (sealed.size != KEY_SIZE + KEY_SIZE + TAG_SIZE) throw WrongKeyException()
        val ephemeral = sealed.copyOfRange(0, KEY_SIZE)
        val (key, nonce) = sealKeys(agree(privateKey, ephemeral), ephemeral, publicKey)
        return aead(false, key, nonce, sealed, KEY_SIZE, aad)
    }

    // ---- Recovery phrase (BIP-39): entropy + checksum, 11 bits per word; 12 words, or 24 for older vaults ----

    fun newEntropy() = randomBytes(16)

    fun words(entropy: ByteArray): List<String> {
        val bits = entropy + MessageDigest.getInstance("SHA-256").digest(entropy)[0]
        val count = (entropy.size * 8 + entropy.size / 4) / 11
        return List(count) { word ->
            var index = 0
            for (bit in 0 until 11) {
                val position = word * 11 + bit
                index = (index shl 1) or ((bits[position / 8].toInt() shr (7 - position % 8)) and 1)
            }
            VAULT_WORDS[index]
        }
    }

    /** Null when the phrase isn't 12 or 24 list words with a correct checksum. */
    fun entropy(phrase: String): ByteArray? {
        val words = normalizePhrase(phrase).split(" ")
        if (words.size != 12 && words.size != 24) return null
        val size = if (words.size == 12) 16 else 32
        val bits = ByteArray(size + 1)
        words.forEachIndexed { word, text ->
            val index = VAULT_WORDS.indexOf(text)
            if (index < 0) return null
            for (bit in 0 until 11) {
                if ((index shr (10 - bit)) and 1 == 1) {
                    val position = word * 11 + bit
                    bits[position / 8] = (bits[position / 8].toInt() or (1 shl (7 - position % 8))).toByte()
                }
            }
        }
        val entropy = bits.copyOfRange(0, size)
        val mask = (0xFF shl (8 - size / 4)) and 0xFF
        val checksum = MessageDigest.getInstance("SHA-256").digest(entropy)[0].toInt()
        return if ((checksum and mask) == (bits[size].toInt() and mask)) entropy else null
    }

    fun normalizePhrase(raw: String): String =
        raw.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }.joinToString(" ")

    // ---- Password strength (0..1) ----

    enum class Strength(val fraction: Float) { Weak(0.25f), Fair(0.5f), Good(0.75f), Strong(1f) }

    fun strength(password: String): Strength {
        if (password.isEmpty()) return Strength.Weak
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        val score = password.length + classes * 3
        return when {
            password.length < 8 || score < 14 -> Strength.Weak
            score < 20 -> Strength.Fair
            score < 26 -> Strength.Good
            else -> Strength.Strong
        }
    }

    const val MIN_PASSWORD_LENGTH = 12
}
