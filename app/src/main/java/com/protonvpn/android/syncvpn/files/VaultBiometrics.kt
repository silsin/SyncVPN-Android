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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * "Unlock with fingerprint next time": the vault master key is wrapped by an Android Keystore key that can only
 * be used right after a successful fingerprint / biometric check.
 */
object VaultBiometrics {
    private const val KEY_ALIAS = "syncvpn_vault_bio"
    private const val PREFS = "sv_vault_bio"
    private const val KEY_DATA = "wrapped"
    private const val KEY_IV = "iv"
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_STRONG

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun isEnabled(context: Context): Boolean =
        isAvailable(context) && prefs(context).contains(KEY_DATA)

    fun disable(context: Context) {
        prefs(context).edit().clear().apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) }
    }

    /** Wraps [master] after a biometric check. [onDone] gets true when it was stored. */
    fun enable(activity: FragmentActivity, master: ByteArray, onDone: (Boolean) -> Unit) {
        val cipher = try {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, createKey()) }
        } catch (e: Exception) {
            onDone(false)
            return
        }
        prompt(activity, cipher, "enable") { result ->
            if (result == null) {
                onDone(false)
            } else {
                val wrapped = runCatching { result.doFinal(master) }.getOrNull()
                if (wrapped == null) {
                    onDone(false)
                } else {
                    prefs(activity).edit()
                        .putString(KEY_DATA, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                        .putString(KEY_IV, Base64.encodeToString(result.iv, Base64.NO_WRAP))
                        .apply()
                    onDone(true)
                }
            }
        }
    }

    /** Releases the master key after a biometric check; null when cancelled or the key is no longer valid. */
    fun unlock(activity: FragmentActivity, onKey: (ByteArray?) -> Unit) {
        val data = prefs(activity).getString(KEY_DATA, null)
        val iv = prefs(activity).getString(KEY_IV, null)
        if (data == null || iv == null) {
            onKey(null)
            return
        }
        val cipher = try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, existingKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            disable(activity)
            onKey(null)
            return
        } catch (e: Exception) {
            onKey(null)
            return
        }
        prompt(activity, cipher, "unlock") { result ->
            onKey(result?.let { runCatching { it.doFinal(Base64.decode(data, Base64.NO_WRAP)) }.getOrNull() })
        }
    }

    private fun prompt(activity: FragmentActivity, cipher: Cipher, mode: String, onResult: (Cipher?) -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(result.cryptoObject?.cipher)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(null)
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(com.protonvpn.android.R.string.sv_files_title))
            .setSubtitle(
                activity.getString(
                    if (mode == "enable") com.protonvpn.android.R.string.sv_files_bio_enable
                    else com.protonvpn.android.R.string.sv_files_bio_unlock
                )
            )
            .setNegativeButtonText(activity.getString(android.R.string.cancel))
            .setAllowedAuthenticators(AUTH)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun existingKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(KEY_ALIAS, null) as SecretKey
    }

    private fun createKey(): SecretKey {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
        )
        return gen.generateKey()
    }
}
