package com.xantygc.gastos.domain

import java.time.Instant
import java.time.LocalDate

/**
 * Parte económica de un gasto. Se guarda siempre entera, para que dos ediciones simultáneas nunca
 * mezclen el total de una con el reparto de otra.
 *
 * Para crear un gasto nuevo se usa [split]. El constructor admite datos que no cuadran porque sin
 * servidor pueden llegar así desde la sincronización; [isValid] los detecta.
 */
data class ExpenseMoney(
    val total: Cents,
    val paidBy: Map<MemberId, Cents>,
    val rule: SplitRule,
    val shares: Map<MemberId, Cents>,
) {
    /** Lo pagado y las cuotas suman el total. Un gasto que no lo cumple no cuenta en el saldo. */
    val isValid: Boolean
        get() = total.isValidAmount && addsUpToTotal(paidBy) && addsUpToTotal(shares)

    private fun addsUpToTotal(amounts: Map<MemberId, Cents>) =
        amounts.values.all { it >= Cents.ZERO && it <= total } && amounts.values.sum() == total

    companion object {
        /** @throws IllegalArgumentException si el reparto no es válido para ese total. */
        fun split(total: Cents, paidBy: MemberId, rule: SplitRule) = ExpenseMoney(
            total = total,
            paidBy = mapOf(paidBy to total),
            rule = rule,
            shares = rule.sharesOf(total, payers = setOf(paidBy)),
        )
    }
}

/** [description] y [note] pueden estar vacíos: lo único obligatorio de un gasto es el importe. */
data class Expense(
    val id: String,
    val description: String,
    val date: LocalDate,
    val money: ExpenseMoney,
    val createdBy: MemberId,
    val createdAt: Instant,
    val category: Category = Category.OTHER,
    val note: String = "",
    val deletedAt: Instant? = null,
) {
    val countsInBalance: Boolean get() = deletedAt == null && money.isValid
}
