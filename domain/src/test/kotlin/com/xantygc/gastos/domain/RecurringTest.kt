package com.xantygc.gastos.domain

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest

class RecurringTest {
    private val couple = setOf(ana, luis)

    private fun rent(repeat: Repeat, first: LocalDate) = RecurringExpense(
        id = "alquiler",
        description = "Alquiler",
        category = Category.HOME,
        note = "",
        money = ExpenseMoney.split(Cents(80000), ana, SplitRule.Equal(couple)),
        repeat = repeat,
        firstDate = first,
        createdBy = ana,
    )

    @Test
    fun `un gasto mensual del 31 cae el ultimo dia de los meses cortos y vuelve al 31`() {
        val rent = rent(Repeat.MONTHLY, LocalDate.of(2026, 1, 31))
        assertEquals(
            listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)),
            rent.dueDates(LocalDate.of(2026, 4, 30)),
        )
    }

    @Test
    fun `semanal suma siete dias y anual un ano`() {
        assertEquals(
            listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15)),
            rent(Repeat.WEEKLY, LocalDate.of(2026, 12, 1)).dueDates(LocalDate.of(2026, 12, 20)),
        )
        assertEquals(
            listOf(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 2, 28), LocalDate.of(2026, 2, 28)),
            rent(Repeat.YEARLY, LocalDate.of(2024, 2, 29)).dueDates(LocalDate.of(2026, 12, 1)),
        )
    }

    @Test
    fun `no vence nada antes de la primera fecha y la proxima es posterior a hoy`() {
        val rent = rent(Repeat.MONTHLY, LocalDate.of(2027, 1, 5))
        assertTrue(rent.dueDates(LocalDate.of(2026, 12, 28)).isEmpty())
        assertEquals(LocalDate.of(2027, 1, 5), rent.nextDateAfter(LocalDate.of(2026, 12, 28)))
        assertEquals(LocalDate.of(2027, 2, 5), rent.nextDateAfter(LocalDate.of(2027, 1, 5)))
    }

    @Test
    fun `si la app lleva mucho sin abrirse se limita el numero de gastos generados de golpe`() {
        val dates = rent(Repeat.WEEKLY, LocalDate.of(2000, 1, 1)).dueDates(LocalDate.of(2026, 12, 28))
        assertEquals(RecurringExpense.MAX_CATCH_UP, dates.size)
    }

    @Test
    fun `el primer gasto conserva el id de la plantilla y los demas lo derivan de la fecha`() {
        val rent = rent(Repeat.MONTHLY, LocalDate.of(2026, 10, 1))
        assertEquals("alquiler", rent.occurrence(LocalDate.of(2026, 10, 1)).id)
        assertEquals("alquiler@2026-11-01", rent.occurrence(LocalDate.of(2026, 11, 1)).id)
        // Dos móviles generan exactamente lo mismo.
        assertEquals(rent.occurrence(LocalDate.of(2026, 11, 1)), rent.occurrence(LocalDate.of(2026, 11, 1)))
    }

    @Test
    fun `el generador crea lo vencido una sola vez y no resucita lo borrado`() = runTest {
        val rent = rent(Repeat.MONTHLY, LocalDate.of(2026, 10, 1))
        val ledgers = FakeLedgers()
        // El primer gasto ya lo apuntó la persona a mano.
        ledgers.save("casa", rent.occurrence(rent.firstDate))
        val generator = RecurringGenerator(FakeRecurring(rent), ledgers)

        assertEquals(2, generator.run("casa", LocalDate.of(2026, 12, 28)))
        assertEquals(listOf("alquiler", "alquiler@2026-11-01", "alquiler@2026-12-01"), ledgers.expenses.map { it.id }.sorted())
        assertEquals(0, generator.run("casa", LocalDate.of(2026, 12, 28)))

        // Se borra el de noviembre: al volver a abrir la app sigue borrado.
        ledgers.save("casa", ledgers.expenses.single { it.id == "alquiler@2026-11-01" }.copy(deletedAt = now))
        assertEquals(0, generator.run("casa", LocalDate.of(2026, 12, 29)))
        assertEquals(3, ledgers.expenses.size)
        assertTrue(ledgers.expenses.single { it.id == "alquiler@2026-11-01" }.deletedAt != null)

        // Al llegar el mes siguiente se crea el nuevo.
        assertEquals(1, generator.run("casa", LocalDate.of(2027, 1, 1)))
    }

    private class FakeRecurring(vararg templates: RecurringExpense) : RecurringRepository {
        private val state = MutableStateFlow(templates.toList())
        override fun recurring(groupId: String): Flow<List<RecurringExpense>> = state
        override suspend fun save(groupId: String, recurring: RecurringExpense) { state.value += recurring }
        override suspend fun stop(recurringId: String) { state.value = state.value.filter { it.id != recurringId } }
    }

    private class FakeLedgers : LedgerRepository {
        private val state = MutableStateFlow<List<Expense>>(emptyList())
        val expenses get() = state.value
        override fun ledger(groupId: String): Flow<Ledger> = state.map { Ledger(expenses = it) }
        override fun history(groupId: String): Flow<List<ExpenseChange>> = error("no se usa")
        override suspend fun save(groupId: String, expense: Expense, change: ExpenseChange?) {
            state.value = state.value.filter { it.id != expense.id } + expense
        }
        override suspend fun save(groupId: String, settlement: Settlement) = error("no se usa")
    }
}
