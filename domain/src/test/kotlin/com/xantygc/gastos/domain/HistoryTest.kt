package com.xantygc.gastos.domain

import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryTest {
    private val money = ExpenseMoney.split(Cents(1000), ana, SplitRule.Equal(setOf(ana, luis)))
    private val original = expense(money)

    private fun change(before: Expense?, after: Expense) = ExpenseChange.between(before, after, "c", luis, now)

    @Test
    fun `anota solo lo que cambia, con el valor anterior y el nuevo`() {
        val edited = original.copy(
            description = "Cena",
            money = ExpenseMoney.split(Cents(1200), ana, SplitRule.Equal(setOf(ana, luis))),
        )
        assertEquals(
            listOf(
                FieldChange(ExpenseField.AMOUNT, "1000", "1200"),
                FieldChange(ExpenseField.SPLIT, "ana=500,luis=500", "ana=600,luis=600"),
                FieldChange(ExpenseField.DESCRIPTION, "Compra", "Cena"),
            ),
            change(original, edited)!!.fields,
        )
    }

    @Test
    fun `distingue crear, borrar y guardar sin cambios`() {
        assertEquals(ExpenseChange.Action.CREATED, change(null, original)!!.action)
        assertEquals(ExpenseChange.Action.DELETED, change(original, original.copy(deletedAt = now))!!.action)
        assertNull(change(original, original))
    }

    @Test
    fun `los filtros se combinan y la persona cuenta si paga o participa`() {
        assertEquals(true, ExpenseFilter().matches(original))
        assertEquals(true, ExpenseFilter(YearMonth.of(2026, 12), Category.OTHER, luis).matches(original))
        assertEquals(false, ExpenseFilter(month = YearMonth.of(2026, 11)).matches(original))
        assertEquals(false, ExpenseFilter(category = Category.HOME).matches(original))
        assertEquals(false, ExpenseFilter(person = marta).matches(original))

        val onlyForLuis = expense(ExpenseMoney.split(Cents(1000), ana, SplitRule.Percent(mapOf(luis to 10_000, marta to 0))))
        assertEquals(listOf(true, true, false), listOf(ana, luis, marta).map { ExpenseFilter(person = it).matches(onlyForLuis) })
    }
}
