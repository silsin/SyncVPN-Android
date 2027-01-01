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
package com.protonvpn.android.syncvpn

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.protonvpn.android.R
import me.proton.core.compose.theme.ProtonTheme

/**
 * In-app language choice. The app never follows the phone language: on first launch it is set to English and
 * afterwards it only changes when the user picks a language in Settings.
 */
object AppLanguage {

    data class Language(val tag: String, val nativeName: String)

    val supported = listOf(
        Language("en", "English"),
        Language("fa", "فارسی"), // فارسی
    )

    private const val PREFS = "syncvpn_language"
    private const val KEY_TAG = "tag"
    private const val KEY_ENGLISH_RESET = "english_reset_v2"
    private const val DEFAULT_TAG = "en"

    private fun savedTag(context: Context): String {
        val tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, DEFAULT_TAG)
        return supported.firstOrNull { it.tag == tag }?.tag ?: DEFAULT_TAG
    }

    /**
     * Call from Application.onCreate on every launch. Our own saved choice (English by default) is the single source
     * of truth, so the phone language is never used.
     */
    fun ensureDefault(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // One-time reset: earlier test builds could leave Persian saved. After this, only the user's own choice counts.
        if (!prefs.getBoolean(KEY_ENGLISH_RESET, false)) {
            prefs.edit().putString(KEY_TAG, DEFAULT_TAG).putBoolean(KEY_ENGLISH_RESET, true).apply()
        }
        val tag = savedTag(context)
        if (requestedTags(context) != tag) setLocales(context, tag)
    }

    // AppCompatDelegate.setApplicationLocales silently does nothing when called from Application.onCreate on
    // Android 13+ (no activity has attached yet), so on 13+ talk to the system LocaleManager directly.
    private fun requestedTags(context: Context): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales?.toLanguageTags().orEmpty()
        } else {
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
        }

    private fun setLocales(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    }

    /** Language actually in use by the app's resources (what the user sees), not just what was requested. */
    fun currentTag(context: Context): String {
        val language = context.resources.configuration.locales[0]?.language
        return supported.firstOrNull { it.tag == language }?.tag ?: DEFAULT_TAG
    }

    fun current(context: Context): Language = supported.first { it.tag == currentTag(context) }

    /** Saves and applies the language; the visible activity is recreated automatically. */
    fun apply(context: Context, tag: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TAG, tag).apply()
        setLocales(context, tag)
    }
}

/** Language picker dialog (English / Persian). The app starts in English until the user picks another language. */
@Composable
fun LanguageDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var selected by remember { mutableStateOf(AppLanguage.currentTag(context)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ProtonTheme.colors.backgroundSecondary,
        title = { Text(stringResource(R.string.settings_language_title), color = ProtonTheme.colors.textNorm) },
        text = {
            androidx.compose.foundation.layout.Column {
                AppLanguage.supported.forEach { language ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = language.tag }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = selected == language.tag, onClick = { selected = language.tag })
                        Text(language.nativeName, color = ProtonTheme.colors.textNorm)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                if (selected != AppLanguage.currentTag(context)) AppLanguage.apply(context, selected)
            }) { Text(stringResource(R.string.sv_account_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sv_account_cancel)) }
        },
    )
}
