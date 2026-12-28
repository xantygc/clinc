package com.xantygc.gastos.ui.common

import com.xantygc.gastos.ana
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.luis
import com.xantygc.gastos.marta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FormatTest {
    @Test
    fun `lee importes con coma, con punto y con separador de miles`() {
        assertEquals(1250, parseHundredths("12,5"))
        assertEquals(1250, parseHundredths(" 12.50 "))
        assertEquals(1200, parseHundredths("12"))
        assertEquals(1200, parseHundredths("12,"))
        assertEquals(5, parseHundredths("0,05"))
        assertEquals(123_456, parseHundredths("1.234,56"))
    }

    @Test
    fun `rechaza lo que no es un importe claro`() {
        listOf("", "abc", "-5", "12,345", "1.234", "1,2,3", "12 €").forEach {
            assertNull(parseHundredths(it), "«$it»")
        }
    }

    @Test
    fun `lo que se escribe en el campo se vuelve a leer igual`() {
        listOf(0L, 5L, 50L, 100L, 1250L, 123_456L).forEach { assertEquals(it, parseHundredths(formatHundredths(it))) }
    }

    @Test
    fun `los importes se muestran en euros con formato español`() {
        assertEquals("43,20 €", Cents(4320).format().replace('\u00a0', ' '))
    }

    @Test
    fun `entre dos personas la segunda cantidad se completa sola`() {
        val values = emptyMap<MemberId, String>().withValue(ana, "60", listOf(ana, luis), whole = 10_000)

        assertEquals(mapOf(ana to "60", luis to "40"), values)
    }

    @Test
    fun `no se completa con tres personas ni si la cantidad se pasa`() {
        assertEquals(mapOf(ana to "60"), emptyMap<MemberId, String>().withValue(ana, "60", listOf(ana, luis, marta), 10_000))
        assertEquals(mapOf(ana to "101"), emptyMap<MemberId, String>().withValue(ana, "101", listOf(ana, luis), 10_000))
    }
}
