package com.xantygc.gastos.ui.expense

import com.xantygc.gastos.ana
import com.xantygc.gastos.couple
import com.xantygc.gastos.current
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.SplitError
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.expense
import com.xantygc.gastos.family
import com.xantygc.gastos.luis
import com.xantygc.gastos.marta
import com.xantygc.gastos.today
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExpenseFormTest {
    private val new = ExpenseForm.new(current(couple, me = luis), today)

    @Test
    fun `basta con el importe - paga quien usa la app y se reparte a medias`() {
        val money = new.copy(amount = "43,21").money!!

        assertEquals(mapOf(luis to Cents(4321)), money.paidBy)
        assertEquals(mapOf(ana to Cents(2160), luis to Cents(2161)), money.shares)
    }

    @Test
    fun `no se puede guardar sin importe, con cero ni con texto`() {
        listOf("", "0", "abc").forEach { assertNull(new.copy(amount = it).money, "«$it»") }
    }

    @Test
    fun `usa el reparto por defecto del grupo`() {
        val group = couple.copy(defaultPercent = SplitRule.Percent(mapOf(ana to 6000, luis to 4000)))
        val form = ExpenseForm.new(current(group, me = ana), today).copy(amount = "10")

        assertEquals(SplitMode.PERCENT, form.mode)
        assertEquals(mapOf(ana to Cents(600), luis to Cents(400)), form.money!!.shares)
    }

    @Test
    fun `los porcentajes tienen que sumar cien`() {
        val form = ExpenseForm.new(current(family, me = ana), today)
            .copy(amount = "10", mode = SplitMode.PERCENT)
            .withPercent(ana, "50").withPercent(luis, "20")

        assertEquals(SplitError.PercentMismatch(3000), form.splitError)
        assertNull(form.money)
        assertEquals(Cents(300), form.withPercent(marta, "30").money!!.shares[marta])
    }

    @Test
    fun `los importes tienen que sumar el total`() {
        val form = ExpenseForm.new(current(family, me = ana), today)
            .copy(amount = "10", mode = SplitMode.EXACT)
            .withExact(ana, "4").withExact(luis, "7")

        assertEquals(SplitError.AmountMismatch(Cents(-100)), form.splitError)
        assertEquals(Cents(600), form.withExact(luis, "6").money!!.shares[luis])
    }

    @Test
    fun `una cantidad ilegible impide guardar`() {
        val form = new.copy(amount = "10", mode = SplitMode.EXACT, exacts = mapOf(ana to "10", luis to "x"))

        assertEquals(SplitError.ShareOutOfRange, form.splitError)
        assertNull(form.money)
    }

    @Test
    fun `sin participantes no se puede guardar`() {
        val form = new.copy(amount = "10").toggleParticipant(ana).toggleParticipant(luis)

        assertEquals(SplitError.NoParticipants, form.splitError)
    }

    @Test
    fun `cambiar de tipo de reparto parte de lo que habia`() {
        val form = new.copy(amount = "10,01")

        assertEquals(mapOf(ana to "50", luis to "50"), form.withMode(SplitMode.PERCENT).percents)
        assertEquals(mapOf(ana to "5", luis to "5,01"), form.withMode(SplitMode.EXACT).exacts)
    }

    @Test
    fun `editar sin tocar nada conserva el dinero, tambien si alguien ya no esta`() {
        val rules = listOf(
            SplitRule.Equal(setOf(ana, marta)),
            SplitRule.Percent(mapOf(ana to 3333, luis to 3333, marta to 3334)),
            SplitRule.Exact(mapOf(luis to Cents(1), marta to Cents(998))),
        )
        val withoutMarta = family.copy(members = family.members.map { if (it.id == marta) it.copy(active = false) else it })

        rules.forEach { rule ->
            val saved = expense("gasto", 999, marta, rule)
            assertEquals(saved.money, ExpenseForm.edit(current(withoutMarta, me = ana, saved), saved).money)
        }
    }
}
