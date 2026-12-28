package com.xantygc.gastos.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseFilter
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.formatTitle
import com.xantygc.gastos.ui.common.label
import java.time.YearMonth

/** Filtros del historial. Solo ofrece meses, categorías y personas con algún gasto. */
@Composable
fun FilterBar(current: CurrentGroup, expenses: List<Expense>, filter: ExpenseFilter, onChange: (ExpenseFilter) -> Unit) {
    val months = remember(expenses) { expenses.map { YearMonth.from(it.date) }.distinct().sortedDescending() }
    val categories = remember(expenses) { expenses.map { it.category }.distinct().sorted() }
    val people = remember(expenses) {
        val involved = expenses.flatMapTo(mutableSetOf()) { it.money.paidBy.keys + it.money.shares.keys }
        current.group.members.map { it.id }.filter { it in involved }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterMenu(stringResource(R.string.filter_month), months, filter.month, { it.formatTitle() }) {
            onChange(filter.copy(month = it))
        }
        FilterMenu(stringResource(R.string.category), categories, filter.category, { stringResource(it.label) }) {
            onChange(filter.copy(category = it))
        }
        FilterMenu(stringResource(R.string.filter_person), people, filter.person, { current.nameOf(it) }) {
            onChange(filter.copy(person = it))
        }
        if (filter.isActive) {
            TextButton({ onChange(ExpenseFilter()) }) { Text(stringResource(R.string.clear_filters)) }
        }
    }
}

@Composable
private fun <T : Any> FilterMenu(
    name: String,
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    fun choose(option: T?) {
        open = false
        onSelect(option)
    }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { open = true },
            label = { Text(if (selected == null) name else label(selected)) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), contentDescription = null) },
        )
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.filter_all)) }, { choose(null) })
            options.forEach { option -> DropdownMenuItem({ Text(label(option)) }, { choose(option) }) }
        }
    }
}
