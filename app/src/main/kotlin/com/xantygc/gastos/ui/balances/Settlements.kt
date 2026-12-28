package com.xantygc.gastos.ui.balances

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatShort

/** Aviso de un pago que tiene que confirmar o rechazar quien usa la app. */
@Composable
fun PendingConfirmationCard(
    current: CurrentGroup,
    settlement: Settlement,
    onConfirm: () -> Unit,
    onReject: (String) -> Unit,
) {
    var rejecting by rememberSaveable(settlement.id) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val question =
                if (settlement.to == current.me) R.string.confirm_question_received else R.string.confirm_question_sent
            Text(
                stringResource(question, current.nameOf(settlement.registeredBy), settlement.amount.format()),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(settlement.date.formatShort(), style = MaterialTheme.typography.bodyMedium)
            if (rejecting) {
                RejectForm(onCancel = { rejecting = false }, onReject = onReject)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onConfirm) { Text(stringResource(R.string.confirm)) }
                    TextButton({ rejecting = true }) { Text(stringResource(R.string.reject)) }
                }
            }
        }
    }
}

@Composable
private fun RejectForm(onCancel: () -> Unit, onReject: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.reject_text), style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = reason,
        onValueChange = { reason = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.reject_reason)) },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ onReject(reason) }) { Text(stringResource(R.string.reject_payment)) }
        TextButton(onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
fun Settlement.statusText(current: CurrentGroup): String = when (val status = status) {
    Settlement.Status.Pending ->
        if (counterparty == current.me) {
            stringResource(R.string.payment_pending_mine)
        } else {
            stringResource(R.string.payment_pending_other, current.nameOf(counterparty))
        }
    is Settlement.Status.Confirmed -> stringResource(R.string.payment_confirmed, current.nameOf(status.by))
    is Settlement.Status.Rejected -> status.reason
        ?.let { stringResource(R.string.payment_rejected_reason, current.nameOf(status.by), it) }
        ?: stringResource(R.string.payment_rejected, current.nameOf(status.by))
}

@Composable
fun BalanceSummary.text(current: CurrentGroup): String = when (this) {
    BalanceSummary.AllSettled -> stringResource(R.string.all_settled)
    BalanceSummary.ISettled -> stringResource(R.string.i_am_settled)
    is BalanceSummary.IOwe -> to
        ?.let { stringResource(R.string.i_owe_to, amount.format(), current.nameOf(it)) }
        ?: stringResource(R.string.i_owe, amount.format())
    is BalanceSummary.OwedToMe -> from
        ?.let { stringResource(R.string.owes_me, amount.format(), current.nameOf(it)) }
        ?: stringResource(R.string.owed_to_me, amount.format())
}
