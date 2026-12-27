package com.xantygc.gastos.domain

import kotlinx.coroutines.flow.Flow

/** Todo lo necesario para calcular el saldo de un grupo. */
data class Ledger(
    val members: Set<MemberId> = emptySet(),
    val expenses: List<Expense> = emptyList(),
    val settlements: List<Settlement> = emptyList(),
) {
    val balances: Map<MemberId, Cents> get() = calculateBalances(members, expenses, settlements)
}

/** Acceso a los movimientos del grupo. El dominio no sabe si detrás hay Firestore o memoria. */
interface LedgerRepository {
    val ledger: Flow<Ledger>

    /** Crea el gasto o sustituye al que tenga el mismo identificador. */
    suspend fun save(expense: Expense)

    /** Crea la liquidación o sustituye a la que tenga el mismo identificador. */
    suspend fun save(settlement: Settlement)
}
