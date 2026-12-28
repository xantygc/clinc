package com.xantygc.gastos.domain

import kotlinx.coroutines.flow.Flow

interface GroupRepository {
    /** Todos los grupos, ordenados por nombre. */
    val groups: Flow<List<Group>>

    /**
     * Crea el grupo o sustituye al que tenga el mismo identificador. Al editar, [original] es el grupo
     * tal como estaba al empezar: así se distingue lo que ha cambiado cada persona.
     *
     * @throws CloudException si el grupo es compartido y no se ha podido cambiar para todos.
     */
    suspend fun save(group: Group, original: Group? = null)
}
