package com.xantygc.gastos.domain

import java.math.BigDecimal
import java.time.ZoneId

/** Lo que se exporta de un grupo: todo lo que hay en este móvil, visto por [me]. */
data class GroupExport(val group: Group, val me: MemberId, val ledger: Ledger)

/**
 * CSV con los gastos y pagos de las personas, pensado para abrirlo con Excel o LibreOffice en español:
 * separador «;», importes con coma y BOM UTF-8 para que se vean bien los acentos.
 *
 * Incluye lo borrado y lo rechazado, marcado como tal, porque es lo que hay guardado. Los textos
 * que empiezan por =, +, - o @ se escriben con una comilla delante, para que una hoja de cálculo
 * no los ejecute como fórmula.
 */
fun buildCsv(exports: List<GroupExport>, categoryLabel: (Category) -> String, zone: ZoneId = ZoneId.systemDefault()): String {
    val rows = mutableListOf(HEADER)
    exports.forEach { (group, me, ledger) ->
        fun name(id: MemberId) = group.members.find { it.id == id }?.name ?: id.value
        ledger.expenses.sortedWith(compareBy({ it.date }, { it.createdAt })).forEach { expense ->
            val money = expense.money
            rows += listOf(
                group.name, "Gasto", expense.date.toString(), expense.description, categoryLabel(expense.category),
                euros(money.total), money.paidBy.keys.sorted().joinToString(", ") { name(it) },
                euros(money.paidBy[me] ?: Cents.ZERO), euros(money.shares[me] ?: Cents.ZERO),
                when {
                    expense.deletedAt != null -> "Borrado"
                    !expense.money.isValid -> "No cuadra"
                    else -> "Válido"
                },
                expense.note, expense.createdAt.atZone(zone).toLocalDateTime().toString(),
            )
        }
        ledger.settlements.filter { me == it.from || me == it.to }.sortedBy { it.date }.forEach { payment ->
            val sent = payment.from == me
            rows += listOf(
                group.name, if (sent) "Pago enviado" else "Pago recibido", payment.date.toString(),
                "", "", euros(payment.amount), name(payment.from), if (sent) euros(payment.amount) else "", "",
                when (val status = payment.status) {
                    Settlement.Status.Pending -> "Pendiente"
                    is Settlement.Status.Confirmed -> "Confirmado por ${name(status.by)}"
                    is Settlement.Status.Rejected -> "Rechazado por ${name(status.by)}"
                },
                (payment.status as? Settlement.Status.Rejected)?.reason.orEmpty(), "",
            )
        }
    }
    return BOM + rows.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(SEPARATOR, transform = ::cell) }
}

private val HEADER = listOf(
    "Grupo", "Tipo", "Fecha", "Concepto", "Categoría", "Importe", "Quién pagó", "Pagué yo", "Mi parte", "Estado", "Nota",
    "Anotado el",
)

private fun euros(cents: Cents) = BigDecimal.valueOf(cents.value, 2).toPlainString().replace('.', ',')

private fun cell(text: String): String {
    val safe = if (text.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
    return if (safe.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}

private const val BOM = "\uFEFF"
private const val SEPARATOR = ";"
