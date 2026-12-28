package com.xantygc.gastos.domain

import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Motivo por el que no se ha podido completar una operación que necesita conexión. */
enum class CloudError {
    OFFLINE,
    WRONG_CREDENTIALS,
    INVALID_EMAIL,
    EMAIL_IN_USE,
    WEAK_PASSWORD,
    GOOGLE_FAILED,
    GOOGLE_DISMISSED,
    NEEDS_RECENT_LOGIN,
    TOO_MANY_REQUESTS,
    INVITATION_NOT_FOUND,
    INVITATION_EXPIRED,
    ALREADY_MEMBER,
    NOT_ALLOWED,
    UNKNOWN,
}

class CloudException(val error: CloudError, cause: Throwable? = null) : Exception(error.name, cause)

/** Hasta que el correo no está [verified], la cuenta no puede ver ni compartir grupos. */
/** [usesGoogle] es `true` si entra con Google, y `false` si lo hace con correo y contraseña. */
data class Account(val uid: String, val email: String, val verified: Boolean, val usesGoogle: Boolean = false)

/** Prueba de que quien pide una operación delicada es de verdad el dueño de la cuenta. */
sealed interface Reauthentication {
    data class Password(val password: String) : Reauthentication
    data class Google(val idToken: String) : Reauthentication
}

/** Cuenta con la que se comparten grupos. Todas las funciones pueden lanzar [CloudException]. */
interface AccountRepository {
    /** `null` si no se ha iniciado sesión. */
    val account: StateFlow<Account?>

    suspend fun signIn(email: String, password: String)

    /** Crea la cuenta y envía el correo de verificación. */
    suspend fun signUp(email: String, password: String)

    suspend fun signInWithGoogle(idToken: String)

    suspend fun sendVerification()

    suspend fun sendPasswordReset(email: String)

    /** Vuelve a consultar la cuenta, para saber si ya se ha verificado el correo. */
    suspend fun refresh()

    /**
     * Borra la cuenta. Sale de todos los grupos compartidos, aunque deba dinero: sus gastos siguen en
     * ellos a nombre de «Antiguo miembro», porque los saldos de los demás dependen de ellos, y si era
     * la única persona del grupo se borra el grupo entero. Quita también de este móvil los grupos
     * compartidos y las fotos de sus tickets.
     */
    suspend fun delete(proof: Reauthentication, formerMemberName: String)

    /** Cierra la sesión y quita de este móvil los grupos compartidos, que siguen estando en la cuenta. */
    suspend fun signOut()
}

/** Invitación para entrar en un grupo como una persona concreta, que ya figura en él. */
data class Invitation(
    val code: String,
    val groupId: String,
    val groupName: String,
    val memberId: MemberId,
    val memberName: String,
    val inviterName: String,
    val expiresAt: Instant,
)

/** Compartir un grupo con otros móviles. Todas las funciones pueden lanzar [CloudException]. */
interface SharingRepository {
    /** Cuántos movimientos de este móvil no han llegado aún a los demás. */
    val unsentCount: Flow<Int>

    /** Invita a [member]. Si el grupo solo estaba en este móvil, antes lo sube con todos sus movimientos. */
    suspend fun invite(group: Group, me: MemberId, member: MemberId): Invitation

    suspend fun findInvitation(code: String): Invitation

    suspend fun join(invitation: Invitation)

    /** Sale del grupo y lo quita de este móvil. */
    suspend fun leave(groupId: String)
}
