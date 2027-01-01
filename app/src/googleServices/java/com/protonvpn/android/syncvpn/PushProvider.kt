package com.protonvpn.android.syncvpn

import android.content.Context
import com.onesignal.OneSignal
import com.onesignal.user.subscriptions.IPushSubscriptionObserver
import com.onesignal.user.subscriptions.PushSubscriptionChangedState

/** OneSignal (delivered through FCM). Google Play and direct-download builds only. */
object PushProvider {

    /** Public identifier of the SyncVPN app in OneSignal. */
    private const val APP_ID = "1633692d-80bd-4911-8647-dc04925b002f"

    val subscriptionId: String? get() = OneSignal.User.pushSubscription.id.ifEmpty { null }
    val token: String? get() = OneSignal.User.pushSubscription.token.ifEmpty { null }

    fun start(context: Context, onSubscriptionChanged: () -> Unit) {
        OneSignal.initWithContext(context, APP_ID)
        OneSignal.User.pushSubscription.addObserver(object : IPushSubscriptionObserver {
            override fun onPushSubscriptionChange(state: PushSubscriptionChangedState) = onSubscriptionChanged()
        })
    }
}
