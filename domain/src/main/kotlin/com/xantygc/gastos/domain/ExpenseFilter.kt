package com.xantygc.gastos.domain

import java.time.YearMonth

/** Filtros del historial; `null` es «todos». [person] incluye los gastos que pagó o en los que participa. */
data class ExpenseFilter(val month: YearMonth? = null, val category: Category? = null, val person: MemberId? = null) {
    val isActive: Boolean get() = this != ExpenseFilter()

    fun matches(expense: Expense): Boolean =
        (month == null || YearMonth.from(expense.date) == month) &&
            (category == null || expense.category == category) &&
            (person == null || person in expense.money.paidBy || (expense.money.shares[person] ?: Cents.ZERO) > Cents.ZERO)
}
