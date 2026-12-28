package com.xantygc.gastos.ui.balances

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.suggestPayments
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.BackButton
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatShort

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalancesScreen(
    current: CurrentGroup,
    onBack: () -> Unit,
    onRegisterPayment: (MemberId?) -> Unit,
    onConfirm: (Settlement) -> Unit,
    onReject: (Settlement, String) -> Unit,
) {
    val balances = current.ledger.balances
    val payments = suggestPayments(balances)
    val members = current.group.members.filter { it.active || (balances[it.id] ?: Cents.ZERO) != Cents.ZERO }
    val settlements = current.ledger.settlements.sortedBy { it.status != Settlement.Status.Pending }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.balances)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(members, key = { it.id.value }) { member ->
                ListItem(
                    content = { Text(member.displayName(current.me)) },
                    trailingContent = { Text((balances[member.id] ?: Cents.ZERO).balanceText()) },
                )
            }

            item { SectionTitle(stringResource(R.string.suggested_payments), Modifier.padding(top = 16.dp)) }
            if (payments.isEmpty()) item { Text(stringResource(R.string.all_settled)) }
            items(payments) { payment ->
                val other = when (current.me) {
                    payment.from -> payment.to
                    payment.to -> payment.from
                    else -> null
                }
                val canSettle = current.group.activeMembers.any { it.id == other }
                ListItem(
                    content = { PaymentDirection(current, payment.from, payment.to) },
                    supportingContent = { Text(payment.amount.format()) },
                    trailingContent = if (canSettle) {
                        { TextButton({ onRegisterPayment(other) }) { Text(stringResource(R.string.settle)) } }
                    } else {
                        null
                    },
                )
            }
            item {
                OutlinedButton({ onRegisterPayment(null) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.register_payment))
                }
            }

            item { SectionTitle(stringResource(R.string.payments_title), Modifier.padding(top = 16.dp)) }
            if (settlements.isEmpty()) item { Text(stringResource(R.string.no_payments)) }
            items(settlements, key = { it.id }) { settlement ->
                if (settlement.canBeResolvedBy(current.me)) {
                    PendingConfirmationCard(
                        current = current,
                        settlement = settlement,
                        onConfirm = { onConfirm(settlement) },
                        onReject = { onReject(settlement, it) },
                    )
                } else {
                    ListItem(
                        content = { PaymentDirection(current, settlement.from, settlement.to) },
                        supportingContent = { Text(settlement.statusText(current)) },
                        overlineContent = { Text(settlement.date.formatShort()) },
                        trailingContent = { Text(settlement.amount.format()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PaymentDirection(current: CurrentGroup, from: MemberId, to: MemberId) {
    // La flecha no se lee bien en voz alta, así que TalkBack recibe la frase completa.
    val spoken = stringResource(R.string.payment_direction_spoken, current.nameOf(from), current.nameOf(to))
    Text(
        stringResource(R.string.payment_direction, current.nameOf(from), current.nameOf(to)),
        Modifier.semantics { contentDescription = spoken },
    )
}

@Composable
private fun Member.displayName(me: MemberId): String = when {
    id == me -> stringResource(R.string.you, name)
    !active -> stringResource(R.string.former_member, name)
    else -> name
}

@Composable
private fun Cents.balanceText(): String = when {
    this > Cents.ZERO -> stringResource(R.string.balance_owed, format())
    this < Cents.ZERO -> stringResource(R.string.balance_owes, (-this).format())
    else -> stringResource(R.string.balance_settled)
}
