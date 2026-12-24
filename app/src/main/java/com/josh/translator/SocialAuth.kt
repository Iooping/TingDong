package com.josh.translator

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Google sign-in (v0.7) via Android Credential Manager.
 *
 * Flow: Credential Manager shows the system Google account picker
 * and returns a Google ID token (audience = the Firebase project's
 * Web OAuth client ID, config field googleWebClientId). The token
 * is exchanged for a Firebase session in
 * [FirebaseAuthClient.signInWithGoogleIdToken] via Identity
 * Toolkit accounts:signInWithIdp (providerId google.com), keeping
 * the REST integration and avoiding the full Firebase SDK graph.
 *
 * Requires, in Firebase console: Authentication -> Google provider
 * enabled, Android app com.josh.translator registered with the
 * signing SHA-1, and the auto-created Web client ID copied into
 * firebase-config.json as googleWebClientId. Until then the UI
 * shows a friendly "not switched on yet" message.
 *
 * No nonce is set: Firebase's signInWithIdp REST exchange does not
 * take a nonce parameter, and a nonce baked into the ID token
 * would fail verification there.
 */
object GoogleSignIn {

    data class GoogleProfile(
        val idToken: String,
        val name: String,
        val email: String
    )

    /**
     * Show the Google account picker and return the ID token.
     * Must be called with an Activity context (the picker is UI).
     * Throws [AuthException] with friendly text on cancel/failure;
     * never crashes the caller.
     */
    suspend fun requestIdToken(
        context: Context,
        webClientId: String
    ): GoogleProfile {
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        val response = try {
            CredentialManager.create(context)
                .getCredential(context, request)
        } catch (e: GetCredentialCancellationException) {
            throw AuthException("Google sign-in was cancelled.")
        } catch (e: NoCredentialException) {
            throw AuthException(
                "No Google account found on this phone. " +
                    "Add one in Android Settings, or use email instead."
            )
        } catch (e: GetCredentialException) {
            throw AuthException(
                "Google sign-in didn't work. Check your connection " +
                    "and Google account, or use email instead."
            )
        }
        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type ==
            GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val google = runCatching {
                GoogleIdTokenCredential.createFrom(credential.data)
            }.getOrElse {
                throw AuthException(
                    "Google sign-in could not be verified. " +
                        "Please try again."
                )
            }
            return GoogleProfile(
                idToken = google.idToken,
                name = google.displayName ?: "",
                email = google.id
            )
        }
        throw AuthException(
            "Google sign-in could not be verified. Please try again."
        )
    }
}
