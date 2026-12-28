package com.xantygc.gastos.domain

import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DataExportTest {
    private val group = Group("casa", "Casa; «de verdad»", maxMembers = 2, listOf(Member(ana, "Ana"), Member(luis, "Luis")))
    private val equal = SplitRule.Equal(setOf(ana, luis))

    private fun csv(ledger: Ledger) =
        buildCsv(listOf(GroupExport(group, ana, ledger)), { it.name }, ZoneOffset.UTC).removePrefix("\uFEFF").lines().dropLast(1)

    @Test
    fun `una fila por gasto y pago, con importes con coma y lo borrado marcado`() {
        val bought = expense(ExpenseMoney.split(Cents(4321), ana, equal))
        val deleted = bought.copy(id = "2", description = "Cine", deletedAt = now)
        val payment = settlement(luis, ana, 500).confirm(ana, now)
        val rows = csv(Ledger(setOf(ana, luis), listOf(bought, deleted), listOf(payment)))

        assertEquals("Grupo;Tipo;Fecha;Concepto;Categoría;Importe;Quién pagó;Pagué yo;Mi parte;Estado;Nota;Anotado el", rows[0])
        assertEquals("\"Casa; «de verdad»\";Gasto;2026-12-27;Compra;OTHER;43,21;Ana;43,21;21,61;Válido;;2026-12-27T10:00", rows[1])
        assertTrue(rows[2].contains(";Cine;") && rows[2].contains(";Borrado;"))
        assertEquals("\"Casa; «de verdad»\";Pago recibido;2026-12-27;;;5,00;Luis;;;Confirmado por Ana;;", rows[3])
        assertEquals(4, rows.size)
    }

    @Test
    fun `los textos que parecen formulas o llevan comillas y saltos se escriben a salvo`() {
        val tricky = expense(ExpenseMoney.split(Cents(100), ana, equal)).copy(description = "=SUMA(A1)", note = "dijo \"hola\"\nadiós")
        val row = csv(Ledger(setOf(ana, luis), listOf(tricky))).drop(1).joinToString("\n")

        assertTrue(row.contains(";'=SUMA(A1);"), row)
        assertTrue(row.contains(";\"dijo \"\"hola\"\"\nadiós\";"), row)
    }

    @Test
    fun `no enseña pagos ajenos y empieza con BOM`() {
        val others = settlement(luis, marta, 500)
        val withMarta = group.copy(maxMembers = 3, members = group.members + Member(marta, "Marta"))
        val text = buildCsv(listOf(GroupExport(withMarta, ana, Ledger(setOf(ana, luis, marta), settlements = listOf(others)))), { it.name })

        assertTrue(text.startsWith("\uFEFF"))
        assertEquals(2, text.lines().size)
    }
}
