package com.example.echomusic.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val CONFIGURED_WEB_CLIENT_ID = "717076868312-kvgbh00b68nft4nm8akb09k1ss0rlv1e.apps.googleusercontent.com"

fun googleSignInWebClientId(context: Context): String {
    val fromResources = runCatching {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId).trim() else ""
    }.getOrDefault("")
    return fromResources.ifBlank { CONFIGURED_WEB_CLIENT_ID }
}

private fun ensureFirebaseAuth(context: Context): FirebaseAuth? {
    runCatching { Firebase.auth }.getOrNull()?.let { return it }
    runCatching {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
    }
    return runCatching { Firebase.auth }.getOrNull()
}

private fun friendlyAuthError(error: Throwable): String {
    val raw = error.localizedMessage.orEmpty()
    return when {
        raw.contains("API key", ignoreCase = true) || raw.contains("api-key", ignoreCase = true) ->
            "Firebase rejected this build's API key. Check app/google-services.json for the com.aistudio.echomusic.kxvrpm package."
        raw.contains("network", ignoreCase = true) || raw.contains("timeout", ignoreCase = true) ->
            "No internet connection. Connect to the internet and try again."
        raw.isNotBlank() -> raw
        else -> "Google Sign-In failed. Please try again."
    }
}

private suspend fun firebaseSignIn(context: Context, idToken: String): Result<Unit> = runCatching {
    val auth = ensureFirebaseAuth(context) ?: error("Firebase Auth is not configured in this build.")
    auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    if (auth.currentUser == null) error("Google sign-in did not finish. Please try again.")
}

/**
 * Signs the Google ID token into Firebase Auth. Used by both the Credential Manager flow
 * and the legacy Google Sign-In fallback.
 */
fun completeGoogleSignIn(
    context: Context,
    idToken: String?,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    if (idToken.isNullOrBlank()) {
        onAuthError("Google did not return an ID token. Check that the OAuth web client ID belongs to this Firebase project.")
        return
    }
    scope.launch {
        try {
            firebaseSignIn(context, idToken)
                .onSuccess { onAuthSuccess() }
                .onFailure { err ->
                    Log.e("Auth", "Firebase Google sign-in failed", err)
                    onAuthError(friendlyAuthError(err))
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Firebase Google sign-in failed", e)
            onAuthError(friendlyAuthError(e))
        }
    }
}

/**
 * Builds the legacy Google Sign-In intent. This shows the system Google account picker and is
 * used as a fallback when Credential Manager closes the picker without returning a credential.
 */
fun buildLegacyGoogleSignInIntent(context: Context): Intent? {
    val activity = context.findActivity() ?: return null
    val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(googleSignInWebClientId(context))
        .requestEmail()
        .build()
    return runCatching { GoogleSignIn.getClient(activity, options).signInIntent }.getOrNull()
}

/**
 * Handles the result of the legacy Google Sign-In activity and signs into Firebase.
 */
fun completeLegacyGoogleSignIn(
    context: Context,
    resultCode: Int,
    data: Intent?,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit,
    scope: CoroutineScope
) {
    val task = runCatching { GoogleSignIn.getSignedInAccountFromIntent(data) }.getOrNull()
    if (task == null) {
        if (resultCode == Activity.RESULT_CANCELED) onAuthCancelled() else onAuthError("Google Sign-In failed to start. Please try again.")
        return
    }
    if (task.isSuccessful) {
        val idToken = task.result?.idToken
        completeGoogleSignIn(context, idToken, onAuthSuccess, onAuthError, scope)
        return
    }
    val error = task.exception
    val apiError = error as? ApiException
    val statusCode = apiError?.statusCode ?: -1
    val message = when (statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Google Sign-In is not set up for this app build (SHA-1 certificate mismatch). Add this build's SHA-1 fingerprint to the Firebase project or install a build signed with the registered key."
        CommonStatusCodes.NETWORK_ERROR ->
            "No internet connection. Connect to the internet and try again."
        12500 ->
            "Google Sign-In failed. Update Google Play services and try again."
        12501 ->
            "Google Sign-In was cancelled."
        else -> apiError?.statusMessage?.takeIf { it.isNotBlank() }
            ?: error?.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "Google Sign-In failed. Please try again."
    }
    if (statusCode == 12501 || (resultCode == Activity.RESULT_CANCELED && apiError == null)) {
        onAuthCancelled()
    } else {
        Log.w("Auth", "Legacy Google Sign-In failed with status $statusCode: $message", error)
        onAuthError(message)
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    onFallbackToLegacy: (() -> Unit)? = null
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return
    }
    val clientId = googleSignInWebClientId(context)
    if (clientId.isEmpty()) {
        onAuthError("Google Sign-In configuration missing: web client ID not found")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                firebaseSignIn(context, token)
                    .onSuccess { onAuthSuccess() }
                    .onFailure { err ->
                        Log.e("Auth", "Firebase Google sign-in failed", err)
                        onAuthError(friendlyAuthError(err))
                    }
            } else if (onFallbackToLegacy != null) {
                onFallbackToLegacy()
            } else {
                onAuthError("Unexpected credential type returned by Google Sign-In")
            }
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google account credential available on device", e)
            onAuthError("No Google account available on this device. Add an account in system settings and try again.")
        } catch (e: GetCredentialCancellationException) {
            // The Credential Manager picker can close right after the user taps an account
            // without returning a credential. Retry once with the legacy Google Sign-In picker
            // so the user either gets signed in or gets a clear error. If the user cancels the
            // legacy picker too, onAuthCancelled is called and we stop.
            Log.w("Auth", "Credential Manager flow ended without credential: type=${e.type} ${e.message}", e)
            if (onFallbackToLegacy != null) onFallbackToLegacy() else onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            if (onFallbackToLegacy != null) {
                onFallbackToLegacy()
            } else {
                onAuthError(e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Google Sign-In failed. Please try again.")
            }
        }
    }
}

fun signOutUser(
    context: Context?,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    beforeSignOut: () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            beforeSignOut()
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                if (context != null) {
                    runCatching {
                        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                        GoogleSignIn.getClient(context.applicationContext, options).signOut()
                    }
                }
                runCatching { Firebase.auth.signOut() }
                onSignOutComplete()
            }
        }
    }
}
