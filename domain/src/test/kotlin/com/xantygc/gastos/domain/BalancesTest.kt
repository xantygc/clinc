package com.xantygc.gastos.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BalancesTest {
    private val couple = setOf(ana, luis)
    private val shopping = expense(ExpenseMoney.split(Cents(4321), ana, SplitRule.Equal(couple)))

    @Test
    fun `sin movimientos todos estan a cero`() {
        assertEquals(mapOf(ana to Cents.ZERO, luis to Cents.ZERO), calculateBalances(couple, emptyList(), emptyList()))
    }

    @Test
    fun `quien pago tiene a favor la cuota del otro`() {
        assertEquals(
            mapOf(ana to Cents(2160), luis to Cents(-2160)),
            calculateBalances(couple, listOf(shopping), emptyList()),
        )
    }

    @Test
    fun `una liquidacion solo cambia el saldo cuando se confirma`() {
        val before = mapOf(ana to Cents(2160), luis to Cents(-2160))
        val payment = settlement(from = luis, to = ana, cents = 2160)

        assertEquals(before, calculateBalances(couple, listOf(shopping), listOf(payment)))
        assertEquals(before, calculateBalances(couple, listOf(shopping), listOf(payment.reject(ana, now))))
        assertEquals(
            mapOf(ana to Cents.ZERO, luis to Cents.ZERO),
            calculateBalances(couple, listOf(shopping), listOf(payment.confirm(ana, now))),
        )
    }

    @Test
    fun `no cuentan los gastos borrados ni los descuadrados`() {
        val deleted = shopping.copy(deletedAt = now)
        val broken = expense(shopping.money.copy(shares = mapOf(ana to Cents(1))))

        assertEquals(
            mapOf(ana to Cents.ZERO, luis to Cents.ZERO),
            calculateBalances(couple, listOf(deleted, broken), emptyList()),
        )
    }

    @Test
    fun `incluye a antiguos miembros que aparecen en los gastos`() {
        val balances = calculateBalances(setOf(ana), listOf(shopping), emptyList())

        assertEquals(Cents(-2160), balances[luis])
    }

    @Test
    fun `sugiere un solo pago en una pareja y ninguno si estan en paz`() {
        assertEquals(
            listOf(SuggestedPayment(from = luis, to = ana, amount = Cents(2160))),
            suggestPayments(mapOf(ana to Cents(2160), luis to Cents(-2160))),
        )
        assertTrue(suggestPayments(mapOf(ana to Cents.ZERO, luis to Cents.ZERO)).isEmpty())
    }

    @Test
    fun `simplifica las deudas en cadena`() {
        // Ana debe 10 € a Luis y Luis debe 10 € a Marta: basta con que Ana pague a Marta.
        val onlyLuis = expense(ExpenseMoney.split(Cents(1000), luis, SplitRule.Exact(mapOf(ana to Cents(1000)))))
        val onlyMarta = expense(ExpenseMoney.split(Cents(1000), marta, SplitRule.Exact(mapOf(luis to Cents(1000)))))
        val balances = calculateBalances(setOf(ana, luis, marta), listOf(onlyLuis, onlyMarta), emptyList())

        assertEquals(listOf(SuggestedPayment(ana, marta, Cents(1000))), suggestPayments(balances))
    }

    @Test
    fun `no sugiere pagos si los saldos no suman cero`() {
        assertFailsWith<IllegalArgumentException> { suggestPayments(mapOf(ana to Cents(1))) }
    }

    @Test
    fun `con casos aleatorios los saldos suman cero y los pagos sugeridos los saldan`() {
        val random = Random(20261227)
        repeat(2_000) {
            val members = List(random.nextInt(2, 9)) { MemberId("m$it") }
            val expenses = List(random.nextInt(0, 30)) {
                val rule = if (random.nextBoolean()) {
                    SplitRule.Equal(members.shuffled(random).take(random.nextInt(1, members.size + 1)).toSet())
                } else {
                    SplitRule.Percent(random.basisPoints(members))
                }
                expense(ExpenseMoney.split(Cents(random.nextLong(1, 1_000_000)), members.random(random), rule))
            }
            val settlements = List(random.nextInt(0, 5)) {
                val (from, to) = members.shuffled(random)
                settlement(from, to, random.nextLong(1, 100_000)).confirm(to, now)
            }

            val balances = calculateBalances(members.toSet(), expenses, settlements)
            assertEquals(Cents.ZERO, balances.values.sum())

            val payments = suggestPayments(balances)
            assertTrue(payments.size <= members.size - 1)
            assertTrue(payments.all { it.amount > Cents.ZERO })
            // Los importes sugeridos se aplican a mano: podrían superar el tope de una liquidación.
            val settled = payments.fold(balances) { acc, payment ->
                acc + (payment.from to acc.getValue(payment.from) + payment.amount) +
                    (payment.to to acc.getValue(payment.to) - payment.amount)
            }
            assertTrue(settled.values.all { it == Cents.ZERO })
        }
    }
}
