package com.xantygc.gastos.domain

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SplitRuleTest {
    @Test
    fun `10 euros entre tres dan el centimo sobrante a quien pago`() {
        val rule = SplitRule.Equal(setOf(ana, luis, marta))

        assertEquals(
            mapOf(ana to Cents(333), luis to Cents(334), marta to Cents(333)),
            rule.sharesOf(Cents(1000), payers = setOf(luis)),
        )
    }

    @Test
    fun `43,21 euros al 50 por ciento son 21,61 y 21,60`() {
        val rule = SplitRule.Percent(mapOf(ana to 5000, luis to 5000))

        assertEquals(
            mapOf(ana to Cents(2160), luis to Cents(2161)),
            rule.sharesOf(Cents(4321), payers = setOf(luis)),
        )
    }

    @Test
    fun `el mayor resto manda sobre quien pago`() {
        // 1,01 € al 60/40: 60,6 y 40,4 céntimos.
        val rule = SplitRule.Percent(mapOf(ana to 6000, luis to 4000))

        assertEquals(
            mapOf(ana to Cents(61), luis to Cents(40)),
            rule.sharesOf(Cents(101), payers = setOf(luis)),
        )
    }

    @Test
    fun `si quien pago no participa, el empate se resuelve igual en cualquier orden`() {
        val expected = mapOf(ana to Cents(51), luis to Cents(50))

        assertEquals(expected, SplitRule.Equal(setOf(ana, luis)).sharesOf(Cents(101), setOf(marta)))
        assertEquals(expected, SplitRule.Equal(setOf(luis, ana)).sharesOf(Cents(101), setOf(marta)))
    }

    @Test
    fun `un participante con el 0 por ciento nunca recibe centimos sobrantes`() {
        val rule = SplitRule.Percent(mapOf(ana to 3333, luis to 6667, marta to 0))

        assertEquals(Cents.ZERO, rule.sharesOf(Cents(1), payers = setOf(marta)).getValue(marta))
    }

    @Test
    fun `los importes exactos se respetan`() {
        val amounts = mapOf(ana to Cents(700), luis to Cents(300))

        assertEquals(amounts, SplitRule.Exact(amounts).sharesOf(Cents(1000), setOf(ana)))
    }

    @Test
    fun `indica cuanto falta o sobra`() {
        assertEquals(
            SplitError.PercentMismatch(missing = 1000),
            SplitRule.Percent(mapOf(ana to 5000, luis to 4000)).validate(Cents(1000)),
        )
        assertEquals(
            SplitError.AmountMismatch(missing = Cents(-50)),
            SplitRule.Exact(mapOf(ana to Cents(1050))).validate(Cents(1000)),
        )
    }

    @Test
    fun `rechaza totales, participantes y cuotas no validos`() {
        val equal = SplitRule.Equal(setOf(ana, luis))
        assertEquals(SplitError.InvalidTotal, equal.validate(Cents.ZERO))
        assertEquals(SplitError.InvalidTotal, equal.validate(Cents(-1)))
        assertEquals(SplitError.InvalidTotal, equal.validate(Cents.MAX_AMOUNT + Cents(1)))
        assertNull(equal.validate(Cents.MAX_AMOUNT))

        assertEquals(SplitError.NoParticipants, SplitRule.Equal(emptySet()).validate(Cents(1)))
        assertEquals(SplitError.NoParticipants, SplitRule.Percent(emptyMap()).validate(Cents(1)))
        assertEquals(SplitError.NoParticipants, SplitRule.Exact(emptyMap()).validate(Cents(1)))

        assertEquals(
            SplitError.ShareOutOfRange,
            SplitRule.Percent(mapOf(ana to 11_000, luis to -1000)).validate(Cents(1000)),
        )
        assertEquals(
            SplitError.ShareOutOfRange,
            SplitRule.Exact(mapOf(ana to Cents(1100), luis to Cents(-100))).validate(Cents(1000)),
        )
        assertFailsWith<IllegalArgumentException> { equal.sharesOf(Cents.ZERO, setOf(ana)) }
    }

    @Test
    fun `con casos aleatorios las cuotas suman el total y se desvian menos de un centimo`() {
        val random = Random(20261227)
        repeat(20_000) {
            val members = List(random.nextInt(1, 9)) { MemberId("m$it") }
            val total = Cents(random.nextLong(1, Cents.MAX_AMOUNT.value + 1))
            val weights = random.basisPoints(members)
            val payers = setOf(members.random(random))

            val equal = SplitRule.Equal(members.toSet()).sharesOf(total, payers)
            val percent = SplitRule.Percent(weights).sharesOf(total, payers)

            assertEquals(total, equal.values.sum())
            assertTrue(equal.values.maxOf { it.value } - equal.values.minOf { it.value } <= 1)
            assertEquals(total, percent.values.sum())
            percent.forEach { (member, share) ->
                val error = share.value * SplitRule.Percent.WHOLE - total.value * weights.getValue(member)
                assertTrue(abs(error) < SplitRule.Percent.WHOLE, "total=$total pesos=$weights")
            }
        }
    }

    @Test
    fun `por ingresos quien gana el doble paga el doble`() {
        assertEquals(
            SplitRule.Percent(mapOf(ana to 6667, luis to 3333)),
            percentFromIncomes(mapOf(ana to Cents(200_000), luis to Cents(100_000))),
        )
        assertEquals(
            SplitRule.Percent(mapOf(ana to 5000, luis to 5000)),
            percentFromIncomes(mapOf(ana to Cents(180_000), luis to Cents(180_000))),
        )
    }

    @Test
    fun `por ingresos los porcentajes suman siempre cien aunque haya restos`() {
        val random = Random(7)
        repeat(500) {
            val incomes = listOf(ana, luis, marta).take(random.nextInt(1, 4)).associateWith { Cents(random.nextLong(1, 5_000_000)) }
            val percent = percentFromIncomes(incomes)!!
            assertEquals(SplitRule.Percent.WHOLE, percent.basisPoints.values.sum())
            assertNull(percent.validate(Cents(1000)))
        }
    }

    @Test
    fun `por ingresos tres personas iguales dejan la centesima sobrante a la primera por identificador`() {
        assertEquals(
            SplitRule.Percent(mapOf(ana to 3334, luis to 3333, marta to 3333)),
            percentFromIncomes(mapOf(luis to Cents(100), marta to Cents(100), ana to Cents(100))),
        )
    }

    @Test
    fun `por ingresos alguien sin ingresos paga cero y sin ningun ingreso no hay reparto`() {
        assertEquals(
            SplitRule.Percent(mapOf(ana to 10_000, luis to 0)),
            percentFromIncomes(mapOf(ana to Cents(150_000), luis to Cents.ZERO)),
        )
        assertNull(percentFromIncomes(mapOf(ana to Cents.ZERO, luis to Cents.ZERO)))
        assertNull(percentFromIncomes(emptyMap()))
        assertNull(percentFromIncomes(mapOf(ana to Cents(-1), luis to Cents(5))))
        assertNull(percentFromIncomes(mapOf(ana to Cents(Cents.MAX_AMOUNT.value + 1))))
    }

    @Test
    fun `por lineas cada persona paga lo suyo y lo compartido a partes iguales`() {
        // Ana: pizza (12,00) y mitad de postre (3,00); Luis: cerveza (4,00) y mitad de postre.
        val rule = splitByItems(
            total = Cents(1900),
            items = listOf(Cents(1200), Cents(400), Cents(300)),
            owners = mapOf(0 to setOf(ana), 1 to setOf(luis)),
            everyone = setOf(ana, luis),
        )!!
        assertEquals(SplitRule.Exact(mapOf(ana to Cents(1350), luis to Cents(550))), rule)
        assertNull(rule.validate(Cents(1900)))
    }

    @Test
    fun `por lineas la diferencia con el total se reparte en proporcion`() {
        // Las líneas suman 10,00 y el ticket 11,00 (propina): cada uno paga su parte más su 10 %.
        val rule = splitByItems(Cents(1100), listOf(Cents(600), Cents(400)), mapOf(0 to setOf(ana), 1 to setOf(luis)), setOf(ana, luis))!!
        assertEquals(mapOf(ana to Cents(660), luis to Cents(440)), rule.amounts)
    }

    @Test
    fun `por lineas las cuotas suman siempre el total y no hay dueno vacio`() {
        val random = Random(11)
        val people = listOf(ana, luis, marta)
        repeat(500) {
            val items = List(random.nextInt(1, 8)) { Cents(random.nextLong(1, 20_000)) }
            val owners = items.indices.associateWith { people.filter { random.nextBoolean() }.toSet() }
            val total = Cents(random.nextLong(1, 100_000))
            val rule = splitByItems(total, items, owners, people.toSet())!!
            assertEquals(total, rule.amounts.values.sum())
            assertNull(rule.validate(total))
        }
    }

    @Test
    fun `por lineas sin lineas, sin personas o con un importe invalido no hay reparto`() {
        val both = setOf(ana, luis)
        assertNull(splitByItems(Cents(1000), emptyList(), emptyMap(), both))
        assertNull(splitByItems(Cents(1000), listOf(Cents(500)), emptyMap(), emptySet()))
        assertNull(splitByItems(Cents.ZERO, listOf(Cents(500)), emptyMap(), both))
        assertNull(splitByItems(Cents(1000), listOf(Cents.ZERO), emptyMap(), both))
    }
}

/** Porcentajes aleatorios que suman exactamente el 100 %. */
fun Random.basisPoints(members: List<MemberId>): Map<MemberId, Int> {
    val cuts = List(members.size - 1) { nextInt(0, SplitRule.Percent.WHOLE + 1) }.sorted()
    val limits = listOf(0) + cuts + SplitRule.Percent.WHOLE
    return members.mapIndexed { i, member -> member to limits[i + 1] - limits[i] }.toMap()
}
