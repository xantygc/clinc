package com.xantygc.gastos.ui.account

import android.app.Activity
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException

/** Abre el selector de cuentas de Google. Devuelve `null` si se cancela. */
suspend fun requestGoogleIdToken(activity: Activity, clientId: String): String? {
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
        .build()
    return try {
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        GoogleIdTokenCredential.createFrom(credential.data).idToken
    } catch (_: GetCredentialCancellationException) {
        null
    } catch (e: GetCredentialException) {
        // Lo más habitual: falta en Firebase la huella SHA-1 con la que se firmó este APK.
        googleFailed(e)
    } catch (e: GoogleIdTokenParsingException) {
        googleFailed(e)
    }
}

private fun googleFailed(cause: Exception): Nothing {
    Log.w("GoogleSignIn", "No se ha podido entrar con Google", cause)
    throw CloudException(CloudError.GOOGLE_FAILED, cause)
}
