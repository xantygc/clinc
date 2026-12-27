package com.xantygc.gastos.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExpenseMoneyTest {
    private val valid = ExpenseMoney.split(Cents(4321), ana, SplitRule.Equal(setOf(ana, luis)))

    @Test
    fun `un gasto recien repartido es valido`() = assertTrue(valid.isValid)

    @Test
    fun `admite varios pagadores`() {
        assertTrue(valid.copy(paidBy = mapOf(ana to Cents(4000), luis to Cents(321))).isValid)
    }

    @Test
    fun `detecta cuotas o pagos que no suman el total`() {
        assertFalse(valid.copy(shares = mapOf(ana to Cents(2160), luis to Cents(2160))).isValid)
        assertFalse(valid.copy(paidBy = mapOf(ana to Cents(4320))).isValid)
    }

    @Test
    fun `detecta cuotas negativas aunque sumen el total`() {
        assertFalse(valid.copy(shares = mapOf(ana to Cents(5321), luis to Cents(-1000))).isValid)
    }

    @Test
    fun `datos corruptos enormes se marcan como invalidos sin fallar`() {
        val huge = Cents(Long.MAX_VALUE)
        assertFalse(valid.copy(shares = mapOf(ana to huge, luis to huge)).isValid)
        assertFalse(valid.copy(total = huge, paidBy = mapOf(ana to huge)).isValid)
    }
}
