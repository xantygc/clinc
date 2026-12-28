package com.xantygc.gastos.domain

import java.time.Instant

/** Datos de un gasto cuyo cambio se anota. El nombre de cada constante se guarda: no renombrar. */
enum class ExpenseField { AMOUNT, PAID_BY, SPLIT, DATE, CATEGORY, DESCRIPTION, NOTE }

/**
 * Valor anterior y nuevo de un dato, tal como se guardan: importes en céntimos, fechas ISO-8601,
 * nombre de la categoría, y personas por su identificador («ana=500,luis=500» en el reparto).
 */
data class FieldChange(val field: ExpenseField, val before: String, val after: String)

/** Anotación del historial: quién hizo qué con un gasto y cuándo. Nunca se edita ni se borra. */
data class ExpenseChange(
    val id: String,
    val expenseId: String,
    val by: MemberId,
    val at: Instant,
    val action: Action,
    val fields: List<FieldChange> = emptyList(),
) {
    enum class Action { CREATED, EDITED, DELETED }

    companion object {
        /** Lo que hay que anotar al pasar de [before] a [after], o `null` si no cambia nada. */
        fun between(before: Expense?, after: Expense, id: String, by: MemberId, at: Instant): ExpenseChange? {
            val action = when {
                before == null -> Action.CREATED
                after.deletedAt != null && before.deletedAt == null -> Action.DELETED
                else -> Action.EDITED
            }
            val fields = if (action == Action.EDITED) after.changesFrom(before!!) else emptyList()
            if (action == Action.EDITED && fields.isEmpty()) return null
            return ExpenseChange(id, after.id, by, at, action, fields)
        }
    }
}

private fun Expense.changesFrom(before: Expense): List<FieldChange> {
    val old = before.recordedValues()
    return recordedValues().mapNotNull { (field, value) ->
        FieldChange(field, old.getValue(field), value).takeIf { it.before != it.after }
    }
}

private fun Expense.recordedValues() = mapOf(
    ExpenseField.AMOUNT to money.total.value.toString(),
    ExpenseField.PAID_BY to money.paidBy.keys.sorted().joinToString(",") { it.value },
    ExpenseField.SPLIT to money.shares.toSortedMap().entries.joinToString(",") { "${it.key.value}=${it.value.value}" },
    ExpenseField.DATE to date.toString(),
    ExpenseField.CATEGORY to category.name,
    ExpenseField.DESCRIPTION to description,
    ExpenseField.NOTE to note,
)
