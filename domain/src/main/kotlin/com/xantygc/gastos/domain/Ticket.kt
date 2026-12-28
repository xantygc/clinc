package com.xantygc.gastos.domain

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs

/** Trozo de texto reconocido en una foto, con su posición en píxeles. */
data class TextLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerY: Int get() = (top + bottom) / 2
    val height: Int get() = bottom - top
}

/** Una línea del ticket: lo que se ha comprado y lo que cuesta en total (cantidad por precio, si la hay). */
data class TicketItem(val description: String, val amount: Cents)

/**
 * Lo que se ha podido leer de un ticket; `null` en lo que no. [amountIsSure] es `false` cuando no
 * había un «Total» claro y se propone el importe más alto. [items] son las líneas de compra, que no
 * tienen por qué sumar el total (descuentos, IVA aparte, propina, líneas mal leídas).
 */
data class Ticket(
    val amount: Cents? = null,
    val amountIsSure: Boolean = false,
    val date: LocalDate? = null,
    val merchant: String? = null,
    val items: List<TicketItem> = emptyList(),
)

/** Interpreta el texto de un ticket español. Es una propuesta: siempre la revisa una persona. */
fun readTicket(lines: List<TextLine>, today: LocalDate): Ticket {
    val rows = lines.toRows()
    val total = findTotal(rows)
    val amount = total ?: rows.flatMap { it.amounts() }.maxOrNull()
    return Ticket(
        amount = amount,
        amountIsSure = total != null,
        date = rows.firstNotNullOfOrNull { it.date(today) },
        merchant = findMerchant(rows),
        items = findItems(rows),
    )
}

/** El reconocedor separa por columnas («TOTAL» y «43,21»): aquí se vuelven a unir por altura. */
private fun List<TextLine>.toRows(): List<String> {
    val rows = mutableListOf<MutableList<TextLine>>()
    sortedBy { it.centerY }.forEach { line ->
        val row = rows.lastOrNull()
        val sameRow = row != null &&
            abs(line.centerY - row.last().centerY) < minOf(line.height, row.last().height) / 2
        if (sameRow) row.add(line) else rows.add(mutableListOf(line))
    }
    return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

private val amountPattern = Regex("""(?<![\d.,])(\d{1,3}(?:\.\d{3})+|\d{1,6})\s?[.,]\s?(\d{2})(?![\d.,]|\s?%)""")

private fun String.amounts(): List<Cents> = amountPattern.findAll(this).map { match ->
    val (units, decimals) = match.destructured
    Cents(units.replace(".", "").toLong() * 100 + decimals.toLong())
}.filter { it.isValidAmount }.toList()

private val payable = Regex("""\bA PAGAR\b""")
private val total = Regex("""\bTOTAL\b""")
private val weakTotal = Regex("""\b(IMPORTE|TARJETA|VISA|MASTERCARD)\b""")
private val notTheTotal =
    Regex("""\b(SUB ?-?TOTAL|TOTAL (ART|UNID|DTO|DESC|AHORR|BASE|CUOTA|IMPUEST|IVA(?! INC)|I\.V\.A\.?(?! INC)))""")

private fun findTotal(rows: List<String>): Cents? {
    fun String.score() = when {
        notTheTotal.containsMatchIn(this) -> 0
        payable.containsMatchIn(this) -> 3
        total.containsMatchIn(this) -> 2
        weakTotal.containsMatchIn(this) -> 1
        else -> 0
    }
    return rows.indices
        .mapNotNull { index ->
            val score = rows[index].normalized().score()
            // En letra grande, el importe a veces queda en la fila de debajo.
            val amount = rows[index].amounts().lastOrNull()
                ?: rows.getOrNull(index + 1)?.takeIf { next -> next.none { it.isLetter() && it != 'E' } }?.amounts()?.lastOrNull()
            amount?.takeIf { score > 0 }?.let { score to it }
        }
        .maxWithOrNull(compareBy({ it.first }, { it.second }))
        ?.second
}

/** Donde acaban las líneas de compra: subtotal, total, IVA, importes de pago... Lo que viene después no es un artículo. */
private val endOfItems = Regex(
    """\b(SUB ?-?TOTAL|TOTAL|A PAGAR|IMPORTE|IVA|I\.V\.A\.?|BASE( IMPONIBLE)?|CUOTA|TARJETA|VISA|MASTERCARD|EFECTIVO|CAMBIO|ENTREGA(DO)?|DESCUENTO|DTO)\b""",
)
private const val MAX_ITEMS = 60
private val leadingQuantity = Regex("""^\d{1,3}\s*[xX]?\s+""")

/**
 * Líneas con descripción e importe que hay antes del primer subtotal, total o IVA. Con varias cifras
 * («2 LECHE 0,95 1,90») vale la última, que es el importe de la línea.
 */
private fun findItems(rows: List<String>): List<TicketItem> = rows
    .takeWhile { !endOfItems.containsMatchIn(it.normalized()) }
    .mapNotNull { row ->
        val amount = row.amounts().lastOrNull() ?: return@mapNotNull null
        val description = row.replace(amountPattern, " ")
            .replace(Regex("""(?i)\s(€|EUR)\b|€"""), " ")
            .replace(Regex("""\s+"""), " ").trim()
            .replace(leadingQuantity, "")
            .trim(' ', '-', ':', '*')
            .takeIf { text -> text.count { it.isLetter() } >= 2 }
            ?: return@mapNotNull null
        TicketItem(description.capitalized(), amount)
    }
    .take(MAX_ITEMS)

private fun String.capitalized() =
    if (any { it.isLowerCase() }) this else lowercase().replaceFirstChar { it.uppercase() }

private val dayFirst = Regex("""(?<!\d)(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4}|\d{2})(?!\d)""")
private val yearFirst = Regex("""(?<!\d)(\d{4})[/.\-](\d{1,2})[/.\-](\d{1,2})(?!\d)""")

/** Se descartan las fechas futuras o de hace más de dos años, que suelen ser lecturas erróneas. */
private fun String.date(today: LocalDate): LocalDate? {
    val candidates = yearFirst.findAll(this).map { it.groupValues.drop(1).map(String::toInt) } +
        dayFirst.findAll(this).map { match -> match.groupValues.drop(1).map(String::toInt).reversed() }
    return candidates.firstNotNullOfOrNull { (year, month, day) ->
        try {
            LocalDate.of(if (year < 100) 2000 + year else year, month, day)
        } catch (_: DateTimeException) {
            null
        }?.takeIf { it <= today && it > today.minusYears(2) }
    }
}

private val notAMerchant = Regex(
    """\b(FACTURA|TICKET|TIQUE|SIMPLIFICADA|NIF|CIF|N\.I\.F|C\.I\.F|TEL|TLF|TELEFONO|FECHA|HORA|CALLE|AVDA|AVENIDA|PLAZA|""" +
        """BIENVENID[OA]S?|GRACIAS|CAJA|MESA|CLIENTE|COPIA|WWW)\b|\bC/""",
)
private val legalForm = Regex("""[\s,]+(S\.? ?[AL]\.?( ?U\.?)?|S\.? ?COOP\.?.*)$""", RegexOption.IGNORE_CASE)

private fun findMerchant(rows: List<String>): String? = rows.take(6).firstOrNull { row ->
    row.count { it.isLetter() } >= 3 &&
        row.count { it.isLetter() } * 2 > row.length &&
        row.amounts().isEmpty() &&
        !notAMerchant.containsMatchIn(row.normalized())
}?.trim()?.replace(legalForm, "")?.let { name ->
    if (name.any { it.isLowerCase() }) name else name.lowercase().replace(Regex("""\b\p{L}""")) { it.value.uppercase() }
}

private fun String.normalized() =
    Normalizer.normalize(uppercase(), Normalizer.Form.NFD).replace(Regex("""\p{M}"""), "").replace(Regex("""\s+"""), " ")
