package com.xantygc.gastos.ui.expense

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Repeat
import com.xantygc.gastos.ui.recurring.label
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.SplitError
import com.xantygc.gastos.ui.common.AmountField
import com.xantygc.gastos.ui.common.ChoiceChips
import com.xantygc.gastos.ui.common.DateField
import com.xantygc.gastos.ui.common.ErrorText
import com.xantygc.gastos.ui.common.FormScaffold
import com.xantygc.gastos.ui.common.MemberValueFields
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatHundredths
import com.xantygc.gastos.ui.common.label
import com.xantygc.gastos.ui.history.ExpenseChangeItem

@Composable
fun ExpenseScreen(
    isNew: Boolean,
    scanOnOpen: Boolean,
    state: ExpenseUiState,
    onEdit: (ExpenseForm.() -> ExpenseForm) -> Unit,
    onPhoto: (Uri) -> Unit,
    onRemovePhoto: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val form = state.form
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    FormScaffold(
        title = stringResource(if (isNew) R.string.new_expense else R.string.edit_expense),
        canSave = form?.money != null && !state.saving && !state.receipt.reading,
        onBack = onBack,
        onSave = onSave,
    ) {
        if (form == null) return@FormScaffold
        ReceiptSection(state.receipt, scanOnOpen, onPhoto, onRemovePhoto)
        AmountField(form.amount, form.total != null, { onEdit { copy(amount = it) } })
        OutlinedTextField(
            value = form.description,
            onValueChange = { onEdit { copy(description = it) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.description)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            singleLine = true,
        )

        SectionTitle(stringResource(R.string.paid_by))
        ChoiceChips(form.candidates, form.candidates.find { it.id == form.payer }, { it!!.name }) { member ->
            onEdit { copy(payer = member!!.id) }
        }
        DateField(form.date) { onEdit { copy(date = it) } }

        if (form.items.isNotEmpty()) ItemsSection(form, onEdit)

        SplitSection(form, onEdit)

        SectionTitle(stringResource(R.string.category))
        ChoiceChips(Category.entries, form.category, { stringResource(it.label) }) { onEdit { copy(category = it) } }

        if (isNew) {
            SectionTitle(stringResource(R.string.repeat))
            ChoiceChips(listOf(null) + Repeat.entries, form.repeat, { stringResource(it.label) }) { onEdit { copy(repeat = it) } }
        }

        OutlinedTextField(
            value = form.note,
            onValueChange = { onEdit { copy(note = it) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.note)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (!isNew) {
            TextButton(
                onClick = { confirmDelete = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.delete_expense)) }
        }
        if (state.current != null && state.history.isNotEmpty()) {
            SectionTitle(stringResource(R.string.history))
            state.history.forEach { ExpenseChangeItem(state.current, it) }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_expense_question)) },
            text = { Text(stringResource(R.string.delete_expense_text)) },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Las líneas leídas del ticket, para marcar quién ha tomado cada una y repartir según eso. */
@Composable
private fun ItemsSection(form: ExpenseForm, onEdit: (ExpenseForm.() -> ExpenseForm) -> Unit) {
    SectionTitle(stringResource(R.string.ticket_items))
    Text(stringResource(R.string.ticket_items_help), style = MaterialTheme.typography.bodyMedium)
    form.items.forEachIndexed { index, item ->
        Text(stringResource(R.string.ticket_item, item.description, item.amount.format()), style = MaterialTheme.typography.titleSmall)
        val owners = form.ownersOf(index)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            form.candidates.forEach { member ->
                FilterChip(member.id in owners, { onEdit { toggleItemOwner(index, member.id) } }, { Text(member.name) })
            }
        }
    }
    val total = form.total
    if (total != null && form.itemsTotal != total) {
        Text(
            stringResource(R.string.ticket_items_differ, form.itemsTotal.format(), total.format()),
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
    OutlinedButton({ onEdit { applyItems() } }, enabled = total != null) { Text(stringResource(R.string.ticket_items_apply)) }
}

@Composable
private fun SplitSection(form: ExpenseForm, onEdit: (ExpenseForm.() -> ExpenseForm) -> Unit) {
    SectionTitle(stringResource(R.string.split))
    ChoiceChips(SplitMode.entries, form.mode, { stringResource(it.label) }) { onEdit { withMode(it) } }

    val shares = form.money?.shares.orEmpty()
    when (form.mode) {
        SplitMode.EQUAL -> form.candidates.forEach { member ->
            val checked = member.id in form.participants
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(checked, role = Role.Checkbox) { onEdit { toggleParticipant(member.id) } }
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked, onCheckedChange = null)
                Text(member.name, Modifier.weight(1f))
                shares[member.id]?.let { Text(it.format()) }
            }
        }
        SplitMode.PERCENT -> {
            MemberValueFields(form.candidates, form.percents, "%") { id, text -> onEdit { withPercent(id, text) } }
            form.candidates.forEach { member ->
                shares[member.id]?.let { Text("${member.name}: ${it.format()}") }
            }
        }
        SplitMode.EXACT ->
            MemberValueFields(form.candidates, form.exacts, "€") { id, text -> onEdit { withExact(id, text) } }
    }
    form.splitError?.let { ErrorText(it.message()) }
}

private val SplitMode.label: Int
    get() = when (this) {
        SplitMode.EQUAL -> R.string.split_equal
        SplitMode.PERCENT -> R.string.split_percent
        SplitMode.EXACT -> R.string.split_exact
    }

@Composable
private fun SplitError.message(): String = when (this) {
    SplitError.InvalidTotal -> stringResource(R.string.amount_invalid)
    SplitError.NoParticipants -> stringResource(R.string.split_no_participants)
    SplitError.ShareOutOfRange -> stringResource(R.string.split_unreadable)
    is SplitError.PercentMismatch ->
        if (missing > 0) {
            stringResource(R.string.percent_mismatch_missing, formatHundredths(missing.toLong()))
        } else {
            stringResource(R.string.percent_mismatch_excess, formatHundredths(-missing.toLong()))
        }
    is SplitError.AmountMismatch ->
        if (missing > Cents.ZERO) {
            stringResource(R.string.split_missing, missing.format())
        } else {
            stringResource(R.string.split_excess, (-missing).format())
        }
}
