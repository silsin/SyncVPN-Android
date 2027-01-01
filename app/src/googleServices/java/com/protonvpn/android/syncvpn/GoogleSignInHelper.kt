package com.protonvpn.android.syncvpn

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.protonvpn.android.BuildConfig

/** Native Google sign-in through Credential Manager (Google Play builds). */
object GoogleSignInHelper {

    val isConfigured: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun getIdToken(activity: Activity): GoogleSignInResult {
        if (!isConfigured) return GoogleSignInResult.NotConfigured
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                GoogleSignInResult.Token(GoogleIdTokenCredential.createFrom(credential.data).idToken)
            } else {
                GoogleSignInResult.Failed("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (e: NoCredentialException) {
            android.util.Log.e("SyncGoogleSignIn", "NoCredentialException: ${e.type} ${e.message}", e)
            GoogleSignInResult.Failed("No credential (${e.type}): ${e.message}")
        } catch (e: GoogleIdTokenParsingException) {
            GoogleSignInResult.Failed(e.message)
        } catch (e: GetCredentialException) {
            android.util.Log.e("SyncGoogleSignIn", "GetCredentialException: ${e.type} ${e.message}", e)
            GoogleSignInResult.Failed("${e.type}: ${e.message}")
        }
    }
}
