package com.xantygc.gastos.ui.common

import com.xantygc.gastos.domain.Cents
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/** La app solo está en español y en euros; el formato no depende del idioma del móvil. */
private val spanish: Locale = Locale.forLanguageTag("es-ES")

fun Cents.format(): String = NumberFormat.getCurrencyInstance(spanish)
    .apply { currency = Currency.getInstance("EUR") }
    .format(BigDecimal.valueOf(value, 2))

fun LocalDate.formatShort(): String = format(DateTimeFormatter.ofPattern("d MMM", spanish))

fun LocalDate.formatLong(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(spanish))

fun Instant.formatDateTime(): String =
    atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy, H:mm", spanish))

fun YearMonth.formatTitle(): String =
    format(DateTimeFormatter.ofPattern("LLLL yyyy", spanish)).replaceFirstChar { it.titlecase(spanish) }

private val plainNumber = Regex("""\d{1,9}([.,]\d{0,2})?""")
private val groupedNumber = Regex("""\d{1,3}(\.\d{3})+,\d{1,2}""")

/**
 * Lee un número con dos decimales como máximo y lo devuelve en centésimas, sin pasar por decimales
 * binarios: vale para euros («12,5» son 1250 céntimos) y para porcentajes («33,33»).
 *
 * Devuelve `null` si no es un número claro. «1.234» se rechaza a propósito: podría ser mil
 * doscientos treinta y cuatro o un decimal de más.
 */
fun parseHundredths(text: String): Long? {
    val clean = text.trim()
    val plain = when {
        plainNumber.matches(clean) -> clean.replace(',', '.')
        groupedNumber.matches(clean) -> clean.replace(".", "").replace(',', '.')
        else -> return null
    }
    val (units, decimals) = (plain.split('.') + "").let { it[0] to it[1] }
    return units.toLong() * 100 + decimals.padEnd(2, '0').toLong()
}

/** Inversa de [parseHundredths], sin decimales si no hacen falta: 1250 es «12,50» y 5000 es «50». */
fun formatHundredths(value: Long): String {
    val units = value / 100
    val decimals = value % 100
    return if (decimals == 0L) "$units" else "$units,${decimals.toString().padStart(2, '0')}"
}
