package com.xantygc.gastos.data.cloud

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** Sin conexión, Firestore reintenta sin avisar: pasado este tiempo se da por imposible. */
private val timeout = 20.seconds

/** Ejecuta una operación en la nube y traduce sus fallos a [CloudException]. */
internal suspend fun <T> cloudCall(action: suspend () -> T): T = try {
    withTimeout(timeout) { action() }
} catch (e: TimeoutCancellationException) {
    throw CloudException(CloudError.OFFLINE, e)
} catch (e: FirebaseNetworkException) {
    throw CloudException(CloudError.OFFLINE, e)
} catch (e: FirebaseTooManyRequestsException) {
    throw CloudException(CloudError.TOO_MANY_REQUESTS, e)
} catch (e: FirebaseAuthException) {
    throw CloudException(e.toCloudError(), e)
} catch (e: FirebaseFirestoreException) {
    throw CloudException(e.toCloudError(), e)
}

private fun FirebaseAuthException.toCloudError() = when (this) {
    // Es subclase de la de credenciales, así que tiene que ir antes.
    is FirebaseAuthWeakPasswordException -> CloudError.WEAK_PASSWORD
    is FirebaseAuthRecentLoginRequiredException -> CloudError.NEEDS_RECENT_LOGIN
    is FirebaseAuthUserCollisionException -> CloudError.EMAIL_IN_USE
    is FirebaseAuthInvalidUserException -> CloudError.WRONG_CREDENTIALS
    is FirebaseAuthInvalidCredentialsException ->
        if (errorCode == "ERROR_INVALID_EMAIL") CloudError.INVALID_EMAIL else CloudError.WRONG_CREDENTIALS
    else -> CloudError.UNKNOWN
}

private fun FirebaseFirestoreException.toCloudError() = when (code) {
    Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> CloudError.OFFLINE
    Code.PERMISSION_DENIED, Code.UNAUTHENTICATED -> CloudError.NOT_ALLOWED
    Code.RESOURCE_EXHAUSTED -> CloudError.TOO_MANY_REQUESTS
    else -> CloudError.UNKNOWN
}
