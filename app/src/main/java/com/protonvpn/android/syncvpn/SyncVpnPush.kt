package com.protonvpn.android.syncvpn

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Starts push notifications and keeps the backend's copy of this device's push subscription current. */
@Singleton
class SyncVpnPush @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mainScope: CoroutineScope,
    private val registrar: SyncVpnDeviceRegistrar,
    private val session: SyncVpnSession,
) {
    fun start() {
        PushProvider.start(context, ::sync)
        sync()
    }

    private fun sync() {
        mainScope.launch {
            val id = PushProvider.subscriptionId ?: return@launch
            // A failure is retried on the next app start or subscription change.
            if (id != session.sentPushSubscriptionId) registrar.ensureRegistered(force = true)
        }
    }
}
