package com.xantygc.gastos.domain

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TicketTest {
    /** Una fila por línea; « | » separa columnas, que el reconocedor devuelve como trozos sueltos. */
    private fun read(text: String): Ticket {
        val lines = text.trimIndent().lines().flatMapIndexed { row, line ->
            line.split(" | ").mapIndexed { column, part ->
                // Un ticket nunca sale recto del todo: la columna derecha queda un poco más abajo.
                TextLine(part, left = column * 300, top = row * 40 + column * 6, right = column * 300 + 200, bottom = row * 40 + column * 6 + 30)
            }
        }
        return readTicket(lines.shuffled(kotlin.random.Random(1)), today)
    }

    @Test
    fun `supermercado con columnas e IVA`() = assertEquals(
        Ticket(
            Cents(4321), amountIsSure = true, LocalDate.of(2026, 12, 23), "Mercadona",
            items = listOf(TicketItem("Pan", Cents(120)), TicketItem("Leche", Cents(190))),
        ),
        read(
            """
            MERCADONA, S.A.
            C/ MAYOR 12
            TELÉFONO: 910000000
            23/12/2026 19:42 | OP: 123456
            FACTURA SIMPLIFICADA: 1234-567-890123
            1 PAN | 1,20
            2 LECHE | 0,95 | 1,90
            TOTAL (€) | 43,21
            TARJETA BANCARIA | 43,21
            IVA | BASE IMPONIBLE | CUOTA
            10% | 20,00 | 2,00
            TOTAL | 38,80 | 4,41
            """,
        ),
    )

    @Test
    fun `restaurante con subtotal, IVA incluido y entrega en efectivo`() = assertEquals(
        Ticket(
            Cents(3650), amountIsSure = true, LocalDate.of(2026, 12, 5), "Bar La Esquina",
            items = listOf(TicketItem("Menú del día", Cents(3000))),
        ),
        read(
            """
            Bar La Esquina
            Fecha: 05-12-26
            2 Menú del día | 30,00
            SUBTOTAL | 33,18
            TOTAL IVA | 3,32
            TOTAL IVA INCLUIDO | 36,50
            EFECTIVO | 50,00
            CAMBIO | 13,50
            """,
        ),
    )

    @Test
    fun `importe con miles, y a pagar manda sobre el total`() {
        val ticket = read("TOTAL | 1.310,00\nDESCUENTO | -60,00\nTOTAL A PAGAR | 1.250,00 EUR")
        assertEquals(Cents(125_000) to true, ticket.amount to ticket.amountIsSure)
    }

    @Test
    fun `el importe puede estar en la fila de debajo`() =
        assertEquals(Cents(1290), read("TOTAL\n12,90 €\nGRACIAS POR SU VISITA").amount)

    @Test
    fun `sin total claro propone el importe mas alto y avisa`() {
        val ticket = read("CAFE | 1,50\nTOSTADA | 2,80")
        assertEquals(Cents(280) to false, ticket.amount to ticket.amountIsSure)
    }

    @Test
    fun `ni los porcentajes ni las fechas son importes`() =
        assertNull(read("IVA 21,00%\n23.12.2026\n12:30").amount)

    @Test
    fun `descarta fechas imposibles, futuras o muy antiguas`() {
        listOf("31/02/2026", "28/12/2026", "01/01/2020", "sin fecha").forEach { assertNull(read(it).date, it) }
        assertEquals(LocalDate.of(2026, 3, 1), read("CADUCA 01/01/2030 | 2026-03-01").date)
    }

    @Test
    fun `una foto sin texto no propone nada`() = assertEquals(Ticket(), readTicket(emptyList(), today))

    @Test
    fun `las lineas son lo que hay antes del subtotal, con la cantidad y los precios de columna`() {
        val items = read(
            """
            LA TASCA
            3 CAÑAS | 1,50 | 4,50
            RACION BRAVAS | 6,00 €
            -- AGUA --  2,00
            SUBTOTAL | 12,50
            TOTAL | 12,50
            """,
        ).items
        assertEquals(
            listOf(TicketItem("Cañas", Cents(450)), TicketItem("Racion bravas", Cents(600)), TicketItem("Agua", Cents(200))),
            items,
        )
    }

    @Test
    fun `sin total tambien salen las lineas y lo que va despues del total no es una linea`() {
        assertEquals(listOf("Cafe", "Tostada"), read("CAFE | 1,50\nTOSTADA | 2,80").items.map { it.description })
        val afterTotal = read("PAN | 1,20\nTOTAL | 1,20\nENTREGADO | 5,00\nPROPINA | 0,50")
        assertEquals(listOf(TicketItem("Pan", Cents(120))), afterTotal.items)
    }

    @Test
    fun `una foto de texto sin importes no tiene lineas`() = assertEquals(emptyList(), read("GRACIAS POR SU VISITA\nVUELVA PRONTO").items)
}
