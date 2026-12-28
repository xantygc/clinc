package com.xantygc.gastos.domain

import java.time.Instant
import java.time.LocalDate

val ana = MemberId("ana")
val luis = MemberId("luis")
val marta = MemberId("marta")

val today: LocalDate = LocalDate.of(2026, 12, 27)
val now: Instant = Instant.parse("2026-12-27T10:00:00Z")

fun expense(money: ExpenseMoney, deletedAt: Instant? = null) = Expense(
    id = "gasto",
    description = "Compra",
    date = today,
    money = money,
    createdBy = ana,
    createdAt = now,
    deletedAt = deletedAt,
)

fun settlement(from: MemberId, to: MemberId, cents: Long, registeredBy: MemberId = from) =
    Settlement("pago", from, to, Cents(cents), today, registeredBy)
