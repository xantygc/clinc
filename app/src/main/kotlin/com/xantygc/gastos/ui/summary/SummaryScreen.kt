package com.xantygc.gastos.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.MonthlySummary
import com.xantygc.gastos.domain.monthsWithExpenses
import com.xantygc.gastos.domain.summarizeMonth
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.ScreenScaffold
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatTitle
import com.xantygc.gastos.ui.common.label
import java.time.YearMonth

/** Cuánto ha gastado el grupo en un mes, por categoría y por persona. */
@Composable
fun SummaryScreen(current: CurrentGroup, onBack: () -> Unit) {
    val months = remember(current.ledger.expenses) { monthsWithExpenses(current.ledger.expenses) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    // Si el mes elegido se queda sin gastos (por ejemplo, se borran) se vuelve al más reciente.
    val month = months.find { it.toString() == chosen } ?: months.firstOrNull()

    ScreenScaffold(stringResource(R.string.summary), onBack) {
        if (month == null) {
            Text(stringResource(R.string.summary_empty))
            return@ScreenScaffold
        }
        val index = months.indexOf(month)
        MonthPicker(
            month = month,
            // `months` va del más reciente al más antiguo: «anterior» es el siguiente de la lista.
            onPrevious = months.getOrNull(index + 1)?.let { { chosen = it.toString() } },
            onNext = months.getOrNull(index - 1)?.let { { chosen = it.toString() } },
        )
        val summary = remember(current.ledger.expenses, month) { summarizeMonth(current.ledger.expenses, month) }
        TotalCard(summary)
        SectionTitle(stringResource(R.string.summary_by_category))
        summary.byCategory.forEach { CategoryRow(stringResource(it.category.label), it.total.format(), summary.percentOf(it.total), it.total.value.toFloat() / summary.total.value) }
        SectionTitle(stringResource(R.string.summary_by_person))
        summary.byMember.forEach { (member, values) ->
            Column(Modifier.fillMaxWidth()) {
                Text(current.nameOf(member), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.summary_member, values.paid.format(), values.share.format()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonthPicker(month: YearMonth, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        val previous = stringResource(R.string.summary_previous_month)
        TextButton({ onPrevious?.invoke() }, enabled = onPrevious != null, modifier = Modifier.semantics { contentDescription = previous }) { Text("‹", style = MaterialTheme.typography.headlineMedium) }
        Text(month.formatTitle(), style = MaterialTheme.typography.titleLarge)
        val next = stringResource(R.string.summary_next_month)
        TextButton({ onNext?.invoke() }, enabled = onNext != null, modifier = Modifier.semantics { contentDescription = next }) { Text("›", style = MaterialTheme.typography.headlineMedium) }
    }
}

@Composable
private fun TotalCard(summary: MonthlySummary) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(summary.total.format(), style = MaterialTheme.typography.headlineMedium)
            Text(pluralStringResource(R.plurals.summary_expense_count, summary.expenseCount, summary.expenseCount))
        }
    }
}

@Composable
private fun CategoryRow(name: String, amount: String, percent: Int, fraction: Float) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name)
            Text(stringResource(R.string.summary_amount_percent, amount, percent))
        }
        LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
    }
}
