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

import com.protonvpn.android.auth.data.VpnUser
import com.protonvpn.android.auth.usecase.CurrentUserProvider
import com.protonvpn.android.auth.usecase.PartialJointUserInfo
import com.protonvpn.android.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.proton.core.account.data.entity.AccountEntity
import me.proton.core.account.domain.entity.AccountState
import me.proton.core.domain.entity.UserId
import me.proton.core.network.domain.session.SessionId
import me.proton.core.user.domain.entity.Type
import me.proton.core.user.domain.entity.User
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Replaces the Proton account manager as the source of "who is the current user and what plan do they have".
 *
 * The rest of the app only sees [PartialJointUserInfo] through CurrentUser, so by synthesizing it from the
 * SyncVPN profile (login response / GET /auth/me) the existing tier checks, "logged in" flows and server
 * access rules keep working:
 *  - plan: Pro or Sandbox -> tier 2 (can use paid servers), otherwise tier 0 (free).
 *  - user/session ids: taken from purchase_account_token / email and the SyncVPN Deviceid.
 *
 * The synthesized VpnUser is never written to the database.
 */
@Singleton
class SyncVpnCurrentUserProvider @Inject constructor(
    private val mainScope: CoroutineScope,
    private val session: SyncVpnSession,
    private val api: SyncVpnApi,
    private val database: dagger.Lazy<AppDatabase>,
) : CurrentUserProvider {

    override val partialJointUserFlow: Flow<PartialJointUserInfo> =
        combine(session.loggedIn, session.user) { loggedIn, storedProfile ->
            // Guest-first: without a SyncVPN login the user is a free "guest" (free servers, no account).
            val profile = if (loggedIn) storedProfile else null
            val userId = UserId(if (loggedIn) profile.stableId() else GUEST_ID)
            val sessionId = SessionId(session.deviceId)
            ensureAccountRow(userId, profile?.email)
            PartialJointUserInfo(
                user = profile.toCoreUser(userId),
                vpnUser = profile.toVpnUser(userId, sessionId),
                sessionId = sessionId,
            )
        }.distinctUntilChanged()

    init {
        // Keep the plan fresh: refresh the profile whenever we become logged in (app start included).
        session.loggedIn
            .filter { it }
            .onEach { mainScope.launch { api.me() } }
            .launchIn(mainScope)
    }

    /**
     * Recents, profiles etc. have a FOREIGN KEY to AccountEntity. Without the Proton account manager nothing creates
     * that row, so inserting a recent would crash with "FOREIGN KEY constraint failed". Create it for the synthesized
     * user (idempotent).
     */
    private suspend fun ensureAccountRow(userId: UserId, email: String?) {
        if (!knownAccountIds.add(userId.id)) return
        try {
            database.get().accountDao().insertOrIgnore(
                AccountEntity(
                    userId = userId,
                    username = email.orEmpty().ifEmpty { userId.id },
                    email = email,
                    state = AccountState.Ready,
                    sessionId = null,
                    sessionState = null,
                )
            )
        } catch (e: Exception) {
            knownAccountIds.remove(userId.id)
            throw e
        }
    }

    private val knownAccountIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    override fun invalidateCache() {
        // Nothing is cached beyond the persisted profile; pull a fresh one from the server. The result is stored
        // in the session and re-emitted through partialJointUserFlow.
        if (session.loggedIn.value) mainScope.launch { api.me() }
    }

    private fun SyncVpnUser?.stableId(): String =
        this?.purchaseAccountToken?.takeIf { it.isNotBlank() }
            ?: this?.email?.takeIf { it.isNotBlank() }
            ?: ANONYMOUS_ID

    private fun SyncVpnUser?.hasPaidAccess(): Boolean =
        this != null && (isPro || subscriptionType == "pro" || subscriptionType == "sandbox")

    private fun SyncVpnUser?.toCoreUser(userId: UserId) = User(
        userId = userId,
        email = this?.email,
        name = this?.name,
        displayName = this?.name,
        currency = "USD",
        type = Type.Proton,
        credit = 0,
        createdAtUtc = 0L,
        usedSpace = 0,
        maxSpace = 0,
        maxUpload = 0,
        role = null,
        private = false,
        subscribed = 0,
        services = 0,
        delinquent = null,
        recovery = null,
        keys = emptyList(),
        flags = emptyMap(),
    )

    private fun SyncVpnUser?.toVpnUser(userId: UserId, sessionId: SessionId): VpnUser {
        val paid = hasPaidAccess()
        return VpnUser(
            userId = userId,
            subscribed = if (paid) VpnUser.VPN_SUBSCRIBED_FLAG else 0,
            services = if (paid) VpnUser.VPN_SUBSCRIBED_FLAG else 0,
            delinquent = 0,
            credit = 0,
            hasPaymentMethod = false,
            status = 1,
            expirationTime = 0,
            planName = if (paid) "vpnplus" else "free",
            planDisplayName = this?.subscription?.planName ?: if (paid) "Pro" else "Free",
            isBusiness = false,
            maxTier = if (paid) VpnUser.PLUS_TIER else VpnUser.FREE_TIER,
            maxConnect = this?.subscription?.maxDevices ?: 1,
            name = this?.email.orEmpty(),
            groupId = "",
            updateTime = 0L,
            sessionId = sessionId,
            autoLoginId = null,
            netShieldConfig = null, // NetShield is a Proton service, not part of SyncVPN.
        )
    }

    private companion object {
        const val ANONYMOUS_ID = "syncvpn-user"
        const val GUEST_ID = "syncvpn-guest"
    }
}
