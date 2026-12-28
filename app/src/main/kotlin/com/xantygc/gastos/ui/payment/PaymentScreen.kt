package com.xantygc.gastos.ui.payment

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.xantygc.gastos.R
import com.xantygc.gastos.ui.common.AmountField
import com.xantygc.gastos.ui.common.ChoiceChips
import com.xantygc.gastos.ui.common.DateField
import com.xantygc.gastos.ui.common.FormScaffold
import com.xantygc.gastos.ui.common.SectionTitle

@Composable
fun PaymentScreen(
    state: PaymentUiState,
    onEdit: (PaymentForm.() -> PaymentForm) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    val form = state.form
    FormScaffold(
        title = stringResource(R.string.register_payment),
        canSave = form?.cents != null && !state.saving,
        onBack = onBack,
        onSave = onSave,
    ) {
        if (form == null) return@FormScaffold
        val other = form.others.first { it.id == form.other }
        ChoiceChips(
            options = listOf(true, false),
            selected = form.iPaid,
            label = { stringResource(if (it) R.string.i_paid else R.string.they_paid) },
        ) { onEdit { copy(iPaid = it) } }
        SectionTitle(stringResource(if (form.iPaid) R.string.payment_to else R.string.payment_from))
        ChoiceChips(form.others, other, { it.name }) { onEdit { copy(other = it.id) } }
        AmountField(form.amount, form.cents != null, { onEdit { copy(amount = it) } })
        DateField(form.date) { onEdit { copy(date = it) } }
        Text(stringResource(R.string.payment_help, other.name), style = MaterialTheme.typography.bodyMedium)
    }
}
