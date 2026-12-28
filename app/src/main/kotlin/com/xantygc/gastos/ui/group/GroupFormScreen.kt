package com.xantygc.gastos.ui.group

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.ui.common.ChoiceChips
import com.xantygc.gastos.ui.common.ErrorText
import com.xantygc.gastos.ui.common.FormScaffold
import com.xantygc.gastos.ui.common.MemberValueFields
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.message

@Composable
fun GroupFormScreen(
    isNew: Boolean,
    state: GroupFormUiState,
    onEdit: (GroupForm.() -> GroupForm) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    val form = state.form
    FormScaffold(
        title = stringResource(if (isNew) R.string.new_group else R.string.edit_group),
        canSave = form != null && form.error == null && !state.saving,
        onBack = onBack,
        onSave = onSave,
    ) {
        if (form == null) return@FormScaffold
        NameField(form.name, stringResource(R.string.group_name)) { onEdit { copy(name = it) } }

        MembersSection(isNew, form, state.locked, onEdit)

        SectionTitle(stringResource(R.string.default_split))
        Text(stringResource(R.string.default_split_help), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(
            options = listOf(false, true),
            selected = form.byPercent,
            label = { stringResource(if (it) R.string.split_percent else R.string.split_equal) },
        ) { onEdit { withByPercent(it) } }
        if (form.byPercent) {
            MemberValueFields(form.members, form.percents, "%") { id, text -> onEdit { withPercent(id, text) } }
        }
        IncomeCalculator(form, onEdit)

        form.error?.let { ErrorText(stringResource(it.message)) }
        state.error?.let { ErrorText(stringResource(it.message)) }
    }
}

/** Calcula los porcentajes en proporción a los ingresos. Los ingresos no se guardan ni se comparten. */
@Composable
private fun IncomeCalculator(form: GroupForm, onEdit: (GroupForm.() -> GroupForm) -> Unit) {
    SectionTitle(stringResource(R.string.income_split))
    Text(stringResource(R.string.income_split_help), style = MaterialTheme.typography.bodyMedium)
    MemberValueFields(form.members, form.incomes, "€") { id, text -> onEdit { withIncome(id, text) } }
    OutlinedButton({ onEdit { applyIncomes() } }, enabled = form.canApplyIncomes) {
        Text(stringResource(R.string.income_split_apply))
    }
}

@Composable
private fun MembersSection(
    isNew: Boolean,
    form: GroupForm,
    locked: Set<MemberId>,
    onEdit: (GroupForm.() -> GroupForm) -> Unit,
) {
    SectionTitle(stringResource(R.string.group_members))
    form.members.forEachIndexed { index, member ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            val label = if (isNew && index == 0) R.string.your_name else R.string.member_name
            NameField(member.name, stringResource(label), Modifier.weight(1f)) {
                onEdit { withMemberName(member.id, it) }
            }
            if (form.canRemoveMember) {
                IconButton({ onEdit { removeMember(member.id) } }, enabled = member.id !in locked) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove_member, member.name))
                }
            }
        }
    }
    if (form.canRemoveMember && locked.isNotEmpty()) {
        Text(stringResource(R.string.member_locked), style = MaterialTheme.typography.bodySmall)
    }
    TextButton({ onEdit { addMember() } }, enabled = form.canAddMember) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null)
        Text(stringResource(R.string.add_member))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.max_members, form.maxMembers), Modifier.weight(1f))
        IconButton({ onEdit { copy(maxMembers = maxMembers - 1) } }, enabled = form.canLowerMax) {
            Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.lower_max))
        }
        IconButton({ onEdit { copy(maxMembers = maxMembers + 1) } }) {
            Icon(painterResource(R.drawable.ic_add), stringResource(R.string.raise_max))
        }
    }
    if (!form.canAddMember) {
        Text(stringResource(R.string.max_members_help), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun NameField(value: String, label: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        singleLine = true,
    )
}

private val GroupFormError.message: Int
    get() = when (this) {
        GroupFormError.MISSING_NAME -> R.string.error_group_name
        GroupFormError.MISSING_MEMBER_NAME -> R.string.error_member_name
        GroupFormError.DUPLICATE_MEMBER -> R.string.error_duplicate_member
        GroupFormError.PERCENT_MISMATCH -> R.string.error_percent
    }
