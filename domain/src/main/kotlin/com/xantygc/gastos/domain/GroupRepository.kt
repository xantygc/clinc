package com.xantygc.gastos.domain

import kotlinx.coroutines.flow.Flow

interface GroupRepository {
    /** Todos los grupos, ordenados por nombre. */
    val groups: Flow<List<Group>>

    /** Crea el grupo o sustituye al que tenga el mismo identificador. */
    suspend fun save(group: Group)
}
