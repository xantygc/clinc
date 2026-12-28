package com.xantygc.gastos.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GroupTest {
    private val couple = Group("casa", "Casa", maxMembers = 2, listOf(Member(ana, "Ana"), Member(luis, "Luis")))

    @Test
    fun `el reparto por defecto es a partes iguales entre los miembros activos`() {
        val group = couple.copy(members = couple.members + Member(marta, "Marta", active = false))

        assertEquals(SplitRule.Equal(setOf(ana, luis)), group.defaultRule())
    }

    @Test
    fun `el reparto por defecto puede ser un porcentaje`() {
        val percent = SplitRule.Percent(mapOf(ana to 6000, luis to 4000))

        assertEquals(percent, couple.copy(defaultPercent = percent).defaultRule())
    }

    @Test
    fun `no admite porcentajes que no suman cien ni de quien no es miembro activo`() {
        assertFailsWith<IllegalArgumentException> {
            couple.copy(defaultPercent = SplitRule.Percent(mapOf(ana to 6000, luis to 3000)))
        }
        assertFailsWith<IllegalArgumentException> {
            couple.copy(defaultPercent = SplitRule.Percent(mapOf(ana to 6000, marta to 4000)))
        }
    }

    @Test
    fun `no admite mas miembros activos que el maximo`() {
        val three = couple.members + Member(marta, "Marta")

        assertFailsWith<IllegalArgumentException> { couple.copy(members = three) }
        assertEquals(3, couple.copy(members = three, maxMembers = 3).activeMembers.size)
    }

    @Test
    fun `solo se puede salir con saldo cero y sin pagos pendientes`() {
        val members = setOf(ana, luis, marta)
        val shared = expense(ExpenseMoney.split(Cents(1000), ana, SplitRule.Equal(setOf(ana, luis))))
        val payment = settlement(luis, ana, 500)

        val owing = Ledger(members, listOf(shared))
        assertFalse(owing.canLeave(luis))
        assertTrue(owing.canLeave(marta))

        assertFalse(Ledger(members, settlements = listOf(payment)).canLeave(luis))
        assertTrue(Ledger(members, listOf(shared), listOf(payment.confirm(ana, now))).canLeave(luis))
    }
}
