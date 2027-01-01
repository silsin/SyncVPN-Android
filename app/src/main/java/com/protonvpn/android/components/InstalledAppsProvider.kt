/*
 * Copyright (c) 2021. Proton AG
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

package com.protonvpn.android.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import com.protonvpn.android.ui.settings.getAppMetaData
import dagger.Reusable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.proton.core.util.kotlin.DispatcherProvider
import javax.inject.Inject

@Reusable
class InstalledAppsProvider @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val dispatcherProvider: DispatcherProvider,
    private val packageManager: PackageManager
) {
    data class AppInfo(
        val packageName: String,
        val name: String,
        val icon: Drawable
    )

    // Ignores Proton VPN itself.
    suspend fun getInstalledInternetApps(withLaunchIntent: Boolean, forTv: Boolean): List<String> =
        withContext(dispatcherProvider.Io) {
            val protonVpn = appContext.packageName
            packageManager.getInstalledApplications(
                0
            ).map {
                it.packageName
            }.filter { packageName ->
                if (packageName == protonVpn) return@filter false

                // On TV include also apps with regular launch intent (e.g. browser on Firestick).
                val hasLaunchIntent = packageManager.getLaunchIntentForPackage(packageName) != null ||
                    forTv && packageManager.getLeanbackLaunchIntentForPackage(packageName) != null
                val hasInternetPermission =
                    (packageManager.checkPermission(Manifest.permission.INTERNET, packageName)
                            == PackageManager.PERMISSION_GRANTED)
                hasInternetPermission && hasLaunchIntent == withLaunchIntent
            }
        }

    /**
     * Maps package names to application labels. Package names that are not found (e.g. the app has
     * been uninstalled) are ignored, so the resulting list can have fewer elements than the input.
     */
    suspend fun getNamesOfInstalledApps(packages: List<String>): List<CharSequence> =
        withContext(dispatcherProvider.Io) {
            packages.mapNotNull { packageName ->
                try {
                    packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager)
                } catch (e: PackageManager.NameNotFoundException) {
                    null
                }
            }
        }

    /**
     * Names and icons are read in this process: waiting for them from a separate service process could time out,
     * which left the list showing package names with the default icon.
     */
    suspend fun getAppInfos(iconSizePx: Int, packages: List<String>): List<AppInfo> =
        withContext(dispatcherProvider.Io) {
            packages.map { packageName ->
                ensureActive()
                val metaData = appContext.getAppMetaData(packageName)
                val icon = metaData?.iconDrawable ?: packageManager.defaultActivityIcon
                AppInfo(
                    packageName,
                    metaData?.label ?: packageName,
                    BitmapDrawable(appContext.resources, icon.toBitmap(iconSizePx, iconSizePx)),
                )
            }
        }
}
