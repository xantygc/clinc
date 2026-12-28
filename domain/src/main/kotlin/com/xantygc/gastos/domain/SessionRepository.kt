package com.xantygc.gastos.domain

import kotlinx.coroutines.flow.Flow

/** Qué grupo se está viendo y quién usa la app en cada grupo. */
data class Session(
    val selectedGroupId: String? = null,
    val identities: Map<String, MemberId> = emptyMap(),
)

/**
 * Estado propio de este móvil, que no se comparte con los demás miembros.
 *
 * Mientras no haya cuentas, la identidad se elige a mano. Con inicio de sesión saldrá de la cuenta
 * y [actAs] dejará de existir.
 */
interface SessionRepository {
    val session: Flow<Session>

    suspend fun selectGroup(groupId: String)

    suspend fun actAs(groupId: String, member: MemberId)
}
