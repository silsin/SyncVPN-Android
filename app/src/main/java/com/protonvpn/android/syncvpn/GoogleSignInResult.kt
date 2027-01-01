package com.protonvpn.android.syncvpn

/** Outcome of the native Google account picker (see GoogleSignInHelper in the google / vanilla source sets). */
sealed interface GoogleSignInResult {
    data class Token(val idToken: String) : GoogleSignInResult
    /** The user closed the picker. */
    data object Cancelled : GoogleSignInResult
    /** The build has no Google web client ID (or no Google services): sign-in cannot work on any device. */
    data object NotConfigured : GoogleSignInResult
    /** No Google account available on the device. */
    data object Unavailable : GoogleSignInResult
    data class Failed(val message: String?) : GoogleSignInResult
}
