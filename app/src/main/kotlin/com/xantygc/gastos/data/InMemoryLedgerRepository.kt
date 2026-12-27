package com.xantygc.gastos.data

import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.Ledger
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.Settlement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Provisional: los datos se pierden al cerrar la app. Lo sustituirá la implementación con Firestore. */
class InMemoryLedgerRepository(initial: Ledger = Ledger()) : LedgerRepository {
    private val state = MutableStateFlow(initial)

    override val ledger: Flow<Ledger> = state

    override suspend fun save(expense: Expense) = state.update { ledger ->
        ledger.copy(expenses = ledger.expenses.filterNot { it.id == expense.id } + expense)
    }

    override suspend fun save(settlement: Settlement) = state.update { ledger ->
        ledger.copy(settlements = ledger.settlements.filterNot { it.id == settlement.id } + settlement)
    }
}
