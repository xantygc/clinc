package com.xantygc.gastos.domain

/**
 * Saldo neto de cada persona: lo que pagó − sus cuotas + liquidaciones confirmadas que envió −
 * liquidaciones confirmadas que recibió. Positivo significa que le deben.
 *
 * No cuentan los gastos borrados o descuadrados ni las liquidaciones sin confirmar. El resultado
 * incluye a todos los [members] y a cualquier otra persona que aparezca en los movimientos, como
 * antiguos miembros. Los saldos suman siempre cero.
 */
fun calculateBalances(
    members: Set<MemberId>,
    expenses: Iterable<Expense>,
    settlements: Iterable<Settlement>,
): Map<MemberId, Cents> {
    val balances = members.associateWithTo(mutableMapOf()) { Cents.ZERO }
    fun add(member: MemberId, amount: Cents) {
        balances[member] = (balances[member] ?: Cents.ZERO) + amount
    }

    expenses.filter { it.countsInBalance }.forEach { expense ->
        expense.money.paidBy.forEach { (member, paid) -> add(member, paid) }
        expense.money.shares.forEach { (member, share) -> add(member, -share) }
    }
    settlements.filter { it.status is Settlement.Status.Confirmed }.forEach { settlement ->
        add(settlement.from, settlement.amount)
        add(settlement.to, -settlement.amount)
    }
    return balances
}

data class SuggestedPayment(val from: MemberId, val to: MemberId, val amount: Cents)

/**
 * Pagos que dejan todos los saldos a cero: empareja a quien más debe con quien más tiene a favor y
 * repite. Con n personas salen como máximo n − 1 pagos, aunque no siempre es el mínimo teórico.
 *
 * @throws IllegalArgumentException si los saldos no suman cero.
 */
fun suggestPayments(balances: Map<MemberId, Cents>): List<SuggestedPayment> {
    require(balances.values.sum() == Cents.ZERO) { "Los saldos tienen que sumar cero" }

    val open = balances.filterValues { it != Cents.ZERO }.toSortedMap()
    return buildList {
        while (open.isNotEmpty()) {
            val (debtor, debt) = open.entries.minBy { it.value }.toPair()
            val (creditor, credit) = open.entries.maxBy { it.value }.toPair()
            val amount = minOf(-debt, credit)
            add(SuggestedPayment(debtor, creditor, amount))
            open.settle(debtor, debt + amount)
            open.settle(creditor, credit - amount)
        }
    }
}

private fun MutableMap<MemberId, Cents>.settle(member: MemberId, balance: Cents) {
    if (balance == Cents.ZERO) remove(member) else put(member, balance)
}
