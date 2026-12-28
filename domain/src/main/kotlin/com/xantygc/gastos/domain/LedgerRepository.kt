package com.xantygc.gastos.domain

import kotlinx.coroutines.flow.Flow

/**
 * Todo lo necesario para calcular el saldo de un grupo. [unsent] son los identificadores de los
 * movimientos que ya están en este móvil pero todavía no han llegado a los demás.
 */
data class Ledger(
    val members: Set<MemberId> = emptySet(),
    val expenses: List<Expense> = emptyList(),
    val settlements: List<Settlement> = emptyList(),
    val unsent: Set<String> = emptySet(),
) {
    val balances: Map<MemberId, Cents> get() = calculateBalances(members, expenses, settlements)

    /** Se puede salir de un grupo con saldo cero y sin pagos pendientes de confirmar. */
    fun canLeave(member: MemberId): Boolean =
        (balances[member] ?: Cents.ZERO) == Cents.ZERO &&
            settlements.none { it.status == Settlement.Status.Pending && member in setOf(it.from, it.to) }
}

/** Acceso a los movimientos de cada grupo. El dominio no sabe si detrás hay Room, Firestore o memoria. */
interface LedgerRepository {
    fun ledger(groupId: String): Flow<Ledger>

    /** Historial de los gastos del grupo, de lo más reciente a lo más antiguo. */
    fun history(groupId: String): Flow<List<ExpenseChange>>

    /** Crea el gasto o sustituye al que tenga el mismo identificador, y anota el [change] a la vez. */
    suspend fun save(groupId: String, expense: Expense, change: ExpenseChange? = null)

    /** Crea la liquidación o sustituye a la que tenga el mismo identificador. */
    suspend fun save(groupId: String, settlement: Settlement)
}
