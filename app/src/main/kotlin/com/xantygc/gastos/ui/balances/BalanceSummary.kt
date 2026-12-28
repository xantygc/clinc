package com.xantygc.gastos.ui.balances

import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.suggestPayments
import com.xantygc.gastos.ui.CurrentGroup

/** La respuesta a «¿cómo vamos?» desde el punto de vista de quien usa la app. */
sealed interface BalanceSummary {
    data object AllSettled : BalanceSummary

    /** Quien usa la app está a cero, pero otras personas del grupo no. */
    data object ISettled : BalanceSummary

    /** [to] es `null` si hay que pagar a varias personas. */
    data class IOwe(val amount: Cents, val to: MemberId?) : BalanceSummary

    /** [from] es `null` si deben varias personas. */
    data class OwedToMe(val amount: Cents, val from: MemberId?) : BalanceSummary
}

fun CurrentGroup.balanceSummary(): BalanceSummary {
    val balances = ledger.balances
    val mine = balances[me] ?: Cents.ZERO
    val payments = suggestPayments(balances)
    return when {
        payments.isEmpty() -> BalanceSummary.AllSettled
        mine == Cents.ZERO -> BalanceSummary.ISettled
        mine < Cents.ZERO -> BalanceSummary.IOwe(-mine, payments.filter { it.from == me }.singleOrNull()?.to)
        else -> BalanceSummary.OwedToMe(mine, payments.filter { it.to == me }.singleOrNull()?.from)
    }
}
