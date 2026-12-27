package com.xantygc.gastos.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettlementTest {
    private val pending = settlement(from = luis, to = ana, cents = 4320)

    @Test
    fun `nace pendiente y la confirma quien cobra si la registro quien paga`() {
        assertEquals(Settlement.Status.Pending, pending.status)
        assertEquals(Settlement.Status.Confirmed(ana, now), pending.confirm(ana, now).status)
    }

    @Test
    fun `si la registra quien cobra, confirma quien paga`() {
        val registeredByReceiver = settlement(from = luis, to = ana, cents = 4320, registeredBy = ana)

        assertFailsWith<IllegalArgumentException> { registeredByReceiver.confirm(ana, now) }
        assertEquals(Settlement.Status.Confirmed(luis, now), registeredByReceiver.confirm(luis, now).status)
    }

    @Test
    fun `ni quien la registro ni un tercero pueden resolverla`() {
        listOf(luis, marta).forEach { member ->
            assertFalse(pending.canBeResolvedBy(member))
            assertFailsWith<IllegalArgumentException> { pending.confirm(member, now) }
            assertFailsWith<IllegalArgumentException> { pending.reject(member, now) }
        }
        assertTrue(pending.canBeResolvedBy(ana))
    }

    @Test
    fun `se puede rechazar con motivo opcional`() {
        assertEquals(
            Settlement.Status.Rejected(ana, now, "No me ha llegado"),
            pending.reject(ana, now, "No me ha llegado").status,
        )
        assertEquals(Settlement.Status.Rejected(ana, now, null), pending.reject(ana, now).status)
    }

    @Test
    fun `una vez resuelta no cambia`() {
        listOf(pending.confirm(ana, now), pending.reject(ana, now)).forEach { resolved ->
            assertFalse(resolved.canBeResolvedBy(ana))
            assertFailsWith<IllegalStateException> { resolved.confirm(ana, now) }
            assertFailsWith<IllegalStateException> { resolved.reject(ana, now) }
        }
    }

    @Test
    fun `rechaza pagos sin sentido`() {
        assertFailsWith<IllegalArgumentException> { settlement(ana, ana, 100) }
        assertFailsWith<IllegalArgumentException> { settlement(ana, luis, 0) }
        assertFailsWith<IllegalArgumentException> { settlement(ana, luis, -100) }
        assertFailsWith<IllegalArgumentException> { settlement(ana, luis, 100, registeredBy = marta) }
    }
}
