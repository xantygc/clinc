package com.xantygc.gastos.ui.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.RecurringExpense
import com.xantygc.gastos.domain.Repeat
import com.xantygc.gastos.ui.common.ScreenScaffold
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatLong
import com.xantygc.gastos.ui.common.label
import java.time.LocalDate

val Repeat?.label: Int
    get() = when (this) {
        null -> R.string.repeat_never
        Repeat.WEEKLY -> R.string.repeat_weekly
        Repeat.MONTHLY -> R.string.repeat_monthly
        Repeat.YEARLY -> R.string.repeat_yearly
    }

/** Los gastos que se repiten y que se han creado en este móvil, con la opción de dejar de repetirlos. */
@Composable
fun RecurringScreen(items: List<RecurringExpense>, today: LocalDate, onStop: (RecurringExpense) -> Unit, onBack: () -> Unit) {
    var stopping by remember { mutableStateOf<RecurringExpense?>(null) }
    ScreenScaffold(stringResource(R.string.recurring), onBack) {
        Text(stringResource(R.string.recurring_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (items.isEmpty()) Text(stringResource(R.string.recurring_empty))
        items.forEach { item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item.description.ifEmpty { stringResource(item.category.label) } + " · " + item.money.total.format(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(stringResource(item.repeat.label))
                    Text(
                        stringResource(R.string.recurring_next, item.nextDateAfter(today).formatLong()),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { stopping = item },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.recurring_stop)) }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))
        }
    }
    stopping?.let { item ->
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text(stringResource(R.string.recurring_stop_question)) },
            text = { Text(stringResource(R.string.recurring_stop_text)) },
            confirmButton = {
                TextButton({
                    stopping = null
                    onStop(item)
                }) { Text(stringResource(R.string.recurring_stop)) }
            },
            dismissButton = { TextButton({ stopping = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
