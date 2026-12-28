package com.xantygc.gastos.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.ExpenseField
import com.xantygc.gastos.domain.FieldChange
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.ScreenScaffold
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatDateTime
import com.xantygc.gastos.ui.common.formatLong
import com.xantygc.gastos.ui.common.label
import java.time.LocalDate

/** Todo lo que ha pasado con los gastos del grupo, incluidos los borrados. */
@Composable
fun HistoryScreen(current: CurrentGroup, changes: List<ExpenseChange>, onBack: () -> Unit) {
    val expenses = current.ledger.expenses.associateBy { it.id }
    ScreenScaffold(stringResource(R.string.history), onBack) {
        if (changes.isEmpty()) Text(stringResource(R.string.no_history))
        changes.take(MAX_SHOWN).forEach { change ->
            val expense = expenses[change.expenseId]
            val title = expense?.let { it.description.ifEmpty { stringResource(it.category.label) } }
            ExpenseChangeItem(current, change, title?.let { "$it · ${expense.money.total.format()}" })
        }
    }
}

/** [title] identifica el gasto cuando la lista mezcla varios. */
@Composable
fun ExpenseChangeItem(current: CurrentGroup, change: ExpenseChange, title: String? = null) {
    val action = when (change.action) {
        ExpenseChange.Action.CREATED -> R.string.change_created
        ExpenseChange.Action.EDITED -> R.string.change_edited
        ExpenseChange.Action.DELETED -> R.string.change_deleted
    }
    Column(Modifier.fillMaxWidth()) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(action, current.nameOf(change.by), change.at.formatDateTime()))
        change.fields.forEach { field ->
            Text(
                stringResource(R.string.change_detail, stringResource(field.field.label), field.text(current, field.before), field.text(current, field.after)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        HorizontalDivider(Modifier.padding(top = 12.dp))
    }
}

private val ExpenseField.label: Int
    get() = when (this) {
        ExpenseField.AMOUNT -> R.string.amount
        ExpenseField.PAID_BY -> R.string.change_paid_by
        ExpenseField.SPLIT -> R.string.split
        ExpenseField.DATE -> R.string.change_date
        ExpenseField.CATEGORY -> R.string.category
        ExpenseField.DESCRIPTION -> R.string.change_description
        ExpenseField.NOTE -> R.string.change_note
    }

@Composable
private fun FieldChange.text(current: CurrentGroup, value: String): String = when (field) {
    ExpenseField.AMOUNT -> value.toLongOrNull()?.let { Cents(it).format() }
    ExpenseField.PAID_BY -> value.split(',').joinToString { current.nameOf(MemberId(it)) }
    ExpenseField.SPLIT -> value.split(',').joinToString { part ->
        val (member, cents) = part.substringBefore('=') to part.substringAfter('=').toLongOrNull()
        "${current.nameOf(MemberId(member))} ${cents?.let { Cents(it).format() }.orEmpty()}"
    }
    ExpenseField.DATE -> runCatching { LocalDate.parse(value).formatLong() }.getOrNull()
    ExpenseField.CATEGORY -> Category.entries.find { it.name == value }?.let { stringResource(it.label) }
    ExpenseField.DESCRIPTION, ExpenseField.NOTE -> value.ifEmpty { stringResource(R.string.change_empty) }
} ?: value

private const val MAX_SHOWN = 200
