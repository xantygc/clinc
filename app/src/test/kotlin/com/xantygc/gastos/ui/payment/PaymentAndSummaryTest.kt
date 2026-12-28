package com.xantygc.gastos.ui.payment

import com.xantygc.gastos.ana
import com.xantygc.gastos.current
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.expense
import com.xantygc.gastos.family
import com.xantygc.gastos.luis
import com.xantygc.gastos.marta
import com.xantygc.gastos.today
import com.xantygc.gastos.ui.balances.BalanceSummary
import com.xantygc.gastos.ui.balances.balanceSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PaymentAndSummaryTest {
    private val shared = expense("cena", 3000, ana, SplitRule.Equal(setOf(ana, luis, marta)))
    private val onlyLuis = expense("libro", 500, ana, SplitRule.Equal(setOf(luis)))

    @Test
    fun `el resumen habla desde el punto de vista de quien usa la app`() {
        assertEquals(BalanceSummary.AllSettled, current(family, ana).balanceSummary())
        assertEquals(BalanceSummary.IOwe(Cents(1000), ana), current(family, marta, shared).balanceSummary())
        assertEquals(BalanceSummary.OwedToMe(Cents(2000), null), current(family, ana, shared).balanceSummary())
        assertEquals(BalanceSummary.OwedToMe(Cents(500), luis), current(family, ana, onlyLuis).balanceSummary())
        assertEquals(BalanceSummary.ISettled, current(family, marta, onlyLuis).balanceSummary())
    }

    @Test
    fun `quien debe parte del pago sugerido`() {
        val form = PaymentForm.new(current(family, marta, shared), with = null, today)

        assertTrue(form.iPaid)
        assertEquals(ana, form.other)
        assertEquals(Cents(1000), form.cents)
    }

    @Test
    fun `a quien le deben se le propone un pago recibido de esa persona`() {
        val form = PaymentForm.new(current(family, ana, shared), with = marta, today)

        assertFalse(form.iPaid)
        assertEquals(marta, form.other)
        assertEquals(Cents(1000), form.cents)
    }

    @Test
    fun `sin nada pendiente el importe queda vacio`() {
        assertEquals("", PaymentForm.new(current(family, ana), with = null, today).amount)
    }
}
