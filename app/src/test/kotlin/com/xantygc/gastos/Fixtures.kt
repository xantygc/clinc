package com.xantygc.gastos

import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseMoney
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.Ledger
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.ui.CurrentGroup
import java.time.Instant
import java.time.LocalDate

val ana = MemberId("ana")
val luis = MemberId("luis")
val marta = MemberId("marta")

val today: LocalDate = LocalDate.of(2026, 12, 27)
val now: Instant = Instant.parse("2026-12-27T10:00:00Z")

val couple = Group("casa", "Casa", maxMembers = 2, listOf(Member(ana, "Ana"), Member(luis, "Luis")))
val family = couple.copy(maxMembers = 3, members = couple.members + Member(marta, "Marta"))

fun expense(id: String, cents: Long, paidBy: MemberId, rule: SplitRule) = Expense(
    id = id,
    description = "Compra",
    date = today,
    money = ExpenseMoney.split(Cents(cents), paidBy, rule),
    createdBy = paidBy,
    createdAt = now,
)

fun current(group: Group, me: MemberId, vararg expenses: Expense) =
    CurrentGroup(group, me, Ledger(group.activeMembers.mapTo(mutableSetOf()) { it.id }, expenses.toList()))
