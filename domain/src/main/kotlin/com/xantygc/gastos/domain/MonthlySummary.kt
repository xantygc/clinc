package com.xantygc.gastos.domain

import java.time.YearMonth

/** Lo pagado y la parte que le toca a una persona en un mes. [paid] − [share] es cuánto puso de más o de menos. */
data class MemberMonth(val paid: Cents, val share: Cents)

data class CategoryTotal(val category: Category, val total: Cents)

/**
 * Lo gastado en un [month]: total, total por categoría (de mayor a menor, sin las que están a cero) y
 * lo que pagó y debía poner cada persona. Solo cuentan los gastos vigentes y cuadrados, igual que en el
 * saldo; las liquidaciones no son gasto y no entran.
 */
data class MonthlySummary(
    val month: YearMonth,
    val total: Cents,
    val expenseCount: Int,
    val byCategory: List<CategoryTotal>,
    val byMember: Map<MemberId, MemberMonth>,
) {
    /** Porcentaje del gasto del mes que supone [amount], redondeado a un entero; 0 si no hay gasto. */
    fun percentOf(amount: Cents): Int =
        if (total == Cents.ZERO) 0 else Math.round(amount.value * 100.0 / total.value).toInt()
}

/** Meses con algún gasto vigente y cuadrado, del más reciente al más antiguo. */
fun monthsWithExpenses(expenses: Iterable<Expense>): List<YearMonth> =
    expenses.filter { it.countsInBalance }.map { YearMonth.from(it.date) }.distinct().sortedDescending()

fun summarizeMonth(expenses: Iterable<Expense>, month: YearMonth): MonthlySummary {
    val inMonth = expenses.filter { it.countsInBalance && YearMonth.from(it.date) == month }
    val byCategory = inMonth.groupBy { it.category }
        .map { (category, list) -> CategoryTotal(category, list.map { it.money.total }.sum()) }
        // En empate, el orden de la enumeración, para que la lista no baile entre un cálculo y otro.
        .sortedWith(compareByDescending<CategoryTotal> { it.total }.thenBy { it.category.ordinal })
    val members = inMonth.flatMap { it.money.paidBy.keys + it.money.shares.keys }.toSortedSet()
    return MonthlySummary(
        month = month,
        total = inMonth.map { it.money.total }.sum(),
        expenseCount = inMonth.size,
        byCategory = byCategory,
        byMember = members.associateWith { member ->
            MemberMonth(
                paid = inMonth.map { it.money.paidBy[member] ?: Cents.ZERO }.sum(),
                share = inMonth.map { it.money.shares[member] ?: Cents.ZERO }.sum(),
            )
        },
    )
}
