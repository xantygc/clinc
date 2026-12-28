package com.xantygc.gastos.domain

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MonthlySummaryTest {
    private val couple = setOf(ana, luis)
    private val december = YearMonth.of(2026, 12)

    private fun spent(cents: Long, category: Category, date: LocalDate = today, paidBy: MemberId = ana, id: String = "g$cents") =
        expense(ExpenseMoney.split(Cents(cents), paidBy, SplitRule.Equal(couple))).copy(id = id, category = category, date = date)

    @Test
    fun `suma el mes por categoria de mayor a menor`() {
        val summary = summarizeMonth(
            listOf(spent(1000, Category.GROCERIES), spent(2500, Category.HOME), spent(500, Category.GROCERIES)),
            december,
        )
        assertEquals(Cents(4000), summary.total)
        assertEquals(3, summary.expenseCount)
        assertEquals(
            listOf(CategoryTotal(Category.HOME, Cents(2500)), CategoryTotal(Category.GROCERIES, Cents(1500))),
            summary.byCategory,
        )
    }

    @Test
    fun `solo cuenta el mes pedido y no los gastos borrados ni descuadrados`() {
        val november = spent(900, Category.LEISURE, date = LocalDate.of(2026, 11, 30), id = "nov")
        val deleted = spent(700, Category.HOME, id = "borrado").copy(deletedAt = now)
        val broken = spent(600, Category.HOME, id = "roto").let { it.copy(money = it.money.copy(shares = mapOf(ana to Cents(1)))) }
        val summary = summarizeMonth(listOf(november, deleted, broken, spent(100, Category.OTHER)), december)

        assertEquals(Cents(100), summary.total)
        assertEquals(listOf(CategoryTotal(Category.OTHER, Cents(100))), summary.byCategory)
    }

    @Test
    fun `cada persona tiene lo que pago y lo que le toca`() {
        val summary = summarizeMonth(
            listOf(spent(1001, Category.GROCERIES, paidBy = ana), spent(400, Category.TRANSPORT, paidBy = luis)),
            december,
        )
        val ana = summary.byMember.getValue(ana)
        val luis = summary.byMember.getValue(luis)
        assertEquals(Cents(1001), ana.paid)
        assertEquals(Cents(400), luis.paid)
        // Las cuotas suman siempre el total del mes, aunque haya céntimos sobrantes.
        assertEquals(summary.total, ana.share + luis.share)
        assertEquals(summary.total, ana.paid + luis.paid)
    }

    @Test
    fun `un mes sin gastos esta vacio y no divide entre cero`() {
        val summary = summarizeMonth(emptyList(), december)
        assertEquals(Cents.ZERO, summary.total)
        assertTrue(summary.byCategory.isEmpty())
        assertEquals(0, summary.percentOf(Cents(5)))
    }

    @Test
    fun `los porcentajes se redondean al entero mas cercano`() {
        val summary = summarizeMonth(listOf(spent(1000, Category.GROCERIES), spent(2000, Category.HOME)), december)
        assertEquals(33, summary.percentOf(Cents(1000)))
        assertEquals(67, summary.percentOf(Cents(2000)))
    }

    @Test
    fun `lista los meses con gasto del mas reciente al mas antiguo`() {
        val expenses = listOf(
            spent(100, Category.OTHER, date = LocalDate.of(2026, 10, 3), id = "a"),
            spent(100, Category.OTHER, id = "b"),
            spent(100, Category.OTHER, date = LocalDate.of(2026, 10, 20), id = "c"),
            spent(100, Category.OTHER, id = "d").copy(deletedAt = now, date = LocalDate.of(2026, 1, 1)),
        )
        assertEquals(listOf(december, YearMonth.of(2026, 10)), monthsWithExpenses(expenses))
    }
}
